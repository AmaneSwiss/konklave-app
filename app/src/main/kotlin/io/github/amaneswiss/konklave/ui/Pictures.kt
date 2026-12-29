package io.github.amaneswiss.konklave.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.amaneswiss.konklave.R
import io.github.amaneswiss.konklave.RoomLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.max

/** More does not help a model, and costs time on the way. The window does the same. */
private const val LONGEST_EDGE = 2000

/** An image keeps its id forever, so it is only fetched once. */
private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

private fun decode(source: ImageDecoder.Source): Bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
    // Its pixels are read again when it is sent, which a bitmap of the graphics card does not allow.
    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    val edge = max(info.size.width, info.size.height)
    if (edge > LONGEST_EDGE) {
        decoder.setTargetSize(max(1, info.size.width * LONGEST_EDGE / edge), max(1, info.size.height * LONGEST_EDGE / edge))
    }
}

/** A picture of the phone in the size a model can use, or null if it cannot be read. */
suspend fun shrink(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.Default) {
    runCatching {
        val image = decode(ImageDecoder.createSource(context.contentResolver, uri))
        ByteArrayOutputStream().also {
            // Screenshots have sharp letters and stay as they are, photos would be far too large like that.
            if (context.contentResolver.getType(uri) == "image/png") image.compress(Bitmap.CompressFormat.PNG, 100, it)
            else image.compress(Bitmap.CompressFormat.JPEG, 90, it)
        }.toByteArray()
    }.getOrNull()
}

private sealed interface Load {
    data object Loading : Load
    data object Missing : Load
    class Ready(val image: Bitmap) : Load
}

@Composable
fun Picture(link: RoomLink, id: String, caption: String = "", height: Dp = 280.dp) {
    val shown by produceState(cache[id]?.let { Load.Ready(it) } ?: Load.Loading, id) {
        if (value is Load.Ready) return@produceState
        val bytes = link.host.image(link.info, id)
        val image = bytes?.let { withContext(Dispatchers.Default) { runCatching { decode(ImageDecoder.createSource(ByteBuffer.wrap(it))) }.getOrNull() } }
        if (image != null) cache.put(id, image)
        value = image?.let { Load.Ready(it) } ?: Load.Missing
    }
    var large by remember { mutableStateOf(false) }
    val shape = MaterialTheme.shapes.small
    val name = caption.ifEmpty { stringResource(R.string.image) }
    when (val now = shown) {
        // Takes about as much space as the image will, so that little moves once it is there.
        Load.Loading -> Box(Modifier.heightIn(min = height / 2).widthIn(min = height / 2).background(palette.sunk, shape))
        Load.Missing -> Hint(stringResource(R.string.image_missing))
        is Load.Ready -> {
            Image(now.image.asImageBitmap(), name, Modifier.heightIn(max = height).clip(shape).border(1.dp, palette.line, shape).clickable { large = true })
            if (large) Zoom(now.image, name) { large = false }
        }
    }
}

@Composable
fun Pictures(link: RoomLink, ids: List<String>) {
    if (ids.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ids.forEach { Picture(link, it, height = if (ids.size == 1) 240.dp else 140.dp) }
    }
}

@Composable
private fun Zoom(image: Bitmap, name: String, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
                scale = (scale * zoom).coerceIn(1f, 8f)
                offset = if (scale == 1f) Offset.Zero else offset + pan
            }
        }) {
            Image(image.asImageBitmap(), name, Modifier.fillMaxSize().graphicsLayer(scale, scale, translationX = offset.x, translationY = offset.y))
            Box(Modifier.safeDrawingPadding().padding(8.dp).align(Alignment.TopEnd)) {
                GlyphButton(R.drawable.ic_close, stringResource(R.string.close), tint = Color.White, onClick = onClose)
            }
            Text(name, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp), Color.White, style = MaterialTheme.typography.bodySmall)
        }
    }
}
