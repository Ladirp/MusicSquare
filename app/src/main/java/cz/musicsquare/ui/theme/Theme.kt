package cz.musicsquare.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Barvy rohů Hudebního čtverce (používají se i v ikonách a akcentech). */
object MoodColors {
    val Exciting = Color(0xFFFF5A3C)   // Vzrušující – vlevo nahoře
    val Joyful = Color(0xFFFFD43B)     // Radostná – vpravo nahoře
    val Passionate = Color(0xFFB03CD8) // Vášnivá – vlevo dole
    val Calm = Color(0xFF3BC9DB)       // Klidná – vpravo dole
}

private val FallbackDark = darkColorScheme(
    primary = Color(0xFFB197FC),
    onPrimary = Color(0xFF1E1240),
    secondary = Color(0xFFFF8A65),
    tertiary = Color(0xFF66D9E8),
    background = Color(0xFF0F0D16),
    surface = Color(0xFF15121E),
    surfaceVariant = Color(0xFF2A2536),
    surfaceContainer = Color(0xFF1C1826),
    surfaceContainerHigh = Color(0xFF241F30),
    onBackground = Color(0xFFEDE7F6),
    onSurface = Color(0xFFEDE7F6),
)

@Composable
fun MusicSquareTheme(
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(LocalContext.current).copy(
            background = Color(0xFF0F0D16),
            surface = Color(0xFF15121E),
        )
    } else FallbackDark

    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(),
        content = content,
    )
}
