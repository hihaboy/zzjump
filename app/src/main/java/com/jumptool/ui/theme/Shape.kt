package com.jumptool.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * 形状 token：sm 4px → md 8px → lg 12px → pill full
 */
val FlowShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

// 间距节奏（8px 基准）
object Spacing {
    val xs = 4.dp
    val base = 8.dp
    val sm = 12.dp
    val md = 24.dp
    val lg = 40.dp
    val xl = 64.dp
    val container = 20.dp
}
