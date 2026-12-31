package app.campus.lifehub.ui.tabs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.LocalLaundryService
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shower
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.campus.lifehub.model.LaunchMode
import app.campus.lifehub.model.LifeServiceItem
import app.campus.lifehub.model.SavedDevice
import app.campus.lifehub.model.ServiceCategory
import app.campus.lifehub.tools.DormTimerStatus
import app.campus.lifehub.tools.TimerTickSnapshot
import app.campus.lifehub.ui.LifeHubViewModel
import app.campus.lifehub.ui.components.HubCard
import app.campus.lifehub.ui.components.HubFilterChip
import app.campus.lifehub.ui.components.HubSectionHeader
import app.campus.lifehub.ui.components.HubStatusLabel
import app.campus.lifehub.ui.components.hubCategoryIcon
import app.campus.lifehub.ui.glass.GlassHapticType
import app.campus.lifehub.ui.glass.bounceClick
import app.campus.lifehub.ui.glass.bounceCombinedClick
import app.campus.lifehub.ui.theme.LifeHubDesign
import java.util.Calendar

/**
 * Tab 1「直达」：
 * - 极简动态问候顶栏 + 护航绿点指示 + 更新徽章
 * - 活跃洗衣/洗澡倒计时实时胶囊（有计时时置顶展开）
 * - Bento 格核心控制台（左：高质感扫一扫主块；右：住理洗澡 / 798打水 / U净洗衣 三行直达）
 * - 常用宿舍设备区（附带「分享给室友」整套设备二维码按钮）
 * - 精炼服务入口网格
 */
@Composable
fun DirectTab(
  viewModel: LifeHubViewModel,
  onOpenScanner: () -> Unit,
  onOpenManualQr: () -> Unit,
  onQuickShower: () -> Unit,
  onQuickDrink: () -> Unit,
  onQuickLaundry: () -> Unit,
  onLaunchDevice: (SavedDevice) -> Unit,
  onEditDevice: (SavedDevice) -> Unit,
  onShareDormBundle: () -> Unit,
  onLaunchService: (LifeServiceItem) -> Unit,
  onEditService: (LifeServiceItem) -> Unit,
  onOpenAddService: () -> Unit,
  onNavigateToToolbox: () -> Unit,
  onNavigateToGuardSettings: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val state by viewModel.state.collectAsState()
  val installedPackages by viewModel.installedPackages.collectAsState()
  val adSkipServiceEnabled by viewModel.adSkipServiceEnabled.collectAsState()
  val adSkipServiceAlive by viewModel.adSkipServiceAlive.collectAsState()
  val adSkipConfig by viewModel.adSkipConfig.collectAsState()
  val hasZeroAd798Client by viewModel.hasZeroAd798Client.collectAsState()
  val updateUiState by viewModel.updateUiState.collectAsState()
  val timerSnapshot by viewModel.timerSnapshot.collectAsState()

  var selectedCategory by rememberSaveable { mutableStateOf<ServiceCategory?>(null) }

  val guardFrozen = adSkipServiceEnabled && !adSkipServiceAlive
  val guardActive = adSkipServiceAlive && adSkipConfig.enabled
  val newerManifest = updateUiState.latestCheck?.takeIf { it.hasNewerApk }?.manifest

  val greeting = remember {
    when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
      in 5..10 -> "早安"
      in 11..13 -> "午安"
      in 14..17 -> "下午好"
      else -> "晚上好"
    }
  }

  val showerStatus = remember(installedPackages, guardActive) {
    val pkg = installedPackages["zhuli_shower"]
    when {
      pkg != null && guardActive -> "已装直开 · 护航中" to true
      pkg != null -> "已装直开" to false
      else -> "扫码 / 绑定直达" to false
    }
  }
  val drinkStatus = remember(installedPackages, guardActive, hasZeroAd798Client) {
    val pkg = installedPackages["life798"]
    when {
      hasZeroAd798Client -> "零广告客户端" to true
      pkg != null && guardActive -> "已装直开 · 护航中" to true
      pkg != null -> "已装直开" to false
      else -> "支付宝轻量直达" to true
    }
  }
  val laundryStatus = remember(installedPackages, guardActive, state.preferNoAppMode) {
    val pkg = installedPackages["ujing"]
    when {
      pkg != null && !state.preferNoAppMode -> (if (guardActive) "已装直开 · 护航中" else "已装直开") to guardActive
      else -> "支付宝免App · 0广告" to true
    }
  }

  val filteredServices = remember(state.services, selectedCategory) {
    val cat = selectedCategory
    if (cat == null) state.services else state.services.filter { it.category == cat }
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .statusBarsPadding(),
    contentPadding = PaddingValues(
      start = 16.dp,
      end = 16.dp,
      top = 14.dp,
      bottom = 112.dp
    ),
    verticalArrangement = Arrangement.spacedBy(18.dp)
  ) {
    // 1. 极简问候顶栏
    item(key = "direct_header") {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "$greeting，希望校园",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary
          )
          Text(
            text = "西南交通大学希望学院 · 高效零广告聚合",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
          )
        }

        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically
        ) {
          if (newerManifest != null) {
            Row(
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(colors.accentSoft)
                .bounceClick(haptic = GlassHapticType.TAP, onClick = onNavigateToGuardSettings)
                .padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Icon(
                imageVector = Icons.Rounded.CloudDownload,
                contentDescription = "发现新版本",
                tint = colors.accent,
                modifier = Modifier.size(14.dp)
              )
              Text(
                text = "v${newerManifest.versionName}",
                style = MaterialTheme.typography.labelSmall,
                color = colors.accent,
                fontWeight = FontWeight.SemiBold
              )
            }
          }

          Row(
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .background(colors.card)
              .border(BorderStroke(0.8.dp, colors.border), RoundedCornerShape(999.dp))
              .bounceClick(haptic = GlassHapticType.TAP, onClick = onNavigateToGuardSettings)
              .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
          ) {
            Box(
              modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (guardActive) colors.success else colors.warning)
            )
            Text(
              text = when {
                guardActive -> "护航中"
                guardFrozen -> "护航休眠"
                else -> "待开启"
              },
              style = MaterialTheme.typography.labelSmall,
              color = colors.textPrimary,
              fontWeight = FontWeight.Medium
            )
          }
        }
      }
    }

    // 2. 活跃洗衣 / 洗澡倒计时实时动态胶囊
    if (timerSnapshot.isActive) {
      item(key = "active_timer_capsule") {
        ActiveTimerLiveCapsule(
          snapshot = timerSnapshot,
          onOpenToolbox = onNavigateToToolbox,
          onAcknowledgeDone = { viewModel.acknowledgeFinishedTimer() }
        )
      }
    }

    // 3. Bento 格核心控制台（左：扫一扫主操作块；右：三场景直达行）
    item(key = "bento_console") {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        // 左侧大号主扫一扫操作块（唯一高饱和主强调色焦点）
        Column(
          modifier = Modifier
            .weight(0.42f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.accent)
            .bounceClick(haptic = GlassHapticType.CONFIRM, onClick = onOpenScanner)
            .padding(16.dp),
          verticalArrangement = Arrangement.SpaceBetween
        ) {
          Box(
            modifier = Modifier
              .size(42.dp)
              .clip(RoundedCornerShape(13.dp))
              .background(colors.accentOnSolid.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = Icons.Rounded.QrCodeScanner,
              contentDescription = "扫一扫",
              tint = colors.accentOnSolid,
              modifier = Modifier.size(23.dp)
            )
          }

          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "扫一扫",
              style = MaterialTheme.typography.titleLarge,
              color = colors.accentOnSolid,
              fontWeight = FontWeight.SemiBold
            )
            Text(
              text = "识设备 · 导室友码",
              style = MaterialTheme.typography.labelSmall,
              color = colors.accentOnSolid.copy(alpha = 0.84f),
              maxLines = 2
            )
          }

          // 左下角轻量粘贴入口
          Row(
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .background(colors.accentOnSolid.copy(alpha = 0.15f))
              .bounceClick(haptic = GlassHapticType.TICK, onClick = onOpenManualQr)
              .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            Icon(
              imageVector = Icons.Rounded.ContentPaste,
              contentDescription = "粘贴二维码",
              tint = colors.accentOnSolid,
              modifier = Modifier.size(13.dp)
            )
            Text(
              text = "粘贴码",
              style = MaterialTheme.typography.labelSmall,
              color = colors.accentOnSolid
            )
          }
        }

        // 右侧精致三场景直达列
        Column(
          modifier = Modifier.weight(0.58f),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          BentoScenarioRow(
            icon = Icons.Rounded.Shower,
            title = "住理洗澡",
            statusText = showerStatus.first,
            statusGreen = showerStatus.second,
            onClick = onQuickShower
          )
          BentoScenarioRow(
            icon = Icons.Rounded.LocalDrink,
            title = "798 打水",
            statusText = drinkStatus.first,
            statusGreen = drinkStatus.second,
            onClick = onQuickDrink
          )
          BentoScenarioRow(
            icon = Icons.Rounded.LocalLaundryService,
            title = "U净洗衣",
            statusText = laundryStatus.first,
            statusGreen = laundryStatus.second,
            onClick = onQuickLaundry
          )
        }
      }
    }

    // 4. 常用宿舍设备区（附「一键分享给室友」按钮）
    item(key = "dorm_devices_section") {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HubSectionHeader(
          title = "常用宿舍设备",
          subtitle = if (state.devices.isEmpty()) "扫一次永久收藏，日常免重复扫码" else "共 ${state.devices.size} 台 · 点击直达，长按管理",
          trailing = {
            if (state.devices.isNotEmpty()) {
              Row(
                modifier = Modifier
                  .clip(RoundedCornerShape(999.dp))
                  .background(colors.accentSoft)
                  .bounceClick(haptic = GlassHapticType.TAP, onClick = onShareDormBundle)
                  .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
              ) {
                Icon(
                  imageVector = Icons.Rounded.Share,
                  contentDescription = null,
                  tint = colors.accent,
                  modifier = Modifier.size(14.dp)
                )
                Text(
                  text = "分享给室友",
                  style = MaterialTheme.typography.labelSmall,
                  color = colors.accent,
                  fontWeight = FontWeight.SemiBold
                )
              }
            }
          }
        )

        if (state.devices.isEmpty()) {
          HubCard(
            onClick = onOpenScanner,
            contentPadding = PaddingValues(16.dp)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(40.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(colors.surfaceSubtle),
                contentAlignment = Alignment.Center
              ) {
                Icon(
                  imageVector = Icons.Rounded.QrCode2,
                  contentDescription = null,
                  tint = colors.accent,
                  modifier = Modifier.size(21.dp)
                )
              }
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = "扫一次收藏淋浴、饮水机或洗衣机",
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.Medium,
                  color = colors.textPrimary
                )
                Text(
                  text = "收藏后支持一键生成整套宿舍码，让室友扫码批量导入",
                  style = MaterialTheme.typography.bodySmall,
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
        } else {
          LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.devices, key = { it.id }) { device ->
              SavedDeviceCompactCard(
                device = device,
                onClick = { onLaunchDevice(device) },
                onEdit = { onEditDevice(device) }
              )
            }
          }
        }
      }
    }

    // 5. 精炼服务入口标题 + 分类筛选
    item(key = "services_header") {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HubSectionHeader(
          title = "校园服务入口",
          trailing = {
            Row(
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(colors.card)
                .border(BorderStroke(0.8.dp, colors.border), RoundedCornerShape(999.dp))
                .bounceClick(haptic = GlassHapticType.TAP, onClick = onOpenAddService)
                .padding(horizontal = 11.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(15.dp)
              )
              Text(
                text = "添加服务",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textPrimary,
                fontWeight = FontWeight.Medium
              )
            }
          }
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          HubFilterChip(
            label = "全部",
            selected = selectedCategory == null,
            onClick = { selectedCategory = null }
          )
          ServiceCategory.entries.forEach { cat ->
            val active = selectedCategory == cat
            HubFilterChip(
              label = cat.label,
              selected = active,
              onClick = { selectedCategory = if (active) null else cat }
            )
          }
        }
      }
    }

    // 6. 极简两列服务网格（拒绝高饱和彩虹背景，统一干净边框与清晰层次）
    val rows = filteredServices.chunked(2)
    items(rows, key = { pair -> pair.joinToString("_") { it.id } }) { pair ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        pair.forEach { svc ->
          val boundDev = svc.boundDeviceId?.let { bid -> state.devices.firstOrNull { it.id == bid } }
          val installedPkg = installedPackages[svc.id]
          ServiceCleanCard(
            service = svc,
            installedPkg = installedPkg,
            boundDeviceName = boundDev?.name,
            preferLightMode = state.preferNoAppMode,
            adGuardActive = guardActive,
            hasZeroAd798Client = hasZeroAd798Client,
            modifier = Modifier.weight(1f),
            onClick = { onLaunchService(svc) },
            onConfig = { onEditService(svc) }
          )
        }
        if (pair.size == 1) {
          Spacer(modifier = Modifier.weight(1f))
        }
      }
    }
  }
}

@Composable
private fun ActiveTimerLiveCapsule(
  snapshot: TimerTickSnapshot,
  onOpenToolbox: () -> Unit,
  onAcknowledgeDone: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val isDone = snapshot.status == DormTimerStatus.FINISHED
  val accentColor = if (isDone) colors.success else colors.accent

  HubCard(
    borderColor = accentColor.copy(alpha = 0.45f),
    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    onClick = if (isDone) onAcknowledgeDone else onOpenToolbox
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Box(
        modifier = Modifier
          .size(34.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(accentColor.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Rounded.Timer,
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.size(18.dp)
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = if (isDone) "${snapshot.label} · 已到点，快去处理" else "${snapshot.label}${if (snapshot.isPaused) "（已暂停）" else ""}",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        LinearProgressIndicator(
          progress = { snapshot.progress.coerceIn(0f, 1f) },
          color = accentColor,
          trackColor = colors.surfaceSubtle,
          modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(999.dp))
        )
      }
      Text(
        text = if (isDone) "知道了" else snapshot.formattedRemaining,
        style = MaterialTheme.typography.titleMedium.copy(
          fontFamily = if (isDone) FontFamily.SansSerif else FontFamily.Monospace
        ),
        fontWeight = FontWeight.SemiBold,
        color = accentColor
      )
    }
  }
}

@Composable
private fun BentoScenarioRow(
  icon: ImageVector,
  title: String,
  statusText: String,
  statusGreen: Boolean,
  onClick: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val shape = RoundedCornerShape(16.dp)
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(shape)
      .background(colors.card, shape)
      .border(BorderStroke(0.8.dp, colors.border), shape)
      .bounceClick(haptic = GlassHapticType.TAP, onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    Box(
      modifier = Modifier
        .size(34.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(colors.surfaceSubtle),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = icon,
        contentDescription = title,
        tint = colors.accent,
        modifier = Modifier.size(18.dp)
      )
    }
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      HubStatusLabel(
        text = statusText,
        dotColor = if (statusGreen) colors.success else colors.textTertiary,
        textColor = colors.textSecondary
      )
    }
    Icon(
      imageVector = Icons.Rounded.ChevronRight,
      contentDescription = null,
      tint = colors.textTertiary,
      modifier = Modifier.size(17.dp)
    )
  }
}

@Composable
private fun SavedDeviceCompactCard(
  device: SavedDevice,
  onClick: () -> Unit,
  onEdit: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val shape = RoundedCornerShape(16.dp)
  Column(
    modifier = Modifier
      .width(164.dp)
      .clip(shape)
      .background(colors.card, shape)
      .border(BorderStroke(0.8.dp, colors.border), shape)
      .bounceCombinedClick(onClick = onClick, onLongClick = onEdit)
      .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 14.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(32.dp)
          .clip(RoundedCornerShape(9.dp))
          .background(colors.surfaceSubtle),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = hubCategoryIcon(device.category),
          contentDescription = null,
          tint = colors.accent,
          modifier = Modifier.size(17.dp)
        )
      }
      // 保证 ≥44dp 触控热区，防止误触
      Box(
        modifier = Modifier
          .size(44.dp)
          .clip(CircleShape)
          .bounceClick(haptic = GlassHapticType.TICK, onClick = onEdit),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Rounded.MoreHoriz,
          contentDescription = "编辑设备",
          tint = colors.textTertiary,
          modifier = Modifier.size(18.dp)
        )
      }
    }

    Text(
      text = device.name,
      style = MaterialTheme.typography.titleSmall,
      color = colors.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(end = 8.dp)
    )
    Text(
      text = "${device.serviceLabel} · ${device.openVia.label}",
      style = MaterialTheme.typography.labelSmall,
      color = colors.textSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(end = 8.dp)
    )
  }
}

@Composable
private fun ServiceCleanCard(
  service: LifeServiceItem,
  installedPkg: String?,
  boundDeviceName: String?,
  preferLightMode: Boolean,
  adGuardActive: Boolean,
  hasZeroAd798Client: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
  onConfig: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val (statusText, isOptimal) = when {
    boundDeviceName != null -> ("直达 · ${boundDeviceName.take(6)}" to true)
    service.id == "zhuli_shower" -> when {
      installedPkg != null && adGuardActive -> ("已装直开 · 护航中" to true)
      installedPkg != null -> ("已装直开" to false)
      else -> ("未检测 · 长按绑定" to false)
    }
    service.id == "life798" -> when {
      hasZeroAd798Client -> ("零广告客户端" to true)
      installedPkg != null && adGuardActive -> ("已装直开 · 护航中" to true)
      installedPkg != null -> ("已装直开" to false)
      else -> ("轻量直达" to true)
    }
    service.id == "ujing" -> when {
      installedPkg != null && !preferLightMode && service.preferredMode != LaunchMode.ALIPAY_MINI_APP ->
        (if (adGuardActive) "已装直开 · 护航中" else "已装直开") to adGuardActive
      else -> ("支付宝免App · 0广告" to true)
    }
    service.preferredMode == LaunchMode.ALIPAY_SCAN -> ("支付宝扫码" to false)
    service.preferredMode == LaunchMode.WECHAT_SCAN -> ("微信扫码" to false)
    service.preferredMode == LaunchMode.WEBVIEW -> ("浏览器打开" to false)
    installedPkg != null -> ("已装应用" to true)
    else -> ("轻量直达" to false)
  }

  val shape = RoundedCornerShape(18.dp)
  Column(
    modifier = modifier
      .clip(shape)
      .background(colors.card, shape)
      .border(BorderStroke(0.8.dp, colors.border), shape)
      .bounceCombinedClick(onClick = onClick, onLongClick = onConfig)
      .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 14.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Box(
        modifier = Modifier
          .size(36.dp)
          .clip(RoundedCornerShape(11.dp))
          .background(colors.surfaceSubtle),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = hubCategoryIcon(service.category),
          contentDescription = null,
          tint = colors.accent,
          modifier = Modifier.size(19.dp)
        )
      }

      // ≥44dp 触控热区
      Box(
        modifier = Modifier
          .size(44.dp)
          .clip(CircleShape)
          .bounceClick(haptic = GlassHapticType.TICK, onClick = onConfig),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Rounded.MoreHoriz,
          contentDescription = "配置服务",
          tint = colors.textTertiary,
          modifier = Modifier.size(18.dp)
        )
      }
    }

    Column(
      modifier = Modifier.padding(end = 10.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
      Text(
        text = service.name,
        style = MaterialTheme.typography.titleSmall,
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Text(
        text = service.category.label,
        style = MaterialTheme.typography.bodySmall,
        color = colors.textTertiary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }

    HubStatusLabel(
      text = statusText,
      dotColor = if (isOptimal) colors.success else colors.textTertiary,
      textColor = colors.textSecondary,
      modifier = Modifier.padding(end = 10.dp)
    )
  }
}
