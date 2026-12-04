package live.discoveryloop.mafianight.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

val Accent = Color(0xFF7C6CFF)
val NightBg = Color(0xFF0E0C18)
val NightCard = Color(0xFF1B1830)
val DayBg = Color(0xFFF6F4FF)
val DayCard = Color(0xFFFFFFFF)
val Danger = Color(0xFFE5484D)
val Good = Color(0xFF30A46C)

private val dark = darkColorScheme(
    primary = Accent, onPrimary = Color.White, background = NightBg, surface = NightCard,
    onBackground = Color(0xFFEDEAFF), onSurface = Color(0xFFEDEAFF), surfaceVariant = Color(0xFF26223E), onSurfaceVariant = Color(0xFFB9B4D6),
    error = Danger
)
private val light = lightColorScheme(
    primary = Accent, onPrimary = Color.White, background = DayBg, surface = DayCard,
    onBackground = Color(0xFF16142A), onSurface = Color(0xFF16142A), surfaceVariant = Color(0xFFEBE8FA), onSurfaceVariant = Color(0xFF5E5A7A),
    error = Danger
)

/** Flat, rounded, no dividers. Night phases force the dark scheme. */
@Composable
fun MafiaTheme(forceDark: Boolean = false, content: @Composable () -> Unit) {
    val d = forceDark || isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (d) dark else light,
        shapes = Shapes(
            small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp)
        ),
        content = content
    )
}
