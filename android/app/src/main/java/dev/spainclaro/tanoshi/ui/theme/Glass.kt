package dev.spainclaro.tanoshi.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

// The legacy "Glass" API names are kept so every screen gets the new
// paper/spruce surfaces without a risky rename. These are now flat, opaque
// panels with a hairline border — deliberately no blur, gradients or glow.
val GlassShape = RoundedCornerShape(16.dp)
val GlassCardShape = RoundedCornerShape(18.dp)
val GlassButtonShape = RoundedCornerShape(12.dp)

@Composable
fun Modifier.glassSurface(
    shape: Shape = GlassCardShape,
    selected: Boolean = false,
): Modifier {
    val colors = MaterialTheme.colorScheme
    return this
        .clip(shape)
        .background(if (selected) colors.primaryContainer else colors.surface)
        .border(1.dp, if (selected) colors.primary.copy(alpha = 0.55f) else colors.outlineVariant, shape)
}

@Composable
fun Modifier.glassButton(
    shape: Shape = GlassButtonShape,
    selected: Boolean = false,
): Modifier {
    val colors = MaterialTheme.colorScheme
    return this
        .clip(shape)
        .background(if (selected) colors.primaryContainer else colors.surfaceContainerHigh)
        .border(1.dp, colors.outlineVariant, shape)
}

/** Warm paper (light) or deep pine (dark) wash; flat enough to read as paper. */
@Composable
fun ambientBackgroundBrush(mode: ThemeMode): Brush {
    return if (mode.isDark) {
        Brush.verticalGradient(
            listOf(
                androidx.compose.ui.graphics.Color(0xFF14231D),
                androidx.compose.ui.graphics.Color(0xFF10201A),
                androidx.compose.ui.graphics.Color(0xFF0E1B16),
            ),
        )
    } else {
        Brush.verticalGradient(
            listOf(
                androidx.compose.ui.graphics.Color(0xFFF4F0E6),
                androidx.compose.ui.graphics.Color(0xFFF0EBDF),
                androidx.compose.ui.graphics.Color(0xFFECE5D7),
            ),
        )
    }
}
