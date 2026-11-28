package com.jumptool.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * FLOWSTATE dark theme (forced dark)
 */
private val FlowDarkColorScheme = darkColorScheme(
    primary = Primary,
    onPrimary = OnPrimary,
    primaryContainer = ElectricLime,
    onPrimaryContainer = OnPrimaryContainer,
    secondary = ElectricLimeDim,
    onSecondary = OnPrimary,
    secondaryContainer = SurfaceContainerHigh,
    onSecondaryContainer = OnSurface,
    tertiary = ElectricLimeDim,
    onTertiary = OnPrimary,
    background = Background,
    onBackground = OnSurface,
    surface = Surface,
    onSurface = OnSurface,
    surfaceVariant = SurfaceContainer,
    onSurfaceVariant = OnSurfaceVariant,
    outline = Outline,
    outlineVariant = OutlineVariant,
    error = Error,
    onError = OnError,
)

@Composable
fun FlowStateTheme(
    content: @Composable () -> Unit,
) {
    val colorScheme = FlowDarkColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (Build.VERSION.SDK_INT < 35) {
                @Suppress("DEPRECATION")
                window.statusBarColor = Background.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = Background.toArgb()
            }
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FlowTypography,
        shapes = FlowShapes,
        content = content,
    )
}
