package com.jumptool.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 字体：Anybody（大计数/标题）/ Space Grotesk（按钮/标签）/ Hanken Grotesk（正文）
 * 当前先用系统无衬线回退，字体 .ttf 下载后替换为 FontFamily(Font(R.font.xxx))
 */
val FontAnybody = FontFamily.SansSerif
val FontSpaceGrotesk = FontFamily.SansSerif
val FontHanken = FontFamily.SansSerif

val FlowTypography = Typography(
    // 巨型计数 120sp
    displayLarge = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 120.sp,
        letterSpacing = (-4.8).sp,
        lineHeight = 120.sp,
        color = OnSurface,
    ),
    // 结果页大数字
    displayMedium = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 72.sp,
        letterSpacing = (-2.5).sp,
        color = OnSurface,
    ),
    displaySmall = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.Bold,
        fontSize = 48.sp,
        letterSpacing = (-1.5).sp,
        color = OnSurface,
    ),
    // 标题
    headlineLarge = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        letterSpacing = (-0.5).sp,
        color = OnSurface,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        color = OnSurface,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        color = OnSurface,
    ),
    // 正文
    bodyLarge = TextStyle(
        fontFamily = FontHanken,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        lineHeight = 26.sp,
        color = OnSurface,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontHanken,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        color = OnSurface,
    ),
    bodySmall = TextStyle(
        fontFamily = FontHanken,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = OnSurfaceVariant,
    ),
    // 按钮
    labelLarge = TextStyle(
        fontFamily = FontSpaceGrotesk,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = 0.5.sp,
        color = OnPrimary,
    ),
    // 全大写标签
    labelMedium = TextStyle(
        fontFamily = FontSpaceGrotesk,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        letterSpacing = 1.2.sp,
        color = OnSurfaceVariant,
    ),
    labelSmall = TextStyle(
        fontFamily = FontSpaceGrotesk,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        letterSpacing = 1.0.sp,
        color = OnSurfaceMuted,
    ),
    titleLarge = TextStyle(
        fontFamily = FontAnybody,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        color = OnSurface,
    ),
    titleMedium = TextStyle(
        fontFamily = FontSpaceGrotesk,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        color = OnSurface,
    ),
    titleSmall = TextStyle(
        fontFamily = FontSpaceGrotesk,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        color = OnSurfaceVariant,
    ),
)
