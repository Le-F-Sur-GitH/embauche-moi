package io.github.lefsurgith.target.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

internal val LightColors = lightColorScheme(
    primary = Ink40,
    onPrimary = Neutral98,
    primaryContainer = Ink90,
    onPrimaryContainer = Ink10,
    secondary = Slate40,
    onSecondary = Neutral98,
    secondaryContainer = Slate90,
    onSecondaryContainer = Slate10,
    tertiary = Coral40,
    onTertiary = Neutral98,
    tertiaryContainer = Coral90,
    onTertiaryContainer = Coral10,
    error = Red40,
    onError = Neutral98,
    errorContainer = Red90,
    onErrorContainer = Red10,
    background = Neutral98,
    onBackground = Neutral10,
    surface = Neutral98,
    onSurface = Neutral10,
    surfaceVariant = NeutralVariant90,
    onSurfaceVariant = NeutralVariant30,
    surfaceContainer = Neutral94,
    outline = NeutralVariant50,
    outlineVariant = NeutralVariant80,
)

internal val DarkColors = darkColorScheme(
    primary = Ink80,
    onPrimary = Ink20,
    primaryContainer = Ink30,
    onPrimaryContainer = Ink90,
    secondary = Slate80,
    onSecondary = Slate20,
    secondaryContainer = Slate30,
    onSecondaryContainer = Slate90,
    tertiary = Coral80,
    onTertiary = Coral20,
    tertiaryContainer = Coral30,
    onTertiaryContainer = Coral90,
    error = Red80,
    onError = Red20,
    errorContainer = Red30,
    onErrorContainer = Red90,
    background = Neutral6,
    onBackground = Neutral90,
    surface = Neutral6,
    onSurface = Neutral90,
    surfaceVariant = NeutralVariant30,
    onSurfaceVariant = NeutralVariant80,
    surfaceContainer = Neutral12,
    surfaceContainerHigh = Neutral17,
    outline = NeutralVariant60,
    outlineVariant = NeutralVariant30,
)

/**
 * Target theme: Material 3, light/dark, Material You dynamic color on Android 12+ (spec 9.1).
 *
 * @param dynamicColor uses the wallpaper-based palette when the device supports it.
 */
@Composable
fun TargetTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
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

    MaterialTheme(
        colorScheme = colorScheme,
        typography = TargetTypography,
        content = content,
    )
}
