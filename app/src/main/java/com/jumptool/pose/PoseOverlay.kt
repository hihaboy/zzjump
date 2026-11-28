package com.jumptool.pose

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.pose.PoseLandmark
import com.jumptool.ui.theme.ElectricLime
import com.jumptool.ui.theme.SkeletonJoint

/**
 * 骨架叠加层：将 ML Kit 原图坐标映射到 PreviewView 显示区域
 */
@Composable
fun PoseOverlay(
    pose: PoseResult?,
    modifier: Modifier = Modifier,
    lineColor: Color = ElectricLime.copy(alpha = 0.85f),
    jointColor: Color = SkeletonJoint,
) {
    Canvas(modifier = modifier) {
        if (pose == null || pose.imageWidth <= 0 || pose.imageHeight <= 0) return@Canvas

        val viewW = size.width
        val viewH = size.height
        // FILL_CENTER 缩放：覆盖视图，可能裁剪
        val scale = maxOf(viewW / pose.imageWidth, viewH / pose.imageHeight)
        val dx = (viewW - pose.imageWidth * scale) / 2f
        val dy = (viewH - pose.imageHeight * scale) / 2f

        fun map(x: Float, y: Float): Offset {
            return Offset(x * scale + dx, y * scale + dy)
        }

        val byType = pose.landmarks.associateBy { it.type }
        fun lm(type: Int): Offset? {
            val p = byType[type] ?: return null
            if (p.confidence < 0.4f) return null
            return map(p.x, p.y)
        }

        val stroke = 3.dp.toPx()
        val jointR = 4.dp.toPx()

        // 骨骼连接
        val bones = listOf(
            PoseLandmark.LEFT_SHOULDER to PoseLandmark.RIGHT_SHOULDER,
            PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_ELBOW,
            PoseLandmark.LEFT_ELBOW to PoseLandmark.LEFT_WRIST,
            PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_ELBOW,
            PoseLandmark.RIGHT_ELBOW to PoseLandmark.RIGHT_WRIST,
            PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_HIP,
            PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_HIP,
            PoseLandmark.LEFT_HIP to PoseLandmark.RIGHT_HIP,
            PoseLandmark.LEFT_HIP to PoseLandmark.LEFT_KNEE,
            PoseLandmark.LEFT_KNEE to PoseLandmark.LEFT_ANKLE,
            PoseLandmark.RIGHT_HIP to PoseLandmark.RIGHT_KNEE,
            PoseLandmark.RIGHT_KNEE to PoseLandmark.RIGHT_ANKLE,
            PoseLandmark.LEFT_SHOULDER to PoseLandmark.NOSE,
            PoseLandmark.RIGHT_SHOULDER to PoseLandmark.NOSE,
        )

        bones.forEach { (a, b) ->
            val pa = lm(a) ?: return@forEach
            val pb = lm(b) ?: return@forEach
            drawLine(lineColor, pa, pb, stroke, StrokeCap.Round)
        }

        // 关节点
        pose.landmarks.forEach { p ->
            if (p.confidence >= 0.4f) {
                val o = map(p.x, p.y)
                drawCircle(jointColor, jointR, o)
            }
        }
    }
}
