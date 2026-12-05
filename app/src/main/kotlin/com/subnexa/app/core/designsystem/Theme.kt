package com.subnexa.app.core.designsystem

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Theme preference persisted by Settings. */
enum class ThemeMode { SYSTEM, DARK, LIGHT }

private val DarkScheme = darkColorScheme(
    primary = SubNexaDarkColors.Accent,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = SubNexaDarkColors.Surface2,
    onPrimaryContainer = SubNexaDarkColors.Text,
    secondary = SubNexaDarkColors.TextSecondary,
    onSecondary = SubNexaDarkColors.Background,
    background = SubNexaDarkColors.Background,
    onBackground = SubNexaDarkColors.Text,
    surface = SubNexaDarkColors.Surface,
    onSurface = SubNexaDarkColors.Text,
    surfaceVariant = SubNexaDarkColors.Surface2,
    onSurfaceVariant = SubNexaDarkColors.TextSecondary,
    outline = SubNexaDarkColors.Outline,
    error = SubNexaDarkColors.Error,
    onError = Color(0xFFFFFFFF)
)

private val LightScheme = lightColorScheme(
    primary = SubNexaLightColors.Accent,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = SubNexaLightColors.Surface2,
    onPrimaryContainer = SubNexaLightColors.Text,
    secondary = SubNexaLightColors.TextSecondary,
    onSecondary = Color(0xFFFFFFFF),
    background = SubNexaLightColors.Background,
    onBackground = SubNexaLightColors.Text,
    surface = SubNexaLightColors.Surface,
    onSurface = SubNexaLightColors.Text,
    surfaceVariant = SubNexaLightColors.Surface2,
    onSurfaceVariant = SubNexaLightColors.TextSecondary,
    outline = SubNexaLightColors.Outline,
    error = SubNexaLightColors.Error,
    onError = Color(0xFFFFFFFF)
)

/** Applicable Material 3 theme. Set [mode] from the user preference. */
@Composable
fun SubNexaTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            window.statusBarColor = (if (dark) SubNexaDarkColors.Background else SubNexaLightColors.Background).toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
        }
    }
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        typography = SubNexaTypography,
        shapes = SubNexaShapes,
        content = content
    )
}

val MaterialTheme.subnexaColors: SubNexaPalette
    @Composable
    get() = if (colorScheme.background == SubNexaDarkColors.Background) SubNexaPalette.Dark else SubNexaPalette.Light

/** Semantic colors not represented directly by MaterialTheme.colorScheme. */
enum class SubNexaPalette(val playhead: androidx.compose.ui.graphics.Color) {
    Dark(SubNexaDarkColors.Playhead),
    Light(SubNexaLightColors.Playhead)
}
