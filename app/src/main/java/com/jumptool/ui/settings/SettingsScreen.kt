package com.jumptool.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.jumptool.ui.i18n.AppLanguage
import com.jumptool.ui.i18n.LocalAppStrings
import com.jumptool.ui.theme.AppThemeMode
import com.jumptool.ui.theme.FontAnybody
import com.jumptool.ui.theme.FontHanken
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.LocalFlowColors
import com.jumptool.ui.theme.Spacing

data class UserSettings(
    val language: AppLanguage = AppLanguage.ZH,
    val themeMode: AppThemeMode = AppThemeMode.System,
    val useFrontCamera: Boolean = true,
    val ttsEnabled: Boolean = true,
    val sensitivity: Float = 0.65f,
    val strictRopeCheck: Boolean = false,
    val filterDoubleBounce: Boolean = true,
    val bodyWeightKg: Float = 60f,
    val onboardingDone: Boolean = false,
)

@Composable
fun SettingsScreen(
    settings: UserSettings,
    onChange: (UserSettings) -> Unit,
    updateStatusText: String? = null,
    isCheckingUpdate: Boolean = false,
    onCheckUpdate: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val c = LocalFlowColors.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.container),
    ) {
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            s.settingsTag,
            color = c.accentText,
            fontFamily = FontSpaceGrotesk,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            letterSpacing = 2.sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            s.settingsTitle,
            color = c.onSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.Bold,
            fontSize = 32.sp,
        )

        Spacer(modifier = Modifier.height(28.dp))

        // 语言切换（中文 / English）
        SettingCard {
            Column {
                Text(
                    s.languageTitle,
                    color = c.onSurface,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
                Text(
                    s.languageSubtitle,
                    color = c.onSurfaceVariant,
                    fontFamily = FontHanken,
                    fontSize = 12.sp,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(AppLanguage.ZH to s.langZh, AppLanguage.EN to s.langEn).forEach { (lang, label) ->
                        val active = settings.language == lang
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) c.accentFill else c.surfaceContainerHigh)
                                .clickable { onChange(settings.copy(language = lang)) }
                                .padding(vertical = 10.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) c.onAccentFill else c.onSurface,
                                fontFamily = FontSpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 外观主题切换（跟随系统 / 白天 / 夜晚）
        SettingCard {
            Column {
                Text(
                    s.themeTitle,
                    color = c.onSurface,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
                Text(
                    s.themeSubtitle,
                    color = c.onSurfaceVariant,
                    fontFamily = FontHanken,
                    fontSize = 12.sp,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        AppThemeMode.System to s.themeSystem,
                        AppThemeMode.Light to s.themeLight,
                        AppThemeMode.Dark to s.themeDark,
                    ).forEach { (mode, label) ->
                        val active = settings.themeMode == mode
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) c.accentFill else c.surfaceContainerHigh)
                                .clickable { onChange(settings.copy(themeMode = mode)) }
                                .padding(vertical = 10.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) c.onAccentFill else c.onSurface,
                                fontFamily = FontSpaceGrotesk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            ToggleRow(
                title = s.frontCameraTitle,
                subtitle = s.frontCameraSub,
                checked = settings.useFrontCamera,
                onCheckedChange = { onChange(settings.copy(useFrontCamera = it)) },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            ToggleRow(
                title = s.voiceTitle,
                subtitle = s.voiceSub,
                checked = settings.ttsEnabled,
                onCheckedChange = { onChange(settings.copy(ttsEnabled = it)) },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            ToggleRow(
                title = s.doubleBounceTitle,
                subtitle = s.doubleBounceSub,
                checked = settings.filterDoubleBounce,
                onCheckedChange = { onChange(settings.copy(filterDoubleBounce = it)) },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            ToggleRow(
                title = s.strictRopeTitle,
                subtitle = s.strictRopeSub,
                checked = settings.strictRopeCheck,
                onCheckedChange = { onChange(settings.copy(strictRopeCheck = it)) },
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            Column {
                Text(
                    s.sensitivityTitle,
                    color = c.onSurface,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
                Text(
                    s.sensitivitySub,
                    color = c.onSurfaceVariant,
                    fontFamily = FontHanken,
                    fontSize = 12.sp,
                )
                Slider(
                    value = settings.sensitivity,
                    onValueChange = { onChange(settings.copy(sensitivity = it)) },
                    colors = SliderDefaults.colors(
                        thumbColor = c.accentFill,
                        activeTrackColor = c.accentText,
                        inactiveTrackColor = c.surfaceContainerHigh,
                    ),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        SettingCard {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.bodyWeightTitle,
                        color = c.onSurface,
                        fontFamily = FontSpaceGrotesk,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${settings.bodyWeightKg.toInt()} kg",
                        color = c.accentText,
                        fontFamily = FontAnybody,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                }
                Text(
                    s.bodyWeightSub,
                    color = c.onSurfaceVariant,
                    fontFamily = FontHanken,
                    fontSize = 12.sp,
                )
                Slider(
                    value = settings.bodyWeightKg,
                    onValueChange = { onChange(settings.copy(bodyWeightKg = it)) },
                    valueRange = 30f..120f,
                    colors = SliderDefaults.colors(
                        thumbColor = c.accentFill,
                        activeTrackColor = c.accentText,
                        inactiveTrackColor = c.surfaceContainerHigh,
                    ),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        // 在线检查更新
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(c.surfaceContainer)
                .clickable(enabled = !isCheckingUpdate, onClick = onCheckUpdate)
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        s.checkUpdateTitle,
                        color = c.onSurface,
                        fontFamily = FontSpaceGrotesk,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                    Text(
                        when {
                            isCheckingUpdate -> s.checkingUpdate
                            !updateStatusText.isNullOrBlank() -> updateStatusText
                            else -> s.checkUpdateIdleSub
                        },
                        color = if (!updateStatusText.isNullOrBlank() && !isCheckingUpdate) c.accentText else c.onSurfaceVariant,
                        fontFamily = FontHanken,
                        fontSize = 12.sp,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "v${BuildConfig.VERSION_NAME}",
                    color = c.accentText,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
        Text(
            "zz跳绳 · zzjump v${BuildConfig.VERSION_NAME}",
            color = c.onSurfaceVariant,
            fontFamily = FontSpaceGrotesk,
            fontSize = 11.sp,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 100.dp),
        )
    }
}

@Composable
private fun SettingCard(content: @Composable () -> Unit) {
    val c = LocalFlowColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(c.surfaceContainer)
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
    val c = LocalFlowColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = c.onSurface, fontFamily = FontSpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, color = c.onSurfaceVariant, fontFamily = FontHanken, fontSize = 12.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.onAccentFill,
                checkedTrackColor = c.accentFill,
                uncheckedThumbColor = c.onSurfaceVariant,
                uncheckedTrackColor = c.surfaceContainerHigh,
            ),
        )
    }
}
