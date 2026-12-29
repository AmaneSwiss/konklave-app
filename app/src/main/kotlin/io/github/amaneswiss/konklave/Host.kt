package io.github.amaneswiss.konklave

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.util.UUID

/** A computer with Konklave that this phone is paired with. */
@Serializable
data class Host(
    val id: String,
    val name: String,
    /** `host:port`, in the order in which they are tried. */
    val addresses: List<String>,
    /** Checksum of its certificate. Nobody else can pretend to be this computer. */
    val fingerprint: String,
    val token: String,
)

/** What the QR code in the window of Konklave says. */
data class Invitation(val name: String, val addresses: List<String>, val fingerprint: String, val code: String) {
    companion object {
        fun parse(link: String): Invitation? = runCatching { link.trim().toUri() }.getOrNull()?.let(::parse)

        fun parse(link: Uri): Invitation? {
            if (link.scheme != "konklave" || link.host != "pair") return null
            return of(link.getQueryParameter("n"), link.getQueryParameter("p"), link.getQueryParameters("h"),
                link.getQueryParameter("f"), link.getQueryParameter("c"))
        }

        fun of(name: String?, port: String?, hosts: List<String>, fingerprint: String?, code: String?): Invitation? {
            val number = port?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val addresses = hosts.mapNotNull { address(it, number) }.distinct()
            if (addresses.isEmpty() || fingerprint?.matches(Regex("[0-9a-f]{64}")) != true || code.isNullOrBlank()) return null
            return Invitation(name.orEmpty().ifBlank { addresses.first() }, addresses, fingerprint, code)
        }
    }
}

/** Completes `host`, `host:port`, `[v6]` or `[v6]:port` with the usual port. */
fun address(text: String, port: Int): String? {
    val host = text.trim()
    if (host.isEmpty() || !host.matches(Regex("[A-Za-z0-9.\\-_]+(:[0-9]{1,5})?|\\[[0-9A-Fa-f:.]+](:[0-9]{1,5})?"))) return null
    val given = host.substringAfterLast(']', host).substringAfter(':', "")
    return if (given.isEmpty()) "$host:$port" else host.takeIf { given.toInt() in 1..65535 }
}

/** What the app remembers. Lies in its own storage, which no other app can read and which is in no backup. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("konklave", Context.MODE_PRIVATE)
    private val _hosts = MutableStateFlow(
        prefs.getString("hosts", null)?.let { runCatching { json.decodeFromString<List<Host>>(it) }.getOrNull() }.orEmpty(),
    )
    val hosts: StateFlow<List<Host>> = _hosts

    /** Names this phone towards the computers, so that pairing again replaces the old entry. */
    val install: String = prefs.getString("install", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("install", it) } }

    private val _background = MutableStateFlow(prefs.getBoolean("background", true))

    /** Stay connected while the app is closed. Without that there are no notifications. */
    val background: StateFlow<Boolean> = _background

    fun setBackground(on: Boolean) {
        prefs.edit { putBoolean("background", on) }
        _background.value = on
    }

    private val _updates = MutableStateFlow(prefs.getBoolean("updates", true))

    /** Look for newer versions of the app and install them. */
    val updates: StateFlow<Boolean> = _updates

    fun setUpdates(on: Boolean) {
        prefs.edit { putBoolean("updates", on) }
        _updates.value = on
    }

    /** The newest version that the human has been told about. */
    var told: String?
        get() = prefs.getString("told", null)
        set(version) = prefs.edit { putString("told", version) }

    fun save(host: Host) = update(_hosts.value.filter { it.id != host.id && it.fingerprint != host.fingerprint } + host)

    fun change(host: Host) = update(_hosts.value.map { if (it.id == host.id) host else it })

    fun remove(id: String) = update(_hosts.value.filter { it.id != id })

    private fun update(hosts: List<Host>) {
        prefs.edit { putString("hosts", json.encodeToString(hosts)) }
        _hosts.value = hosts
    }
}
