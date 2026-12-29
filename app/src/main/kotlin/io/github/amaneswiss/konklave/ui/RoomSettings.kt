package io.github.amaneswiss.konklave.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.amaneswiss.konklave.Agent
import io.github.amaneswiss.konklave.R
import io.github.amaneswiss.konklave.Room
import io.github.amaneswiss.konklave.RoomLink
import io.github.amaneswiss.konklave.accessName
import io.github.amaneswiss.konklave.languageName
import io.github.amaneswiss.konklave.postingName
import io.github.amaneswiss.konklave.relationText
import io.github.amaneswiss.konklave.text
import kotlinx.serialization.json.JsonObject

/** Suggestions, because typing a number on a phone is a chore. The one in use is always among them. */
private val WAKES = listOf(5, 10, 20, 30, 50, 100, 200, 500)
private val DEPTHS = listOf(4, 8, 12, 16, 24, 32, 50, 100)

/** Who writes and decides in this room, and what holds for all rooms. */
@Composable
fun RoomSettingsScreen(here: Here, room: Room, way: Way) {
    val context = LocalContext.current
    val settings = room.settings
    var question by remember { mutableStateOf<Question?>(null) }
    // What this app does not know goes back as it came.
    val save = { key: String, value: Any? -> here.run("set_settings", "settings" to JsonObject(settings + (key to RoomLink.value(value)))) }
    Screen(stringResource(R.string.settings), here.commands, way::back, here.link.info.name) { padding ->
        Form(padding) {
            Section(stringResource(R.string.settings_room)) {
                val writers = room.agents.filter { it.access != "read" }.map { Option<String?>(it.name, context.getString(R.string.writer_only, it.name)) }
                val lent = room.lentTo?.let { stringResource(R.string.writer_borrowed, it, room.writer.orEmpty()) }
                Pick(stringResource(R.string.writer), writers + Option(null, stringResource(R.string.writer_everyone)), room.writer, lent) { here.run("set_writer", "agent" to it) }
                if (lent != null) Tap(stringResource(R.string.writer_take_back)) { here.run("set_writer", "agent" to room.writer) }
                val deciders = listOf(Option<String?>(null, stringResource(R.string.decider_human))) + room.agents.map { Option(it.name, it.name) }
                Pick(stringResource(R.string.decider), deciders, room.decider, room.decider?.let { stringResource(R.string.decider_warning, it) }) { name ->
                    if (name == null) here.run("set_decider", "agent" to null)
                    else question = Question(context.getString(R.string.decider_confirm_title, name),
                        "${context.getString(R.string.decider_confirm, name)}\n\n${context.getString(R.string.decider_confirm_limits, name)}",
                        context.getString(R.string.decider_confirm_yes, name)) { here.run("set_decider", "agent" to name) }
                }
            }
            Hint(stringResource(R.string.settings_intro), Modifier.padding(horizontal = 4.dp))
            Section(stringResource(R.string.settings_teamwork)) {
                val wakes = settings.text("max_wakes")?.toIntOrNull()
                Toggle(stringResource(R.string.settings_limit_wakes), wakes != null, stringResource(R.string.settings_limit_wakes_hint)) { save("max_wakes", if (it) 30 else null) }
                if (wakes != null) Pick(stringResource(R.string.settings_wakes), (WAKES + wakes).distinct().sorted().map { Option(it, "$it") }, wakes, stringResource(R.string.settings_wakes_hint)) { save("max_wakes", it) }
                // An older Konklave does not have this limit as a setting.
                if ("max_depth" in settings) {
                    val depth = settings.text("max_depth")?.toIntOrNull()
                    Toggle(stringResource(R.string.settings_limit_depth), depth != null, stringResource(R.string.settings_limit_depth_hint)) { save("max_depth", if (it) 8 else null) }
                    if (depth != null) Pick(stringResource(R.string.settings_depth), (DEPTHS + depth).distinct().sorted().map { Option(it, "$it") }, depth, stringResource(R.string.settings_depth_hint)) { save("max_depth", it) }
                }
                Pick(stringResource(R.string.settings_new_access), ACCESS.map { Option(it, context.accessName(it)) }, settings.text("new_access") ?: "ask") { save("new_access", it) }
                Pick(stringResource(R.string.settings_posting), POSTINGS.map { Option(it, context.postingName(it)) }, settings.text("posting") ?: "auto", stringResource(R.string.pane_posting_hint)) { save("posting", it) }
                Toggle(stringResource(R.string.settings_quota_resume), settings.text("quota_resume") == "true", stringResource(R.string.settings_quota_resume_hint)) { save("quota_resume", it) }
            }
            Section(stringResource(R.string.round)) {
                Toggle(stringResource(R.string.round_blind), settings.text("round_blind") == "true", stringResource(R.string.round_blind_hint)) { save("round_blind", it) }
                val rounds = listOf(Option(0, stringResource(R.string.round_replies_none))) + (1..3).map { Option(it, pluralStringResource(R.plurals.round_rounds, it, it)) }
                Pick(stringResource(R.string.round_replies), rounds, settings.text("round_replies")?.toIntOrNull() ?: 0, stringResource(R.string.round_replies_hint)) { save("round_replies", it) }
            }
            Section(stringResource(R.string.settings_languages)) {
                Pick(stringResource(R.string.settings_prompt_language), PROMPT_LANGUAGES.map { Option(it, languageName(it)) }, settings.text("prompt_language") ?: "en",
                    stringResource(R.string.settings_prompt_language_hint)) { save("prompt_language", it) }
                Pick(stringResource(R.string.settings_reply_language), REPLY_LANGUAGES.map { Option(it, languageName(it)) }, settings.text("reply_language") ?: "en",
                    stringResource(R.string.settings_reply_language_hint)) { save("reply_language", it) }
            }
        }
    }
    Asking(question) { question = null }
}

/** Who exchanges with whom, and who takes tasks from whom. */
@Composable
fun TogetherScreen(here: Here, room: Room, way: Way) {
    val context = LocalContext.current
    Screen(stringResource(R.string.relations), here.commands, way::back, here.link.info.name) { padding ->
        Form(padding) {
            Hint(stringResource(R.string.relations_intro), Modifier.padding(horizontal = 4.dp))
            if (room.agents.size < 2) Text(stringResource(R.string.relations_too_few), Modifier.padding(4.dp))
            else room.agents.forEach { agent ->
                Section {
                    Text(agent.name, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = here.color(agent.name), style = MaterialTheme.typography.titleMedium)
                    Hint(context.relationText(room, agent), Modifier.padding(horizontal = 16.dp))
                    listOf("co" to R.string.relations_exchanges, "lead" to R.string.relations_accepts).forEach { (kind, title) ->
                        Text(stringResource(title), Modifier.padding(start = 16.dp, top = 12.dp), color = palette.muted, style = MaterialTheme.typography.bodyMedium)
                        val send = { other: String, on: Boolean ->
                            val (co, leads) = related(room, agent, kind, other, on)
                            here.run("set_relations", "agent" to agent.name, "co" to co, "leads" to leads)
                        }
                        Tick(stringResource(R.string.everyone), room.everyone(sets.getValue(kind), agent.name)) { send("*", it) }
                        room.agents.filter { it.name != agent.name }.forEach { other ->
                            Tick(other.name, agent.relations[other.name] == kind, color = here.color(other.name)) { send(other.name, it) }
                        }
                    }
                }
            }
        }
    }
}

private val sets = mapOf("co" to "co", "lead" to "sub_of")

/** The relations of [agent] after one more or one less: whom it exchanges with, and from whom it takes tasks. */
fun related(room: Room, agent: Agent, kind: String, other: String, on: Boolean): Pair<List<String>, List<String>> {
    val lists = sets.keys.associateWith { key ->
        // Taking somebody out of “everyone” leaves the others one by one.
        if (room.everyone(sets.getValue(key), agent.name) && !(key == kind && !on)) listOf("*") else agent.relations.filterValues { it == key }.keys.toList()
    }.toMutableMap()
    val rest = if (kind == "co") "lead" else "co"
    val now = lists.getValue(kind)
    if (on) {
        lists[kind] = if (other == "*") listOf("*") else now - other + other
        lists[rest] = lists.getValue(rest) - other
    } else {
        lists[kind] = if (other == "*") emptyList() else now - other
    }
    return lists.getValue("co") to lists.getValue("lead")
}
