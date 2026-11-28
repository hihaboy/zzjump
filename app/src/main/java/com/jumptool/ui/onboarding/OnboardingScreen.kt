package com.jumptool.ui.onboarding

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Straighten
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jumptool.ui.components.BrutalistButton
import com.jumptool.ui.i18n.AppLanguage
import com.jumptool.ui.i18n.LocalAppStrings
import com.jumptool.ui.theme.FontAnybody
import com.jumptool.ui.theme.FontHanken
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.LocalFlowColors
import com.jumptool.ui.theme.Spacing

/**
 * 首次安装引导页：支持选择语言（默认中文 / 可切换 English）、相机权限与语音播报（自适应浅/深色）
 */
@Composable
fun OnboardingScreen(
    onReady: () -> Unit,
    language: AppLanguage = AppLanguage.ZH,
    onLanguageChange: (AppLanguage) -> Unit = {},
    cameraGranted: Boolean = false,
    onRequestCamera: () -> Unit = {},
    soundEnabled: Boolean = true,
    onSoundChange: (Boolean) -> Unit = {},
) {
    val s = LocalAppStrings.current
    val c = LocalFlowColors.current
    var localSound by remember(soundEnabled) { mutableStateOf(soundEnabled) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.container),
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = s.brandName,
                color = c.accentText,
                fontFamily = FontSpaceGrotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                letterSpacing = 3.sp,
            )
            LanguagePillToggle(
                selected = language,
                onSelect = onLanguageChange,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = s.onboardingTitle,
            color = c.onSurface,
            fontFamily = FontAnybody,
            fontWeight = FontWeight.Bold,
            fontSize = 38.sp,
            letterSpacing = (-1).sp,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = s.onboardingDesc,
            color = c.onSurfaceVariant,
            fontFamily = FontHanken,
            fontSize = 15.sp,
            lineHeight = 22.sp,
        )

        Spacer(modifier = Modifier.height(24.dp))

        LanguageCard(
            selected = language,
            onSelect = onLanguageChange,
        )

        Spacer(modifier = Modifier.height(16.dp))

        TipRow(Icons.Filled.Straighten, s.tipDistanceTitle, s.tipDistanceDesc)
        Spacer(modifier = Modifier.height(10.dp))
        TipRow(Icons.Filled.Fullscreen, s.tipFullBodyTitle, s.tipFullBodyDesc)
        Spacer(modifier = Modifier.height(10.dp))
        TipRow(Icons.Filled.CameraAlt, s.tipLightTitle, s.tipLightDesc)

        Spacer(modifier = Modifier.height(18.dp))

        SettingToggle(
            icon = Icons.Filled.CameraAlt,
            title = s.cameraPermTitle,
            subtitle = if (cameraGranted) s.cameraGranted else s.cameraNeedGrant,
            checked = cameraGranted,
            onCheckedChange = { if (!cameraGranted) onRequestCamera() },
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingToggle(
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            title = s.voiceTitle,
            subtitle = s.voiceSub,
            checked = localSound,
            onCheckedChange = {
                localSound = it
                onSoundChange(it)
            },
        )

        Spacer(modifier = Modifier.height(28.dp))

        BrutalistButton(
            text = s.imReady,
            onClick = onReady,
            enabled = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 28.dp),
        )
    }
}

@Composable
private fun LanguagePillToggle(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
) {
    val c = LocalFlowColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(c.surfaceContainer)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(AppLanguage.ZH to "中文", AppLanguage.EN to "EN").forEach { (lang, label) ->
            val active = selected == lang
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (active) c.accentFill else Color.Transparent)
                    .clickable { onSelect(lang) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Text(
                    text = label,
                    color = if (active) c.onAccentFill else c.onSurfaceVariant,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun LanguageCard(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
) {
    val s = LocalAppStrings.current
    val c = LocalFlowColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(c.surfaceContainer)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Language, contentDescription = null, tint = c.accentText, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = s.languageTitle,
                color = c.onSurface,
                fontFamily = FontSpaceGrotesk,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(AppLanguage.ZH to s.langZh, AppLanguage.EN to s.langEn).forEach { (lang, label) ->
                val active = selected == lang
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) c.accentFill else c.surfaceContainerHigh)
                        .clickable { onSelect(lang) }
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

@Composable
private fun TipRow(icon: ImageVector, title: String, subtitle: String) {
    val c = LocalFlowColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(c.surfaceContainer)
            .padding(14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .background(c.surfaceContainerHigh, CircleShape),
        ) {
            Icon(icon, contentDescription = null, tint = c.accentText, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(title, color = c.onSurface, fontFamily = FontSpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, color = c.onSurfaceVariant, fontFamily = FontHanken, fontSize = 12.sp)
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
    val c = LocalFlowColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(c.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(icon, contentDescription = null, tint = c.accentText, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(title, color = c.onSurface, fontFamily = FontSpaceGrotesk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(subtitle, color = c.onSurfaceVariant, fontFamily = FontHanken, fontSize = 12.sp)
            }
        }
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
