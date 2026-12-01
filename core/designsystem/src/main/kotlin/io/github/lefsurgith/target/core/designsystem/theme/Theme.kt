package io.github.lefsurgith.target.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val BrandColors = darkColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = NavySelected,
    onPrimaryContainer = Color(0xFFD6E4FF),
    inversePrimary = BlueDeep,
    secondary = Mint,
    onSecondary = MintDeep,
    secondaryContainer = MintDeep,
    onSecondaryContainer = MintInk,
    tertiary = Sun,
    onTertiary = OnSun,
    tertiaryContainer = Color(0xFF3A3108),
    onTertiaryContainer = Color(0xFFFFE9A3),
    error = Coral,
    onError = Color(0xFF2A0A06),
    errorContainer = CoralDeep,
    onErrorContainer = Color(0xFFFFD9D3),
    background = Navy,
    onBackground = Ink,
    surface = Navy,
    onSurface = Ink,
    surfaceVariant = NavyRaised,
    onSurfaceVariant = InkMuted,
    surfaceTint = Blue,
    surfaceContainerLowest = Night,
    surfaceContainerLow = Color(0xFF0B1227),
    surfaceContainer = NavyCard,
    surfaceContainerHigh = NavyRaised,
    surfaceContainerHighest = NavyCard,
    surfaceBright = NavyRaised,
    outline = Color(0xFF45527A),
    outlineVariant = NavyLine,
    scrim = Color.Black,
)

/** Colors Material does not name: the two sort decisions and the brand gradients. */
@Immutable
data class TargetExtraColors(
    val keep: Color,
    val onKeep: Color,
    val keepContainer: Color,
    val discard: Color,
    val sun: Color,
    val onSun: Color,
    val action: Brush,
    val glow: Brush,
)

private val BrandExtra = TargetExtraColors(
    keep = Mint,
    onKeep = MintDeep,
    keepContainer = MintDeep,
    discard = Coral,
    sun = Sun,
    onSun = OnSun,
    action = Brush.linearGradient(listOf(Color(0xFF2557E8), Blue, Color(0xFF3A86FF))),
    glow = Brush.radialGradient(listOf(Color(0xFF16306E), Navy)),
)

val LocalTargetColors = staticCompositionLocalOf { BrandExtra }

internal val TargetShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/**
 * Embauche-moi theme: one dark navy look with electric blue and sun yellow, whatever the system
 * setting, so the brand stays recognisable. [darkTheme] and [dynamicColor] are kept for callers
 * and tests but no longer change the palette.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun TargetTheme(darkTheme: Boolean = true, dynamicColor: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTargetColors provides BrandExtra) {
        MaterialTheme(
            colorScheme = BrandColors,
            typography = TargetTypography,
            shapes = TargetShapes,
            content = content,
        )
    }
}

/** Shortcut: `TargetTheme.extra.keep`. */
object TargetTheme {
    val extra: TargetExtraColors
        @Composable get() = LocalTargetColors.current
}
