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
import com.jumptool.ui.i18n.LocalAppStrings
import com.jumptool.ui.theme.FontAnybody
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.LocalFlowColors
import com.jumptool.ui.theme.Spacing
import com.jumptool.ui.workout.formatDuration

/**
 * 结果页 SESSION COMPLETE（自适应浅/深色）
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
    val s = LocalAppStrings.current
    val c = LocalFlowColors.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .padding(horizontal = Spacing.container),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(48.dp))

        Text(
            text = s.sessionComplete,
            color = c.accentText,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 2.sp,
        )
        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = jumpCount.toString(),
            color = c.onSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 96.sp,
            letterSpacing = (-3).sp,
            lineHeight = 96.sp,
        )
        Text(
            text = s.jumpsUnit,
            color = c.onSurfaceVariant,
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
                label = s.duration,
                value = formatDuration(durationMs),
                modifier = Modifier.weight(1f),
            )
            StatCard(
                label = s.calories,
                value = calories.toString(),
                unit = s.kcalUnit,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        StatCard(
            label = s.avgSpeed,
            value = avgSpeed.toString(),
            unit = s.perMinUnit,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.weight(1f))

        BrutalistButton(
            text = s.saveWorkout,
            onClick = onSave,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(12.dp))
        BrutalistButton(
            text = s.done,
            onClick = onDone,
            backgroundColor = c.surfaceContainerHigh,
            contentColor = c.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp),
        )
    }
}
