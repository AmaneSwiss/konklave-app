package io.github.amaneswiss.konklave.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.amaneswiss.konklave.App
import io.github.amaneswiss.konklave.Invitation
import io.github.amaneswiss.konklave.R
import io.github.amaneswiss.konklave.Reach
import io.github.amaneswiss.konklave.RoomLink
import io.github.amaneswiss.konklave.json
import io.github.amaneswiss.konklave.label
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Where the app is asked to go from outside. */
sealed interface Goal {
    /** Null: the link is damaged. */
    data class Pair(val invitation: Invitation?) : Goal
    data class Show(val host: String, val room: String, val agent: String?, val open: Boolean) : Goal
}

@Serializable
sealed interface Place {
    @Serializable
    data object Home : Place

    @Serializable
    data object Phone : Place

    /** Something in a room. */
    @Serializable
    data class In(val host: String, val room: String, val part: Part = Part.Overview) : Place {
        fun at(part: Part) = copy(part = part)
    }
}

@Serializable
sealed interface Part {
    @Serializable
    data object Overview : Part

    @Serializable
    data object Open : Part

    @Serializable
    data object Settings : Part

    @Serializable
    data object Together : Part

    @Serializable
    data class Chat(val agent: String) : Part

    @Serializable
    data class Model(val agent: String) : Part

    @Serializable
    data class Diff(val id: Long) : Part

    /** A new model, or another provider for [change], or helpers for [advise]. */
    @Serializable
    data class Provider(val change: String? = null, val advise: String? = null) : Part
}

/** The places the human came through. */
class Way(private val stack: SnapshotStateList<Place>) {
    val here get() = stack.last()
    val inside get() = stack.size > 1

    fun go(place: Place) {
        if (place != here) stack += place
    }

    fun back() {
        if (inside) stack.removeAt(stack.lastIndex)
    }

    fun instead(place: Place) {
        stack[stack.lastIndex] = place
    }

    fun start(places: List<Place>) {
        stack.clear()
        stack += places
    }

    companion object {
        val saver = listSaver<Way, String>({ way -> way.stack.map { json.encodeToString<Place>(it) } }, { saved ->
            Way(mutableStateListOf<Place>().apply { addAll(saved.map { json.decodeFromString<Place>(it) }) })
        })
    }
}

@Composable
fun Screens(app: App, goal: MutableState<Goal?>) {
    val way = rememberSaveable(saver = Way.saver) { Way(mutableStateListOf(Place.Home)) }
    var invitation by remember { mutableStateOf<Invitation?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val commands = remember(context) { Commands(scope, context, SnackbarHostState()) }
    LaunchedEffect(goal.value) {
        when (val to = goal.value) {
            null -> return@LaunchedEffect
            is Goal.Pair -> if (to.invitation == null) commands.say(context.getString(R.string.pair_invalid)) else invitation = to.invitation
            is Goal.Show -> {
                val room = Place.In(to.host, to.room)
                val part = if (to.open) Part.Open else to.agent?.let { Part.Chat(it) }
                way.start(listOfNotNull(Place.Home, room, part?.let(room::at)))
            }
        }
        goal.value = null
    }
    BackHandler(way.inside) { way.back() }
    // Every place keeps its scroll position and what was typed there, for as long as the app runs.
    val holder = rememberSaveableStateHolder()
    val here = way.here
    holder.SaveableStateProvider(json.encodeToString<Place>(here)) {
        when (here) {
            Place.Home -> HomeScreen(app, way, commands) { invitation = it }
            Place.Phone -> PhoneScreen(app, way, commands)
            is Place.In -> RoomPlace(app, here, way, commands)
        }
    }
    invitation?.let { PairDialog(app, it) { invitation = null } }
}

@Composable
private fun RoomPlace(app: App, place: Place.In, way: Way, commands: Commands) {
    val hosts by app.links.hosts.collectAsStateWithLifecycle()
    val host = hosts.find { it.host.id == place.host }
    val rooms by remember(host) { host?.rooms ?: MutableStateFlow(emptyList<RoomLink>()) }.collectAsStateWithLifecycle()
    val reach by remember(host) { host?.reach ?: MutableStateFlow(Reach.Connecting) }.collectAsStateWithLifecycle()
    val link = rooms.find { it.info.id == place.room }
    val room = if (link == null) null else link.room.collectAsStateWithLifecycle().value
    if (link == null || room == null || !room.ready) {
        Screen(link?.info?.name ?: stringResource(R.string.app_name), commands, way::back, host?.host?.name.orEmpty()) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), Alignment.Center) {
                Text(stringResource(if (reach == Reach.Connected && link == null) R.string.room_gone else if (reach == Reach.Connected) Reach.Connecting.label else reach.label),
                    color = palette.muted)
            }
        }
        return
    }
    val here = remember(link, commands, room.agents, room.helpers) { Here(link, commands, (room.agents + room.helpers).associate { it.name to it.color }) }
    val connected by link.connected.collectAsStateWithLifecycle()
    val agent = (place.part as? Part.Chat)?.agent ?: (place.part as? Part.Model)?.agent
    if (agent != null && room.agents.none { it.name == agent }) {
        // Somebody has removed it.
        LaunchedEffect(agent) { way.start(listOf(Place.Home, place.at(Part.Overview))) }
        return
    }
    when (val part = place.part) {
        Part.Overview -> RoomScreen(here, room, connected, place, way)
        Part.Open -> OpenScreen(here, room, connected, place, way)
        Part.Settings -> RoomSettingsScreen(here, room, way)
        Part.Together -> TogetherScreen(here, room, way)
        is Part.Chat -> ChatScreen(here, room, connected, part.agent, place, way)
        is Part.Model -> ModelScreen(here, room, room.agent(part.agent)!!, place, way)
        is Part.Diff -> DiffScreen(here, room, part.id, way)
        is Part.Provider -> ProviderScreen(here, room, part.change, part.advise, way)
    }
}

/** The room that is being shown, and how to act in it. */
class Here(val link: RoomLink, val commands: Commands, private val colors: Map<String, Int?>) {
    fun run(type: String, vararg fields: Pair<String, Any?>, done: () -> Unit = {}) = commands.run(link, type, *fields, done = done)

    @Composable
    fun color(agent: String) = colors[agent]?.let { palette.agents[it.mod(palette.agents.size)] } ?: palette.muted
}
