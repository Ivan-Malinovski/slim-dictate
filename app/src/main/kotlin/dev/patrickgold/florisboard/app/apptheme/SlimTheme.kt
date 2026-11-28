// Added for Slim Dictate (see README.md).
// The app's own colours and typeface. A warm, quiet palette with one coral accent, set in Figtree.

package dev.patrickgold.florisboard.app.apptheme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dev.patrickgold.florisboard.R

private val Light = lightColorScheme(
    primary = Color(0xFFB8442F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFBE5DF),
    onPrimaryContainer = Color(0xFF8F2F1E),
    inversePrimary = Color(0xFFF08E7C),
    secondary = Color(0xFF8A5A50),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFBE5DF),
    onSecondaryContainer = Color(0xFF8F2F1E),
    tertiary = Color(0xFF7A5900),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFAE8B8),
    onTertiaryContainer = Color(0xFF574000),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF8C1D18),
    background = Color(0xFFF6F4F2),
    onBackground = Color(0xFF1D1B1A),
    surface = Color(0xFFF6F4F2),
    onSurface = Color(0xFF1D1B1A),
    surfaceVariant = Color(0xFFEDEAE7),
    onSurfaceVariant = Color(0xFF5F5955),
    surfaceTint = Color(0xFFB8442F),
    inverseSurface = Color(0xFF33302E),
    inverseOnSurface = Color(0xFFF6F4F2),
    outline = Color(0xFF857D77),
    outlineVariant = Color(0xFFE4E0DC),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE4E0DC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFEDEAE7),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF08E7C),
    onPrimary = Color(0xFF2A0D07),
    primaryContainer = Color(0xFF3A221D),
    onPrimaryContainer = Color(0xFFFFB4A6),
    inversePrimary = Color(0xFFB8442F),
    secondary = Color(0xFFE7BDB4),
    onSecondary = Color(0xFF442A24),
    secondaryContainer = Color(0xFF3A221D),
    onSecondaryContainer = Color(0xFFFFB4A6),
    tertiary = Color(0xFFE5C46C),
    onTertiary = Color(0xFF3D2F00),
    tertiaryContainer = Color(0xFF3F3413),
    onTertiaryContainer = Color(0xFFFAE8B8),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF4B1F1C),
    onErrorContainer = Color(0xFFF9DEDC),
    background = Color(0xFF131211),
    onBackground = Color(0xFFF2EFEC),
    surface = Color(0xFF131211),
    onSurface = Color(0xFFF2EFEC),
    surfaceVariant = Color(0xFF2A2725),
    onSurfaceVariant = Color(0xFFB3ACA6),
    surfaceTint = Color(0xFFF08E7C),
    inverseSurface = Color(0xFFF2EFEC),
    inverseOnSurface = Color(0xFF1D1B1A),
    outline = Color(0xFF8C847E),
    outlineVariant = Color(0xFF34302D),
    surfaceBright = Color(0xFF383431),
    surfaceDim = Color(0xFF131211),
    surfaceContainerLowest = Color(0xFF0E0D0C),
    surfaceContainerLow = Color(0xFF1E1C1B),
    surfaceContainer = Color(0xFF1E1C1B),
    surfaceContainerHigh = Color(0xFF242120),
    surfaceContainerHighest = Color(0xFF2A2725),
)

/** The Slim Dictate colours. [isAmoled] turns the page background black and leaves the cards as they are. */
fun slimColorScheme(isDark: Boolean, isAmoled: Boolean): ColorScheme = when {
    !isDark -> Light
    isAmoled -> Dark.amoled()
    else -> Dark
}

/** One variable font file, read at the five weights the screens use. */
@OptIn(ExperimentalTextApi::class)
private fun figtree(weight: FontWeight) = Font(
    resId = R.font.figtree,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val Figtree = FontFamily(
    figtree(FontWeight.Normal),
    figtree(FontWeight.Medium),
    figtree(FontWeight.SemiBold),
    figtree(FontWeight.Bold),
    figtree(FontWeight.ExtraBold),
)

private fun TextStyle.figtree() = copy(fontFamily = Figtree)

/** Material's type scale, unchanged in size, set in Figtree. */
val SlimTypography: Typography = Typography().run {
    Typography(
        displayLarge = displayLarge.figtree(),
        displayMedium = displayMedium.figtree(),
        displaySmall = displaySmall.figtree(),
        headlineLarge = headlineLarge.figtree(),
        headlineMedium = headlineMedium.figtree(),
        headlineSmall = headlineSmall.figtree(),
        titleLarge = titleLarge.figtree(),
        titleMedium = titleMedium.figtree(),
        titleSmall = titleSmall.figtree(),
        bodyLarge = bodyLarge.figtree(),
        bodyMedium = bodyMedium.figtree(),
        bodySmall = bodySmall.figtree(),
        labelLarge = labelLarge.figtree(),
        labelMedium = labelMedium.figtree(),
        labelSmall = labelSmall.figtree(),
    )
}
