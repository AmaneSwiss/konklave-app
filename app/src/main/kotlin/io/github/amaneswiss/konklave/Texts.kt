package io.github.amaneswiss.konklave

import android.content.Context
import android.text.format.DateUtils
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlin.math.roundToInt

/** Why a command did not work, for the human. Konklave answers in the language of its own window. */
fun Context.reason(problem: String): String = if (problem == RoomLink.LOST) getString(R.string.lost) else problem

private val actions = mapOf(
    "Bash" to R.string.action_bash, "Write" to R.string.action_write, "Edit" to R.string.action_edit, "NotebookEdit" to R.string.action_edit,
    "Delete" to R.string.action_delete, "Command" to R.string.action_bash, "FileChange" to R.string.action_filechange,
    "Permissions" to R.string.action_permissions, "McpServer" to R.string.action_mcpserver, "ApplyChanges" to R.string.action_applychanges,
    "WebSearch" to R.string.action_websearch, "ViewImage" to R.string.action_viewimage, "Compact" to R.string.action_compact,
)

/** What a program wants to do. Names that Konklave does not know are shown as they are. */
fun Context.action(name: String): String {
    val short = name.removePrefix("mcp__konklave__").removePrefix("konklave.").replace(Regex("^mcp__(.+?)__"), "$1.")
    return actions[short]?.let(::getString) ?: short
}

/** What a message is. What the hub says about it is more precise. */
fun Context.kindOf(entry: Entry): String {
    val about = entry.about
    val kind = if (about != null) aboutText(about, entry.text) else {
        val name = getString(when (entry.purpose) {
            "question" -> R.string.kind_question
            "task" -> R.string.kind_task
            "result" -> R.string.kind_result
            "event" -> R.string.kind_event
            else -> R.string.kind_message
        })
        if (entry.request == null) name else getString(R.string.kind_numbered, name, entry.request)
    }
    return if (entry.injected) getString(R.string.kind_injected, kind) else kind
}

private fun Context.aboutText(about: About, text: String): String {
    val id = when (about.type) {
        "task_done" -> R.string.about_task_done
        "task_failed" -> R.string.about_task_failed
        "question_done" -> R.string.about_question_done
        "question_failed" -> R.string.about_question_failed
        "progress" -> R.string.about_progress
        "blocker" -> R.string.about_blocker
        "clarify" -> R.string.about_clarify
        "pause_wanted" -> R.string.about_pause_wanted
        "task_paused" -> R.string.about_task_paused
        "task_held" -> R.string.about_task_held
        "task_starved" -> R.string.about_task_starved
        "decision_wanted" -> R.string.about_decision_wanted
        "approval_wanted" -> R.string.about_approval_wanted
        "decided" -> R.string.about_decided
        else -> null
    }
    if (id != null) return getString(id, about.id)
    return when (about.type) {
        "finished" -> getString(R.string.about_finished)
        "unfinished" -> getString(R.string.about_unfinished)
        "approval" -> getString(R.string.about_approval)
        "writing" -> getString(R.string.about_writing)
        "others" -> getString(R.string.about_others, about.round, about.of)
        "server_ready" -> getString(R.string.about_server_ready, text)
        "chat" -> getString(R.string.about_chat, text)
        "resource_ready" -> getString(R.string.about_resource_ready, about.id, text)
        "resource_lost" -> getString(R.string.about_resource_lost, about.id, text)
        "timer" -> getString(R.string.about_timer, about.id, text)
        else -> text
    }
}

fun Context.moment(at: Long): String =
    if (DateUtils.isToday(at)) time(at)
    else DateUtils.formatDateTime(this, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)

fun time(at: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))

/** Tells apart a model that does nothing, one that works and one that waits for the human, also without colors. */
fun symbol(status: String) = when (status) {
    "idle" -> "○"
    "working" -> "◐"
    "waiting_approval" -> "▲"
    "waiting_agent" -> "⧗"
    "paused" -> "‖"
    "down" -> "✕"
    else -> "…"
}

fun Context.statusText(room: Room, agent: Agent): String {
    val other = if (agent.status == "working") runsWith(room, agent) else ""
    val text = when (agent.status) {
        "idle" -> getString(R.string.status_idle)
        "working" -> if (other.isEmpty()) getString(R.string.status_working) else getString(R.string.status_working_with, other)
        "waiting_approval" -> getString(R.string.status_waiting_approval)
        "waiting_agent" -> getString(R.string.status_waiting_agent, agent.waitingFor.orEmpty())
        "paused" -> getString(R.string.status_paused)
        "down" -> getString(R.string.status_down)
        else -> getString(R.string.status_starting)
    }
    return if (agent.queued > 0) getString(R.string.status_queued, text, agent.queued) else text
}

/** Names the model only if another one is running than the one that was chosen. */
private fun Context.runsWith(room: Room, agent: Agent): String {
    val model = agent.active.model ?: return ""
    val chosen = agent.model == null || model == agent.model || room.model(agent.source, agent.model)?.resolvesTo == model || model.endsWith("/${agent.model}")
    val effort = agent.effort ?: agent.configured.effort
    if (chosen && model == agent.configured.model && agent.active.effort == effort && !agent.choicePending) return ""
    val level = agent.active.effort ?: effort?.let { getString(R.string.effort_unnamed) }
    return listOfNotNull(room.modelName(agent.source, model), level).joinToString(" · ")
}

/** Model and effort as they were chosen, or what the provider makes of no choice. */
fun Context.modelText(room: Room, agent: Agent): String {
    val model = agent.model ?: agent.configured.model
    return listOfNotNull(
        model?.let { room.modelName(agent.source, it) } ?: getString(R.string.model_provider_standard),
        agent.effort ?: agent.configured.effort,
    ).joinToString(" · ")
}

private val programs = mapOf("claude" to "Claude Code", "codex" to "Codex", "antigravity" to "Antigravity", "opencode" to "opencode", "abacus" to "Abacus CLI", "sim" to "Sim")

fun Room.providerName(template: String, harness: String) = templates.find { it.id == template }?.label ?: programs[harness] ?: harness

fun programName(harness: String) = programs[harness] ?: harness

fun Context.quotaName(limit: Limit): String {
    val quota = when (limit.minutes) {
        300L -> getString(R.string.quota_300)
        10080L -> getString(R.string.quota_10080)
        43200L -> getString(R.string.quota_43200)
        else -> getString(R.string.quota_hours, (limit.minutes / 60.0).roundToInt())
    }
    return if (limit.model == null) quota else getString(R.string.quota_model, quota, limit.model)
}

private const val DAY = 86_400_000L

fun Context.resetText(at: Long): String =
    if (at - System.currentTimeMillis() < DAY) getString(R.string.usage_at, time(at)) else getString(R.string.usage_on, moment(at))

/** What is known about a used-up quota. What the program did not say is named as unknown. */
fun Context.quotaText(agent: Agent): String? {
    val quota = agent.quota ?: return null
    val which = quota.limits.joinToString { quotaName(it) }.ifEmpty { getString(R.string.quota_which_unknown) }
    val back = when {
        quota.available -> getString(R.string.quota_available)
        quota.resetsAt != null -> getString(R.string.quota_back_at, moment(quota.resetsAt))
        else -> getString(R.string.quota_reset_unknown)
    }
    return getString(R.string.quota_used_up, which, back, getString(if (agent.quotaAuto) R.string.quota_auto else R.string.quota_manual))
}

private const val NEARLY_USED = 85

/** What is about to run out. The quota of a single model only matters to an agent that runs it. */
fun Context.shortage(agent: Agent): String {
    val limits = agent.limits.filter {
        it.usedPercent >= NEARLY_USED && (it.model == null || agent.active.model?.contains(it.model, ignoreCase = true) == true)
    }
    val context = agent.contextPercent?.takeIf { it >= NEARLY_USED }?.let { getString(R.string.shortage_context, it) }
    return (listOfNotNull(context) + limits.map { getString(R.string.shortage_quota, quotaName(it), it.usedPercent) }).joinToString()
}

fun Context.relationText(room: Room, agent: Agent): String =
    listOf("sub" to R.string.relation_sub, "lead" to R.string.relation_lead, "co" to R.string.relation_co).mapNotNull { (kind, text) ->
        val names = agent.relations.filter { (name, relation) -> relation == kind && room.agents.any { it.name == name } }.keys
        if (names.isEmpty()) null else getString(text, names.joinToString())
    }.joinToString(" · ").ifEmpty { getString(R.string.relation_none) }

fun Context.roleName(role: Role): String = when (role.id.takeIf { role.builtIn }) {
    "planner" -> getString(R.string.role_planner)
    "coder" -> getString(R.string.role_coder)
    "designer" -> getString(R.string.role_designer)
    "sound" -> getString(R.string.role_sound)
    "explorer" -> getString(R.string.role_explorer)
    "reviewer" -> getString(R.string.role_reviewer)
    "tester" -> getString(R.string.role_tester)
    "runner" -> getString(R.string.role_runner)
    else -> role.name.ifEmpty { role.id }
}

fun Context.rolesText(room: Room, roles: List<String>?): String = when {
    roles == null -> getString(R.string.roles_all)
    else -> room.roles.filter { it.id in roles }.joinToString { roleName(it) }.ifEmpty { getString(R.string.roles_none) }
}

fun Context.advisorText(room: Room, advisor: Advisor?): String {
    if (advisor == null) return getString(R.string.advisor_off)
    val model = advisor.model?.let { room.modelName(advisor.provider?.baseUrl ?: advisor.harness, it) }
    val provider = listOfNotNull(room.providerName(advisor.provider?.id ?: advisor.harness, advisor.harness), model).joinToString(" · ")
    return resources.getQuantityString(R.plurals.advisor_on, advisor.count, advisor.count, provider)
}

fun Context.accessName(access: String): String = getString(when (access) {
    "read" -> R.string.access_read
    "auto" -> R.string.access_auto
    "full" -> R.string.access_full
    else -> R.string.access_ask
})

/** Codex protects with a sandbox and only asks at its boundary, the others ask before every step. */
fun Context.accessHint(access: String, harness: String): String = getString(when (access) {
    "read" -> R.string.access_read_hint
    "auto" -> if (harness == "codex") R.string.access_auto_codex else R.string.access_auto_hint
    "full" -> if (harness == "codex") R.string.access_full_codex else R.string.access_full_hint
    else -> if (harness == "codex") R.string.access_ask_codex else R.string.access_ask_hint
})

fun Context.postingName(posting: String): String = getString(when (posting) {
    "direct" -> R.string.posting_direct
    "leave" -> R.string.posting_leave
    else -> R.string.posting_auto
})

fun languageName(language: String) = when (language) {
    "de" -> "Deutsch"
    "zh" -> "中文"
    else -> "English"
}

fun Context.workText(work: Work): String = getString(when {
    work.starved -> R.string.task_starved
    work.pausing -> R.string.task_pausing
    work.state == "paused" -> if (work.pausedBy == null) R.string.task_waiting else R.string.task_paused
    work.state == "running" -> R.string.task_running
    else -> R.string.task_queued
}, work.id, work.from)

/** What was decided, in one line. */
fun Context.verdictText(entry: Entry): String {
    val verdict = entry.verdict ?: return getString(R.string.decision_withdrawn)
    return entry.options.getOrNull(verdict.option ?: -1)?.label ?: getString(R.string.decision_other)
}

/** The start of a text without the signs of Markdown, for a preview. */
fun plain(text: String) = text.take(600).replace(Regex("```\\w*|[*`#>]+"), "").replace(Regex("\\s+"), " ").trim()

fun amount(count: Long): String = NumberFormat.getIntegerInstance().format(count)
