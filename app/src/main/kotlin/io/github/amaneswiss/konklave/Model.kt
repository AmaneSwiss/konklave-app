package io.github.amaneswiss.konklave

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** What Konklave sends. A newer one may send more, and an older one less, so unknown fields are fine. */
val json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
}

fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

@Serializable
data class Choice(val model: String? = null, val effort: String? = null)

@Serializable
data class Provider(val id: String, @SerialName("base_url") val baseUrl: String, @SerialName("key_env") val keyEnv: String? = null)

@Serializable
data class Limit(
    val minutes: Long = 0,
    val model: String? = null,
    @SerialName("used_percent") val usedPercent: Int = 0,
    @SerialName("resets_at") val resetsAt: Long? = null,
)

@Serializable
data class Quota(
    val limits: List<Limit> = emptyList(),
    @SerialName("resets_at") val resetsAt: Long? = null,
    val available: Boolean = false,
)

@Serializable
data class Tokens(val input: Long = 0, val cached: Long = 0, val output: Long = 0)

@Serializable
data class Advisor(
    val harness: String,
    val provider: Provider? = null,
    val model: String? = null,
    val effort: String? = null,
    val count: Int = 3,
)

@Serializable
data class Waiting(val id: Long, val text: String = "", val images: List<String> = emptyList(), val editing: Boolean = false)

/** A message of another model that waits. */
@Serializable
data class Mail(
    val id: Long,
    val from: String = "",
    val text: String = "",
    val images: List<String> = emptyList(),
    val posting: String = "auto",
)

/** What an agent changes to after its running turn. */
@Serializable
data class Program(val harness: String, val provider: Provider? = null)

/** The same message to several models, and who has not answered yet. */
@Serializable
data class Round(val no: Int = 1, val of: Int = 1, val waiting: List<String> = emptyList())

@Serializable
data class Agent(
    val name: String,
    val harness: String = "",
    val model: String? = null,
    val effort: String? = null,
    val access: String = "ask",
    @SerialName("private") val hidden: Boolean = false,
    val provider: Provider? = null,
    @SerialName("prompt_language") val promptLanguage: String? = null,
    @SerialName("reply_language") val replyLanguage: String? = null,
    val roles: List<String>? = null,
    val posting: String? = null,
    @SerialName("posting_to") val postingTo: Map<String, String> = emptyMap(),
    val fallback: List<String> = emptyList(),
    val advisor: Advisor? = null,
    val helps: String? = null,
    val color: Int? = null,
    val active: Choice = Choice(),
    val configured: Choice = Choice(),
    @SerialName("choice_pending") val choicePending: Boolean = false,
    @SerialName("next_program") val nextProgram: Program? = null,
    val status: String = "starting",
    val queued: Int = 0,
    val waiting: List<Waiting> = emptyList(),
    val mail: List<Mail> = emptyList(),
    @SerialName("waiting_for") val waitingFor: String? = null,
    @SerialName("context_percent") val contextPercent: Int? = null,
    @SerialName("has_session") val hasSession: Boolean = false,
    val limits: List<Limit> = emptyList(),
    val quota: Quota? = null,
    @SerialName("quota_auto") val quotaAuto: Boolean = false,
    val tokens: Tokens = Tokens(),
    val error: String? = null,
    @SerialName("may_write") val mayWrite: Boolean = false,
    val relations: Map<String, String> = emptyMap(),
) {
    val source get() = provider?.baseUrl ?: harness
    val template get() = provider?.id ?: harness
    val busy get() = status in setOf("working", "waiting_agent", "waiting_approval")
}

@Serializable
data class ModelInfo(
    val id: String,
    val name: String = id,
    @SerialName("resolves_to") val resolvesTo: String? = null,
    val efforts: List<String> = emptyList(),
)

@Serializable
data class Template(
    val id: String,
    val label: String = id,
    val harness: String = id,
    val note: String = "",
    @SerialName("base_url") val baseUrl: String? = null,
    @SerialName("needs_key") val needsKey: Boolean = false,
    @SerialName("has_key") val hasKey: Boolean = false,
    val missing: String? = null,
) {
    /** Addresses and keys are entered at the computer. */
    val usable get() = missing == null && (baseUrl == null || (baseUrl.isNotBlank() && (hasKey || !needsKey)))
}

@Serializable
data class Role(val id: String, val name: String = "", val text: String = "", @SerialName("built_in") val builtIn: Boolean = false)

@Serializable
data class Work(
    val id: Long,
    val from: String = "",
    val to: String = "",
    val text: String = "",
    val state: String = "",
    @SerialName("paused_by") val pausedBy: String? = null,
    val pausing: Boolean = false,
    val starved: Boolean = false,
)

@Serializable
data class About(val type: String, val id: Long? = null, val round: Int? = null, val of: Int? = null)

@Serializable
data class Change(val path: String, val added: Long? = null, val removed: Long? = null)

@Serializable
data class Answer(val label: String, val description: String = "")

@Serializable
data class Sender(val type: String = "hub", val name: String? = null)

@Serializable
data class Verdict(val option: Int? = null, val comment: String = "", val by: Sender = Sender())

/** One entry of a dialog. Which fields are there depends on [kind]. */
@Serializable
data class Entry(
    val kind: String = "",
    val text: String = "",
    val from: Sender? = null,
    val purpose: String? = null,
    val about: About? = null,
    val request: Long? = null,
    val injected: Boolean = false,
    val images: List<String> = emptyList(),
    val image: String? = null,
    val caption: String = "",
    /** A number for decisions, a text for tools and approvals. */
    val id: JsonPrimitive? = null,
    val name: String = "",
    val detail: String = "",
    val ok: Boolean? = null,
    val output: String = "",
    val cut: Boolean = false,
    val title: String = "",
    @SerialName("on_behalf_of") val onBehalfOf: String? = null,
    val allowed: Boolean? = null,
    @SerialName("without_write") val withoutWrite: Boolean = false,
    val expired: Boolean = false,
    /** A name for approvals, a [Sender] for decisions. */
    val to: JsonElement? = null,
    @SerialName("decided_by") val decidedBy: List<String>? = null,
    val by: String = "",
    val question: String = "",
    val why: String = "",
    val options: List<Answer> = emptyList(),
    val recommended: Int = -1,
    val blocking: Boolean = false,
    val notes: List<List<String>> = emptyList(),
    val verdict: Verdict? = null,
    val withdrawn: Boolean = false,
    val status: String = "",
    val error: String? = null,
    val client: String = "",
    val files: List<Change> = emptyList(),
    val state: String = "",
    /** The model that gave the task has not decided on its changes. Until then, they are only news of its work. */
    val left: Boolean = false,
) {
    /** Nobody has answered it yet, neither the human nor a model. */
    val open
        get() = when (kind) {
            "approval" -> allowed == null && !expired
            "decision" -> verdict == null && !withdrawn
            "changes" -> state == "open"
            else -> false
        }

    /** The model that decides in place of the human. */
    val decider: String?
        get() = when (val to = to) {
            is JsonPrimitive -> to.contentOrNull
            is JsonObject -> to.text("name").takeIf { to.text("type") == "agent" }
            else -> null
        }

    /** Is the human asked? They may answer everything that is open, but a model may be about to do so. */
    val forHuman get() = open && decider == null && (kind != "changes" || left)
}

@Serializable
data class Record(val seq: Long, val agent: String, val at: Long = 0, val entry: Entry = Entry())

/** So many entries are kept of a dialog that nobody looks at. The computer has the rest. */
private const val KEPT = 50

/** One room as the app knows it. Every message makes a new one. */
data class Room(
    val state: JsonObject = JsonObject(emptyMap()),
    val agents: List<Agent> = emptyList(),
    val helpers: List<Agent> = emptyList(),
    val work: List<Work> = emptyList(),
    val rounds: List<Round> = emptyList(),
    val roles: List<Role> = emptyList(),
    val records: Map<String, List<Record>> = emptyMap(),
    /** Where the known part of a dialog starts, if there is more before it. */
    val earlier: Map<String, Long> = emptyMap(),
    val catalogs: Map<String, List<ModelInfo>> = emptyMap(),
    val templates: List<Template> = emptyList(),
    val diffs: Map<Long, String> = emptyMap(),
    /** The dialog on the screen, and the answer that is running there. */
    val watching: String? = null,
    val live: String = "",
    /** The computer has sent everything there is. */
    val ready: Boolean = false,
) {
    val halted get() = state.text("halted") == "true"
    val exhausted get() = (state["exhausted"] as? JsonPrimitive)?.longOrNull ?: 0
    val writer get() = state.text("writer")
    val decider get() = state.text("decider")
    val lentTo get() = state.text("lent_to")
    val settings get() = state["settings"] as? JsonObject ?: JsonObject(emptyMap())

    /** Nobody is woken until the human goes on. */
    val stopped get() = halted || exhausted > 0

    /** This relation of an agent holds for all others, also those added later. [kind]: `co` or `sub_of`. */
    fun everyone(kind: String, agent: String) = (state["relations"] as? JsonObject)?.get(kind)?.jsonArray.orEmpty()
        .any { pair -> pair.jsonArray.map { it.jsonPrimitive.content } == listOf(agent, "*") }

    fun models(source: String) = catalogs[source].orEmpty()

    fun model(source: String, id: String?) = id?.let { models(source).find { m -> m.id == it || m.resolvesTo == it } }

    fun modelName(source: String, id: String) = model(source, id)?.name ?: id.substringAfter('/').ifEmpty { id }

    fun agent(name: String) = agents.find { it.name == name } ?: helpers.find { it.name == name }

    /** Everything the human still has to decide about, the oldest first. */
    val open: List<Record> by lazy {
        records.values.flatten().filter { it.entry.forHuman && (agent(it.agent) != null || it.entry.kind == "changes") }
            .sortedBy { it.seq }
    }

    /** Entries of a dialog, with what helpers of this model wait for: they have no dialog of their own. */
    fun dialog(name: String): List<Record> {
        val own = records[name].orEmpty()
        val asked = helpers.filter { it.helps == name }.flatMap { records[it.name].orEmpty() }.filter { it.entry.open }
        return if (asked.isEmpty()) own else (own + asked).sortedBy { it.seq }
    }

    fun receive(message: JsonObject): Room = when (message.text("type")) {
        "snapshot" -> {
            val all = message.list<Record>("records").groupBy { it.agent }
            val earlier = message["earlier"]?.jsonObject.orEmpty().mapValues { it.value.jsonPrimitive.content.toLong() }
            Room(
                records = all,
                earlier = earlier,
                catalogs = message["catalogs"]?.jsonObject.orEmpty().mapValues { json.decodeFromJsonElement(it.value) },
                templates = message.list("templates"),
                watching = watching,
                diffs = diffs,
                ready = true,
            ).with(message["state"]?.jsonObject ?: JsonObject(emptyMap()))
        }
        "state" -> with(message["state"]?.jsonObject ?: JsonObject(emptyMap()))
        "record" -> message["record"]?.let { add(json.decodeFromJsonElement(it)) } ?: this
        "earlier" -> before(message)
        "live" -> if (message.text("agent") == watching) copy(live = message.text("text").orEmpty()) else this
        "delta" -> if (message.text("agent") == watching) copy(live = live + message.text("text").orEmpty()) else this
        "forget" -> message.text("agent").let { copy(records = records - it.orEmpty(), earlier = earlier - it.orEmpty()) }
        "catalog" -> {
            val models = message["models"]?.takeIf { it !is JsonNull }
            val source = message.text("source")
            if (models == null || source == null) this
            else copy(catalogs = catalogs + (source to json.decodeFromJsonElement(models)))
        }
        "templates" -> copy(templates = message.list("templates"))
        "diff" -> copy(diffs = diffs + ((message["id"]?.jsonPrimitive?.longOrNull ?: 0) to message.text("text").orEmpty()))
        else -> this
    }

    /** Only what has changed comes along. */
    private fun with(change: JsonObject): Room {
        val state = JsonObject(state + change)
        val all = if ("agents" in change) state.list<Agent>("agents") else agents + helpers
        return copy(
            state = state,
            agents = all.filter { it.helps == null },
            helpers = all.filter { it.helps != null },
            work = if ("requests" in change) state.list("requests") else work,
            roles = if ("roles" in change) state.list("roles") else roles,
            rounds = if ("rounds" in change) state.list("rounds") else rounds,
        )
    }

    private fun add(record: Record): Room {
        val (agent, seq) = record.agent to record.seq
        val list = records[agent].orEmpty()
        val at = list.indexOfLast { it.seq <= seq }
        var next = when {
            at >= 0 && list[at].seq == seq -> list.toMutableList().also { it[at] = record }
            seq < (earlier[agent] ?: 0) && !record.entry.open -> return this
            else -> list.toMutableList().also { it.add(at + 1, record) }
        }
        var start = earlier
        if (agent != watching && next.size > 2 * KEPT) {
            val first = next[next.size - KEPT].seq
            next = next.filter { it.seq >= first || it.entry.open }.toMutableList()
            start = earlier + (agent to first)
        }
        val ends = agent == watching && record.entry.kind in setOf("message", "turn_ended")
        return copy(records = records + (agent to next), earlier = start, live = if (ends) "" else live)
    }

    private fun before(message: JsonObject): Room {
        val agent = message.text("agent") ?: return this
        if (earlier[agent] != message["before"]?.jsonPrimitive?.longOrNull) return this
        val all = (message.list<Record>("records") + records[agent].orEmpty()).associateBy { it.seq }.values.sortedBy { it.seq }
        val start = message["earlier"]?.jsonPrimitive?.longOrNull
        return copy(records = records + (agent to all), earlier = if (start == null) earlier - agent else earlier + (agent to start))
    }
}

inline fun <reified T> JsonObject.list(key: String): List<T> =
    get(key)?.takeIf { it !is JsonNull }?.jsonArray?.map { json.decodeFromJsonElement<T>(it) }.orEmpty()
