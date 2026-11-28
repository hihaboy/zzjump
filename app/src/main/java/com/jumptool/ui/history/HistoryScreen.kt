package com.jumptool.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jumptool.data.SessionEntity
import com.jumptool.ui.components.StatCard
import com.jumptool.ui.theme.Background
import com.jumptool.ui.theme.ElectricLime
import com.jumptool.ui.theme.FontAnybody
import com.jumptool.ui.theme.FontHanken
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.OnSurface
import com.jumptool.ui.theme.OnSurfaceVariant
import com.jumptool.ui.theme.Spacing
import com.jumptool.ui.theme.SurfaceContainer
import com.jumptool.ui.theme.SurfaceContainerHigh
import com.jumptool.ui.workout.formatDuration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * History 进度页 —— 对应设计稿 _2
 */
@Composable
fun HistoryScreen(
    sessions: List<SessionEntity>,
    totalJumps: Int,
    totalDurationMs: Long,
    last7Days: List<Pair<String, Int>>, // 标签 + 跳数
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
            text = "历史",
            color = ElectricLime,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 2.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "训练进度",
            color = OnSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
        )

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatCard(
                label = "总跳数",
                value = totalJumps.toString(),
                modifier = Modifier.weight(1f),
            )
            StatCard(
                label = "总时长",
                value = formatDuration(totalDurationMs),
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "近 7 天",
            color = OnSurfaceVariant,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.2.sp,
        )
        Spacer(modifier = Modifier.height(12.dp))
        WeekBarChart(
            data = last7Days,
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceContainer)
                .padding(12.dp),
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "最近训练",
            color = OnSurfaceVariant,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.2.sp,
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (sessions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(SurfaceContainer)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "暂无记录，开始你的第一次跳绳吧",
                    color = OnSurfaceVariant,
                    fontFamily = FontHanken,
                    fontSize = 14.sp,
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(sessions, key = { it.id }) { session ->
                    SessionRow(session)
                }
                item { Spacer(modifier = Modifier.height(80.dp)) }
            }
        }
    }
}

@Composable
private fun SessionRow(session: SessionEntity) {
    val dateFmt = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault())
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainer)
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                dateFmt.format(Date(session.startedAt)),
                color = OnSurfaceVariant,
                fontFamily = FontSpaceGrotesk,
                fontSize = 12.sp,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "${session.jumpCount} 次",
                color = OnSurface,
                fontFamily = FontAnybody,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                formatDuration(session.durationMs),
                color = ElectricLime,
                fontFamily = FontSpaceGrotesk,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            )
            Text(
                "${session.calories} 千卡",
                color = OnSurfaceVariant,
                fontFamily = FontHanken,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun WeekBarChart(
    data: List<Pair<String, Int>>,
    modifier: Modifier = Modifier,
) {
    val max = (data.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Bottom,
    ) {
        data.forEach { (label, value) ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .height(72.dp)
                        .width(18.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val frac = value.toFloat() / max
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(frac.coerceIn(0.05f, 1f))
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(if (value > 0) ElectricLime else SurfaceContainerHigh),
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    label,
                    color = OnSurfaceVariant,
                    fontFamily = FontSpaceGrotesk,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
