package io.github.amaneswiss.konklave.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import io.github.amaneswiss.konklave.App
import io.github.amaneswiss.konklave.BuildConfig
import io.github.amaneswiss.konklave.Host
import io.github.amaneswiss.konklave.HostLink
import io.github.amaneswiss.konklave.Invitation
import io.github.amaneswiss.konklave.NotPaired
import io.github.amaneswiss.konklave.Notifier
import io.github.amaneswiss.konklave.R
import io.github.amaneswiss.konklave.Reach
import io.github.amaneswiss.konklave.RoomLink
import io.github.amaneswiss.konklave.Update
import io.github.amaneswiss.konklave.Updates
import io.github.amaneswiss.konklave.address
import io.github.amaneswiss.konklave.label
import io.github.amaneswiss.konklave.pair
import kotlinx.coroutines.launch
import java.io.IOException

/** The computers this phone is paired with, and their rooms. */
@Composable
fun HomeScreen(app: App, way: Way, commands: Commands, onInvitation: (Invitation) -> Unit) {
    val hosts by app.links.hosts.collectAsStateWithLifecycle()
    var typing by rememberSaveable { mutableStateOf(false) }
    val invalid = stringResource(R.string.pair_invalid)
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val link = result.contents ?: return@rememberLauncherForActivityResult
        Invitation.parse(link)?.let(onInvitation) ?: commands.say(invalid)
    }
    val scan = {
        // Its own hint would lie half below the edge.
        scanner.launch(ScanOptions().setDesiredBarcodeFormats(BarcodeFormat.QR_CODE.name).setBeepEnabled(false).setOrientationLocked(false).setPrompt(""))
    }
    // Asked for once there is something to report.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(hosts.isEmpty()) {
        if (hosts.isNotEmpty() && !asked && Build.VERSION.SDK_INT >= 33 && !Notifier.allowed(app)) {
            asked = true
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    Screen(stringResource(R.string.app_name), commands, null, actions = {
        GlyphButton(R.drawable.ic_tune, stringResource(R.string.phone_settings)) { way.go(Place.Phone) }
    }) { padding ->
        Form(padding) {
            UpdateBanner(app)
            if (hosts.isEmpty()) Section(stringResource(R.string.home_empty)) {
                listOf(R.string.home_step_update, R.string.home_step_share, R.string.home_step_scan).forEachIndexed { i, step ->
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text("${i + 1}.", Modifier.padding(end = 10.dp), color = palette.muted)
                        Text(stringResource(step))
                    }
                }
            }
            hosts.forEach { HostSection(it, way) }
            if (hosts.isEmpty()) Primary(stringResource(R.string.pair_scan), Modifier.fillMaxWidth(), onClick = scan)
            else Text(stringResource(R.string.home_another), Modifier.padding(start = 4.dp, top = 12.dp), color = palette.muted, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hosts.isNotEmpty()) Secondary(stringResource(R.string.pair_scan), Modifier.weight(1f), scan)
                Secondary(stringResource(R.string.pair_paste), Modifier.weight(1f)) { typing = true }
            }
        }
    }
    if (typing) {
        var link by rememberSaveable { mutableStateOf("") }
        val invitation = Invitation.parse(link)
        AlertDialog({ typing = false }, title = { Text(stringResource(R.string.pair_paste)) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.pair_paste_hint))
                OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), maxLines = 4, isError = link.isNotBlank() && invitation == null,
                    placeholder = { Text("konklave://pair?…") }, supportingText = { if (link.isNotBlank() && invitation == null) Text(invalid) })
            }
        }, confirmButton = {
            TextButton({
                typing = false
                invitation?.let(onInvitation)
            }, enabled = invitation != null) { Text(stringResource(R.string.pair_next)) }
        }, dismissButton = { TextButton({ typing = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun Secondary(text: String, modifier: Modifier, onClick: () -> Unit) =
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) { Text(text, color = palette.text) }

@Composable
private fun HostSection(host: HostLink, way: Way) {
    val reach by host.reach.collectAsStateWithLifecycle()
    val rooms by host.rooms.collectAsStateWithLifecycle()
    Section(host.host.name) {
        if (reach != Reach.Connected) Hint(stringResource(reach.label), Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            if (reach == Reach.Connecting) palette.muted else palette.alert)
        else if (rooms.isEmpty()) Hint(stringResource(R.string.home_no_rooms), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        rooms.forEach { link -> RoomRow(link, reach == Reach.Connected) { way.go(Place.In(host.host.id, link.info.id)) } }
    }
}

@Composable
private fun RoomRow(link: RoomLink, reachable: Boolean, onClick: () -> Unit) {
    val room by link.room.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(link.info.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            if (reachable && room.open.isNotEmpty()) Text("▲ ${pluralStringResource(R.plurals.open_count, room.open.size, room.open.size)}",
                color = palette.alert, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
        }
        // The end of a path says the most.
        Hint(link.info.path, lines = 1, overflow = TextOverflow.StartEllipsis)
        if (room.ready && reachable) {
            val busy = room.agents.count { it.busy }
            Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                room.agents.forEach { Dot(room.colorOf(it.name)) }
                Hint(when {
                    room.agents.isEmpty() -> stringResource(R.string.room_empty)
                    busy > 0 -> pluralStringResource(R.plurals.home_working, busy, busy, room.agents.size)
                    room.stopped -> stringResource(R.string.home_stopped)
                    else -> stringResource(R.string.news_rest)
                }, Modifier.padding(start = 4.dp))
            }
        }
    }
}

/** Nobody is paired without a word, because any website could contain such a link. */
@Composable
fun PairDialog(app: App, invitation: Invitation, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog({ if (!busy) onClose() }, title = { Text(stringResource(R.string.pair_title, invitation.name)) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.pair_text))
            Hint(invitation.addresses.joinToString("\n"))
            if (busy) Text(stringResource(R.string.pair_busy), color = palette.muted)
            problem?.let { Text(it, color = palette.danger) }
        }
    }, confirmButton = {
        TextButton({
            busy = true
            problem = null
            scope.launch {
                val name = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL
                try {
                    app.store.save(pair(invitation, app.store.install, name))
                    onClose()
                } catch (_: NotPaired) {
                    problem = context.getString(R.string.pair_expired)
                } catch (_: IOException) {
                    problem = context.getString(R.string.pair_unreachable)
                }
                busy = false
            }
        }, enabled = !busy) { Text(stringResource(R.string.pair_submit), fontWeight = FontWeight.SemiBold) }
    }, dismissButton = { TextButton(onClose, enabled = !busy) { Text(stringResource(R.string.cancel)) } })
}

/** Where Android lets the human allow this app to install its updates. */
private fun installs(context: Context) = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())

/** A newer version that has not installed itself. */
@Composable
private fun UpdateBanner(app: App) {
    val state by app.updates.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    when (val update = state) {
        is Update.Found -> Banner(listOfNotNull(stringResource(R.string.update_found, update.release.version), update.problem).joinToString("\n"),
            action = stringResource(R.string.update_install)) { if (app.updates.allowed) app.updates.install() else context.startActivity(installs(context)) }
        is Update.Loading -> Banner(stringResource(R.string.update_loading, update.release.version))
        else -> {}
    }
}

@Composable
private fun UpdateSection(app: App, open: (Intent) -> Unit) {
    val state by app.updates.state.collectAsStateWithLifecycle()
    val on by app.store.updates.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(app.updates.allowed) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = app.updates.allowed }
    Section(stringResource(R.string.channel_updates)) {
        Toggle(stringResource(R.string.update_auto), on, stringResource(if (Updates.SILENT) R.string.update_auto_hint else R.string.update_auto_asks)) {
            app.store.setUpdates(it)
            app.updates.due()
        }
        if (!allowed) Tap(stringResource(R.string.update_allow), stringResource(R.string.update_allow_hint), danger = on) { open(installs(context)) }
        when (val update = state) {
            is Update.Found -> Tap(stringResource(R.string.update_install_version, update.release.version), update.problem ?: stringResource(R.string.update_install_hint), enabled = allowed) { app.updates.install() }
            is Update.Loading -> Tap(stringResource(R.string.update_loading, update.release.version), enabled = false) {}
            else -> Tap(stringResource(R.string.update_check), value = when (update) {
                Update.Looking -> stringResource(R.string.loading)
                Update.Newest -> stringResource(R.string.update_newest)
                Update.Unreachable -> stringResource(R.string.update_unreachable)
                else -> null
            }, enabled = update != Update.Looking) { app.updates.check() }
        }
    }
}

/** What concerns this phone: its computers, and how it stays informed. */
@Composable
fun PhoneScreen(app: App, way: Way, commands: Commands) {
    val hosts by app.store.hosts.collectAsStateWithLifecycle()
    val background by app.store.background.collectAsStateWithLifecycle()
    var question by remember { mutableStateOf<Question?>(null) }
    var editing by remember { mutableStateOf<Host?>(null) }
    val context = LocalContext.current
    val power = remember { context.getSystemService(PowerManager::class.java) }
    var allowed by remember { mutableStateOf(Notifier.allowed(context)) }
    var saved by remember { mutableStateOf(!power.isIgnoringBatteryOptimizations(context.packageName)) }
    // Both change outside of the app.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = Notifier.allowed(context)
        saved = !power.isIgnoringBatteryOptimizations(context.packageName)
    }
    val open = { intent: Intent ->
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
        }
    }
    Screen(stringResource(R.string.phone_settings), commands, way::back) { padding ->
        Form(padding) {
            Section(stringResource(R.string.phone_news)) {
                Toggle(stringResource(R.string.phone_background), background, stringResource(R.string.phone_background_hint)) { app.store.setBackground(it) }
                Tap(stringResource(R.string.phone_channels), stringResource(if (allowed) R.string.phone_channels_hint else R.string.phone_blocked), danger = !allowed) {
                    open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }
                if (background && saved) Tap(stringResource(R.string.phone_battery), stringResource(R.string.phone_battery_hint)) {
                    open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            if (hosts.isNotEmpty()) Section(stringResource(R.string.phone_computers)) {
                hosts.forEachIndexed { i, host ->
                    if (i > 0) Line()
                    Tap(host.name, value = host.addresses.joinToString("\n"), hint = stringResource(R.string.phone_addresses)) { editing = host }
                    val (title, text, yes) = listOf(stringResource(R.string.phone_remove, host.name), stringResource(R.string.phone_remove_hint), stringResource(R.string.remove))
                    Tap(title, danger = true) { question = Question(title, text, yes) { app.store.remove(host.id) } }
                }
            }
            if (!BuildConfig.DEBUG) UpdateSection(app, open)
            Hint(stringResource(R.string.phone_version, BuildConfig.VERSION_NAME), Modifier.padding(horizontal = 16.dp))
        }
    }
    Asking(question) { question = null }
    editing?.let { host -> Addresses(host, { editing = null }) { app.store.change(host.copy(addresses = it)) } }
}

@Composable
private fun Addresses(host: Host, onClose: () -> Unit, onSave: (List<String>) -> Unit) {
    var text by rememberSaveable { mutableStateOf(host.addresses.joinToString("\n")) }
    val port = host.addresses.first().substringAfterLast(':').toInt()
    val all = text.lines().filter { it.isNotBlank() }.map { address(it, port) }
    val ready = all.isNotEmpty() && null !in all
    AlertDialog(onClose, title = { Text(host.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, text = {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 3, isError = !ready, label = { Text(stringResource(R.string.phone_addresses_edit)) },
            supportingText = { Text(stringResource(R.string.phone_addresses_hint)) })
    }, confirmButton = {
        TextButton({
            onSave(all.filterNotNull().distinct())
            onClose()
        }, enabled = ready) { Text(stringResource(R.string.save)) }
    }, dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } })
}
