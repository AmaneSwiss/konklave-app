package io.github.amaneswiss.konklave.ui

import android.icu.text.Collator
import android.icu.text.RuleBasedCollator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.amaneswiss.konklave.Advisor
import io.github.amaneswiss.konklave.Agent
import io.github.amaneswiss.konklave.Choice
import io.github.amaneswiss.konklave.Provider
import io.github.amaneswiss.konklave.R
import io.github.amaneswiss.konklave.Room
import io.github.amaneswiss.konklave.Template
import io.github.amaneswiss.konklave.accessHint
import io.github.amaneswiss.konklave.accessName
import io.github.amaneswiss.konklave.advisorText
import io.github.amaneswiss.konklave.amount
import io.github.amaneswiss.konklave.json
import io.github.amaneswiss.konklave.languageName
import io.github.amaneswiss.konklave.postingName
import io.github.amaneswiss.konklave.programName
import io.github.amaneswiss.konklave.providerName
import io.github.amaneswiss.konklave.quotaName
import io.github.amaneswiss.konklave.resetText
import io.github.amaneswiss.konklave.roleName
import io.github.amaneswiss.konklave.text
import kotlinx.coroutines.delay
import kotlinx.serialization.json.encodeToJsonElement

/** From the least to the most. */
val ACCESS = listOf("read", "ask", "auto", "full")
val POSTINGS = listOf("direct", "auto", "leave")

/** Prompts exist in the first ones, a model can answer in all of them. */
val PROMPT_LANGUAGES = listOf("en", "zh")
val REPLY_LANGUAGES = listOf("en", "zh", "de")

/** Some providers name hundreds of models in no order at all. Like this, “4.9” also comes before “4.10”. */
private val byName: Comparator<String> by lazy {
    val order = (Collator.getInstance() as RuleBasedCollator).apply { numericCollation = true }
    Comparator { a, b -> order.compare(a, b) }
}

private const val OTHER = "\u0000other"

/** Model and effort. [actual] is what the provider makes of the choice, and is missing for new models. */
@Composable
fun ModelChoice(room: Room, source: String, choice: Choice, actual: Choice?, pending: Boolean = false, onChange: (Choice) -> Unit) {
    var typing by rememberSaveable { mutableStateOf(false) }
    val models = remember(room.catalogs[source]) { room.models(source).sortedWith(compareBy(byName) { it.name }) }
    val standard = actual?.model?.takeIf { choice.model == null }?.let { stringResource(R.string.model_standard, room.modelName(source, it)) } ?: stringResource(R.string.model_provider_standard)
    val unknown = choice.model?.takeIf { id -> models.none { it.id == id } }
    val options = listOf(Option<String?>(null, standard)) + listOfNotNull(unknown).map { Option(it, room.modelName(source, it)) } + models.map { Option(it.id, it.name) } +
        Option(OTHER, stringResource(R.string.model_other))
    Pick(stringResource(R.string.model), options, choice.model, if (pending) stringResource(R.string.model_next) else null) { model ->
        if (model == OTHER) typing = true else onChange(Choice(model, choice.effort?.takeIf { it in room.model(source, model)?.efforts.orEmpty() }))
    }
    val efforts = room.model(source, choice.model ?: actual?.model)?.efforts.orEmpty()
    if (efforts.isNotEmpty()) {
        val none = actual?.effort?.takeIf { choice.effort == null }?.let { stringResource(R.string.model_standard, it) } ?: stringResource(R.string.effort_standard)
        Pick(stringResource(R.string.effort), listOf(Option<String?>(null, none)) + efforts.map { Option(it, it) }, choice.effort) { onChange(Choice(choice.model, it)) }
    }
    if (typing) {
        var id by rememberSaveable { mutableStateOf(choice.model.orEmpty()) }
        AlertDialog({ typing = false }, title = { Text(stringResource(R.string.model)) },
            text = { OutlinedTextField(id, { id = it }, Modifier.fillMaxWidth(), singleLine = true, supportingText = { Text(stringResource(R.string.model_prompt)) }) },
            confirmButton = {
                TextButton({
                    typing = false
                    onChange(Choice(id.trim()))
                }, enabled = id.isNotBlank()) { Text(stringResource(R.string.save)) }
            }, dismissButton = { TextButton({ typing = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
fun AccessPick(value: String, harness: String, onPick: (String) -> Unit) {
    val context = LocalContext.current
    Pick(stringResource(R.string.pane_access), ACCESS.map { Option(it, context.accessName(it), context.accessHint(it, harness)) }, value, context.accessHint(value, harness), onPick = onPick)
}

/** Without a choice of its own, a model follows the room. */
@Composable
fun LanguagePick(title: String, all: List<String>, value: String?, room: String, onPick: (String?) -> Unit) =
    Pick(title, listOf(Option<String?>(null, stringResource(R.string.language_inherit, languageName(room)))) + all.map { Option(it, languageName(it)) }, value, onPick = onPick)

/** [value]: null for all roles, also those added later. */
@Composable
fun RoleTicks(room: Room, value: List<String>?, onChange: (List<String>?) -> Unit) {
    val context = LocalContext.current
    Tick(stringResource(R.string.roles_everything), value == null) { onChange(if (it) null else emptyList()) }
    room.roles.forEach { role ->
        Tick(context.roleName(role), value == null || role.id in value) { on ->
            val next = room.roles.map { it.id }.filter { if (it == role.id) on else value == null || it in value }
            onChange(if (next.size == room.roles.size) null else next)
        }
    }
}

@Composable
fun Colors(value: Int?, onPick: (Int) -> Unit) {
    val names = stringArrayResource(R.array.colors)
    Text(stringResource(R.string.color), Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.bodyLarge)
    FlowRow(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
        palette.agents.forEachIndexed { i, color ->
            val chosen = i == value
            Box(Modifier.size(48.dp).selectable(chosen, role = Role.RadioButton) { onPick(i) }.semantics { contentDescription = names[i] }, Alignment.Center) {
                Box(Modifier.size(32.dp).border(2.dp, if (chosen) palette.text else palette.sheet, CircleShape).padding(5.dp).background(color, CircleShape))
            }
        }
    }
}

/** How much a model has used, and how much is left. */
@Composable
private fun Usage(here: Here, agent: Agent) {
    val context = LocalContext.current
    val bar = @Composable { title: String, percent: Int, hint: String? ->
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(4.dp)) {
            Text(title)
            LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth(), color = if (percent >= 85) palette.alert else palette.good, trackColor = palette.line, drawStopIndicator = {})
            Hint(listOfNotNull(stringResource(R.string.usage_used, percent), hint).joinToString(", "))
        }
    }
    val total = agent.tokens.run { input + cached + output }
    if (total == 0L && agent.contextPercent == null && agent.limits.isEmpty() && !agent.hasSession) return
    Section(stringResource(R.string.tokens)) {
        agent.contextPercent?.let { bar(stringResource(R.string.context), it, null) }
        agent.limits.forEach { limit -> bar(context.quotaName(limit), limit.usedPercent, limit.resetsAt?.let { context.resetText(it) }) }
        if (total > 0) agent.tokens.let {
            Hint("${stringResource(R.string.tokens_total, amount(total))}: ${stringResource(R.string.tokens_parts, amount(it.input), amount(it.cached), amount(it.output))}",
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        if (agent.hasSession) {
            val asked = agent.waiting.any { it.text.trim() == COMPACT }
            Tap(stringResource(R.string.action_compact), stringResource(if (asked) R.string.pane_compact_waiting else R.string.pane_compact_hint), enabled = !asked) {
                here.run("send", "agent" to agent.name, "text" to COMPACT)
            }
        }
    }
}

/** Everything that can be set for one model. */
@Composable
fun ModelScreen(here: Here, room: Room, agent: Agent, place: Place.In, way: Way) {
    val context = LocalContext.current
    val name = agent.name
    var question by remember { mutableStateOf<Question?>(null) }
    val set = { type: String, fields: List<Pair<String, Any?>> -> here.run(type, "agent" to name, *fields.toTypedArray()) }
    Screen(name, here.commands, way::back, stringResource(R.string.settings), here.color(name)) { padding ->
        Form(padding) {
            Section {
                ModelChoice(room, agent.source, Choice(agent.model, agent.effort), agent.configured, agent.choicePending) { set("set_choice", listOf("model" to it.model, "effort" to it.effort)) }
                val next = agent.nextProgram?.let { "${stringResource(R.string.model_next)}: ${room.providerName(it.provider?.id ?: it.harness, it.harness)}" }
                Tap(stringResource(R.string.pane_provider), next, room.providerName(agent.template, agent.harness)) { way.go(place.at(Part.Provider(change = name))) }
                Tap(stringResource(R.string.advisor), value = context.advisorText(room, agent.advisor)) { way.go(place.at(Part.Provider(advise = name))) }
            }
            Usage(here, agent)
            Section {
                AccessPick(agent.access, agent.harness) { set("set_access", listOf("access" to it)) }
                Toggle(stringResource(R.string.pane_hide), agent.hidden) { set("set_private", listOf("private" to it)) }
                Colors(agent.color) { set("set_color", listOf("color" to it)) }
            }
            RolesOf(here, room, agent)
            if (room.agents.size > 1) {
                Posting(here, room, agent)
                Fallback(here, room, agent)
                Section { Tap(stringResource(R.string.relations)) { way.go(place.at(Part.Together)) } }
            }
            Section(stringResource(R.string.settings_languages)) {
                val languages = { prompt: String?, reply: String? -> set("set_languages", listOf("prompt" to prompt, "reply" to reply)) }
                LanguagePick(stringResource(R.string.pane_prompt_language), PROMPT_LANGUAGES, agent.promptLanguage, room.settings.text("prompt_language").orEmpty()) { languages(it, agent.replyLanguage) }
                LanguagePick(stringResource(R.string.pane_reply_language), REPLY_LANGUAGES, agent.replyLanguage, room.settings.text("reply_language").orEmpty()) { languages(agent.promptLanguage, it) }
            }
            Section {
                Tap(stringResource(R.string.pane_restart), stringResource(R.string.pane_restart_hint)) { set("restart_agent", emptyList()) }
                val asked = { title: Int, text: String, action: () -> Unit -> question = Question(context.getString(title), text, context.getString(title), action = action) }
                Tap(stringResource(R.string.pane_fresh), stringResource(R.string.pane_fresh_hint, name)) {
                    asked(R.string.pane_fresh, context.getString(R.string.pane_fresh_confirm, name)) { set("restart_agent", listOf("fresh" to true)) }
                }
                Tap(stringResource(R.string.pane_clear), stringResource(R.string.pane_clear_hint, name)) {
                    asked(R.string.pane_clear, context.getString(R.string.pane_clear_confirm, name, programName(agent.harness))) {
                        here.run("clear_column", "room" to room.state.text("project"), "agent" to name)
                    }
                }
                Tap(stringResource(R.string.remove), danger = true) { asked(R.string.remove, context.getString(R.string.pane_remove_confirm, name)) { set("remove_agent", emptyList()) } }
            }
        }
    }
    Asking(question) { question = null }
}

/** Every change restarts the program, so quick taps are sent together. */
@Composable
private fun RolesOf(here: Here, room: Room, agent: Agent) {
    var draft by remember { mutableStateOf<List<List<String>?>>(emptyList()) }
    LaunchedEffect(draft) {
        val roles = draft.firstOrNull()
        if (draft.isEmpty()) return@LaunchedEffect
        delay(900)
        here.run("set_roles", "agent" to agent.name, "roles" to roles) { }
        delay(1_500)
        draft = emptyList()
    }
    Section(stringResource(R.string.roles), stringResource(R.string.roles_restart_hint)) {
        RoleTicks(room, if (draft.isEmpty()) agent.roles else draft.first()) { draft = listOf(it) }
    }
}

/** How the messages of a model reach the others, and deviations for single ones. */
@Composable
private fun Posting(here: Here, room: Room, agent: Agent) {
    val context = LocalContext.current
    val general = room.settings.text("posting") ?: "auto"
    val pick = @Composable { title: String, value: String?, inherited: String, to: String?, hint: String? ->
        Pick(title, listOf(Option<String?>(null, stringResource(R.string.language_inherit, context.postingName(inherited)))) + POSTINGS.map { Option(it, context.postingName(it)) }, value, hint) {
            here.run("set_posting", "agent" to agent.name, "to" to to, "posting" to it)
        }
    }
    Section(stringResource(R.string.pane_posting)) {
        pick(stringResource(R.string.everyone_short), agent.posting, general, null, stringResource(R.string.pane_posting_hint))
        room.agents.filter { it.name != agent.name }.forEach { pick("${stringResource(R.string.pane_posting_to)} ${it.name}", agent.postingTo[it.name], agent.posting ?: general, it.name, null) }
    }
}

/** Who takes over while the quota of a model is used up, in this order. */
@Composable
private fun Fallback(here: Here, room: Room, agent: Agent) {
    // Quick taps come before the state does, so each one builds on the last.
    var chosen by remember(agent.fallback) { mutableStateOf(agent.fallback) }
    val others = room.agents.filter { it.name != agent.name }
    Section(stringResource(R.string.pane_fallback), stringResource(R.string.pane_fallback_hint)) {
        others.forEach { other ->
            val at = chosen.indexOf(other.name)
            // What Konklave would refuse in any case is said here, so that nobody relies on it.
            val note = when {
                ACCESS.indexOf(other.access) > ACCESS.indexOf(agent.access) -> stringResource(R.string.pane_fallback_rights, agent.name)
                agent.hidden && !other.hidden -> stringResource(R.string.pane_fallback_private, agent.name)
                other.source == agent.source -> stringResource(R.string.pane_fallback_same)
                else -> null
            }
            Tick(if (at >= 0 && chosen.size > 1) "${at + 1}. ${other.name}" else other.name, at >= 0, note, here.color(other.name)) { on ->
                chosen = chosen.filter { name -> name != other.name && others.any { it.name == name } } + if (on) listOf(other.name) else emptyList()
                here.run("set_fallback", "agent" to agent.name, "fallback" to chosen)
            }
        }
    }
}

/** Only what Konklave accepts in a name. */
fun cleanName(text: String) = text.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '-' }.take(24)

fun freeName(base: String, taken: Collection<String>) = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }.first { it !in taken }

/** Adds a model, gives one another provider, or chooses who helps one. What needs a key is set up at the computer. */
@Composable
fun ProviderScreen(here: Here, room: Room, change: String?, advise: String?, way: Way) {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val lead = room.agent(advise.orEmpty())
    val changing = room.agent(change.orEmpty())
    val template = room.templates.find { it.id == picked }
    val title = if (advise != null) stringResource(R.string.advisor) else if (change != null) stringResource(R.string.pane_provider) else stringResource(R.string.add)
    val back = { if (picked == null) way.back() else picked = null }
    BackHandler(picked != null) { picked = null }
    Screen(title, here.commands, back, advise ?: change ?: here.link.info.name) { padding ->
        // The form starts at its top, however far the list was scrolled.
        key(picked) { Form(padding) {
            if (template == null) {
                if (advise != null) {
                    Hint(stringResource(R.string.advisor_intro, advise), Modifier.padding(horizontal = 4.dp))
                    Hint(stringResource(R.string.advisor_cost), Modifier.padding(horizontal = 4.dp))
                    if (lead?.advisor != null) Section { Tap(stringResource(R.string.advisor_turn_off), context.advisorText(room, lead.advisor), danger = true) { here.run("set_advisor", "agent" to advise) { way.back() } } }
                }
                if (change != null) Hint(stringResource(R.string.change_hint, change), Modifier.padding(horizontal = 4.dp))
                val current = if (advise != null) lead?.advisor?.let { it.provider?.id ?: it.harness } else changing?.template
                Section {
                    room.templates.forEach {
                        val state = when {
                            it.missing != null -> stringResource(R.string.add_program_missing)
                            !it.usable -> stringResource(R.string.add_at_computer)
                            it.id == current -> stringResource(if (advise != null) R.string.advisor_current else R.string.change_current)
                            else -> null
                        }
                        Tap(it.label, it.note, state, enabled = it.usable) { picked = it.id }
                    }
                }
            } else ProviderForm(here, room, template, change, advise, way)
        } }
    }
}

@Composable
private fun ProviderForm(here: Here, room: Room, template: Template, change: String?, advise: String?, way: Way) {
    val lead = room.agent(advise.orEmpty())
    val now = lead?.advisor?.takeIf { (it.provider?.id ?: it.harness) == template.id }?.let { Choice(it.model, it.effort) }
        ?: room.agent(change.orEmpty())?.takeIf { it.template == template.id }?.let { Choice(it.model, it.effort) } ?: Choice()
    var model by rememberSaveable { mutableStateOf(now.model) }
    var effort by rememberSaveable { mutableStateOf(now.effort) }
    val provider = template.baseUrl?.let { Provider(template.id, it) }
    val source = template.baseUrl ?: template.harness
    var sent by remember { mutableStateOf(false) }
    val send = { type: String, fields: List<Pair<String, Any?>> ->
        sent = true
        here.commands.run(here.link, type, *fields.toTypedArray(), after = { sent = false }) { way.back() }
    }
    val choice = @Composable {
        ModelChoice(room, source, Choice(model, effort), null) {
            model = it.model
            effort = it.effort
        }
    }
    if (advise != null) {
        var count by rememberSaveable { mutableIntStateOf(lead?.advisor?.count ?: 3) }
        if (lead != null && lead.template != template.id) Hint(stringResource(R.string.advisor_other_provider, advise, room.providerName(lead.template, lead.harness), template.label),
            Modifier.padding(horizontal = 4.dp), palette.alert)
        Section(template.label) {
            choice()
            Pick(stringResource(R.string.advisor_count), (1..8).map { Option(it, "$it") }, count, stringResource(R.string.advisor_count_hint)) { count = it }
        }
        Primary(stringResource(if (lead?.advisor == null) R.string.advisor_turn_on else R.string.save), Modifier.fillMaxWidth(), !sent) {
            send("set_advisor", listOf("agent" to advise, "advisor" to json.encodeToJsonElement(Advisor(template.harness, provider, model, effort, count))))
        }
        return
    }
    val readers = room.agents.filter { !it.hidden && it.name != change }.map { it.name }
    val warning = @Composable { if (readers.isNotEmpty() && template.harness != "sim") Hint(stringResource(R.string.add_readers, readers.joinToString()), Modifier.padding(horizontal = 4.dp)) }
    if (change != null) {
        val spoken = room.records[change].orEmpty().isNotEmpty()
        var handover by rememberSaveable { mutableStateOf(room.agent(change)?.hidden != true) }
        Section(template.label) {
            choice()
            if (spoken && room.agent(change)?.template != template.id) Tick(stringResource(R.string.change_handover), handover, stringResource(R.string.change_handover_hint)) { handover = it }
        }
        warning()
        Primary(stringResource(R.string.change_submit), Modifier.fillMaxWidth(), !sent) {
            send("change_program", listOf("agent" to change, "harness" to template.harness, "provider" to json.encodeToJsonElement(provider), "model" to model, "effort" to effort, "handover" to (handover && spoken)))
        }
        return
    }
    var name by rememberSaveable { mutableStateOf(freeName(cleanName(template.id), room.agents.map { it.name })) }
    var access by rememberSaveable { mutableStateOf(room.settings.text("new_access") ?: "ask") }
    // Saved as a text, because a missing list means all of them.
    var roles by rememberSaveable { mutableStateOf<String?>(null) }
    var color by rememberSaveable { mutableStateOf(room.state.text("next_color")?.toIntOrNull()) }
    Section(template.label) {
        OutlinedTextField(name, { name = cleanName(it) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), singleLine = true, label = { Text(stringResource(R.string.add_name)) })
        choice()
        AccessPick(access, template.harness) { access = it }
        Colors(color) { color = it }
    }
    Section(stringResource(R.string.roles)) { RoleTicks(room, roles?.let { it.split(' ').filter(String::isNotEmpty) }) { roles = it?.joinToString(" ") } }
    warning()
    Primary(stringResource(R.string.add_submit), Modifier.fillMaxWidth(), !sent && name.isNotEmpty()) {
        send("add_agent", listOf("spec" to mapOf("name" to name, "harness" to template.harness, "model" to model, "effort" to effort, "access" to access,
            "roles" to roles?.split(' ')?.filter(String::isNotEmpty), "color" to color, "provider" to json.encodeToJsonElement(provider))))
    }
}
