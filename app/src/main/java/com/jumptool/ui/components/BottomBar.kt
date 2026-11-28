package com.jumptool.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jumptool.ui.i18n.AppStrings
import com.jumptool.ui.i18n.LocalAppStrings
import com.jumptool.ui.theme.FontSpaceGrotesk
import com.jumptool.ui.theme.LocalFlowColors

enum class BottomTab(val icon: ImageVector) {
    Workout(Icons.Filled.FitnessCenter),
    History(Icons.Filled.History),
    Stats(Icons.Filled.BarChart),
    Profile(Icons.Filled.Person),
    ;

    fun label(s: AppStrings): String = when (this) {
        Workout -> s.navWorkout
        History -> s.navHistory
        Stats -> s.navStats
        Profile -> s.navSettings
    }
}

/**
 * 底部导航：选中项柠檬绿胶囊底（自适应浅/深色）
 */
@Composable
fun FlowBottomBar(
    selected: BottomTab,
    onSelect: (BottomTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val c = LocalFlowColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(c.surfaceContainerLow)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val title = tab.label(s)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelect(tab) }
                    .padding(vertical = 4.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .background(
                            if (isSelected) c.accentFill else androidx.compose.ui.graphics.Color.Transparent,
                            RoundedCornerShape(50),
                        )
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = title,
                        tint = if (isSelected) c.onAccentFill else c.onSurfaceMuted,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = title,
                    color = if (isSelected) c.accentText else c.onSurfaceMuted,
                    fontFamily = FontSpaceGrotesk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp,
                )
            }
        }
    }
}
