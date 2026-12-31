package app.campus.lifehub.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.campus.lifehub.ui.glass.GlassHapticType
import app.campus.lifehub.ui.glass.bounceClick
import app.campus.lifehub.ui.theme.LifeHubDesign

enum class HubTab(
  val label: String,
  val icon: ImageVector
) {
  DIRECT("直达", Icons.Rounded.Bolt),
  TOOLBOX("工具箱", Icons.Rounded.Handyman),
  GUARD_SETTINGS("护航与设置", Icons.Rounded.Shield)
}

/**
 * 悬浮三栏微磨砂导航胶囊：
 * - 极克制单强调色选中态 + 0.8dp 细边框 + 160ms 状态过渡；
 * - 支持在「工具箱」展示进行中计时绿点，在「护航与设置」展示更新/护航提醒点。
 */
@Composable
fun FloatingTabBar(
  selectedTab: HubTab,
  onSelectTab: (HubTab) -> Unit,
  hasActiveTimer: Boolean,
  hasSettingsBadge: Boolean,
  modifier: Modifier = Modifier
) {
  val colors = LifeHubDesign.colors
  val shellShape = RoundedCornerShape(999.dp)

  Box(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 18.dp, vertical = 10.dp),
    contentAlignment = Alignment.Center
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .shadow(
          elevation = if (colors.isDark) 10.dp else 6.dp,
          shape = shellShape,
          ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.42f else 0.08f),
          spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.42f else 0.08f)
        )
        .clip(shellShape)
        .background(colors.navSurface, shellShape)
        .border(BorderStroke(0.8.dp, colors.borderStrong.copy(alpha = if (colors.isDark) 0.8f else 0.6f)), shellShape)
        .padding(5.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      HubTab.entries.forEach { tab ->
        val selected = tab == selectedTab
        val bg by animateColorAsState(
          targetValue = if (selected) colors.navIndicator else Color.Transparent,
          animationSpec = tween(durationMillis = 160),
          label = "tabBg"
        )
        val fg by animateColorAsState(
          targetValue = if (selected) colors.accent else colors.textSecondary,
          animationSpec = tween(durationMillis = 160),
          label = "tabFg"
        )
        val showDot = when (tab) {
          HubTab.TOOLBOX -> hasActiveTimer
          HubTab.GUARD_SETTINGS -> hasSettingsBadge
          HubTab.DIRECT -> false
        }
        val dotColor = when (tab) {
          HubTab.TOOLBOX -> colors.success
          HubTab.GUARD_SETTINGS -> colors.warning
          HubTab.DIRECT -> Color.Transparent
        }

        Row(
          modifier = Modifier
            .weight(1f)
            .height(46.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .bounceClick(haptic = GlassHapticType.TICK) { onSelectTab(tab) }
            .padding(horizontal = 8.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Box(contentAlignment = Alignment.TopEnd) {
            Icon(
              imageVector = tab.icon,
              contentDescription = tab.label,
              tint = fg,
              modifier = Modifier.size(19.dp)
            )
            if (showDot) {
              Box(
                modifier = Modifier
                  .offset(x = 3.dp, y = (-2).dp)
                  .size(6.dp)
                  .clip(CircleShape)
                  .background(dotColor)
              )
            }
          }
          Text(
            text = tab.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            modifier = Modifier.padding(start = 6.dp)
          )
        }
      }
    }
  }
}
