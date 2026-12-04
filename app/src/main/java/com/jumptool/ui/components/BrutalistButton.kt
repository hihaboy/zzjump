package com.jumptool.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jumptool.ui.theme.ElectricLime
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.OnPrimary
import com.jumptool.ui.theme.SurfaceContainerLowest

/**
 * Brutalist 偏移阴影按钮
 * 柠檬绿底黑字，4px 实心偏移阴影，按下位移
 */
@Composable
fun BrutalistButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    backgroundColor: Color = ElectricLime,
    contentColor: Color = OnPrimary,
    shadowColor: Color = SurfaceContainerLowest,
    shadowOffset: Dp = 4.dp,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val offsetX by animateDpAsState(if (pressed) shadowOffset else 0.dp, label = "ox")
    val offsetY by animateDpAsState(if (pressed) shadowOffset else 0.dp, label = "oy")
    val density = LocalDensity.current
    val shadowPx = with(density) { shadowOffset.toPx() }
    val cornerPx = with(density) { 4.dp.toPx() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .padding(end = shadowOffset, bottom = shadowOffset)
            .drawBehind {
                // 实心偏移阴影
                drawRoundRect(
                    color = shadowColor,
                    topLeft = Offset(shadowPx, shadowPx),
                    size = size,
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
            }
            .offset { IntOffset(offsetX.roundToPx(), offsetY.roundToPx()) }
            .background(
                if (enabled) backgroundColor else backgroundColor.copy(alpha = 0.4f),
                RoundedCornerShape(4.dp),
            )
            .border(1.dp, shadowColor, RoundedCornerShape(4.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 28.dp, vertical = 16.dp),
    ) {
        Text(
            text = text.uppercase(),
            color = contentColor,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            letterSpacing = 1.sp,
        )
    }
}
