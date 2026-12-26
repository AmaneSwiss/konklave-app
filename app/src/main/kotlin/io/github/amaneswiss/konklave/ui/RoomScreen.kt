package io.github.amaneswiss.konklave.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.amaneswiss.konklave.Agent
import io.github.amaneswiss.konklave.R
import io.github.amaneswiss.konklave.Room
import io.github.amaneswiss.konklave.modelText
import io.github.amaneswiss.konklave.plain
import io.github.amaneswiss.konklave.quotaText
import io.github.amaneswiss.konklave.shortage
import io.github.amaneswiss.konklave.statusText
import io.github.amaneswiss.konklave.symbol

/** What holds for the whole room and has to be known everywhere in it. */
@Composable
fun RoomBanners(here: Here, room: Room, connected: Boolean) {
    val resume = { here.run("resume", "agent" to null) }
    if (!connected) Banner(stringResource(R.string.hub_retrying))
    if (room.halted) Banner(stringResource(R.string.room_halted), action = stringResource(R.string.room_resume), onAction = resume)
    else if (room.exhausted > 0) Banner(stringResource(R.string.news_budget_hint), action = stringResource(R.string.room_resume), onAction = resume)
}

/** All models of a room at a glance. */
@Composable
fun RoomScreen(here: Here, room: Room, connected: Boolean, place: Place.In, way: Way) {
    val info = here.link.info
    Screen(info.name, here.commands, way::back, here.link.host.host.name, actions = {
        if (!room.stopped && room.agents.any { it.busy }) TextButton({ here.run("stop", "agent" to null) }) {
            Text(stringResource(R.string.room_stop), color = palette.danger, fontWeight = FontWeight.SemiBold)
        }
        Menu(stringResource(R.string.room_menu), listOf(
            Item(stringResource(R.string.add)) { way.go(place.at(Part.Provider())) },
            Item(stringResource(R.string.relations)) { way.go(place.at(Part.Together)) },
            Item(stringResource(R.string.decisions_all)) { way.go(place.at(Part.Open)) },
            Item(stringResource(R.string.settings)) { way.go(place.at(Part.Settings)) },
        ))
    }, bottom = { if (room.agents.size > 1) Round(here, room) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (!connected || room.stopped || room.open.isNotEmpty()) item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RoomBanners(here, room, connected)
                val open = room.open.size
                if (open > 0) Banner("▲ ${pluralStringResource(R.plurals.open_count, open, open)}", action = stringResource(R.string.decision_show)) { way.go(place.at(Part.Open)) }
            } }
            if (room.agents.isEmpty()) item {
                Section(stringResource(R.string.room_empty)) { Tap(stringResource(R.string.add)) { way.go(place.at(Part.Provider())) } }
            }
            items(room.agents, { it.name }) { agent -> AgentCard(here, room, agent) { way.go(place.at(Part.Chat(agent.name))) } }
        }
    }
}

@Composable
private fun AgentCard(here: Here, room: Room, agent: Agent, onClick: () -> Unit) {
    val context = LocalContext.current
    val color = here.color(agent.name)
    Surface(onClick, Modifier.widthIn(max = 640.dp).fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = palette.sheet, border = BorderStroke(1.dp, palette.line)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(color))
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(agent.name, Modifier.weight(1f, fill = false), color = color, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium)
                    Hint(stringResource(if (agent.mayWrite) R.string.pane_writes else R.string.pane_reads), color = if (agent.mayWrite) palette.good else palette.muted)
                    if (agent.hidden) Hint(stringResource(R.string.pane_private))
                }
                Status(room, agent)
                Hint(context.modelText(room, agent))
                val last = remember(room.records[agent.name]) { room.records[agent.name].orEmpty().lastOrNull { it.entry.kind == "message" && it.entry.text.isNotBlank() } }
                if (last != null) Text(remember(last) { plain(last.entry.text) }, Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium)
                Warnings(agent)
            }
        }
    }
}

@Composable
fun Status(room: Room, agent: Agent) {
    val calls = agent.status == "waiting_approval" || agent.status == "down"
    Text("${symbol(agent.status)} ${LocalContext.current.statusText(room, agent)}", color = if (calls) palette.alert else if (agent.busy) palette.text else palette.muted,
        fontWeight = if (calls) FontWeight.SemiBold else null, style = MaterialTheme.typography.bodyMedium)
}

/** What keeps a model from working, or soon will. */
@Composable
fun Warnings(agent: Agent) {
    val context = LocalContext.current
    listOfNotNull(context.shortage(agent).ifEmpty { null }, context.quotaText(agent), agent.error).forEach { Hint(it, color = palette.alert) }
}

/** The same message to several models. */
@Composable
private fun Round(here: Here, room: Room) {
    // Without a choice of the human: everyone who takes no tasks from another one.
    var picked by rememberSaveable { mutableStateOf<List<String>?>(null) }
    val mains = room.agents.filter { it.status != "down" && "lead" !in it.relations.values }.map { it.name }
    val chosen = room.agents.map { it.name }.filter { it in (picked ?: mains) }
    Column(Modifier.background(palette.sheet)) {
        room.rounds.lastOrNull { it.waiting.isNotEmpty() }?.let { round ->
            val names = round.waiting.joinToString()
            Hint(if (round.of > 1) stringResource(R.string.round_waiting, round.no, round.of, names) else stringResource(R.string.round_waiting_once, names),
                Modifier.padding(start = 16.dp, top = 8.dp))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
            room.agents.forEach { agent ->
                val on = agent.name in chosen
                FilterChip(on, { picked = if (on) chosen - agent.name else chosen + agent.name }, { Text(agent.name, color = here.color(agent.name)) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = palette.own))
            }
        }
        Composer(here, stringResource(R.string.round_placeholder), busy = false, urgent = false, ready = chosen.isNotEmpty()) { text, images, _ ->
            here.link.send("send_round", "agents" to chosen, "text" to text, "images" to images)
        }
    }
}

/** Everything the human has to decide about, and what was decided lately. */
@Composable
fun OpenScreen(here: Here, room: Room, connected: Boolean, place: Place.In, way: Way) {
    val made = remember(room.records) {
        room.records.values.flatten().filter {
            val entry = it.entry
            entry.kind == "decision" && (!entry.open || entry.decider != null) || entry.kind == "approval" && (entry.decidedBy != null || entry.open && entry.decider != null)
        }.sortedByDescending { it.seq }.take(50)
    }
    val onDiff = { id: Long -> way.go(place.at(Part.Diff(id))) }
    Screen(stringResource(R.string.decisions_all), here.commands, way::back, here.link.info.name) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!connected || room.stopped || room.decider != null || room.open.isEmpty()) item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RoomBanners(here, room, connected)
                room.decider?.let { Hint(stringResource(R.string.decider_warning, it), Modifier.padding(horizontal = 4.dp), palette.alert) }
                if (room.open.isEmpty()) Text(stringResource(if (room.decider == null) R.string.decider_empty else R.string.decider_none), Modifier.padding(4.dp), color = palette.muted)
            } }
            items(room.open, { it.seq }) { record ->
                Column {
                    val name = room.agent(record.agent)?.helps ?: record.agent
                    if (room.agents.any { it.name == name }) Box(Modifier.clickable { way.go(place.at(Part.Chat(name))) }.heightIn(min = 40.dp).padding(horizontal = 4.dp), Alignment.CenterStart) { Name(here, name, "$name ›") }
                    RecordView(here, record, onDiff)
                }
            }
            if (made.isNotEmpty()) item { Text(stringResource(R.string.decider_history), Modifier.padding(top = 12.dp), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium) }
            items(made, { it.seq }) { RecordView(here, it, onDiff) }
        }
    }
}

@Composable
fun DiffScreen(here: Here, room: Room, id: Long, way: Way) {
    LaunchedEffect(here.link, id) { here.run("diff", "id" to id) }
    Screen(stringResource(R.string.changes_title, id.toString()), here.commands, way::back, here.link.info.name) { padding ->
        val lines = remember(room.diffs[id]) { room.diffs[id]?.lines() }
        if (lines == null) Hint(stringResource(R.string.loading), Modifier.padding(padding).padding(16.dp))
        else Box(Modifier.padding(padding).fillMaxSize().background(palette.sheet).horizontalScroll(rememberScrollState())) {
            LazyColumn(contentPadding = PaddingValues(12.dp)) {
                items(lines.size) { Text(lines[it], color = lineColor(lines[it]), softWrap = false, style = MaterialTheme.typography.bodySmall.merge(mono)) }
            }
        }
    }
}
