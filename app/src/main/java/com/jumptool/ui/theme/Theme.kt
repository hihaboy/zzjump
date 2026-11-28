package com.jumptool.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** 外观主题模式：跟随手机系统（默认）、白天（浅色）、夜晚（暗色） */
enum class AppThemeMode(val code: String) {
    System("system"),
    Light("light"),
    Dark("dark"),
    ;

    companion object {
        fun fromCode(code: String?): AppThemeMode = when (code) {
            Light.code -> Light
            Dark.code -> Dark
            else -> System
        }
    }
}

/**
 * 动态语义色板（支持白天/夜晚无缝切换）：
 * - accentText：文字与图标强调色（夜晚荧光绿，白天深运动绿以保证白底高对比度）
 * - accentFill / onAccentFill：实心强调按钮/胶囊色（保持标志性电光柠檬绿 + 深橄榄字）
 */
data class FlowColors(
    val isDark: Boolean,
    val background: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val accentText: Color,
    val accentFill: Color,
    val onAccentFill: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val onSurfaceMuted: Color,
    val outline: Color,
    val outlineVariant: Color,
)

val DarkFlowColors = FlowColors(
    isDark = true,
    background = Background,
    surfaceContainerLow = SurfaceContainerLow,
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = SurfaceContainerHigh,
    accentText = ElectricLime,
    accentFill = ElectricLime,
    onAccentFill = OnPrimary,
    onSurface = OnSurface,
    onSurfaceVariant = OnSurfaceVariant,
    onSurfaceMuted = OnSurfaceMuted,
    outline = Outline,
    outlineVariant = OutlineVariant,
)

val LightFlowColors = FlowColors(
    isDark = false,
    background = Color(0xFFF5F7F9),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE8EDF1),
    accentText = Color(0xFF4F7D00),
    accentFill = ElectricLime,
    onAccentFill = OnPrimary,
    onSurface = Color(0xFF14171A),
    onSurfaceVariant = Color(0xFF535D63),
    onSurfaceMuted = Color(0xFF7A858C),
    outline = Color(0xFF9AA5AC),
    outlineVariant = Color(0xFFDCE2E7),
)

val LocalFlowColors = staticCompositionLocalOf { DarkFlowColors }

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

private val FlowLightColorScheme = lightColorScheme(
    primary = Color(0xFF4F7D00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = ElectricLime,
    onPrimaryContainer = OnPrimary,
    secondary = Color(0xFF5B8C00),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE8EDF1),
    onSecondaryContainer = Color(0xFF14171A),
    background = Color(0xFFF5F7F9),
    onBackground = Color(0xFF14171A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14171A),
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF535D63),
    outline = Color(0xFF9AA5AC),
    outlineVariant = Color(0xFFDCE2E7),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
)

@Composable
fun FlowStateTheme(
    themeMode: AppThemeMode = AppThemeMode.System,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        AppThemeMode.Dark -> true
        AppThemeMode.Light -> false
        AppThemeMode.System -> isSystemInDarkTheme()
    }
    val flowColors = if (useDark) DarkFlowColors else LightFlowColors
    val colorScheme = if (useDark) FlowDarkColorScheme else FlowLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            WindowCompat.setDecorFitsSystemWindows(window, false)
            if (Build.VERSION.SDK_INT < 35) {
                @Suppress("DEPRECATION")
                window.statusBarColor = flowColors.background.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = flowColors.surfaceContainerLow.toArgb()
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(LocalFlowColors provides flowColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FlowTypography,
            shapes = FlowShapes,
            content = content,
        )
    }
}
