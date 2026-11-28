package com.jumptool.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jumptool.BuildConfig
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

data class UserSettings(
    val useFrontCamera: Boolean = true,
    val ttsEnabled: Boolean = true,
    val sensitivity: Float = 0.65f, // 0=迟钝 1=灵敏（默认偏灵敏，适配 100–300 次/分）
    val strictRopeCheck: Boolean = false, // 严格摇绳防作弊校验（默认关闭：温和防误计）
    val filterDoubleBounce: Boolean = true, // 垫步过滤：跳2次、绳1次算1次（默认开启）
    val bodyWeightKg: Float = 60f,
    val onboardingDone: Boolean = false,
)

@Composable
fun SettingsScreen(
    settings: UserSettings,
    onChange: (UserSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.container),
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            "设置",
            color = ElectricLime,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 2.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            "个人设置",
            color = OnSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
        )

        Spacer(modifier = Modifier.height(28.dp))

        SettingCard {
            ToggleRow(
                title = "前置摄像头",
                subtitle = "关闭则使用后置",
                checked = settings.useFrontCamera,
                onCheckedChange = { onChange(settings.copy(useFrontCamera = it)) },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            ToggleRow(
                title = "语音播报",
                subtitle = "倒计时、30/50/60秒及 100/150/170/180 个提醒",
                checked = settings.ttsEnabled,
                onCheckedChange = { onChange(settings.copy(ttsEnabled = it)) },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            ToggleRow(
                title = "垫步过滤",
                subtitle = "识别一摇两跳垫步，跳2次绳1次算1次",
                checked = settings.filterDoubleBounce,
                onCheckedChange = { onChange(settings.copy(filterDoubleBounce = it)) },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            ToggleRow(
                title = "摇绳防作弊校验",
                subtitle = "开启后需手腕协同摇绳才计数（类似体测模式）",
                checked = settings.strictRopeCheck,
                onCheckedChange = { onChange(settings.copy(strictRopeCheck = it)) },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            Column {
                Text(
                    "灵敏度",
                    color = OnSurface,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
                Text(
                    "低 = 过滤小晃 · 高 = 更易计数（快跳可调高）",
                    color = OnSurfaceVariant,
                    fontFamily = FontHanken,
                    fontSize = 12.sp,
                )
                Slider(
                    value = settings.sensitivity,
                    onValueChange = { onChange(settings.copy(sensitivity = it)) },
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricLime,
                        activeTrackColor = ElectricLime,
                        inactiveTrackColor = SurfaceContainerHigh,
                    ),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "体重",
                        color = OnSurface,
                        fontFamily = FontSpaceGrotesk,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${settings.bodyWeightKg.toInt()} kg",
                        color = ElectricLime,
                        fontFamily = FontAnybody,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                }
                Text(
                    "用于估算卡路里（非医疗级）",
                    color = OnSurfaceVariant,
                    fontFamily = FontHanken,
                    fontSize = 12.sp,
                )
                Slider(
                    value = settings.bodyWeightKg,
                    onValueChange = { onChange(settings.copy(bodyWeightKg = it)) },
                    valueRange = 30f..120f,
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricLime,
                        activeTrackColor = ElectricLime,
                        inactiveTrackColor = SurfaceContainerHigh,
                    ),
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
        Text(
            "zz跳绳 · zzjump v${BuildConfig.VERSION_NAME}",
            color = OnSurfaceVariant,
            fontFamily = FontSpaceGrotesk,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 100.dp),
        )
    }
}

@Composable
private fun SettingCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainer)
            .padding(16.dp),
    ) {
        content()
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = OnSurface, fontFamily = FontSpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, color = OnSurfaceVariant, fontFamily = FontHanken, fontSize = 12.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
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
