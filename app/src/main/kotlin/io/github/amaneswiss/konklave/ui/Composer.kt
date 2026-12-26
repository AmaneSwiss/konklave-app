package io.github.amaneswiss.konklave.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.amaneswiss.konklave.R
import io.github.amaneswiss.konklave.reason
import kotlinx.coroutines.launch

/**
 * Field for a message. [busy]: it waits until the model is done, unless it goes into the running answer, which works if
 * [urgent] is true. [send] returns why it did not work.
 */
@Composable
fun Composer(here: Here, label: String, busy: Boolean, urgent: Boolean, ready: Boolean = true, send: suspend (String, List<String>, Boolean) -> String?) {
    val field = rememberTextFieldState()
    val text = field.text
    var images by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var sending by remember { mutableStateOf(false) }
    var loading by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(PickMultipleVisualMedia()) { uris ->
        for (uri in uris) scope.launch {
            loading++
            val image = shrink(context, uri)
            val id = image?.let { here.link.host.add(here.link.info, it) }
            if (id != null) images = images + id else here.commands.say(context.getString(if (image == null) R.string.image_unreadable else R.string.image_not_sent))
            loading--
        }
    }
    val full = (text.isNotBlank() || images.isNotEmpty()) && !sending && loading == 0 && ready
    val submit = { now: Boolean ->
        sending = true
        scope.launch {
            val problem = send(field.text.toString(), images, now)
            if (problem == null) {
                field.clearText()
                images = emptyList()
            } else here.commands.say(context.reason(problem))
            sending = false
        }
        Unit
    }
    Column(Modifier.background(palette.sheet)) {
        HorizontalDivider(color = palette.line)
        if (images.isNotEmpty() || loading > 0) Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp), Arrangement.spacedBy(8.dp)) {
            images.forEach { id ->
                Box {
                    Picture(here.link, id, height = 88.dp)
                    Box(Modifier.align(Alignment.TopEnd).background(palette.sheet.copy(alpha = .85f), MaterialTheme.shapes.small)) {
                        GlyphButton(R.drawable.ic_close, stringResource(R.string.image_remove)) { images = images - id }
                    }
                }
            }
            if (loading > 0) Hint(stringResource(R.string.image_loading), Modifier.padding(12.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
            GlyphButton(R.drawable.ic_image, stringResource(R.string.image_attach)) { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
            BasicTextField(field, Modifier.weight(1f), textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.text),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6), cursorBrush = SolidColor(palette.text),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), decorator = { inner ->
                Box(Modifier.background(palette.ground, MaterialTheme.shapes.medium).border(1.dp, palette.line, MaterialTheme.shapes.medium)
                    .heightIn(min = 46.dp).padding(horizontal = 14.dp, vertical = 11.dp)) {
                    if (text.isEmpty()) Text(label, color = palette.muted, maxLines = 1)
                    inner()
                }
            })
            GlyphButton(R.drawable.ic_send, stringResource(if (busy) R.string.send_queue else R.string.send_send), full) { submit(false) }
        }
        if (busy && full) Row(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Hint(stringResource(R.string.send_waits), Modifier.weight(1f))
            if (urgent) TextButton({ submit(true) }) { Text(stringResource(R.string.waiting_send)) }
        }
    }
}
