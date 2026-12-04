package live.discoveryloop.mafianight.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import live.discoveryloop.mafianight.R

/*
 * Meta Astryx look, taken from Spool's own theme (JoyalGeorge2006/spool, ui/theme/Theme.kt, branch spool-2110):
 * neutral palette (no accent colour), flat cards, Figtree type scale, radii 8 / 12 / 16, hairlines instead of shadows.
 * Semantic colours only for meaning: info, success, danger.
 */

val Info = Color(0xFF0074E2)
val InfoDark = Color(0xFF6D9CFE)
val Success = Color(0xFF198100)
val SuccessDark = Color(0xFF64AF4C)
val Danger = Color(0xFFE5484D)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF1F1F1), onPrimary = Color(0xFF111111),
    secondary = Color(0xFF9E9E9E), onSecondary = Color(0xFF111111),
    secondaryContainer = Color(0x1AFFFFFF), onSecondaryContainer = Color(0xFFF1F1F1),
    background = Color(0xFF1B1B1B), onBackground = Color.White,
    surface = Color(0xFF262626), onSurface = Color.White,
    surfaceVariant = Color(0xFF262626), onSurfaceVariant = Color(0xFF9E9E9E),
    outline = Color(0x1AFFFFFF), outlineVariant = Color(0xFF3A3A3A),
    primaryContainer = Color(0xFF333333), onPrimaryContainer = Color(0xFFF1F1F1),
    surfaceContainerLowest = Color(0xFF111111), surfaceContainerLow = Color(0xFF1B1B1B),
    surfaceContainer = Color(0xFF262626), surfaceContainerHigh = Color(0xFF303030), surfaceContainerHighest = Color(0xFF3A3A3A),
    surfaceTint = Color.Transparent, error = Danger
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF1B1B1B), onPrimary = Color.White,
    secondary = Color(0xFF474747), onSecondary = Color.White,
    secondaryContainer = Color(0x0F000000), onSecondaryContainer = Color(0xFF1B1B1B),
    background = Color(0xFFF1F1F1), onBackground = Color.Black,
    surface = Color.White, onSurface = Color.Black,
    surfaceVariant = Color.White, onSurfaceVariant = Color(0xFF6A6A6A),
    outline = Color(0x0F000000), outlineVariant = Color(0xFFD9D9D9),
    primaryContainer = Color(0xFFE4E4E4), onPrimaryContainer = Color(0xFF1B1B1B),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF1F1F1), surfaceContainerHigh = Color(0xFFECECEC), surfaceContainerHighest = Color(0xFFE5E5E5),
    surfaceTint = Color.Transparent, error = Danger
)

val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.W400),
    Font(R.font.figtree_medium, FontWeight.W500),
    Font(R.font.figtree_semibold, FontWeight.W600),
    Font(R.font.figtree_bold, FontWeight.W700),
    Font(R.font.figtree_extrabold, FontWeight.W800),
)

private fun Typography.withFamily(f: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f), displaySmall = displaySmall.copy(fontFamily = f),
    headlineLarge = headlineLarge.copy(fontFamily = f), headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f), titleSmall = titleSmall.copy(fontFamily = f),
    bodyLarge = bodyLarge.copy(fontFamily = f), bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f), labelSmall = labelSmall.copy(fontFamily = f),
)

private val AstryxTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
).withFamily(Figtree)

/** v6 radii: inner 8, element 12, container 16. */
private val AstryxShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp), large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(24.dp)
)

/** Black/white by system, no gradients, no blur. Night phases force the dark scheme. */
@Composable
fun MafiaTheme(forceDark: Boolean = false, content: @Composable () -> Unit) {
    val d = forceDark || isSystemInDarkTheme()
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) androidx.compose.runtime.SideEffect {
        val w = (view.context as? android.app.Activity)?.window
        if (w != null) androidx.core.view.WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !d; isAppearanceLightNavigationBars = !d }
    }
    MaterialTheme(colorScheme = if (d) DarkColors else LightColors, shapes = AstryxShapes, typography = AstryxTypography, content = content)
}

@Composable fun successColor(): Color = if (MaterialTheme.colorScheme.background == Color(0xFF1B1B1B)) SuccessDark else Success
