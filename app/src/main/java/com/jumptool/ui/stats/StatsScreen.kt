package com.jumptool.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jumptool.ui.components.StatCard
import com.jumptool.ui.theme.Background
import com.jumptool.ui.theme.ElectricLime
import com.jumptool.ui.theme.FontAnybody
import com.jumptool.ui.theme.FontHanken
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.OnSurface
import com.jumptool.ui.theme.OnSurfaceVariant
import com.jumptool.ui.theme.Spacing

/**
 * Stats 简版：总跳数 / 平均速度 / 最长一次
 */
@Composable
fun StatsScreen(
    totalJumps: Int,
    sessionCount: Int,
    bestSessionJumps: Int,
    avgJumpsPerSession: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
            .padding(horizontal = Spacing.container),
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            "统计",
            color = ElectricLime,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 2.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            "数据概览",
            color = OnSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            "训练数据总览",
            color = OnSurfaceVariant,
            fontFamily = FontHanken,
            fontSize = 14.sp,
        )

        Spacer(modifier = Modifier.height(28.dp))
        StatCard(label = "总跳数", value = totalJumps.toString())
        Spacer(modifier = Modifier.height(12.dp))
        StatCard(label = "训练次数", value = sessionCount.toString())
        Spacer(modifier = Modifier.height(12.dp))
        StatCard(label = "单次最高", value = bestSessionJumps.toString(), unit = "次")
        Spacer(modifier = Modifier.height(12.dp))
        StatCard(label = "平均每次", value = avgJumpsPerSession.toString(), unit = "次")
    }
}
