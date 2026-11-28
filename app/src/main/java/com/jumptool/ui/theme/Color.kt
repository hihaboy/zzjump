package com.jumptool.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * FLOWSTATE 设计 token —— 提取自 stitch_ai DESIGN.md
 * 深色优先 / 高对比 / 电光柠檬绿点缀
 */

// —— 背景与表面 ——
val Background = Color(0xFF121414)
val Surface = Color(0xFF121414)
val SurfaceContainerLowest = Color(0xFF0C0F0F)
val SurfaceContainerLow = Color(0xFF1A1C1C)
val SurfaceContainer = Color(0xFF1E2020)
val SurfaceContainerHigh = Color(0xFF282A2B)
val SurfaceContainerHighest = Color(0xFF333535)

// —— 主色 Electric Lime ——
val ElectricLime = Color(0xFFC3F400)
val ElectricLimeDim = Color(0xFFABD600)
val OnPrimaryContainer = Color(0xFF556D00)
val OnPrimaryContainerDark = Color(0xFF161E00)
val Primary = ElectricLime
val OnPrimary = Color(0xFF161E00)

// —— 文字 ——
val OnSurface = Color(0xFFE2E2E2)
val OnSurfaceVariant = Color(0xFFC4C9AC)
val OnSurfaceMuted = Color(0xFF8E9379)

// —— 描边 ——
val Outline = Color(0xFF8E9379)
val OutlineVariant = Color(0xFF444933)

// —— 错误 ——
val Error = Color(0xFFFFB4AB)
val OnError = Color(0xFF690005)

// —— HUD 半透明 ——
val HudScrim = Color(0x990C0F0F)
val HudAccent = ElectricLime
val SkeletonLine = ElectricLime.copy(alpha = 0.85f)
val SkeletonJoint = Color(0xFFFFFFFF)
