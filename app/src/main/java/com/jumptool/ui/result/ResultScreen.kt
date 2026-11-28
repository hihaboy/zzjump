package com.jumptool.ui.result

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jumptool.ui.components.BrutalistButton
import com.jumptool.ui.components.StatCard
import com.jumptool.ui.theme.Background
import com.jumptool.ui.theme.ElectricLime
import com.jumptool.ui.theme.FontAnybody
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.OnSurface
import com.jumptool.ui.theme.OnSurfaceVariant
import com.jumptool.ui.theme.Spacing
import com.jumptool.ui.workout.formatDuration

/**
 * 结果页 SESSION COMPLETE —— 对应设计稿 _1
 */
@Composable
fun ResultScreen(
    jumpCount: Int,
    durationMs: Long,
    calories: Int,
    avgSpeed: Int,
    onSave: () -> Unit,
    onDone: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
            .padding(horizontal = Spacing.container),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(48.dp))

        Text(
            text = "训练完成",
            color = ElectricLime,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 2.sp,
        )
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = jumpCount.toString(),
            color = OnSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 96.sp,
            letterSpacing = (-3).sp,
            lineHeight = 96.sp,
        )
        Text(
            text = "次",
            color = OnSurfaceVariant,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            letterSpacing = 3.sp,
        )

        Spacer(modifier = Modifier.height(40.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatCard(
                label = "时长",
                value = formatDuration(durationMs),
                modifier = Modifier.weight(1f),
            )
            StatCard(
                label = "卡路里",
                value = calories.toString(),
                unit = "千卡",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        StatCard(
            label = "平均速度",
            value = avgSpeed.toString(),
            unit = "次/分",
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.weight(1f))

        BrutalistButton(
            text = "保存训练",
            onClick = onSave,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(12.dp))
        BrutalistButton(
            text = "完成",
            onClick = onDone,
            backgroundColor = OnSurfaceVariant,
            contentColor = Background,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp),
        )
    }
}
