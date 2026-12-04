package com.jumptool.ui.workout

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jumptool.pose.FramingStatus
import com.jumptool.ui.i18n.AppStrings
import com.jumptool.ui.i18n.LocalAppStrings
import com.jumptool.ui.theme.Background
import com.jumptool.ui.theme.ElectricLime
import com.jumptool.ui.theme.FontAnybody
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.OnPrimary
import com.jumptool.ui.theme.OnSurface
import com.jumptool.ui.theme.OnSurfaceVariant

/** 训练阶段 */
enum class WorkoutPhase { Idle, Countdown, Running }

/** 计时/计数模式 */
enum class WorkoutMode {
    OneMinute,
    FixedCount,
    Free,
    ;

    fun label(s: AppStrings): String = when (this) {
        OneMinute -> s.modeOneMinute
        FixedCount -> s.modeFixedCount
        Free -> s.modeFree
    }
}

const val ONE_MINUTE_MS: Long = 60_000L
private val TARGET_PRESETS = listOf(50, 100, 150, 180, 200, 300)

/**
 * 实时计数页 —— 近全屏摄像头，计数/控制半透明叠加在视频上。
 * cameraSlot 由上层注入 CameraX PreviewView（铺满全屏）。
 */
@Composable
fun WorkoutScreen(
    phase: WorkoutPhase,
    mode: WorkoutMode,
    targetCount: Int,
    jumpCount: Int,
    durationMs: Long,
    jumpsPerMin: Int,
    countdownValue: Int,
    fullBodyInFrame: Boolean,
    onSelectMode: (WorkoutMode) -> Unit,
    onTargetCountChange: (Int) -> Unit,
    onStart: () -> Unit,
    onTogglePause: () -> Unit,
    onReset: () -> Unit,
    onStop: () -> Unit,
    onSwitchCamera: () -> Unit,
    modifier: Modifier = Modifier,
    cameraGranted: Boolean = true,
    cameraError: Boolean = false,
    framingStatus: FramingStatus = if (fullBodyInFrame) FramingStatus.READY else FramingStatus.NO_PERSON,
    onRequestCamera: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onRetryCamera: () -> Unit = {},
    isRunningActive: Boolean = true,
    cameraSlot: @Composable () -> Unit = {},
) {
    val s = LocalAppStrings.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Background),
    ) {
        // 1) 摄像头铺满全屏
        cameraSlot()

        // 1.5) 准备阶段站位参考框（仅已获相机权限且相机正常时显示）
        if (phase == WorkoutPhase.Idle && cameraGranted && !cameraError) {
            StandingGuideFrame(
                ready = fullBodyInFrame,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 2) 顶部：状态 + 摄像头切换（半透明）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                text = when (phase) {
                    WorkoutPhase.Running -> if (isRunningActive) s.statusCounting else s.statusPaused
                    WorkoutPhase.Countdown -> s.statusCountdown
                    WorkoutPhase.Idle -> if (fullBodyInFrame) s.statusBodyReady else s.statusFraming
                },
                dotColor = if ((phase == WorkoutPhase.Running && isRunningActive) || fullBodyInFrame) {
                    ElectricLime
                } else {
                    OnSurfaceVariant
                },
            )
            GlassIconButton(Icons.Filled.Cached, s.switchCameraDesc, onSwitchCamera)
        }

        // 3) 顶部计数 + 指标（半透明深底，保证视频上可读）
        if (phase != WorkoutPhase.Countdown) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 56.dp),
            ) {
                OverlayJumpCounter(count = jumpCount)
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (mode) {
                        WorkoutMode.OneMinute -> {
                            val remainingMs = (ONE_MINUTE_MS - durationMs).coerceAtLeast(0L)
                            val isFinalTenSec = phase == WorkoutPhase.Running && remainingMs in 1L..10_000L
                            MetricPill(
                                label = s.metricLeft,
                                value = formatCountdown(remainingMs),
                                valueColor = if (isFinalTenSec) Color(0xFFFF6B4A) else ElectricLime,
                            )
                            MetricPill(s.metricPace, s.formatPace(jumpsPerMin))
                        }
                        WorkoutMode.FixedCount -> {
                            val remaining = (targetCount - jumpCount).coerceAtLeast(0)
                            val isFinalTen = phase == WorkoutPhase.Running && remaining in 1..10
                            MetricPill(
                                label = s.metricLeft,
                                value = s.formatRemainingReps(remaining),
                                valueColor = if (isFinalTen) Color(0xFFFF6B4A) else ElectricLime,
                            )
                            MetricPill(s.metricTime, formatDuration(durationMs))
                            MetricPill(s.metricPace, s.formatPace(jumpsPerMin))
                        }
                        WorkoutMode.Free -> {
                            MetricPill(s.metricTime, formatDuration(durationMs))
                            MetricPill(s.metricPace, s.formatPace(jumpsPerMin))
                        }
                    }
                }
            }
        }

        // 4) 倒计时大数字（3/2/1）居中
        if (phase == WorkoutPhase.Countdown) {
            CountdownOverlay(value = countdownValue, goText = s.countdownGo)
        }

        // 5) 未授权相机时展示引导授权卡；已授权但未全身入镜时展示站位提示
        if (!cameraGranted) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .background(Color(0xDD0C0F0F), RoundedCornerShape(14.dp))
                    .border(1.dp, ElectricLime.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                Text(
                    text = s.cameraPermDeniedHint,
                    color = OnSurface,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                )
                GlassButton(
                    text = s.cameraPermRequestBtn,
                    enabled = true,
                    onClick = onRequestCamera,
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0x66222626), RoundedCornerShape(10.dp))
                        .border(1.dp, OnSurfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenSettings)
                        .padding(vertical = 10.dp),
                ) {
                    Text(
                        text = s.openSystemSettings,
                        color = OnSurface,
                        fontFamily = FontSpaceGrotesk,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                }
            }
        } else if (cameraError) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .background(Color(0xDD0C0F0F), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0xFFE53935).copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                Text(
                    text = s.cameraBindErrorHint,
                    color = OnSurface,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                )
                GlassButton(
                    text = s.cameraRetryBtn,
                    enabled = true,
                    onClick = onRetryCamera,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (phase == WorkoutPhase.Idle && !fullBodyInFrame) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .background(Color(0xCC0C0F0F), RoundedCornerShape(12.dp))
                    .border(1.dp, ElectricLime.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 24.dp, vertical = 18.dp),
            ) {
                Text(
                    text = s.framingHint(framingStatus),
                    color = OnSurface,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // 6) 底部控制条（半透明）
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (phase) {
                WorkoutPhase.Idle -> {
                    ModeSelector(
                        selected = mode,
                        onSelect = onSelectMode,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (mode == WorkoutMode.FixedCount) {
                        Spacer(modifier = Modifier.height(10.dp))
                        TargetCountSelector(
                            targetCount = targetCount,
                            onChange = onTargetCountChange,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    val startLabel = when (mode) {
                        WorkoutMode.OneMinute -> s.startOneMinute
                        WorkoutMode.FixedCount -> s.formatStartFixed(targetCount)
                        WorkoutMode.Free -> s.startFree
                    }
                    GlassButton(
                        text = startLabel,
                        enabled = fullBodyInFrame,
                        onClick = onStart,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                WorkoutPhase.Countdown -> {
                    Spacer(modifier = Modifier.height(4.dp))
                }
                WorkoutPhase.Running -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassIconButton(
                            if (isRunningActive) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            if (isRunningActive) s.pauseDesc else s.resumeDesc,
                            onTogglePause,
                            large = true,
                        )
                        GlassIconButton(Icons.Filled.Refresh, s.resetDesc, onReset, large = true)
                        GlassButton(
                            text = s.stopButton,
                            enabled = true,
                            onClick = onStop,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** 视频上的大计数：深色半透明底确保可读 + 脉冲 */
@Composable
private fun OverlayJumpCounter(count: Int) {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(count) {
        if (count > 0) {
            scale.snapTo(1.12f)
            scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 400f))
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .background(Color(0x88000000), RoundedCornerShape(20.dp))
            .padding(horizontal = 28.dp, vertical = 6.dp),
    ) {
        Text(
            text = count.toString(),
            color = if (count > 0) ElectricLime else OnSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 96.sp,
            letterSpacing = (-3).sp,
            lineHeight = 100.sp,
            modifier = Modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        )
    }
}

@Composable
private fun CountdownOverlay(value: Int, goText: String) {
    val scale = remember { Animatable(0.6f) }
    LaunchedEffect(value) {
        scale.snapTo(0.6f)
        scale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 300f))
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(160.dp)
                .background(Color(0xAA0C0F0F), CircleShape)
                .border(3.dp, ElectricLime, CircleShape),
        ) {
            Text(
                text = if (value > 0) value.toString() else goText,
                color = ElectricLime,
                fontFamily = FontAnybody,
                fontWeight = FontWeight.ExtraBold,
                fontSize = if (value > 0) 96.sp else 40.sp,
                modifier = Modifier.graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                },
            )
        }
    }
}

@Composable
private fun StatusPill(text: String, dotColor: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .background(Color(0x99000000), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(dotColor, CircleShape),
        )
        Text(
            text = text,
            color = OnSurface,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.2.sp,
        )
    }
}

@Composable
private fun MetricPill(
    label: String,
    value: String,
    valueColor: Color = OnSurface,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .background(Color(0x88000000), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            label,
            color = OnSurfaceVariant,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 1.sp,
        )
        Text(
            value,
            color = valueColor,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun ModeSelector(
    selected: WorkoutMode,
    onSelect: (WorkoutMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    Row(
        modifier = modifier
            .background(Color(0x99000000), RoundedCornerShape(12.dp))
            .border(1.dp, OnSurfaceVariant.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        WorkoutMode.entries.forEach { item ->
            val active = item == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .background(
                        if (active) ElectricLime.copy(alpha = 0.92f) else Color.Transparent,
                        RoundedCornerShape(9.dp),
                    )
                    .clickable { onSelect(item) }
                    .padding(vertical = 10.dp),
            ) {
                Text(
                    text = item.label(s),
                    color = if (active) OnPrimary else OnSurface,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun TargetCountSelector(
    targetCount: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    Column(
        modifier = modifier
            .background(Color(0x99000000), RoundedCornerShape(12.dp))
            .border(1.dp, OnSurfaceVariant.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 快捷目标档位
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TARGET_PRESETS.forEach { preset ->
                val active = targetCount == preset
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (active) ElectricLime.copy(alpha = 0.92f) else Color(0x55222626),
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { onChange(preset) }
                        .padding(vertical = 7.dp),
                ) {
                    Text(
                        text = preset.toString(),
                        color = if (active) OnPrimary else OnSurface,
                        fontFamily = FontSpaceGrotesk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        // 微调（-10 / 当前目标 / +10）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StepChip(
                text = "-10",
                enabled = targetCount > 10,
                onClick = { onChange((targetCount - 10).coerceIn(10, 990)) },
            )
            Text(
                text = s.formatTargetLabel(targetCount),
                color = ElectricLime,
                fontFamily = FontSpaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
            StepChip(
                text = "+10",
                enabled = targetCount < 990,
                onClick = { onChange((targetCount + 10).coerceIn(10, 990)) },
            )
        }
    }
}

@Composable
private fun StepChip(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .background(Color(0x66222626), RoundedCornerShape(8.dp))
            .border(1.dp, OnSurfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            color = if (enabled) OnSurface else OnSurfaceVariant.copy(alpha = 0.5f),
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
    }
}

/** 半透明玻璃质感主按钮 */
@Composable
private fun GlassButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (enabled) ElectricLime.copy(alpha = 0.92f) else Color(0x66000000)
    val fg = if (enabled) OnPrimary else OnSurfaceVariant
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(bg, RoundedCornerShape(12.dp))
            .border(
                1.dp,
                if (enabled) Color.Transparent else OnSurfaceVariant.copy(alpha = 0.4f),
                RoundedCornerShape(12.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 16.dp),
    ) {
        Text(
            text = text,
            color = fg,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            letterSpacing = 1.sp,
        )
    }
}

@Composable
private fun GlassIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit,
    large: Boolean = false,
) {
    val d = if (large) 52.dp else 40.dp
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(d)
            .background(Color(0x99000000), CircleShape),
    ) {
        Icon(
            icon,
            contentDescription = desc,
            tint = ElectricLime,
            modifier = Modifier.size(if (large) 26.dp else 20.dp),
        )
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%02d:%02d".format(m, s)
}

fun formatCountdown(remainingMs: Long): String {
    val ceilSec = ((remainingMs + 999L) / 1000L).coerceIn(0L, 60L)
    val m = ceilSec / 60
    val s = ceilSec % 60
    return "%02d:%02d".format(m, s)
}

/** 站位引导四角框：未就绪显示半透明白，全身就绪亮荧光绿 */
@Composable
private fun StandingGuideFrame(
    ready: Boolean,
    modifier: Modifier = Modifier,
) {
    val color = if (ready) ElectricLime.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.45f)
    Canvas(modifier = modifier) {
        val left = size.width * 0.14f
        val right = size.width * 0.86f
        val top = size.height * 0.15f
        val bottom = size.height * 0.84f
        val corner = 26.dp.toPx()
        val stroke = 3.dp.toPx()

        // 左上
        drawLine(color, Offset(left, top), Offset(left + corner, top), stroke, StrokeCap.Round)
        drawLine(color, Offset(left, top), Offset(left, top + corner), stroke, StrokeCap.Round)
        // 右上
        drawLine(color, Offset(right, top), Offset(right - corner, top), stroke, StrokeCap.Round)
        drawLine(color, Offset(right, top), Offset(right, top + corner), stroke, StrokeCap.Round)
        // 左下
        drawLine(color, Offset(left, bottom), Offset(left + corner, bottom), stroke, StrokeCap.Round)
        drawLine(color, Offset(left, bottom), Offset(left, bottom - corner), stroke, StrokeCap.Round)
        // 右下
        drawLine(color, Offset(right, bottom), Offset(right - corner, bottom), stroke, StrokeCap.Round)
        drawLine(color, Offset(right, bottom), Offset(right, bottom - corner), stroke, StrokeCap.Round)
    }
}
