package dev.spainclaro.tanoshi.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * User-selectable app theme. [id] is the value persisted in
 * [dev.spainclaro.tanoshi.settings.AppSettings.themeId]; unknown/legacy ids
 * fall back to [LIGHT]. [isDark] drives the system-bar icon contrast.
 *
 * The embedded Tanoshi web UI is served by the native binary and keeps its own
 * theme independently of this selection.
 */
enum class ThemeMode(val id: String, val isDark: Boolean) {
    DARK("dark", true),
    LIGHT("light", false),
    ;

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id == id } ?: LIGHT
    }
}

// ---------------------------------------------------------------------------
// "Paper & spruce": warm paper in light mode, deep pine in dark mode.
// Deliberately avoids black/purple/neon surfaces and translucent glass.
// ---------------------------------------------------------------------------

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF166B58),
    onPrimary = Color(0xFFFFFCF4),
    primaryContainer = Color(0xFFCFE6DC),
    onPrimaryContainer = Color(0xFF072A21),
    inversePrimary = Color(0xFF8ED0B8),
    secondary = Color(0xFFB5522F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF6D9CB),
    onSecondaryContainer = Color(0xFF3A160A),
    tertiary = Color(0xFF8A6A22),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF1E2B8),
    onTertiaryContainer = Color(0xFF2A2005),
    background = Color(0xFFF2EEE4),
    onBackground = Color(0xFF1C2A24),
    surface = Color(0xFFFBF8F0),
    onSurface = Color(0xFF1C2A24),
    surfaceVariant = Color(0xFFE7E0D1),
    onSurfaceVariant = Color(0xFF5B5E54),
    surfaceTint = Color(0xFF166B58),
    inverseSurface = Color(0xFF1C2A24),
    inverseOnSurface = Color(0xFFF8F3E8),
    error = Color(0xFFA63D32),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF5D9D4),
    onErrorContainer = Color(0xFF3D0A06),
    outline = Color(0xFF8A8577),
    outlineVariant = Color(0xFFD8D1C2),
    scrim = Color(0xFF101613),
    surfaceBright = Color(0xFFFFFDF8),
    surfaceDim = Color(0xFFDDD7C9),
    surfaceContainerLowest = Color(0xFFFFFDF7),
    surfaceContainerLow = Color(0xFFF8F3E8),
    surfaceContainer = Color(0xFFF3EEE2),
    surfaceContainerHigh = Color(0xFFECE5D6),
    surfaceContainerHighest = Color(0xFFE5DDCC),
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF8ED0B8),
    onPrimary = Color(0xFF05251C),
    primaryContainer = Color(0xFF1E4A3C),
    onPrimaryContainer = Color(0xFFD4F2E4),
    inversePrimary = Color(0xFF166B58),
    secondary = Color(0xFFE7A07C),
    onSecondary = Color(0xFF3A160A),
    secondaryContainer = Color(0xFF56301F),
    onSecondaryContainer = Color(0xFFFFDCCB),
    tertiary = Color(0xFFDFC27A),
    onTertiary = Color(0xFF382A05),
    tertiaryContainer = Color(0xFF4F3E12),
    onTertiaryContainer = Color(0xFFF6E6BC),
    background = Color(0xFF13211C),
    onBackground = Color(0xFFF1EBDD),
    surface = Color(0xFF182A23),
    onSurface = Color(0xFFF1EBDD),
    surfaceVariant = Color(0xFF2A3E35),
    onSurfaceVariant = Color(0xFFB9C5BB),
    surfaceTint = Color(0xFF8ED0B8),
    inverseSurface = Color(0xFFF1EBDD),
    inverseOnSurface = Color(0xFF1C2A24),
    error = Color(0xFFFFB4A8),
    onError = Color(0xFF5E110B),
    errorContainer = Color(0xFF7A241D),
    onErrorContainer = Color(0xFFFFDAD4),
    outline = Color(0xFF7B8C82),
    outlineVariant = Color(0xFF344A40),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2E473C),
    surfaceDim = Color(0xFF0E1915),
    surfaceContainerLowest = Color(0xFF0E1915),
    surfaceContainerLow = Color(0xFF172821),
    surfaceContainer = Color(0xFF1C3028),
    surfaceContainerHigh = Color(0xFF22392F),
    surfaceContainerHighest = Color(0xFF294238),
)

/** Resolves the Material3 scheme for a theme mode (also used by the picker swatches). */
internal fun colorSchemeFor(mode: ThemeMode): ColorScheme =
    if (mode.isDark) DarkColorScheme else LightColorScheme

/** Status colours shared by the dashboard and lifecycle controls. */
object TanoshiStatusColors {
    val Running = Color(0xFF5FB98A)
    val Starting = Color(0xFFE0B25A)
    val Stopping = Color(0xFFE39A6B)
    val Error = Color(0xFFE5776B)
    val Stopped = Color(0xFF93A39A)
}

private val TanoshiTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 42.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 27.sp,
        lineHeight = 32.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        lineHeight = 23.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.8.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.1.sp,
    ),
)

/** Shared monospace style for log output, URLs and the config editor. */
val TanoshiMonoTextStyle: TextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.sp,
    lineHeight = 17.sp,
)

private val TanoshiShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(22.dp),
)

@Composable
fun TanoshiTheme(
    mode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = colorSchemeFor(mode),
        typography = TanoshiTypography,
        shapes = TanoshiShapes,
        content = content,
    )
}
