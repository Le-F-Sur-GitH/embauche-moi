package io.github.lefsurgith.target.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal val LightColors = lightColorScheme(
    primary = Indigo40,
    onPrimary = White,
    primaryContainer = Indigo90,
    onPrimaryContainer = Indigo10,
    inversePrimary = Indigo80,
    secondary = Teal40,
    onSecondary = White,
    secondaryContainer = Teal90,
    onSecondaryContainer = Teal10,
    tertiary = Orange40,
    onTertiary = White,
    tertiaryContainer = Orange90,
    onTertiaryContainer = Orange10,
    error = Red40,
    onError = White,
    errorContainer = Red90,
    onErrorContainer = Red10,
    background = Bg,
    onBackground = Ink,
    surface = Bg,
    onSurface = Ink,
    surfaceVariant = VariantLight,
    onSurfaceVariant = InkVariant,
    surfaceTint = Indigo40,
    // Cards (surfaceContainerHighest) are white on the tinted background.
    surfaceContainerLowest = White,
    surfaceContainerLow = Low,
    surfaceContainer = Container,
    surfaceContainerHigh = High,
    surfaceContainerHighest = White,
    surfaceBright = White,
    outline = Line,
    outlineVariant = LineSoft,
)

internal val DarkColors = darkColorScheme(
    primary = Indigo80,
    onPrimary = Indigo10,
    primaryContainer = Indigo30,
    onPrimaryContainer = Indigo90,
    inversePrimary = Indigo40,
    secondary = Teal80,
    onSecondary = Teal10,
    secondaryContainer = Teal30,
    onSecondaryContainer = Teal90,
    tertiary = Orange80,
    onTertiary = Orange10,
    tertiaryContainer = Orange30,
    onTertiaryContainer = Orange90,
    error = Red80,
    onError = Red10,
    errorContainer = Red30,
    onErrorContainer = Red90,
    background = DarkBg,
    onBackground = DarkInk,
    surface = DarkBg,
    onSurface = DarkInk,
    surfaceVariant = DarkHigh,
    onSurfaceVariant = DarkInkVariant,
    surfaceTint = Indigo80,
    surfaceContainerLowest = DarkLowest,
    surfaceContainerLow = DarkLow,
    surfaceContainer = DarkContainer,
    surfaceContainerHigh = DarkHigh,
    surfaceContainerHighest = DarkCard,
    surfaceBright = DarkHigh,
    outline = DarkLine,
    outlineVariant = DarkLineSoft,
)

/** Colors Material does not name: the two swipe decisions. */
@Immutable
data class TargetExtraColors(val keep: Color, val onKeep: Color, val keepContainer: Color, val discard: Color)

private val LightExtra = TargetExtraColors(keep = Green40, onKeep = White, keepContainer = Green90, discard = Red40)
private val DarkExtra = TargetExtraColors(keep = Green80, onKeep = Green20, keepContainer = Green20, discard = Red80)

val LocalTargetColors = staticCompositionLocalOf { LightExtra }

internal val TargetShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/**
 * Target theme: its own palette in light and dark. Material You wallpaper colors stay available
 * ([dynamicColor]) but are off by default so the app keeps a consistent identity.
 */
@Composable
fun TargetTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColors

        else -> LightColors
    }
    CompositionLocalProvider(LocalTargetColors provides if (darkTheme) DarkExtra else LightExtra) {
        MaterialTheme(
            colorScheme = colorScheme,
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
