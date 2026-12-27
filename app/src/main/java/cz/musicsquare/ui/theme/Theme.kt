package cz.musicsquare.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.staticCompositionLocalOf
import cz.musicsquare.R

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

// ---------------------------------------------------------------------------
// Nový styl převzatý z projektu GTW-35 Servis (app.css): tyrkysová primární barva,
// světle šedé pozadí, bílé karty s jemnou linkou, zaoblení 14 dp, světlý i tmavý režim.
// ---------------------------------------------------------------------------
private val GtwLight = lightColorScheme(
    primary = Color(0xFF0F8F7E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8F1EC),
    onPrimaryContainer = Color(0xFF0A5E53),
    secondary = Color(0xFFE08A00),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD8F1EC),
    onSecondaryContainer = Color(0xFF0F8F7E),
    tertiary = Color(0xFF2B7BD6),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDCEAFB),
    onTertiaryContainer = Color(0xFF174A85),
    background = Color(0xFFF3F5F4),
    onBackground = Color(0xFF15201D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF15201D),
    surfaceVariant = Color(0xFFEEF2F1),
    onSurfaceVariant = Color(0xFF5F6F6A),
    surfaceTint = Color(0xFF0F8F7E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFFFFFFF),
    outline = Color(0xFFC5D0CD),
    outlineVariant = Color(0xFFDFE5E3),
    error = Color(0xFFD6404A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE3E4),
    onErrorContainer = Color(0xFF8A1F26),
    inverseSurface = Color(0xFF15201D),
    inverseOnSurface = Color(0xFFF3F5F4),
    inversePrimary = Color(0xFF2BB8A3),
    scrim = Color(0xFF000000),
)

private val GtwDark = darkColorScheme(
    primary = Color(0xFF2BB8A3),
    onPrimary = Color(0xFF04201B),
    primaryContainer = Color(0xFF12352F),
    onPrimaryContainer = Color(0xFF9FE8D9),
    secondary = Color(0xFFF2A93B),
    onSecondary = Color(0xFF2A1A00),
    secondaryContainer = Color(0xFF12352F),
    onSecondaryContainer = Color(0xFF2BB8A3),
    tertiary = Color(0xFF5AA2F0),
    onTertiary = Color(0xFF06223F),
    tertiaryContainer = Color(0xFF16304F),
    onTertiaryContainer = Color(0xFFCFE3FB),
    background = Color(0xFF0D1312),
    onBackground = Color(0xFFE6EEEC),
    surface = Color(0xFF151D1C),
    onSurface = Color(0xFFE6EEEC),
    surfaceVariant = Color(0xFF1C2624),
    onSurfaceVariant = Color(0xFF93A39F),
    surfaceTint = Color(0xFF2BB8A3),
    surfaceContainerLowest = Color(0xFF0D1312),
    surfaceContainerLow = Color(0xFF151D1C),
    surfaceContainer = Color(0xFF151D1C),
    surfaceContainerHigh = Color(0xFF1C2624),
    surfaceContainerHighest = Color(0xFF1C2624),
    outline = Color(0xFF3A4946),
    outlineVariant = Color(0xFF263331),
    error = Color(0xFFEF6A70),
    onError = Color(0xFF3A0A0D),
    errorContainer = Color(0xFF3A1C1E),
    onErrorContainer = Color(0xFFFBC9CB),
    inverseSurface = Color(0xFFE6EEEC),
    inverseOnSurface = Color(0xFF0D1312),
    inversePrimary = Color(0xFF0F8F7E),
    scrim = Color(0xFF000000),
)

/** Zaoblení jako v GTW-35 (karty 14 dp, spodní panely 20 dp). */
private val GtwShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/** Proměnné písmo přibalené v aplikaci: skutečné řezy místo uměle ztučněného základního. */
@OptIn(ExperimentalTextApi::class)
private fun bundledFamily(resId: Int): FontFamily = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { w ->
        Font(resId, weight = w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
    },
)

/** Soubory obsahují latinku včetně češtiny a polštiny; ostatní písma doplní systém. */
val DisplayFontFamily = bundledFamily(R.font.space_grotesk)
val BodyFontFamily = bundledFamily(R.font.plus_jakarta_sans)
val MonoFontFamily = bundledFamily(R.font.jetbrains_mono)

/** Písmo: Space Grotesk pro nadpisy, Plus Jakarta Sans pro text (systémové pro e-ink). */
private val AppTypography = Typography().let { t ->
    t.copy(
        displayLarge = t.displayLarge.copy(fontFamily = DisplayFontFamily, fontWeight = FontWeight.SemiBold),
        displayMedium = t.displayMedium.copy(fontFamily = DisplayFontFamily, fontWeight = FontWeight.SemiBold),
        displaySmall = t.displaySmall.copy(fontFamily = DisplayFontFamily, fontWeight = FontWeight.SemiBold),
        headlineLarge = t.headlineLarge.copy(fontFamily = DisplayFontFamily, fontWeight = FontWeight.SemiBold),
        headlineMedium = t.headlineMedium.copy(fontFamily = DisplayFontFamily, fontWeight = FontWeight.SemiBold),
        headlineSmall = t.headlineSmall.copy(fontFamily = DisplayFontFamily, fontWeight = FontWeight.SemiBold),
        titleLarge = t.titleLarge.copy(fontFamily = DisplayFontFamily, fontWeight = FontWeight.SemiBold),
        titleMedium = t.titleMedium.copy(fontFamily = BodyFontFamily, fontWeight = FontWeight.SemiBold),
        titleSmall = t.titleSmall.copy(fontFamily = BodyFontFamily, fontWeight = FontWeight.SemiBold),
        bodyLarge = t.bodyLarge.copy(fontFamily = BodyFontFamily),
        bodyMedium = t.bodyMedium.copy(fontFamily = BodyFontFamily),
        bodySmall = t.bodySmall.copy(fontFamily = BodyFontFamily),
        labelLarge = t.labelLarge.copy(fontFamily = BodyFontFamily, fontWeight = FontWeight.SemiBold),
        labelMedium = t.labelMedium.copy(fontFamily = BodyFontFamily),
        labelSmall = t.labelSmall.copy(fontFamily = BodyFontFamily),
    )
}

/** Barvy, které Material motiv nepokrývá (plátno čtverce, knoflíky ekvalizéru, linky). */
@Immutable
data class AppColors(
    val isLight: Boolean,
    /** Pozadí čtverce – vždy tmavé, aby svítící tečky vynikly. */
    val squareBackground: Color,
    val knobTop: Color,
    val knobBottom: Color,
    val knobPointer: Color,
    /** Jemná linka kolem karet a lišt (v novém stylu), jinak průhledná. */
    val line: Color,
    val newStyle: Boolean,
)

private val OriginalColors = AppColors(
    isLight = false,
    squareBackground = Color(0xFF0B0A10),
    knobTop = Color(0xFF3A3448), knobBottom = Color(0xFF1A1622), knobPointer = Color.White,
    line = Color.Transparent,
    newStyle = false,
)
private val GtwLightColors = AppColors(
    isLight = true,
    squareBackground = Color(0xFF0D1312),
    knobTop = Color(0xFFFFFFFF), knobBottom = Color(0xFFE3E9E7), knobPointer = Color(0xFF0F8F7E),
    line = Color(0xFFDFE5E3),
    newStyle = true,
)
private val GtwDarkColors = AppColors(
    isLight = false,
    squareBackground = Color(0xFF080D0C),
    knobTop = Color(0xFF26322F), knobBottom = Color(0xFF111917), knobPointer = Color(0xFFE6EEEC),
    line = Color(0xFF263331),
    newStyle = true,
)
private val EInkColors = AppColors(
    isLight = true,
    squareBackground = Color.White,
    knobTop = Color(0xFFEEEEEE), knobBottom = Color(0xFFEEEEEE), knobPointer = Color.Black,
    line = Color(0xFF888888),
    newStyle = false,
)

val LocalAppColors = staticCompositionLocalOf { OriginalColors }

/** true, když se má vykreslit světlý motiv (kvůli barvě ikon ve stavovém řádku). */
@Composable
fun isLightLook(look: AppLook = DisplayMode.look, eInk: Boolean = DisplayMode.eInk): Boolean = when {
    eInk -> true
    look == AppLook.LIGHT -> true
    look == AppLook.SYSTEM -> !isSystemInDarkTheme()
    else -> false
}

@Composable
fun MusicSquareTheme(
    dynamicColor: Boolean = true,
    eInk: Boolean = DisplayMode.eInk,
    look: AppLook = DisplayMode.look,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val gtwDark = look == AppLook.DARK || (look == AppLook.SYSTEM && systemDark)
    val scheme = when {
        eInk -> EInkLight
        look != AppLook.ORIGINAL -> if (gtwDark) GtwDark else GtwLight
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            dynamicDarkColorScheme(LocalContext.current).copy(
                background = Color(0xFF0F0D16),
                surface = Color(0xFF15121E),
            )
        else -> FallbackDark
    }
    val extra = when {
        eInk -> EInkColors
        look == AppLook.ORIGINAL -> OriginalColors
        gtwDark -> GtwDarkColors
        else -> GtwLightColors
    }
    val newStyle = !eInk && look != AppLook.ORIGINAL

    CompositionLocalProvider(LocalEInk provides eInk, LocalAppColors provides extra) {
        MaterialTheme(
            colorScheme = scheme,
            typography = if (eInk) Typography() else AppTypography,
            shapes = if (newStyle) GtwShapes else Shapes(),
            content = content,
        )
    }
}
