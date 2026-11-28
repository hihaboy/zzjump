package com.jumptool.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.jumptool.ui.theme.ElectricLime
import com.jumptool.ui.theme.HudScrim

/**
 * 摄像头 HUD：四角括号 + 扫描线 + 暗角 + 状态标签
 * content 放置 PreviewView / 骨架叠加
 */
@Composable
fun CameraHud(
    active: Boolean = true,
    statusText: String = if (active) "检测中" else "扫描中…",
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "scan")
    val scanY by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "scanY",
    )

    Box(modifier = modifier.fillMaxSize()) {
        // 摄像头 / 骨架内容
        content()

        // 暗角 + 四角括号 + 扫描线
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cornerLen = 36.dp.toPx()
            val stroke = 3.dp.toPx()
            val inset = 16.dp.toPx()
            val accent = ElectricLime

            // 暗角渐变
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, HudScrim),
                    center = Offset(w / 2, h / 2),
                    radius = maxOf(w, h) * 0.72f,
                ),
            )

            // 四角括号
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                drawLine(accent, Offset(x, y), Offset(x + dx * cornerLen, y), stroke, StrokeCap.Square)
                drawLine(accent, Offset(x, y), Offset(x, y + dy * cornerLen), stroke, StrokeCap.Square)
            }
            corner(inset, inset, 1f, 1f)
            corner(w - inset, inset, -1f, 1f)
            corner(inset, h - inset, 1f, -1f)
            corner(w - inset, h - inset, -1f, -1f)

            // 扫描线
            if (active) {
                val y = inset + (h - inset * 2) * scanY
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, accent.copy(alpha = 0.45f), Color.Transparent),
                        startY = y - 20.dp.toPx(),
                        endY = y + 20.dp.toPx(),
                    ),
                    topLeft = Offset(inset, y - 20.dp.toPx()),
                    size = Size(w - inset * 2, 40.dp.toPx()),
                )
            }
        }

        // 状态标签
        StatusChip(
            text = statusText,
            active = active,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 20.dp),
        )
    }
}
