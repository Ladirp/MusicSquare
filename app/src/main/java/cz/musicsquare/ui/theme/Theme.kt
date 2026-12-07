package cz.musicsquare.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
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

/** Světlý, vysoce kontrastní motiv pro e-ink: bílé pozadí, černý text a ovládací prvky. */
private val EInkLight = lightColorScheme(
    primary = Color(0xFF000000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDDDDD),
    onPrimaryContainer = Color(0xFF000000),
    secondary = Color(0xFF222222),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E6E6),
    onSecondaryContainer = Color(0xFF000000),
    tertiary = Color(0xFF222222),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    surfaceVariant = Color(0xFFEEEEEE),
    onSurfaceVariant = Color(0xFF333333),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF2F2F2),
    surfaceContainerHigh = Color(0xFFEDEDED),
    surfaceContainerHighest = Color(0xFFE6E6E6),
    outline = Color(0xFF000000),
    outlineVariant = Color(0xFF888888),
)

@Composable
fun MusicSquareTheme(
    dynamicColor: Boolean = true,
    eInk: Boolean = DisplayMode.eInk,
    content: @Composable () -> Unit,
) {
    val scheme = if (eInk) EInkLight else if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(LocalContext.current).copy(
            background = Color(0xFF0F0D16),
            surface = Color(0xFF15121E),
        )
    } else FallbackDark

    CompositionLocalProvider(LocalEInk provides eInk) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(),
            content = content,
        )
    }
}
