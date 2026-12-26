package io.github.amaneswiss.konklave.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.amaneswiss.konklave.Entry
import io.github.amaneswiss.konklave.R
import io.github.amaneswiss.konklave.Record
import io.github.amaneswiss.konklave.action
import io.github.amaneswiss.konklave.json
import io.github.amaneswiss.konklave.kindOf
import io.github.amaneswiss.konklave.moment
import io.github.amaneswiss.konklave.plain
import io.github.amaneswiss.konklave.text
import io.github.amaneswiss.konklave.verdictText
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

/** One entry of a dialog, except for what the model has written. That is taken apart in the dialog itself. */
@Composable
fun RecordView(here: Here, record: Record, onDiff: (Long) -> Unit) {
    val entry = record.entry
    val context = LocalContext.current
    when (entry.kind) {
        "input" -> Input(here, entry)
        "tool" -> Tool(here, entry)
        "approval" -> Approval(here, record)
        "decision" -> Decision(here, record)
        "changes" -> Changes(here, record, onDiff)
        "image" -> entry.image?.let {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Picture(here.link, it, entry.caption)
                if (entry.caption.isNotEmpty()) Hint(entry.caption)
            }
        }
        "note" -> Hint(entry.text)
        "turn_ended" -> if (entry.status != "completed") {
            val text = stringResource(if (entry.status == "interrupted") R.string.turn_interrupted else R.string.turn_failed)
            Hint(if (entry.error == null) text else context.getString(R.string.with_reason, text, entry.error), color = if (entry.error == null) palette.muted else palette.danger)
        }
    }
}

@Composable
fun Name(here: Here, name: String, text: String = name) = Text(text, color = here.color(name), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Input(here: Here, entry: Entry) {
    val context = LocalContext.current
    val from = entry.from?.name
    when (entry.from?.type) {
        "human" -> Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) {
            Surface(Modifier.widthIn(max = 520.dp).padding(start = 40.dp), RoundedCornerShape(12.dp, 12.dp, 3.dp, 12.dp), palette.own) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp)) {
                    if (entry.text.isNotEmpty()) SelectionContainer { Text(entry.text) }
                    Pictures(here.link, entry.images)
                    if (entry.injected) Hint(stringResource(R.string.injected))
                }
            }
        }
        "agent" -> {
            var whole by rememberSaveable { mutableStateOf(false) }
            val who = here.color(from.orEmpty())
            Surface({ whole = !whole }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp, 12.dp, 12.dp, 3.dp),
                color = who.copy(alpha = .09f).compositeOver(palette.sheet), border = BorderStroke(1.dp, who.copy(alpha = .38f).compositeOver(palette.line))) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(4.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Name(here, from.orEmpty())
                        Hint(context.kindOf(entry))
                    }
                    if (entry.text.isNotEmpty()) Text(entry.text, maxLines = if (whole) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Pictures(here.link, entry.images)
                }
            }
        }
        else -> Hint(if (entry.about == null) entry.text else context.kindOf(entry))
    }
}

/** One line for the call. For tools of Konklave: to whom and what it is about. */
fun summary(detail: String): String {
    val call = runCatching { json.parseToJsonElement(detail).jsonObject }.getOrNull()
    val agent = call?.text("agent")
    if (agent != null) {
        val about = listOf("question", "goal", "text", "event", "contains").firstNotNullOfOrNull { call.text(it) }
        return listOfNotNull("→ $agent", about).joinToString(": ").lineSequence().first()
    }
    return if (detail == "{}") "" else detail.lineSequence().first()
}

@Composable
private fun Tool(here: Here, entry: Entry) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    val color = if (entry.ok == false) palette.danger else palette.muted
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.heightIn(min = 32.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Text(when (entry.ok) { null -> "◐"; true -> "✓"; false -> "✕" }, color = color, style = MaterialTheme.typography.bodySmall)
            Text(context.action(entry.name), color = color, fontWeight = FontWeight.SemiBold, maxLines = 1, style = MaterialTheme.typography.bodySmall)
            Text(remember(entry.detail) { summary(entry.detail) }, Modifier.weight(1f), color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall.merge(mono))
        }
        if (open) {
            SelectionContainer { Long(entry.detail) }
            if (entry.output.isNotEmpty()) SelectionContainer { Long(entry.output) }
            if (entry.cut) Hint(stringResource(R.string.tool_cut))
        }
        Pictures(here.link, entry.images)
    }
}

/** May be long, and scrolls in itself then. */
@Composable
private fun Long(text: String) = Box(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) { Source(text) }

/** A sheet with something that is open. */
@Composable
private fun Asked(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.small, palette.alertGround, palette.text, border = BorderStroke(1.dp, palette.alert)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(palette.alert))
            Column(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp), content = content)
        }
    }
}

/** Something that was open and is settled. */
@Composable
private fun Settled(title: String, more: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().clickable { open = !open }.heightIn(min = 32.dp), Alignment.CenterStart) { Hint((if (open) "▾ " else "▸ ") + title) }
        if (open) more()
    }
}

@Composable
private fun Answer(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) =
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled, MaterialTheme.shapes.small, border = BorderStroke(1.dp, if (danger) palette.danger else palette.text)) {
        Text(text, color = if (danger) palette.danger else palette.text, fontWeight = FontWeight.SemiBold)
    }

@Composable
private fun Approval(here: Here, record: Record) {
    val entry = record.entry
    val context = LocalContext.current
    val what = context.action(entry.title)
    if (!entry.open) {
        val answer = stringResource(if (entry.expired) R.string.approval_expired else if (entry.allowed == true) R.string.approval_allowed else R.string.approval_denied)
        val by = entry.decidedBy?.firstOrNull()?.let { " · " + stringResource(R.string.approval_by, it) }.orEmpty()
        Settled(stringResource(R.string.with_reason, answer, what) + by) {
            entry.decidedBy?.getOrNull(1)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Long(entry.detail)
        }
        return
    }
    Asked {
        Text(stringResource(R.string.approval_ask, what, record.agent), fontWeight = FontWeight.SemiBold)
        // All of it: what somebody approves here must not hide behind an edge.
        SelectionContainer {
            Text(entry.detail, Modifier.fillMaxWidth().background(palette.sheet, MaterialTheme.shapes.extraSmall).padding(10.dp), style = MaterialTheme.typography.bodyMedium.merge(mono))
        }
        entry.onBehalfOf?.let { Text(stringResource(R.string.approval_behalf, it), style = MaterialTheme.typography.bodyMedium) }
        entry.decider?.let { Text(stringResource(R.string.approval_with, it), style = MaterialTheme.typography.bodyMedium) }
        if (entry.withoutWrite) Text("${stringResource(R.string.approval_exception)} ${stringResource(R.string.approval_exception_text, record.agent)}",
            color = palette.alert, style = MaterialTheme.typography.bodyMedium)
        var sent by remember { mutableStateOf(false) }
        val answer = { allow: Boolean ->
            sent = true
            here.commands.run(here.link, "answer_approval", "agent" to record.agent, "id" to entry.id, "allow" to allow, after = { sent = false })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Answer(stringResource(R.string.approval_allow), Modifier.weight(1f), !sent) { answer(true) }
            Answer(stringResource(R.string.approval_deny), Modifier.weight(1f), !sent, true) { answer(false) }
        }
    }
}

@Composable
private fun Decision(here: Here, record: Record) {
    val entry = record.entry
    val context = LocalContext.current
    val more = @Composable {
        SelectionContainer { Markdown(entry.question) }
        if (entry.why.isNotEmpty()) Hint(stringResource(R.string.decision_why, entry.why))
        entry.notes.forEach { note -> Hint(stringResource(R.string.decision_note, note.firstOrNull().orEmpty(), note.getOrNull(1).orEmpty())) }
    }
    if (!entry.open) {
        val by = entry.verdict?.by?.let { " · " + (it.name ?: stringResource(R.string.decision_by_you)) }.orEmpty()
        Settled("${entry.by}: ${plain(entry.question).take(120)}\n${context.verdictText(entry)}$by") {
            more()
            entry.options.forEachIndexed { i, option ->
                Text("${if (i == entry.verdict?.option) "●" else "○"} ${option.label}", fontWeight = if (i == entry.verdict?.option) FontWeight.SemiBold else null,
                    style = MaterialTheme.typography.bodyMedium)
            }
            entry.verdict?.comment?.takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
        return
    }
    Asked {
        Column {
            Text(stringResource(R.string.decision_asks, entry.by), fontWeight = FontWeight.SemiBold)
            Hint(context.moment(record.at))
        }
        more()
        Hint(stringResource(if (entry.blocking) R.string.decision_blocking else R.string.decision_goes_on))
        var instead by rememberSaveable { mutableStateOf(false) }
        val decider = entry.decider
        if (decider == null || instead) Choosing(here, entry) else {
            Text(stringResource(R.string.decision_with, decider))
            Answer(stringResource(R.string.decision_instead)) { instead = true }
        }
    }
}

/** Options to choose from, and always a field for own words. One of the two is enough. */
@Composable
private fun Choosing(here: Here, entry: Entry) {
    var option by rememberSaveable { mutableStateOf<Int?>(null) }
    var comment by rememberSaveable { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    entry.options.forEachIndexed { i, it ->
        val chosen = option == i
        // A second tap takes the choice back, because own words may be the whole answer.
        Surface(Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton) { option = if (chosen) null else i }, MaterialTheme.shapes.small, palette.sheet,
            border = BorderStroke(if (chosen) 2.dp else 1.dp, if (chosen) palette.text else palette.line)) {
            Row(Modifier.padding(12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                RadioButton(chosen, null)
                Column {
                    Text(it.label, fontWeight = FontWeight.Medium)
                    if (i == entry.recommended) Text(stringResource(R.string.decision_recommended), color = palette.good, style = MaterialTheme.typography.bodySmall)
                    if (it.description.isNotEmpty()) Hint(it.description)
                }
            }
        }
    }
    OutlinedTextField(comment, { comment = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.decision_comment)) }, maxLines = 6)
    Primary(stringResource(R.string.decision_submit), Modifier.fillMaxWidth(), !sent && (option != null || comment.isNotBlank())) {
        sent = true
        here.commands.run(here.link, "decide", "id" to entry.id?.longOrNull, "option" to option, "comment" to comment.trim(), after = { sent = false })
    }
}

@Composable
private fun Changes(here: Here, record: Record, onDiff: (Long) -> Unit) {
    val entry = record.entry
    val id = entry.request ?: return
    var question by remember { mutableStateOf<Question?>(null) }
    val files = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            entry.files.forEach { file ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(file.path, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.merge(mono))
                    if (file.added == null) Hint(stringResource(R.string.changes_binary)) else {
                        Hint("+${file.added}", color = palette.good)
                        Hint("−${file.removed ?: 0}", color = palette.danger)
                    }
                }
            }
        }
    }
    if (!entry.open) {
        Settled(stringResource(if (entry.state == "applied") R.string.changes_applied else R.string.changes_discarded, id.toString())) {
            files()
            Answer(stringResource(R.string.changes_diff)) { onDiff(id) }
        }
        return
    }
    val settle = { accept: Boolean -> here.run("settle_changes", "id" to id, "accept" to accept) }
    val (title, text, yes) = listOf(stringResource(R.string.changes_title, id.toString()), stringResource(R.string.changes_discard_confirm), stringResource(R.string.changes_discard))
    val decide = @Composable {
        Answer(stringResource(R.string.changes_apply)) { settle(true) }
        Answer(yes, danger = true) { question = Question(title, text, yes) { settle(false) } }
    }
    val card = @Composable { hint: Int, answers: @Composable () -> Unit ->
        // Helpers are gone by now, so their card stands with the model they worked for.
        Text(stringResource(if (record.agent == entry.client) R.string.changes_by_helper else R.string.changes_by, record.agent), fontWeight = FontWeight.SemiBold)
        Hint(stringResource(hint, entry.client))
        files()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Answer(stringResource(R.string.changes_diff)) { onDiff(id) }
            answers()
        }
    }
    if (entry.forHuman) Asked { card(R.string.changes_left, decide) } else {
        // The model that gave the task decides. The human can still be faster.
        var instead by rememberSaveable { mutableStateOf(false) }
        Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.small, palette.sheet, border = BorderStroke(1.dp, palette.line)) {
            Column(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp)) {
                card(R.string.changes_hint) { if (instead) decide() else Answer(stringResource(R.string.decision_instead)) { instead = true } }
            }
        }
    }
    Asking(question) { question = null }
}

/** Color of a line in a diff. */
@Composable
fun lineColor(line: String): Color = when {
    Regex("^(diff |index |--- |\\+\\+\\+ |new file|deleted file|@@)").containsMatchIn(line) -> palette.muted
    line.startsWith("+") -> palette.good
    line.startsWith("-") -> palette.danger
    else -> palette.text
}
