package app.campus.lifehub.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.LocalLaundryService
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shower
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.campus.lifehub.model.ServiceCategory
import app.campus.lifehub.ui.glass.GlassHapticType
import app.campus.lifehub.ui.glass.bounceClick
import app.campus.lifehub.ui.theme.LifeHubDesign

/**
 * 统一极简主卡片：纯净表面 + 0.8dp 细边框 + 充足留白，杜绝嵌套卡片。
 */
@Composable
fun HubCard(
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 18.dp,
  backgroundColor: Color = LifeHubDesign.colors.card,
  borderColor: Color = LifeHubDesign.colors.border,
  contentPadding: PaddingValues = PaddingValues(16.dp),
  onClick: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit
) {
  val shape = RoundedCornerShape(cornerRadius)
  val clickableMod = if (onClick != null) {
    Modifier.bounceClick(haptic = GlassHapticType.TAP, onClick = onClick)
  } else {
    Modifier
  }

  Column(
    modifier = modifier
      .then(clickableMod)
      .clip(shape)
      .background(backgroundColor, shape)
      .border(BorderStroke(0.8.dp, borderColor), shape)
      .padding(contentPadding),
    content = content
  )
}

/**
 * 统一分区标题：留白清晰、主次分明，右侧可放轻量动作按钮。
 */
@Composable
fun HubSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  trailing: (@Composable () -> Unit)? = null
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = LifeHubDesign.colors.textPrimary
      )
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = LifeHubDesign.colors.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
    if (trailing != null) {
      Spacer(Modifier.width(12.dp))
      trailing()
    }
  }
}

/**
 * 极简状态微点 + 文字指示，用于表达「护航中 / 已装直开 / 待开启」等实时状态。
 */
@Composable
fun HubStatusLabel(
  text: String,
  dotColor: Color,
  modifier: Modifier = Modifier,
  textColor: Color = LifeHubDesign.colors.textSecondary
) {
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp)
  ) {
    Box(
      modifier = Modifier
        .size(6.dp)
        .clip(CircleShape)
        .background(dotColor)
    )
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = textColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

/**
 * 柔和轻量标签胶囊（用于版本号、更新徽章、次要分类标签）。
 */
@Composable
fun HubBadge(
  text: String,
  modifier: Modifier = Modifier,
  containerColor: Color = LifeHubDesign.colors.surfaceSubtle,
  contentColor: Color = LifeHubDesign.colors.textSecondary
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(999.dp),
    color = containerColor
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = contentColor,
      fontWeight = FontWeight.Medium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
    )
  }
}

/**
 * 统一的筛选/选择胶囊按钮。
 */
@Composable
fun HubFilterChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier
) {
  val colors = LifeHubDesign.colors
  val shape = RoundedCornerShape(999.dp)
  val bg = if (selected) colors.accent else colors.card
  val border = if (selected) colors.accent else colors.border
  val fg = if (selected) colors.accentOnSolid else colors.textSecondary

  Box(
    modifier = modifier
      .bounceClick(haptic = GlassHapticType.TICK, onClick = onClick)
      .clip(shape)
      .background(bg, shape)
      .border(BorderStroke(0.8.dp, border), shape)
      .padding(horizontal = 13.dp, vertical = 7.dp),
    contentAlignment = Alignment.Center
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      color = fg,
      maxLines = 1
    )
  }
}

/**
 * 统一的卡片内开关行。
 */
@Composable
fun HubToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  enabled: Boolean = true
) {
  val colors = LifeHubDesign.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(enabled = enabled) { onCheckedChange(!checked) }
      .padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = if (enabled) colors.textPrimary else colors.textTertiary
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary
      )
    }
    Switch(
      checked = checked,
      enabled = enabled,
      onCheckedChange = onCheckedChange
    )
  }
}

/**
 * 统一的设置列表跳转行。
 */
@Composable
fun HubActionRow(
  title: String,
  subtitle: String? = null,
  leadingIcon: ImageVector? = null,
  leadingTint: Color = LifeHubDesign.colors.accent,
  trailingText: String? = null,
  destructive: Boolean = false,
  onClick: () -> Unit
) {
  val colors = LifeHubDesign.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 10.dp, horizontal = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    if (leadingIcon != null) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(if (destructive) colors.dangerSoft else colors.surfaceSubtle),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = leadingIcon,
          contentDescription = null,
          tint = if (destructive) colors.danger else leadingTint,
          modifier = Modifier.size(18.dp)
        )
      }
    }
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = if (destructive) colors.danger else colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
    if (!trailingText.isNullOrBlank()) {
      Text(
        text = trailingText,
        style = MaterialTheme.typography.labelMedium,
        color = colors.textSecondary
      )
    }
    Icon(
      imageVector = Icons.Rounded.ChevronRight,
      contentDescription = null,
      tint = colors.textTertiary,
      modifier = Modifier.size(18.dp)
    )
  }
}

@Composable
fun HubDivider(modifier: Modifier = Modifier) {
  HorizontalDivider(
    modifier = modifier,
    thickness = 0.7.dp,
    color = LifeHubDesign.colors.border
  )
}

fun hubCategoryIcon(category: ServiceCategory): ImageVector = when (category) {
  ServiceCategory.SHOWER -> Icons.Rounded.Shower
  ServiceCategory.DRINK -> Icons.Rounded.LocalDrink
  ServiceCategory.LAUNDRY -> Icons.Rounded.LocalLaundryService
  ServiceCategory.CAMPUS -> Icons.Rounded.School
  ServiceCategory.TOOL -> Icons.Rounded.QrCodeScanner
}
