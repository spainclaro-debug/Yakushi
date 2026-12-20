package dev.spainclaro.tanoshi.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class GlassPillVariant {
    /** Ink/spruce primary action. */
    Primary,

    /** Flat secondary action on a paper/pine surface. */
    Secondary,
}

data class GlassPillColors(
    val top: Color,
    val bottom: Color,
    val glow: Color,
)

private val PrimaryInk = Color(0xFF166B58)
private val SecondaryInk = Color(0xFFB5522F)

/**
 * Flat, tactile action button for the paper/spruce console. The historical
 * "glass" name and reflection parameters are retained for call-site
 * compatibility, but the button is now a solid rounded rectangle with no
 * gradients, glow, shadow or reflection.
 */
@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: GlassPillVariant = GlassPillVariant.Primary,
    colors: GlassPillColors? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    iconContentDescription: String? = null,
    loading: Boolean = false,
    pillHeight: Dp = 56.dp,
    reflectionHeight: Dp = 0.dp,
    showReflection: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.onSurface.luminanceIsDark()
    val custom = colors != null
    val background = when {
        custom -> colors!!.bottom
        variant == GlassPillVariant.Primary -> if (dark) Color(0xFF8ED0B8) else PrimaryInk
        else -> scheme.surfaceContainerHigh
    }
    val content = when {
        custom -> Color.White
        variant == GlassPillVariant.Primary -> if (dark) Color(0xFF05251C) else Color(0xFFFFFCF4)
        else -> scheme.onSurface
    }
    val border = when {
        custom -> colors!!.bottom.copy(alpha = 0.9f)
        variant == GlassPillVariant.Primary -> background
        else -> scheme.outlineVariant
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(pillHeight)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(17.dp),
                    strokeWidth = 2.dp,
                    color = content,
                )
                if (text.isNotBlank()) Spacer(Modifier.width(8.dp))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = iconContentDescription,
                    tint = content,
                    modifier = Modifier.size(18.dp),
                )
                if (text.isNotBlank()) Spacer(Modifier.width(8.dp))
            }
            if (text.isNotBlank()) {
                Text(
                    text = text,
                    color = content,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun Color.luminanceIsDark(): Boolean =
    (0.2126f * red + 0.7152f * green + 0.0722f * blue) < 0.5f
