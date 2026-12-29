package io.github.amaneswiss.konklave

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest

/** A release on GitHub, as far as the app needs to know it. */
@Serializable
data class Release(@SerialName("tag_name") val version: String, val assets: List<Asset> = emptyList()) {
    @Serializable
    data class Asset(val name: String, @SerialName("browser_download_url") val url: String, val size: Long = 0, val digest: String? = null)

    val apk get() = assets.find { it.name == "konklave-$version.apk" }
}

/** Whether version [a] is higher than [b]. Anything but numbers and dots is no version of this app. */
fun newer(a: String, b: String): Boolean {
    val (left, right) = listOf(a, b).map { version -> version.split('.').map { it.toIntOrNull() ?: return false } }
    return (0 until maxOf(left.size, right.size)).map { left.getOrElse(it) { 0 }.compareTo(right.getOrElse(it) { 0 }) }.firstOrNull { it != 0 } == 1
}

sealed interface Update {
    data object Unknown : Update
    data object Looking : Update
    data object Newest : Update
    data object Unreachable : Update
    data class Found(val release: Release, val problem: String? = null) : Update
    data class Loading(val release: Release) : Update
}

/**
 * Looks for a newer release of the app and installs it. That it comes from the same people is checked by Android: it
 * only accepts an update that is signed with the same key, and never an older version.
 */
class Updates(private val app: App) {
    private val http by lazy { OkHttpClient() }
    private val _state = MutableStateFlow<Update>(Update.Unknown)
    val state: StateFlow<Update> = _state
    private var job: Job? = null
    private var looked = 0L

    /** Android asks the human once whether this app may install apps. Until then, it cannot update itself. */
    val allowed get() = app.packageManager.canRequestPackageInstalls()

    /** Called again and again, because timers stand still while the phone sleeps. */
    fun due() {
        if (BuildConfig.DEBUG || !app.store.updates.value || job?.isActive == true) return
        if (looked > 0 && SystemClock.elapsedRealtime() - looked < EVERY) return
        check()
    }

    fun check() = run {
        look()
        val found = (_state.value as? Update.Found)?.release ?: return@run
        if (!app.store.updates.value) return@run
        // Once the human has been told about a version, Android had to ask, and would only ask again.
        if (allowed && SILENT && app.store.told != found.version) {
            unused()
            if (app.store.updates.value) install(found)
        } else tell(found)
    }

    fun install() {
        val found = (_state.value as? Update.Found)?.release ?: return
        run { install(found) }
    }

    /** What the human asks for goes before what waits. */
    private fun run(work: suspend () -> Unit) {
        job?.cancel()
        job = app.scope.launch { work() }
    }

    private suspend fun look() {
        _state.value = Update.Looking
        _state.value = try {
            val release = latest()
            looked = SystemClock.elapsedRealtime()
            if (release?.apk != null && newer(release.version, BuildConfig.VERSION_NAME)) Update.Found(release) else Update.Newest
        } catch (e: IOException) {
            Log.w("Konklave", "No news about updates", e)
            Update.Unreachable
        }
    }

    private suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").build()).execute().use { response ->
            when {
                // Nothing has been released yet.
                response.code == 404 -> null
                !response.isSuccessful -> throw IOException("GitHub answers ${response.code}")
                else -> try {
                    json.decodeFromString<Release>(response.body.string())
                } catch (e: IllegalArgumentException) {
                    throw IOException("GitHub answers something else", e)
                }
            }
        }
    }

    /** Installing ends the app. So it waits until nobody has looked at it for a while: the camera also covers it. */
    private suspend fun unused() {
        do {
            app.visible.first { !it }
            val back = withTimeoutOrNull(UNUSED) { app.visible.first { it } }
        } while (back != null)
    }

    private suspend fun install(release: Release) {
        _state.value = Update.Loading(release)
        try {
            withContext(Dispatchers.IO) { hand(load(release.apk ?: throw IOException("No APK"))) }
        } catch (e: IOException) {
            Log.w("Konklave", "Update not loaded", e)
            _state.value = Update.Found(release, app.getString(R.string.update_not_loaded))
        }
    }

    private fun load(apk: Release.Asset): File {
        val file = File(app.cacheDir, "update.apk")
        val sum = MessageDigest.getInstance("SHA-256")
        http.newCall(Request.Builder().url(apk.url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub answers ${response.code}")
            DigestInputStream(response.body.byteStream(), sum).use { from -> file.outputStream().use { from.copyTo(it) } }
        }
        val hex = sum.digest().joinToString("") { "%02x".format(it) }
        if (apk.digest != "sha256:$hex") throw IOException("The checksum is $hex instead of ${apk.digest}")
        return file
    }

    /** Gives the file to Android, which reports to [Installed]. */
    private fun hand(file: File) {
        val installer = app.packageManager.packageInstaller
        // What an earlier attempt has left behind.
        installer.mySessions.forEach {
            try {
                installer.abandonSession(it.sessionId)
            } catch (e: SecurityException) {
                Log.w("Konklave", "Session ${it.sessionId} stays", e)
            }
        }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(app.packageName)
        params.setSize(file.length())
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        installer.openSession(installer.createSession(params)).use { session ->
            session.openWrite("konklave.apk", 0, file.length()).use { to ->
                file.inputStream().use { it.copyTo(to) }
                session.fsync(to)
            }
            file.delete()
            // Android adds the result.
            val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val report = PendingIntent.getBroadcast(app, 0, Intent(app, Installed::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable)
            session.commit(report.intentSender)
        }
    }

    /** Android has not installed it. If it says nothing about why, the human has declined. */
    fun failed(problem: String?) {
        val release = (_state.value as? Update.Loading)?.release ?: return
        _state.value = Update.Found(release, problem)
    }

    /** Android wants to ask first, but nobody is looking. */
    fun postponed() {
        val release = (_state.value as? Update.Loading)?.release ?: return
        _state.value = Update.Found(release)
        tell(release)
    }

    /** Once per version. After that, only the start screen says it. */
    private fun tell(release: Release) {
        if (app.store.told == release.version) return
        app.store.told = release.version
        if (!app.visible.value) Notifier.update(app, release.version)
    }

    companion object {
        private const val LATEST = "https://api.github.com/repos/AmaneSwiss/konklave-app/releases/latest"
        private const val EVERY = 6 * 60 * 60_000L
        private const val UNUSED = 60_000L

        /** From Android 12 on, an app may update itself without a question. */
        val SILENT = Build.VERSION.SDK_INT >= 31
    }
}

/** What has become of an installation. If it went well, this app is not there any more, but its successor. */
class Installed : BroadcastReceiver() {
    // Only Android can send this: the receiver is not exported.
    @SuppressLint("UnsafeIntentLaunch")
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as App
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> {}
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (app.visible.value && question != null) app.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                else app.updates.postponed()
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> app.updates.failed(null)
            else -> app.updates.failed(app.getString(R.string.update_refused, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "$status"))
        }
    }
}
