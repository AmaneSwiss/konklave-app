package io.github.amaneswiss.konklave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.amaneswiss.konklave.Agent
import io.github.amaneswiss.konklave.R
import io.github.amaneswiss.konklave.Record
import io.github.amaneswiss.konklave.Room
import io.github.amaneswiss.konklave.Waiting
import io.github.amaneswiss.konklave.modelText
import io.github.amaneswiss.konklave.postingName
import io.github.amaneswiss.konklave.statusText
import io.github.amaneswiss.konklave.symbol
import io.github.amaneswiss.konklave.workText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.commonmark.node.Node

/** These take a message only between two turns. */
private val betweenTurns = setOf("antigravity", "opencode")

/** A line of the dialog as the list shows it. An answer has one per paragraph, so that nothing jumps while it grows. */
private class Shown(val key: String, val record: Record? = null, val block: Node? = null, val first: Boolean = true)

/**
 * Takes the dialog apart into lines. The running answer turns into an entry once it is complete. Its lines keep their
 * keys then, so whoever reads further up stays where they are.
 */
private class Lines {
    private val written = HashMap<Long, Pair<Record, Written>>()
    private val names = HashMap<Long, String>()
    private var newest = -1L
    private var runs = false
    private var count = 0
    val live get() = "live-$count"

    fun of(records: List<Record>, running: Boolean): List<Shown> {
        val last = records.lastOrNull { it.entry.kind == "message" }?.seq ?: -1
        if (last > newest) {
            if (runs && newest >= 0) names[last] = live
            if (runs) count++
            newest = last
            runs = false
        }
        runs = runs || running
        return records.flatMap { record ->
            if (record.entry.kind != "message") return@flatMap listOf(Shown("${record.seq}", record))
            val known = written[record.seq]?.takeIf { it.first === record } ?: (record to read(record.entry.text)).also { written[record.seq] = it }
            val name = names[record.seq] ?: "${record.seq}"
            known.second.blocks.mapIndexed { i, block -> Shown("$name/$i", record, block, i == 0) }
        }
    }
}

@Composable
fun ChatScreen(here: Here, room: Room, connected: Boolean, name: String, place: Place.In, way: Way) {
    val agent = room.agent(name) ?: return
    val context = LocalContext.current
    // Only what is being looked at is sent while it is written.
    LifecycleStartEffect(here.link, name) {
        here.link.show(name)
        onStopOrDispose { here.link.show(null) }
    }
    Screen(name, here.commands, way::back, context.modelText(room, agent), here.color(name), actions = {
        when {
            agent.busy -> TextButton({ here.run("stop", "agent" to name) }) { Text(stringResource(R.string.pane_stop), color = palette.danger, fontWeight = FontWeight.SemiBold) }
            agent.status == "paused" && !room.stopped -> TextButton({ here.run("resume", "agent" to name) }) { Text(stringResource(R.string.pane_resume), fontWeight = FontWeight.SemiBold) }
            agent.status == "down" -> TextButton({ here.run("restart_agent", "agent" to name) }) { Text(stringResource(R.string.pane_restart), fontWeight = FontWeight.SemiBold) }
        }
        GlyphButton(R.drawable.ic_tune, stringResource(R.string.model_settings, name)) { way.go(place.at(Part.Model(name))) }
    }, bottom = {
        Column {
            Pending(here, room, agent)
            Composer(here, stringResource(R.string.send_to, name), agent.busy, agent.harness !in betweenTurns) { text, images, urgent ->
                here.link.send("send", "agent" to name, "text" to text, "images" to images, "urgent" to urgent)
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (room.agents.size > 1) Others(here, room, name) { way.instead(place.at(Part.Chat(it))) }
            Column(Modifier.background(palette.sheet).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), Arrangement.spacedBy(4.dp)) {
                Status(room, agent)
                Warnings(agent)
                room.work.filter { it.to == name }.take(3).forEach { work ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Hint(context.workText(work), Modifier.weight(1f))
                        val rests = work.pausedBy != null
                        if (!(rests && work.pausing)) TextButton({ here.run(if (rests) "resume_request" else "pause_request", "id" to work.id) }) {
                            Text(stringResource(if (rests) R.string.task_resume else R.string.task_pause), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                room.helpers.filter { it.helps == name }.forEach { helper ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Hint("${stringResource(R.string.helper, helper.name.substringAfterLast('-'))}: ${context.statusText(room, helper)}", Modifier.weight(1f))
                        TextButton({ here.run("remove_agent", "agent" to helper.name) }) { Text(stringResource(R.string.helper_end), color = palette.danger, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            HorizontalDivider(color = palette.line)
            if (!connected || room.stopped) Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) { RoomBanners(here, room, connected) }
            Dialog(here, room, name, Modifier.weight(1f)) { way.go(place.at(Part.Diff(it))) }
        }
    }
}

/** The other models of the room, one tap away. */
@Composable
private fun Others(here: Here, room: Room, now: String, onPick: (String) -> Unit) {
    val open = room.open.map { room.agent(it.agent)?.helps ?: it.agent }.toSet()
    Row(Modifier.fillMaxWidth().background(palette.sheet).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        room.agents.forEach { agent ->
            val color = here.color(agent.name)
            Column(Modifier.width(IntrinsicSize.Max).clickable(enabled = agent.name != now) { onPick(agent.name) }.padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.heightIn(min = 44.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                    Text(if (agent.name in open) "▲" else symbol(agent.status), color = if (agent.name in open) palette.alert else palette.muted, style = MaterialTheme.typography.bodySmall)
                    Text(agent.name, color = color, fontWeight = if (agent.name == now) FontWeight.SemiBold else null, style = MaterialTheme.typography.bodyMedium)
                }
                Box(Modifier.height(2.dp).fillMaxWidth().background(if (agent.name == now) color else palette.sheet))
            }
        }
    }
}

@Composable
private fun Dialog(here: Here, room: Room, name: String, modifier: Modifier, onDiff: (Long) -> Unit) {
    val lines = remember(name) { Lines() }
    val records = remember(room.records, room.helpers, name) { room.dialog(name) }
    val live by produceState(Written(emptyList()), room.live) { value = withContext(Dispatchers.Default) { read(room.live) } }
    val running = room.live.isNotEmpty()
    val all = remember(records, running) { lines.of(records, running).asReversed() }
    val earlier = room.earlier[name]
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val away by remember { derivedStateOf { state.firstVisibleItemIndex > 0 } }

    // The part before comes shortly before the human gets there.
    val before by rememberUpdatedState(earlier)
    LaunchedEffect(name, here.link) {
        snapshotFlow { before.takeIf { state.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) > it.totalItemsCount - 15 } } }
            .distinctUntilChanged().filter { it != null }.collect { here.run("earlier", "agent" to name, "before" to it) }
    }

    Box(modifier.fillMaxWidth()) {
        if (records.isEmpty() && !running) Text(stringResource(R.string.pane_empty, name), Modifier.align(Alignment.Center).padding(24.dp), color = palette.muted)
        // Upside down: the end is where the list starts, so it stays in sight by itself, and nothing moves for whoever reads further up.
        LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(horizontal = 14.dp, vertical = 8.dp), reverseLayout = true) {
            item("end") { Spacer(Modifier.height(4.dp)) }
            if (running) items(live.blocks.size, { "${lines.live}/${live.blocks.lastIndex - it}" }) { i ->
                Line(true) { Paragraph(live.blocks[live.blocks.lastIndex - i]) }
            }
            items(all.size, { all[it].key }) { i ->
                val shown = all[i]
                Line(shown.first) {
                    if (shown.block != null) Paragraph(shown.block)
                    else shown.record?.let { RecordView(here, it, onDiff) }
                }
            }
            if (earlier != null) item("earlier") { Hint(stringResource(R.string.pane_earlier), Modifier.padding(12.dp)) }
        }
        if (away) SmallFloatingActionButton({ scope.launch { state.animateScrollToItem(0) } }, Modifier.align(Alignment.BottomEnd).padding(12.dp),
            containerColor = palette.sheet, contentColor = palette.text) { Glyph(R.drawable.ic_down, stringResource(R.string.pane_to_end)) }
    }
}

@Composable
private fun Line(first: Boolean, content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().padding(top = if (first) 12.dp else 8.dp)) { content() }

@Composable
private fun Paragraph(block: Node) = SelectionContainer { Markdown(remember(block) { Written(listOf(block)) }) }

/** What waits until the model is done: own messages, which can still be changed, and those of other models. */
@Composable
private fun Pending(here: Here, room: Room, agent: Agent) {
    if (agent.waiting.isEmpty() && agent.mail.isEmpty()) return
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Waiting?>(null) }
    val tell = { type: String, item: Waiting -> here.run(type, "agent" to agent.name, "id" to item.id) }
    Column(Modifier.background(palette.ground).heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), Arrangement.spacedBy(6.dp)) {
        agent.mail.forEach { mail ->
            Column(Modifier.fillMaxWidth().border(1.dp, palette.line, MaterialTheme.shapes.small).padding(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Name(here, mail.from)
                    Hint(context.postingName(mail.posting))
                }
                Text(mail.text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
        }
        agent.waiting.forEach { item ->
            Column(Modifier.fillMaxWidth().border(1.dp, palette.text, MaterialTheme.shapes.small).padding(start = 10.dp, top = 8.dp, end = 4.dp)) {
                Text(item.text, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                Pictures(here.link, item.images)
                Row {
                    if (sendable(room, agent, item.text)) TextButton({ tell("send_waiting", item) }) { Text(stringResource(R.string.waiting_send)) }
                    TextButton({
                        tell("edit_waiting", item)
                        editing = item
                    }) { Text(stringResource(R.string.waiting_edit)) }
                    TextButton({ tell("remove_waiting", item) }) { Text(stringResource(R.string.waiting_delete), color = palette.danger) }
                }
            }
        }
    }
    editing?.let { item ->
        var text by remember(item.id) { mutableStateOf(item.text) }
        val done = { new: String? ->
            editing = null
            here.run("save_waiting", "agent" to agent.name, "id" to item.id, "text" to new)
        }
        AlertDialog({ done(null) }, title = { Text(stringResource(R.string.waiting_edit)) }, text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth()) },
            confirmButton = { TextButton({ done(text) }, enabled = text.isNotBlank() || item.images.isNotEmpty()) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ done(null) }) { Text(stringResource(R.string.cancel)) } })
    }
}

const val COMPACT = "/compact"

/** Can a waiting message go to the model right now? Compacting needs a turn of its own. */
private fun sendable(room: Room, agent: Agent, text: String) = when (agent.status) {
    "working", "waiting_agent" -> agent.harness !in betweenTurns && text.trim() != COMPACT
    "idle" -> true
    "paused" -> !room.halted
    else -> false
}
