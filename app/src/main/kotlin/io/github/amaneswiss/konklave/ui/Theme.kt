package io.github.amaneswiss.konklave.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The colors of the window of Konklave, so that a model has the same one on both. */
@Immutable
class Palette(
    val ground: Color, val sheet: Color, val sunk: Color, val line: Color, val text: Color, val muted: Color, val own: Color,
    val alert: Color, val alertGround: Color, val danger: Color, val good: Color, val agents: List<Color>,
)

private val light = Palette(
    ground = Color(0xFFE9EBE8), sheet = Color(0xFFFBFCFA), sunk = Color(0xFFF0F2EE), line = Color(0xFFCDD2CB), text = Color(0xFF1B2022),
    muted = Color(0xFF5A6463), own = Color(0xFFE7EEEF), alert = Color(0xFF9A4A00), alertGround = Color(0xFFFFF1DD), danger = Color(0xFFA3261D),
    good = Color(0xFF0B6B62),
    agents = listOf(0xFFA8431C, 0xFF0B6B62, 0xFF4650B4, 0xFF8A2F74, 0xFF5B6A08, 0xFF1D639B, 0xFFB3123F, 0xFF167028, 0xFF7A35C4, 0xFF8A5A00, 0xFF6B4A35, 0xFF4D5560)
        .map(::Color),
)

private val dark = Palette(
    ground = Color(0xFF15181A), sheet = Color(0xFF1D2124), sunk = Color(0xFF16191B), line = Color(0xFF343A3E), text = Color(0xFFE4E7E4),
    muted = Color(0xFF98A3A2), own = Color(0xFF29333A), alert = Color(0xFFF2A65A), alertGround = Color(0xFF33261A), danger = Color(0xFFFF9A8D),
    good = Color(0xFF5CC7BA),
    agents = listOf(0xFFF0936B, 0xFF5CC7BA, 0xFFA3ABFF, 0xFFE58FCE, 0xFFBCCB5C, 0xFF7FBDF0, 0xFFFF8099, 0xFF6FD67C, 0xFFC99BFF, 0xFFE8B341, 0xFFC9A58C, 0xFFB4BCC4)
        .map(::Color),
)

/** The usual sizes, but without the wide spacing between letters. */
private val type = Typography().run {
    copy(bodyLarge = bodyLarge.copy(letterSpacing = 0.sp), bodyMedium = bodyMedium.copy(letterSpacing = 0.sp), bodySmall = bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp))
}

private val LocalPalette = staticCompositionLocalOf { light }

val palette: Palette
    @Composable get() = LocalPalette.current

@Composable
fun KonklaveTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val it = if (dark) io.github.amaneswiss.konklave.ui.dark else light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = it.text, onPrimary = it.sheet, primaryContainer = it.own, onPrimaryContainer = it.text,
        secondary = it.text, onSecondary = it.sheet, secondaryContainer = it.own, onSecondaryContainer = it.text,
        background = it.ground, onBackground = it.text, surface = it.ground, onSurface = it.text, surfaceVariant = it.sunk, onSurfaceVariant = it.muted,
        surfaceContainerLowest = it.sheet, surfaceContainerLow = it.sheet, surfaceContainer = it.sheet, surfaceContainerHigh = it.sheet,
        surfaceContainerHighest = it.sunk, surfaceTint = it.sheet, outline = it.muted, outlineVariant = it.line, error = it.danger, onError = it.sheet,
        errorContainer = it.alertGround, onErrorContainer = it.danger, inverseSurface = it.text, inverseOnSurface = it.sheet, inversePrimary = it.sheet,
    )
    val shapes = Shapes(extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(10.dp),
        large = RoundedCornerShape(12.dp), extraLarge = RoundedCornerShape(16.dp))
    CompositionLocalProvider(LocalPalette provides it) { MaterialTheme(scheme, shapes, type, content) }
}
