package com.jumptool.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 字体：Anybody（大计数/标题）/ Space Grotesk（按钮/标签）/ Hanken Grotesk（正文）
 * 注意：不在此处硬编码 color，交由 MaterialTheme / LocalContentColor 随白天/夜晚主题自适应。
 */
val FontAnybody = FontFamily.SansSerif
val FontSpaceGrotesk = FontFamily.SansSerif
val FontHanken = FontFamily.SansSerif

val FlowTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 120.sp,
        letterSpacing = (-4.8).sp,
        lineHeight = 120.sp,
    ),
    displayMedium = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 72.sp,
        letterSpacing = (-2.5).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.Bold,
        fontSize = 48.sp,
        letterSpacing = (-1.5).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontHanken,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        lineHeight = 26.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontHanken,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontHanken,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontSpaceGrotesk,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = 0.5.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontSpaceGrotesk,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        letterSpacing = 1.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontSpaceGrotesk,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        letterSpacing = 1.0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontSpaceGrotesk,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontSpaceGrotesk,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
    ),
)
