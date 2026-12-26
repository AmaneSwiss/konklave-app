package io.github.amaneswiss.konklave

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Keeps the app alive, so that it hears about decisions right away. Konklave runs on a computer of the human and has no
 * server of its own that could wake the phone.
 */
class LinkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?) = null

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun onCreate() {
        super.onCreate()
        Wake.next(this)
        scope.launch {
            (application as App).links.hosts.flatMapLatest { hosts ->
                if (hosts.isEmpty()) flowOf(emptyList())
                else combine(hosts.map { host -> combine(host.reach, host.rooms) { reach, rooms -> Triple(host.host.name, reach, rooms.size) } }) { it.toList() }
            }.distinctUntilChanged().collect {
                state = it
                Notifier.show(this@LinkService, Notifier.CONNECTION, Notifier.connection(this@LinkService, it))
            }
        }
    }

    /** What the notification says about each computer. */
    private var state = emptyList<Triple<String, Reach, Int>>()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            // At every start: Android may have refused an earlier one and allows this one.
            ServiceCompat.startForeground(this, Notifier.CONNECTION, Notifier.connection(this, state), type)
        } catch (e: IllegalStateException) {
            Log.w("Konklave", "Not allowed in the background", e)
            stopSelf()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            // Android forbids this from the background in some cases. The next time the app is opened, it works.
            runCatching { ContextCompat.startForegroundService(context, Intent(context, LinkService::class.java)) }
                .onFailure { Log.w("Konklave", "Service not started", it) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LinkService::class.java))
        }
    }
}

/** After a restart of the phone or an update of the app. */
class Started : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        // Creating the app has connected it already. But only from here on, Android lets the service start.
        val store = (context.applicationContext as App).store
        if (store.background.value && store.hosts.value.isNotEmpty()) LinkService.start(context)
    }
}

/** Looks now and then whether the connection still stands: while the phone sleeps, nothing else does. */
class Wake : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as App
        app.links.hurry()
        app.updates.due()
        if (app.store.background.value) next(context)
    }

    companion object {
        private const val EVERY = 15 * 60_000L

        fun next(context: Context) {
            val again = PendingIntent.getBroadcast(context, 0, Intent(context, Wake::class.java), PendingIntent.FLAG_IMMUTABLE)
            context.getSystemService(AlarmManager::class.java)
                .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + EVERY, again)
        }
    }
}
