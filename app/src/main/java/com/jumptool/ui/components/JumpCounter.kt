package com.jumptool.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jumptool.ui.theme.ElectricLime
import com.jumptool.ui.theme.FontAnybody
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.OnSurface
import com.jumptool.ui.theme.OnSurfaceVariant

/**
 * 居中巨型计数，检测到跳跃时脉冲放大 10%
 */
@Composable
fun JumpCounter(
    count: Int,
    modifier: Modifier = Modifier,
    label: String = "当前跳数",
) {
    val scale = remember { Animatable(1f) }

    // 计数变化时触发脉冲
    LaunchedEffect(count) {
        if (count > 0) {
            scale.snapTo(1.1f)
            scale.animateTo(1f, animationSpec = spring(dampingRatio = 0.45f, stiffness = 400f))
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
        Text(
            text = label,
            color = OnSurfaceVariant,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 1.5.sp,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = count.toString(),
            color = if (count > 0) ElectricLime else OnSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 120.sp,
            letterSpacing = (-4.8).sp,
            lineHeight = 120.sp,
            modifier = Modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        )
    }
}
