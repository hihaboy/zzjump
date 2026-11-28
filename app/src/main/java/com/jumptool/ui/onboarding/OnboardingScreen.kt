package com.jumptool.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jumptool.ui.components.BrutalistButton
import com.jumptool.ui.theme.Background
import com.jumptool.ui.theme.ElectricLime
import com.jumptool.ui.theme.FontAnybody
import com.jumptool.ui.theme.FontHanken
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.OnPrimary
import com.jumptool.ui.theme.OnSurface
import com.jumptool.ui.theme.OnSurfaceVariant
import com.jumptool.ui.theme.Spacing
import com.jumptool.ui.theme.SurfaceContainer
import com.jumptool.ui.theme.SurfaceContainerHigh

/**
 * Get Ready 引导页 —— 对应设计稿 _4
 */
@Composable
fun OnboardingScreen(
    onReady: () -> Unit,
    cameraGranted: Boolean = false,
    onRequestCamera: () -> Unit = {},
    soundEnabled: Boolean = true,
    onSoundChange: (Boolean) -> Unit = {},
) {
    var localSound by remember(soundEnabled) { mutableStateOf(soundEnabled) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
            .padding(horizontal = Spacing.container),
    ) {
        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "跳绳计数",
            color = ElectricLime,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            letterSpacing = 3.sp,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "准备开始",
            color = OnSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.Bold,
            fontSize = 40.sp,
            letterSpacing = (-1).sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "摆好手机，站进画面确保全身入镜。系统校验通过后倒数 3 秒自动开始计数。",
            color = OnSurfaceVariant,
            fontFamily = FontHanken,
            fontSize = 16.sp,
            lineHeight = 24.sp,
        )

        Spacer(modifier = Modifier.height(36.dp))

        TipRow(Icons.Filled.Straighten, "拉开距离", "手机靠墙/支架，人退到全身入镜")
        Spacer(modifier = Modifier.height(12.dp))
        TipRow(Icons.Filled.Fullscreen, "全身入镜", "头、手、脚都在画面内才会开始")
        Spacer(modifier = Modifier.height(12.dp))
        TipRow(Icons.Filled.CameraAlt, "光线充足", "避免背光，保证轮廓清晰")

        Spacer(modifier = Modifier.height(32.dp))

        // 开关区
        SettingToggle(
            icon = Icons.Filled.CameraAlt,
            title = "相机权限",
            subtitle = if (cameraGranted) "已授权" else "需要授权才能检测",
            checked = cameraGranted,
            onCheckedChange = { if (!cameraGranted) onRequestCamera() },
        )
        Spacer(modifier = Modifier.height(12.dp))
        SettingToggle(
            icon = Icons.Filled.VolumeUp,
            title = "语音播报",
            subtitle = "每 10 次播报当前跳数",
            checked = localSound,
            onCheckedChange = {
                localSound = it
                onSoundChange(it)
            },
        )

        Spacer(modifier = Modifier.weight(1f))

        BrutalistButton(
            text = "我准备好了",
            onClick = onReady,
            enabled = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp),
        )
    }
}

@Composable
private fun TipRow(icon: ImageVector, title: String, subtitle: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainer)
            .padding(16.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .background(SurfaceContainerHigh, CircleShape),
        ) {
            Icon(icon, contentDescription = null, tint = ElectricLime, modifier = Modifier.size(22.dp))
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(title, color = OnSurface, fontFamily = FontSpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text(subtitle, color = OnSurfaceVariant, fontFamily = FontHanken, fontSize = 13.sp)
        }
    }
}

@Composable
private fun SettingToggle(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainer)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(icon, contentDescription = null, tint = ElectricLime, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, color = OnSurface, fontFamily = FontSpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(subtitle, color = OnSurfaceVariant, fontFamily = FontHanken, fontSize = 12.sp)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnPrimary,
                checkedTrackColor = ElectricLime,
                uncheckedThumbColor = OnSurfaceVariant,
                uncheckedTrackColor = SurfaceContainerHigh,
            ),
        )
    }
}
