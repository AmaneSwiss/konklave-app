package io.github.amaneswiss.konklave

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume

/** The computer no longer knows this phone. */
class NotPaired : IOException()

private class Refused(val status: Int) : IOException("status $status")

/** Trusts exactly one certificate: the one whose checksum was in the QR code. No authority could vouch for it. */
@Suppress("CustomX509TrustManager")
private class Pinned(private val fingerprint: String) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val certificate = chain?.firstOrNull() ?: throw CertificateException("no certificate")
        val sum = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
        if (!MessageDigest.isEqual(sum, fingerprint.chunked(2).map { it.toInt(16).toByte() }.toByteArray())) {
            throw CertificateException("another computer")
        }
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException()

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

fun client(fingerprint: String): OkHttpClient {
    val pinned = Pinned(fingerprint)
    val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf(pinned), null) }
    return OkHttpClient.Builder()
        .sslSocketFactory(tls.socketFactory, pinned)
        // The fingerprint says who it is. The name in the certificate says nothing.
        .hostnameVerifier { _, _ -> true }
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
}

private val JSON = "application/json".toMediaType()

/** Pairs this phone. Tries every address of the invitation. */
suspend fun pair(invitation: Invitation, install: String, phone: String): Host = withContext(Dispatchers.IO) {
    val client = client(invitation.fingerprint)
    val body = buildJsonObject {
        put("code", invitation.code)
        put("id", install)
        put("name", phone)
    }.toString()
    var problem: IOException = IOException()
    for (address in invitation.addresses) {
        try {
            client.newCall(Request.Builder().url("https://$address/pair").post(body.toRequestBody(JSON)).build()).execute().use {
                if (it.code == 403) throw NotPaired()
                if (!it.isSuccessful) throw Refused(it.code)
                val answer = json.parseToJsonElement(it.body.string()).jsonObject
                val token = answer.text("token") ?: throw IOException("no token")
                val addresses = listOf(address) + (invitation.addresses - address)
                return@withContext Host(invitation.fingerprint.take(16), answer.text("host") ?: invitation.name, addresses,
                    invitation.fingerprint, token)
            }
        } catch (e: NotPaired) {
            throw e
        } catch (e: IOException) {
            problem = e
        }
    }
    throw problem
}

enum class Reach { Connecting, Connected, Unreachable, NotPaired }

@Serializable
data class RoomInfo(val id: String, val name: String, val path: String)

/** Longer without a sign of life means that the connection is dead. Konklave sends one every 50 seconds. */
private const val SILENCE = 130_000L

/** Keeps something connected for as long as it runs, and says why it is not. */
private class Socket(
    private val client: OkHttpClient,
    private val token: String,
) {
    private var socket: WebSocket? = null

    /** In the time that goes on while the phone sleeps. Timers of the app do not. */
    @Volatile
    private var heard = 0L

    /** Ends a connection that only seems to stand. */
    fun check() {
        if (heard > 0 && SystemClock.elapsedRealtime() - heard > SILENCE) socket?.cancel()
    }

    /** Runs until the connection ends. Returns normally if it had stood. */
    suspend fun run(url: String, opened: (WebSocket) -> Unit, receive: suspend (JsonObject) -> Unit) {
        val messages = Channel<JsonObject>(Channel.UNLIMITED)
        val up = CompletableDeferred<Unit>()
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                heard = SystemClock.elapsedRealtime()
                opened(webSocket)
                up.complete(Unit)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                heard = SystemClock.elapsedRealtime()
                runCatching { json.parseToJsonElement(text).jsonObject }.onSuccess { messages.trySend(it) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                messages.close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val reason = when (response?.code) {
                    null, 101 -> t
                    401 -> NotPaired()
                    else -> Refused(response.code)
                }
                up.completeExceptionally(reason)
                messages.close()
            }
        })
        this.socket = socket
        try {
            up.await()
            while (true) {
                val message = withTimeoutOrNull(SILENCE) { messages.receiveCatching() } ?: return
                val content = message.getOrNull() ?: return
                if (content.text("type") == "ping") socket.send("""{"type":"pong"}""") else receive(content)
            }
        } finally {
            heard = 0
            this.socket = null
            socket.cancel()
        }
    }
}

/** A room on a computer, connected or not. */
class RoomLink(val host: HostLink, val info: RoomInfo) {
    private val _room = MutableStateFlow(Room())
    val room: StateFlow<Room> = _room
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected
    internal var job: Job? = null
    private var socket: WebSocket? = null
    private val replies = HashMap<Long, CompletableDeferred<String?>>()
    private var last = 0L
    private val line = Socket(host.client, host.host.token)

    internal fun check() = line.check()

    internal suspend fun follow() {
        while (true) {
            try {
                line.run("https://${host.address}/room/${info.id}/ws", { socket = it }) { message ->
                    if (message.text("type") == "reply") {
                        val id = (message["request"] as? JsonPrimitive)?.longOrNull
                        synchronized(replies) { replies.remove(id) }?.complete(message.text("error"))
                    } else {
                        _room.update { it.receive(message) }
                        if (message.text("type") == "snapshot") {
                            _connected.value = true
                            _room.value.watching?.let { tell(watch(it)) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The link to the computer knows better why, and this one simply tries again.
            } finally {
                _connected.value = false
                socket = null
                synchronized(replies) { replies.values.toList().also { replies.clear() } }.forEach { it.complete(LOST) }
            }
            delay(1500)
        }
    }

    private fun watch(agent: String?) = buildJsonObject {
        put("type", "watch")
        put("agent", agent)
    }

    private fun tell(message: JsonObject) = socket?.send(message.toString()) ?: false

    /** This dialog is on the screen now, or none. Only then its running answer arrives. */
    fun show(agent: String?) {
        _room.update { it.copy(watching = agent, live = "") }
        tell(watch(agent))
    }

    /** Sends a command. Returns why it did not work, [LOST] without a connection, or null. */
    suspend fun send(type: String, vararg fields: Pair<String, Any?>): String? {
        val id = synchronized(replies) { ++last }
        val answer = CompletableDeferred<String?>()
        synchronized(replies) { replies[id] = answer }
        val message = JsonObject(mapOf("type" to JsonPrimitive(type), "request" to JsonPrimitive(id)) + fields.associate { it.first to value(it.second) })
        if (!tell(message)) {
            synchronized(replies) { replies.remove(id) }
            return LOST
        }
        return withTimeoutOrNull(30_000) { answer.await() to true }.let { if (it == null) LOST else it.first }
    }

    companion object {
        /** Stands for a missing connection, in place of a text of Konklave. */
        const val LOST = "\u0000lost"

        fun value(it: Any?): JsonElement = when (it) {
            null -> JsonNull
            is JsonElement -> it
            is String -> JsonPrimitive(it)
            is Boolean -> JsonPrimitive(it)
            is Number -> JsonPrimitive(it)
            is List<*> -> kotlinx.serialization.json.JsonArray(it.map(::value))
            is Map<*, *> -> JsonObject(it.entries.associate { (key, value) -> key.toString() to value(value) })
            else -> error("not for a command: $it")
        }
    }
}

/** A computer with Konklave, and its rooms. */
class HostLink(val host: Host, private val scope: CoroutineScope) {
    internal val client = client(host.fingerprint)

    /** The one that worked last. */
    @Volatile
    internal var address = host.addresses.first()
    private val _reach = MutableStateFlow(Reach.Connecting)
    val reach: StateFlow<Reach> = _reach
    private val _rooms = MutableStateFlow<List<RoomLink>>(emptyList())
    val rooms: StateFlow<List<RoomLink>> = _rooms
    private val hurry = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null
    private val line = Socket(client, host.token)

    fun start() {
        if (job == null) job = scope.launch { follow() }
    }

    fun stop() {
        job?.cancel()
        job = null
        _rooms.value.forEach { it.job?.cancel() }
        _rooms.value = emptyList()
        _reach.value = Reach.Connecting
        client.dispatcher.cancelAll()
    }

    /** The network has changed, or somebody is looking: do not wait any longer. */
    fun hurry() {
        line.check()
        _rooms.value.forEach { it.check() }
        hurry.trySend(Unit)
    }

    private suspend fun follow() {
        var pause = 1_000L
        while (true) {
            var known = true
            var stood = false
            for (next in listOf(address) + (host.addresses - address)) {
                try {
                    line.run("https://$next/rooms", { address = next }) {
                        if (it.text("type") == "rooms") {
                            stood = true
                            pause = 1_000
                            _reach.value = Reach.Connected
                            update(it.list("rooms"))
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: NotPaired) {
                    known = false
                    // What was known about its rooms is no longer for this phone.
                    update(emptyList())
                } catch (_: Exception) {
                    // The next address may work.
                }
                if (stood || !known) break
            }
            if (!stood) {
                _reach.value = if (known) Reach.Unreachable else Reach.NotPaired
                pause = (pause * 2).coerceAtMost(60_000)
            } else {
                _reach.value = Reach.Connecting
            }
            withTimeoutOrNull(if (known) pause else 600_000) { hurry.receive() }
        }
    }

    private fun update(infos: List<RoomInfo>) {
        val before = _rooms.value
        val after = infos.map { info -> before.find { it.info == info } ?: RoomLink(this, info) }
        (before - after.toSet()).forEach { it.job?.cancel() }
        after.filter { it.job?.isActive != true }.forEach { link -> link.job = scope.launch { link.follow() } }
        _rooms.value = after
    }

    /** Asks for something and reads the answer, both away from the thread that draws. Null: it did not work. */
    private suspend fun <T> call(request: Request.Builder, room: RoomInfo, path: String, read: (ResponseBody) -> T): T? = withContext(Dispatchers.IO) {
        val url = "https://$address/room/${room.id}$path"
        val call = client.newCall(request.url(url).header("Authorization", "Bearer ${host.token}").build())
        suspendCancellableCoroutine { waiting ->
            waiting.invokeOnCancellation { call.cancel() }
            waiting.resume(runCatching { call.execute().use { answer -> if (answer.isSuccessful) read(answer.body) else null } }.getOrNull())
        }
    }

    suspend fun image(room: RoomInfo, id: String): ByteArray? = call(Request.Builder().get(), room, "/image/$id") { it.bytes() }

    /** Hands an image to the room and returns its id. */
    suspend fun add(room: RoomInfo, image: ByteArray): String? {
        val body: RequestBody = image.toRequestBody("application/octet-stream".toMediaType())
        return call(Request.Builder().post(body), room, "/image") { json.parseToJsonElement(it.string()).jsonObject.text("id") }
    }
}

/** All computers this phone is paired with. Lives as long as the app does. */
class Links(private val store: Store, private val scope: CoroutineScope) {
    private val _hosts = MutableStateFlow<List<HostLink>>(emptyList())
    val hosts: StateFlow<List<HostLink>> = _hosts
    private var running = false

    init {
        scope.launch {
            store.hosts.collect { hosts ->
                val before = _hosts.value
                val after = hosts.map { host -> before.find { it.host == host } ?: HostLink(host, scope) }
                (before - after.toSet()).forEach { it.stop() }
                _hosts.value = after
                if (running) after.forEach { it.start() }
            }
        }
    }

    fun start() {
        running = true
        _hosts.value.forEach {
            it.start()
            it.hurry()
        }
    }

    fun stop() {
        running = false
        _hosts.value.forEach { it.stop() }
    }

    fun hurry() = _hosts.value.forEach { it.hurry() }

    fun find(host: String?, room: String?): RoomLink? =
        _hosts.value.find { it.host.id == host }?.rooms?.value?.find { it.info.id == room }
}
