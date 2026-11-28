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
import com.jumptool.ui.i18n.LocalAppStrings
import com.jumptool.ui.theme.FontAnybody
import com.jumptool.ui.theme.FontHanken
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.LocalFlowColors
import com.jumptool.ui.theme.Spacing

/**
 * Stats 简版：总跳数 / 训练次数 / 单次最高 / 平均每次（自适应浅/深色）
 */
@Composable
fun StatsScreen(
    totalJumps: Int,
    sessionCount: Int,
    bestSessionJumps: Int,
    avgJumpsPerSession: Int,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val c = LocalFlowColors.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .padding(horizontal = Spacing.container),
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            s.statsTag,
            color = c.accentText,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 2.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            s.statsTitle,
            color = c.onSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            s.statsSubtitle,
            color = c.onSurfaceVariant,
            fontFamily = FontHanken,
            fontSize = 14.sp,
        )

        Spacer(modifier = Modifier.height(28.dp))
        StatCard(label = s.totalJumps, value = totalJumps.toString())
        Spacer(modifier = Modifier.height(12.dp))
        StatCard(label = s.sessionCount, value = sessionCount.toString())
        Spacer(modifier = Modifier.height(12.dp))
        StatCard(label = s.bestSession, value = bestSessionJumps.toString(), unit = s.jumpsUnit)
        Spacer(modifier = Modifier.height(12.dp))
        StatCard(label = s.avgPerSession, value = avgJumpsPerSession.toString(), unit = s.jumpsUnit)
    }
}
