package io.github.amaneswiss.konklave.ui

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.amaneswiss.konklave.R
import io.github.amaneswiss.konklave.Room
import io.github.amaneswiss.konklave.RoomLink
import io.github.amaneswiss.konklave.reason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Carries out what the human taps, and says why it did not work. */
class Commands(private val scope: CoroutineScope, private val context: Context, val messages: SnackbarHostState) {
    fun say(text: String) {
        scope.launch {
            messages.currentSnackbarData?.dismiss()
            messages.showSnackbar(text, withDismissAction = true)
        }
    }

    /** [done] only follows if it has worked, [after] in any case. */
    fun run(link: RoomLink, type: String, vararg fields: Pair<String, Any?>, after: () -> Unit = {}, done: () -> Unit = {}) {
        scope.launch {
            val problem = link.send(type, *fields)
            if (problem == null) done() else say(context.reason(problem))
            after()
        }
    }
}

@Composable
fun Room.colorOf(agent: String): Color = agent(agent)?.color?.let { palette.agents[it.mod(palette.agents.size)] } ?: palette.muted

@Composable
fun Glyph(@DrawableRes icon: Int, label: String?, tint: Color = palette.text) = Icon(painterResource(icon), label, Modifier.size(22.dp), tint)

@Composable
fun GlyphButton(@DrawableRes icon: Int, label: String, enabled: Boolean = true, tint: Color = palette.text, onClick: () -> Unit) =
    IconButton(onClick, enabled = enabled) { Glyph(icon, label, if (enabled) tint else palette.line) }

/** A screen with its bar. [bottom] stays above the keyboard. */
@Composable
fun Screen(
    title: String,
    commands: Commands,
    onBack: (() -> Unit)?,
    subtitle: String = "",
    titleColor: Color = palette.text,
    actions: @Composable RowScope.() -> Unit = {},
    bottom: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, Modifier.semantics { heading() }, color = titleColor, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                        if (subtitle.isNotEmpty()) Text(subtitle, color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall)
                    }
                },
                navigationIcon = { if (onBack != null) GlyphButton(R.drawable.ic_back, stringResource(R.string.rooms_back), onClick = onBack) },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.sheet, scrolledContainerColor = palette.sheet),
            )
        },
        bottomBar = { Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) { bottom() } },
        snackbarHost = { SnackbarHost(commands.messages, Modifier.imePadding()) },
        containerColor = palette.ground,
        content = content,
    )
}

/** A form that scrolls. Wide screens do not stretch it. */
@Composable
fun Form(padding: PaddingValues, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().padding(padding).imePadding(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(12.dp), content = content)
    }
}

/** Things that belong together, on a sheet of their own. */
@Composable
fun Section(title: String? = null, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.medium, palette.sheet, border = BorderStroke(1.dp, palette.line)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            if (title != null) Text(title, Modifier.padding(horizontal = 16.dp, vertical = 6.dp).semantics { heading() },
                fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
            if (hint != null) Hint(hint, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp))
            content()
        }
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier, color: Color = palette.muted, lines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip) =
    Text(text, modifier, color = color, maxLines = lines, overflow = overflow, style = MaterialTheme.typography.bodySmall)

@Composable
fun Line() = HorizontalDivider(Modifier.padding(vertical = 4.dp), color = palette.line)

/** Says something the human should know before they go on. */
@Composable
fun Banner(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Surface(modifier.fillMaxWidth(), MaterialTheme.shapes.medium, palette.alertGround, palette.text, border = BorderStroke(1.dp, palette.alert)) {
        Row(Modifier.padding(start = 14.dp, end = 6.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
            if (action != null) TextButton(onAction) { Text(action, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun Setting(title: String, hint: String?, modifier: Modifier, danger: Boolean = false, value: String? = null, enabled: Boolean = true, end: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(title, color = if (danger) palette.danger else if (enabled) palette.text else palette.muted, style = MaterialTheme.typography.bodyLarge)
            if (value != null) Text(value, color = if (enabled) palette.good else palette.muted, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
            if (hint != null) Hint(hint)
        }
        end()
    }
}

/** Something to tap. */
@Composable
fun Tap(title: String, hint: String? = null, value: String? = null, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) =
    Setting(title, hint, Modifier.clickable(enabled, role = Role.Button, onClick = onClick), danger, value, enabled)

@Composable
fun Toggle(title: String, on: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) =
    Setting(title, hint, Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) { Switch(on, null) }

@Composable
fun Tick(title: String, on: Boolean, hint: String? = null, color: Color = palette.text, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 6.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Checkbox(on, null)
        Column {
            Text(title, color = color, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Hint(hint)
        }
    }
}

class Option<out T>(val value: T, val label: String, val hint: String? = null)

/** One of several. The current one is shown, all others are in a dialog, with a search field if there are many. */
@Composable
fun <T> Pick(title: String, options: List<Option<T>>, value: T, hint: String? = null, shown: String? = null, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val now = shown ?: options.find { it.value == value }?.label ?: value.toString()
    Setting(title, hint, Modifier.clickable(role = Role.DropdownList) { open = true }, value = now)
    if (open) Options(title, options, value, { open = false }) {
        open = false
        if (it != value) onPick(it)
    }
}

@Composable
fun <T> Options(title: String, options: List<Option<T>>, value: T, onClose: () -> Unit, onPick: (T) -> Unit) {
    var search by remember { mutableStateOf("") }
    val found = options.filter { search.isBlank() || it.label.contains(search.trim(), ignoreCase = true) }
    AlertDialog(onClose, confirmButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } }, title = { Text(title) }, text = {
        Column {
            if (options.size > 12) OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), singleLine = true,
                label = { Text(stringResource(R.string.search)) })
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(found) {
                    Row(Modifier.fillMaxWidth().selectable(it.value == value, role = Role.RadioButton) { onPick(it.value) }.heightIn(min = 48.dp).padding(vertical = 6.dp),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        RadioButton(it.value == value, null)
                        Column {
                            Text(it.label, color = palette.text, style = MaterialTheme.typography.bodyLarge)
                            if (it.hint != null) Hint(it.hint)
                        }
                    }
                }
            }
        }
    })
}

/** Asks before something that cannot be taken back. */
class Question(val title: String, val text: String, val yes: String, val danger: Boolean = true, val action: () -> Unit)

@Composable
fun Asking(question: Question?, onClose: () -> Unit) {
    if (question == null) return
    AlertDialog(onClose, title = { Text(question.title) }, text = { Text(question.text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton({
                onClose()
                question.action()
            }) { Text(question.yes, color = if (question.danger) palette.danger else palette.text, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } })
}

@Composable
fun Primary(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 48.dp), enabled, MaterialTheme.shapes.small) { Text(text) }

class Item(val text: String, val danger: Boolean = false, val action: () -> Unit)

@Composable
fun Menu(label: String, items: List<Item>) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlyphButton(R.drawable.ic_more, label) { open = true }
        DropdownMenu(open, { open = false }) {
            items.forEach {
                DropdownMenuItem({ Text(it.text, color = if (it.danger) palette.danger else palette.text) }, {
                    open = false
                    it.action()
                })
            }
        }
    }
}

/** A dot in the color of a model. */
@Composable
fun Dot(color: Color, size: Dp = 10.dp) = Surface(Modifier.size(size), CircleShape, color) {}
