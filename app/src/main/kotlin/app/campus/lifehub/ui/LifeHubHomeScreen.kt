package app.campus.lifehub.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.LocalDrink
import androidx.compose.material.icons.rounded.LocalLaundryService
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shower
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.campus.lifehub.PendingShortcutAction
import app.campus.lifehub.adblock.AdShieldPresets
import app.campus.lifehub.adblock.AdShieldSheet
import app.campus.lifehub.adblock.AdShieldSystemHelper
import app.campus.lifehub.model.LaunchMode
import app.campus.lifehub.model.LifeServiceItem
import app.campus.lifehub.model.SavedDevice
import app.campus.lifehub.model.ServiceCategory
import app.campus.lifehub.routing.LaunchOutcome
import app.campus.lifehub.routing.QrParseResult
import app.campus.lifehub.routing.ServiceLauncher
import app.campus.lifehub.scanner.QrScannerScreen
import app.campus.lifehub.update.UpdateCenterSheet
import app.campus.lifehub.ui.glass.AmbientGlassBackground
import app.campus.lifehub.ui.glass.GlassHapticType
import app.campus.lifehub.ui.glass.GlassSprings
import app.campus.lifehub.ui.glass.LiquidGlassPill
import app.campus.lifehub.ui.glass.LiquidGlassStyle
import app.campus.lifehub.ui.glass.LiquidGlassSurface
import app.campus.lifehub.ui.glass.backdropBlurIfSupported
import app.campus.lifehub.ui.glass.bounceClick
import app.campus.lifehub.ui.glass.bounceCombinedClick
import app.campus.lifehub.ui.glass.defaultLiquidGlassStyle
import app.campus.lifehub.ui.glass.liquidGlass
import app.campus.lifehub.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.launch


/**
 * 一次待用户确认的出站动作。
 *
 * @param title 目标名称，用于在确认卡上如实告诉用户"接下来会发生什么"
 * @param detail 补充说明，写清这是第三方服务，避免用户误以为是本应用提供的能力
 * @param confirmText 确认按钮文案
 * @param action 用户点确认后才真正执行
 */
private class PendingExit(
  val title: String,
  val detail: String,
  val confirmText: String,
  val action: () -> LaunchOutcome
)

@Composable
fun LifeHubHomeScreen(
  viewModel: LifeHubViewModel,
  pendingAction: PendingShortcutAction?,
  onPendingActionConsumed: () -> Unit
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  val state by viewModel.state.collectAsState()
  val installedPackages by viewModel.installedPackages.collectAsState()
  val catalogInstalledIds by viewModel.catalogInstalledIds.collectAsState()
  val alipayInstalled by viewModel.alipayInstalled.collectAsState()
  val allInstalledApps by viewModel.allInstalledApps.collectAsState()
  val adSkipServiceEnabled by viewModel.adSkipServiceEnabled.collectAsState()
  val batteryOptimizationIgnored by viewModel.batteryOptimizationIgnored.collectAsState()
  val adSkipConfig by viewModel.adSkipConfig.collectAsState()
  val captureUntilMs by viewModel.captureUntilMs.collectAsState()
  val capturedCandidates by viewModel.capturedCandidates.collectAsState()
  val hasZeroAd798Client by viewModel.hasZeroAd798Client.collectAsState()
  val updateUiState by viewModel.updateUiState.collectAsState()

  // 这几个是"纯界面开关"，转屏/分屏/深色切换导致 Activity 重建时应该保持住。
  // 之前全是普通 remember，一旋转就全部复位：正在看的设置页消失、扫到一半的扫码页被关掉。
  // 带业务对象的几个（qrParseResult / activeWebPage / editingService / editingDevice /
  // pendingExit）仍然用 remember——它们不是 Parcelable，硬塞进 Bundle 需要写 Saver，
  // 而重建后丢一个已展开的结果卡，比崩掉或写错 Saver 更能接受。
  var selectedCategory by rememberSaveable { mutableStateOf<ServiceCategory?>(null) }
  var showScanner by rememberSaveable { mutableStateOf(false) }
  var showManualQr by rememberSaveable { mutableStateOf(false) }
  var qrParseResult by remember { mutableStateOf<QrParseResult?>(null) }
  var editingService by remember { mutableStateOf<LifeServiceItem?>(null) }
  var editingDevice by remember { mutableStateOf<SavedDevice?>(null) }
  var showAddService by rememberSaveable { mutableStateOf(false) }
  var showThemePicker by rememberSaveable { mutableStateOf(false) }
  var showSettings by rememberSaveable { mutableStateOf(false) }
  var showAdShield by rememberSaveable { mutableStateOf(false) }
  var showUpdateCenter by rememberSaveable { mutableStateOf(false) }
  var showDisclaimerReview by rememberSaveable { mutableStateOf(false) }
  var showOnboardingManual by rememberSaveable { mutableStateOf(false) }
  val showOnboarding = !state.onboardingCompleted || showOnboardingManual

  // 出站前确认：所有会离开本应用的跳转都先落到这张卡上，由用户再点一次"继续"。
  // 目的不是免责，而是把"打开第三方 App / 拉起第三方小程序 / 访问第三方网页"
  // 明确交还给用户决断——不代理、不误导，也是本应用对自己边界的声明。
  var pendingExit by remember { mutableStateOf<PendingExit?>(null) }

  fun showToast(msg: String) {
    scope.launch {
      snackbarHostState.currentSnackbarData?.dismiss()
      snackbarHostState.showSnackbar(msg)
    }
  }

  fun openGithubInSystemBrowser() {
    if (!ServiceLauncher.openUri(context, AppMeta.GITHUB_URL)) {
      ServiceLauncher.copyToClipboard(context, "GitHub 仓库", AppMeta.GITHUB_URL)
      showToast("未找到系统浏览器，仓库地址已复制到剪贴板")
    }
  }

  /** 真正执行一次出站跳转（已经过用户确认）。 */
  fun performExit() {
    val exit = pendingExit ?: return
    pendingExit = null
    val outcome = exit.action()
    showToast(outcome.message)
  }

  /**
   * 出站入口：开启「快捷直达模式」时一步直达，减少每次洗澡/打水重复点弹窗的繁琐；
   * 仅当目标使用不加密 http:// 或用户关闭了快捷直达时，先弹出确认卡。
   */
  fun requestExit(exit: PendingExit, forceConfirm: Boolean = false) {
    if (state.quickDirectLaunch && !forceConfirm) {
      val outcome = exit.action()
      showToast(outcome.message)
    } else {
      pendingExit = exit
    }
  }


  // 同意免责声明后按用户设置静默检查一次云端更新与最新跳广告规则
  LaunchedEffect(state.disclaimerAccepted) {
    if (state.disclaimerAccepted) {
      viewModel.triggerStartupAutoCheckIfEnabled()
    }
  }

  // 处理下拉磁贴 / 桌面快捷图标传入的快捷指令
  LaunchedEffect(pendingAction, state.disclaimerAccepted, showOnboarding) {
    val action = pendingAction ?: return@LaunchedEffect
    // 免责声明门与首次引导期间不消费快捷指令，避免弹窗叠加
    if (!state.disclaimerAccepted || showOnboarding) return@LaunchedEffect
    onPendingActionConsumed()
    when (action) {
      PendingShortcutAction.OpenScanner -> showScanner = true
      PendingShortcutAction.TriggerShower -> {
        requestExit(
          PendingExit(
            title = "洗浴 · 热水",
            detail = "将打开你为该场景绑定的服务",
            confirmText = "打开",
            action = { viewModel.launchShowerShortcut() }
          )
        )
      }
      PendingShortcutAction.TriggerDrink -> {
        requestExit(
          PendingExit(
            title = "直饮 · 开水",
            detail = "将打开你为该场景绑定的服务",
            confirmText = "打开",
            action = { viewModel.launchDrinkShortcut() }
          )
        )
      }
      PendingShortcutAction.TriggerLaundry -> {
        requestExit(
          PendingExit(
            title = "校园洗衣",
            detail = "将打开你为该场景绑定的服务",
            confirmText = "打开",
            action = { viewModel.launchLaundryShortcut() }
          )
        )
      }
      is PendingShortcutAction.LaunchService -> {
        val svc = state.services.firstOrNull { it.id == action.serviceId }
        requestExit(
          PendingExit(
            title = svc?.name ?: "该服务",
            detail = buildServiceExitDetail(svc),
            confirmText = "打开",
            action = { viewModel.launchServiceById(action.serviceId) }
          )
        )
      }
      is PendingShortcutAction.LaunchDevice -> {
        val dev = state.devices.firstOrNull { it.id == action.deviceId }
        requestExit(
          PendingExit(
            title = dev?.name ?: "该设备",
            detail = buildDeviceExitDetail(dev?.rawQrContent.orEmpty(), "将用该设备的收藏记录交由对应应用打开"),
            confirmText = "打开",
            action = { viewModel.launchDeviceById(action.deviceId) }
          )
        )
      }
    }
  }

  // 首启闸门：免责声明必须读完并勾选“我已阅读”才能进主界面，不同意则直接退出。
  if (!state.disclaimerAccepted) {
    DisclaimerScreen(
      firstRun = true,
      onAccept = { viewModel.acceptDisclaimer() },
      onDecline = { (context as? android.app.Activity)?.finish() },
      onClose = {},
      onOpenGithub = ::openGithubInSystemBrowser
    )
    return
  }

  if (showScanner) {
    QrScannerScreen(
      onDecoded = { code ->
        showScanner = false
        val known = viewModel.findSavedDeviceByQr(code)
        if (known != null && state.autoLaunchKnownDevice) {
          val outcome = viewModel.launchDevice(known)
          showToast("已识别收藏设备「${known.name}」 · ${outcome.message}")
        } else {
          qrParseResult = viewModel.parseQr(code)
        }
      },
      onOpenManualPaste = {
        showScanner = false
        showManualQr = true
      },
      onDismiss = { showScanner = false }
    )
    return
  }

  val anyModalOpen = showManualQr ||
    qrParseResult != null ||
    editingService != null ||
    editingDevice != null ||
    showAddService ||
    showThemePicker ||
    showSettings ||
    showAdShield ||
    showUpdateCenter ||
    showDisclaimerReview ||
    showOnboarding

  val backdropBlur by animateFloatAsState(
    targetValue = if (anyModalOpen) 16f else 0f,
    animationSpec = GlassSprings.Fluid,
    label = "backdropBlur"
  )

  val filteredServices = remember(state.services, selectedCategory) {
    val cat = selectedCategory
    if (cat == null) state.services else state.services.filter { it.category == cat }
  }

  val showerTargetName = remember(state.tileBindings, state.services, state.devices) {
    state.tileBindings.showerTargetDeviceId?.let { id ->
      state.devices.firstOrNull { it.id == id }?.name
    } ?: state.services.firstOrNull { it.id == state.tileBindings.showerTargetServiceId }?.name
      ?: "洗浴热水"
  }

  val drinkTargetName = remember(state.tileBindings, state.services, state.devices) {
    state.tileBindings.drinkTargetDeviceId?.let { id ->
      state.devices.firstOrNull { it.id == id }?.name
    } ?: state.services.firstOrNull { it.id == state.tileBindings.drinkTargetServiceId }?.name
      ?: "直饮开水"
  }

  val laundryTargetName = remember(state.tileBindings, state.services, state.devices) {
    state.tileBindings.laundryTargetDeviceId?.let { id ->
      state.devices.firstOrNull { it.id == id }?.name
    } ?: state.services.firstOrNull { it.id == state.tileBindings.laundryTargetServiceId }?.name
      ?: "校园洗衣"
  }

  AmbientGlassBackground {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .backdropBlurIfSupported(backdropBlur)
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .statusBarsPadding(),
        contentPadding = PaddingValues(
          start = 18.dp,
          end = 18.dp,
          top = 14.dp,
          bottom = 124.dp
        ),
        verticalArrangement = Arrangement.spacedBy(18.dp)
      ) {
        // 顶栏：极简标题 + 液态玻璃主题/粘贴/设置圆钮
        item(key = "header") {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
              Text(
                text = "希望校园",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
              )
              Text(
                text = buildString {
                  append("西交希望学院 · 零广告聚合")
                  if (state.devices.isNotEmpty()) append(" · ${state.devices.size} 台设备")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              GlassCircleIconButton(
                icon = if (adSkipServiceEnabled && adSkipConfig.enabled) Icons.Rounded.GppGood else Icons.Rounded.GppMaybe,
                contentDescription = "零广告护航中心",
                tint = if (adSkipServiceEnabled && adSkipConfig.enabled) Color(0xFF0D9488) else Color(0xFFD97706),
                onClick = {
                  viewModel.refreshAdShieldStatus()
                  showAdShield = true
                }
              )
              GlassCircleIconButton(
                icon = if (updateUiState.latestCheck?.hasNewerApk == true) Icons.Rounded.CloudDownload else Icons.Rounded.CloudSync,
                contentDescription = "远程更新与规则热更",
                tint = if (updateUiState.latestCheck?.hasNewerApk == true) Color(0xFF0D9488) else MaterialTheme.colorScheme.onSurface,
                onClick = { showUpdateCenter = true }
              )
              GlassCircleIconButton(
                icon = Icons.Rounded.Palette,
                contentDescription = "切换主题配色",
                tint = MaterialTheme.colorScheme.primary,
                onClick = { showThemePicker = true }
              )
              GlassCircleIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "偏好与磁贴设置",
                onClick = { showSettings = true }
              )
            }
          }
        }

        // 液态玻璃 Hero 概览卡：洗浴 · 饮水 · 洗衣 三场景独立直达
        item(key = "hero_glass") {
          LiquidGlassHeroCard(
            alipayReady = alipayInstalled,
            preferLightMode = state.preferNoAppMode,
            showerLabel = showerTargetName,
            drinkLabel = drinkTargetName,
            laundryLabel = laundryTargetName,
            onQuickShower = {
              requestExit(
                PendingExit(
                  title = "洗浴 · 热水",
                  detail = "将打开你为该场景绑定的服务",
                  confirmText = "打开",
                  action = { viewModel.launchShowerShortcut() }
                )
              )
            },
            onQuickDrink = {
              requestExit(
                PendingExit(
                  title = "直饮 · 开水",
                  detail = "将打开你为该场景绑定的服务",
                  confirmText = "打开",
                  action = { viewModel.launchDrinkShortcut() }
                )
              )
            },
            onQuickLaundry = {
              requestExit(
                PendingExit(
                  title = "校园洗衣",
                  detail = "将打开你为该场景绑定的服务",
                  confirmText = "打开",
                  action = { viewModel.launchLaundryShortcut() }
                )
              )
            },
            onOpenScanner = { showScanner = true }
          )
        }

        // 发现新版本时，首页顶部展示轻量化原地升级提示卡
        val newerManifest = updateUiState.latestCheck?.takeIf { it.hasNewerApk }?.manifest
        if (newerManifest != null) {
          item(key = "remote_update_banner") {
            LiquidGlassSurface(
              shape = RoundedCornerShape(20.dp),
              style = defaultLiquidGlassStyle(isDark = LocalIsDarkTheme.current, accentTint = Color(0xFF0D9488)),
              elevation = 10.dp,
              modifier = Modifier
                .fillMaxWidth()
                .bounceClick(haptic = GlassHapticType.TAP) { showUpdateCenter = true }
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = Color(0xFF0D9488))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "发现新版本 v${newerManifest.versionName}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                  )
                  Text(
                    text = "点此原地覆盖升级 · 收藏设备与规则全部保留",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
                Text(
                  text = "升级",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = Color(0xFF0D9488)
                )
              }
            }
          }
        }

        // 零广告护航状态卡：一眼可见无障碍跳广告状态 + 防杀后台提醒
        item(key = "ad_shield_banner") {
          AdShieldBannerCard(
            serviceEnabled = adSkipServiceEnabled,
            ruleEnabled = adSkipConfig.enabled,
            batteryIgnored = batteryOptimizationIgnored,
            totalSkippedCount = adSkipConfig.totalSkippedCount,
            monitoredCount = adSkipConfig.monitoredPackages.size,
            onClick = {
              viewModel.refreshAdShieldStatus()
              showAdShield = true
            }
          )
        }

        // 常用设备区（一次扫码，日常一键直达）
        item(key = "devices_section") {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "常用设备",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
              )
              Text(
                text = if (state.devices.isEmpty()) "扫一次永久收藏" else "点击直达 · 长按管理",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }

            if (state.devices.isEmpty()) {
              LiquidGlassSurface(
                shape = RoundedCornerShape(22.dp),
                elevation = 8.dp,
                modifier = Modifier
                  .fillMaxWidth()
                  .bounceClick(haptic = GlassHapticType.TAP) { showScanner = true }
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                  Box(
                    modifier = Modifier
                      .size(38.dp)
                      .clip(CircleShape)
                      .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Bolt,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(20.dp)
                    )
                  }
                  Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                      text = "收藏常用淋浴、饮水机或洗衣机",
                      style = MaterialTheme.typography.bodyMedium,
                      fontWeight = FontWeight.SemiBold,
                      color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                      text = "首次扫码收藏后，日常点一下卡片或下拉磁贴即可直达设备页",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                  }
                }
              }
            } else {
              LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(state.devices, key = { it.id }) { device ->
                  SavedDeviceGlassCard(
                    device = device,
                    onClick = {
                      requestExit(
                        PendingExit(
                          title = device.name,
                          detail = buildDeviceExitDetail(device.rawQrContent, "将用这台设备的收藏记录交由对应应用打开"),
                          confirmText = "打开",
                          action = { viewModel.launchDevice(device) }
                        )
                      )
                    },
                    onEdit = { editingDevice = device }
                  )
                }
              }
            }
          }
        }

        // 服务聚合标题 + 液态玻璃 5 分类筛选胶囊
        item(key = "services_header") {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically
            ) {
              Text(
                text = "我的服务入口",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
              )

              LiquidGlassPill(
                selected = false,
                onClick = { showAddService = true }
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                  )
                  Text(
                    text = "高校服务库",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                  )
                }
              }
            }

            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              LiquidGlassPill(
                selected = selectedCategory == null,
                onClick = { selectedCategory = null }
              ) {
                Text(
                  text = "全部",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = if (selectedCategory == null) FontWeight.SemiBold else FontWeight.Medium,
                  color = if (selectedCategory == null) Color.White else MaterialTheme.colorScheme.onSurface
                )
              }

              ServiceCategory.entries.forEach { cat ->
                val active = selectedCategory == cat
                LiquidGlassPill(
                  selected = active,
                  accentTint = categoryAccent(cat),
                  onClick = { selectedCategory = if (active) null else cat }
                ) {
                  Text(
                    text = cat.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                  )
                }
              }
            }
          }
        }

        // 双列液态玻璃服务卡片网格
        val rows = filteredServices.chunked(2)
        items(rows, key = { pair -> pair.joinToString("_") { it.id } }) { pair ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
          ) {
            pair.forEach { svc ->
              val boundDev = svc.boundDeviceId?.let { bid -> state.devices.firstOrNull { it.id == bid } }
              val installedPkg = installedPackages[svc.id]
              ServiceLiquidGlassCard(
                service = svc,
                installedPkg = installedPkg,
                boundDeviceName = boundDev?.name,
                preferLightMode = state.preferNoAppMode,
                adGuardActive = adSkipServiceEnabled && adSkipConfig.enabled,
                hasZeroAd798Client = hasZeroAd798Client,
                modifier = Modifier.weight(1f),
                onClick = {
                  requestExit(
                    PendingExit(
                      title = svc.name,
                      detail = buildServiceExitDetail(svc),
                      confirmText = "打开",
                      action = { viewModel.launchService(svc) }
                    )
                  )
                },
                onConfig = { editingService = svc }
              )
            }
            if (pair.size == 1) {
              Spacer(modifier = Modifier.weight(1f))
            }
          }
        }

        // 底部轻提示
        item(key = "footer_tip") {
          LiquidGlassSurface(
            shape = RoundedCornerShape(18.dp),
            elevation = 6.dp,
            modifier = Modifier
              .fillMaxWidth()
              .bounceClick(haptic = GlassHapticType.TICK) { showSettings = true }
          ) {
            Text(
              text = "提示：下拉控制中心可添加「洗浴 · 热水」「直饮 · 打水」「校园洗衣」「校园扫一扫」四枚独立磁贴；长按任意服务卡可修改分组或固定到桌面。",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
          }
        }
      }

      // 底部悬浮 4 键液态玻璃胶囊操作栏（洗浴 · 饮水 · 洗衣 + 主色扫一扫）
      FloatingLiquidGlassDock(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(horizontal = 16.dp, vertical = 12.dp),
        onShower = {
          requestExit(
            PendingExit(
              title = "洗浴 · 热水",
              detail = "将打开你为该场景绑定的服务",
              confirmText = "打开",
              action = { viewModel.launchShowerShortcut() }
            )
          )
        },
        onDrink = {
          requestExit(
            PendingExit(
              title = "直饮 · 开水",
              detail = "将打开你为该场景绑定的服务",
              confirmText = "打开",
              action = { viewModel.launchDrinkShortcut() }
            )
          )
        },
        onLaundry = {
          requestExit(
            PendingExit(
              title = "校园洗衣",
              detail = "将打开你为该场景绑定的服务",
              confirmText = "打开",
              action = { viewModel.launchLaundryShortcut() }
            )
          )
        },
        onScan = { showScanner = true }
      )

      SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(bottom = 86.dp, start = 16.dp, end = 16.dp)
      )
    }
  }

  // 弹窗与底部面板
  if (showThemePicker) {
    ThemePickerSheet(
      themeMode = state.themeMode,
      selectedPalette = state.themePalette,
      useDynamicColor = state.useDynamicColor,
      onSelectThemeMode = viewModel::setThemeMode,
      onSelectPalette = viewModel::setThemePalette,
      onToggleDynamicColor = viewModel::setUseDynamicColor,
      onDismiss = { showThemePicker = false }
    )
  }

  if (showManualQr) {
    ManualQrDialog(
      onAnalyze = { raw ->
        showManualQr = false
        qrParseResult = viewModel.parseQr(raw)
      },
      onDismiss = { showManualQr = false }
    )
  }

  qrParseResult?.let { parsed ->
    val existing = remember(parsed, state.devices) {
      viewModel.findSavedDeviceByQr(parsed.rawContent)
    }
    QrResultBottomSheet(
      result = parsed,
      existingDevice = existing,
      onOpenChannel = { channel ->
        val tempDevice = existing?.copy(openVia = channel) ?: SavedDevice(
          id = "temp",
          name = parsed.platformLabel,
          serviceId = parsed.matchedService?.id,
          serviceLabel = parsed.platformLabel,
          category = parsed.category,
          rawQrContent = parsed.rawContent,
          deviceHint = parsed.deviceHint,
          openVia = channel
        )
        qrParseResult = null
        requestExit(
          PendingExit(
            title = "打开 ${tempDevice.name}",
            detail = buildDeviceExitDetail(
              parsed.rawContent,
              "该二维码由第三方平台提供，本应用只负责将其交由对应应用或系统浏览器打开"
            ),
            confirmText = channel.label,
            action = { ServiceLauncher.launchDevice(context, tempDevice, parsed.matchedService) }
          )
        )
      },
      onOpenAndSave = { name, channel ->
        val saved = viewModel.saveDeviceFromQr(name, parsed, channel)
        qrParseResult = null
        requestExit(
          PendingExit(
            title = "打开 ${saved.name}",
            detail = "已收藏到首页常用设备，正在为你直达",
            confirmText = channel.label,
            action = { viewModel.launchDevice(saved) }
          )
        )
      },
      onSaveDevice = { name, channel ->
        val saved = viewModel.saveDeviceFromQr(name, parsed, channel)
        qrParseResult = null
        showToast("已收藏「${saved.name}」，之后可在首页一键直达")
      },
      onBindAlipayAppId = { serviceId, appId ->
        if (viewModel.bindAlipayAppIdToService(serviceId, appId)) {
          showToast("已记住小程序直达 ID（$appId）")
        } else {
          showToast("请先将该服务添加到首页后再绑定")
        }
      },
      onCopyRaw = {
        ServiceLauncher.copyToClipboard(context, parsed.platformLabel, parsed.rawContent)
        showToast("已复制二维码内容")
      },
      onDismiss = { qrParseResult = null }
    )
  }

  editingService?.let { svc ->
    ServiceConfigSheet(
      service = svc,
      installedPkg = installedPackages[svc.id],
      devices = state.devices,
      installedApps = allInstalledApps,
      onRequestLoadApps = { viewModel.loadInstalledAppsList(force = false) },
      onSave = { updated ->
        viewModel.updateService(updated)
        editingService = null
        showToast("已保存「${updated.name}」配置")
      },
      onPinToDesktop = {
        val outcome = ServiceLauncher.pinServiceToHomeScreen(context, svc)
        showToast(outcome.message)
      },
      onDelete = {
        viewModel.deleteService(svc.id)
        editingService = null
        showToast("已移除「${svc.name}」")
      },
      onDismiss = { editingService = null }
    )
  }

  editingDevice?.let { dev ->
    DeviceEditSheet(
      device = dev,
      onSave = { updated ->
        viewModel.updateDevice(updated)
        editingDevice = null
        showToast("已保存「${updated.name}」")
      },
      onPinToDesktop = {
        val outcome = ServiceLauncher.pinDeviceToHomeScreen(context, dev)
        showToast(outcome.message)
      },
      onCopyQr = {
        ServiceLauncher.copyToClipboard(context, dev.name, dev.rawQrContent)
        showToast("已复制设备码内容")
      },
      onDelete = {
        viewModel.deleteDevice(dev.id)
        editingDevice = null
        showToast("已删除「${dev.name}」")
      },
      onDismiss = { editingDevice = null }
    )
  }

  pendingExit?.let { exit ->
    AlertDialog(
      onDismissRequest = { pendingExit = null },
      title = { Text("即将离开本应用") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = exit.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
          )
          Text(
            text = exit.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Text(
            text = "这次打开完全由你决定：本应用不会自动跳转，也不代你操作任何第三方账号。",
            style = MaterialTheme.typography.bodySmall
          )
        }
      },
      confirmButton = {
        TextButton(onClick = { performExit() }) { Text(exit.confirmText) }
      },
      dismissButton = {
        TextButton(onClick = { pendingExit = null }) { Text("取消") }
      }
    )
  }

  if (showAddService) {
    AddServiceSheet(
      existingServiceIds = state.services.map { it.id }.toSet(),
      catalogInstalledIds = catalogInstalledIds,
      installedApps = allInstalledApps,
      onRequestLoadApps = { viewModel.loadInstalledAppsList(force = true) },
      onAddTemplate = { tpl ->
        viewModel.addService(tpl)
        showToast("已添加「${tpl.name}」")
      },
      onAddInstalledApp = { app, cat ->
        viewModel.addFromInstalledApp(app, cat)
        showAddService = false
        showToast("已添加「${app.label}」")
      },
      onAddCustom = { item ->
        viewModel.addService(item)
        showAddService = false
        showToast("已添加「${item.name}」")
      },
      onDismiss = { showAddService = false }
    )
  }

  if (showSettings) {
    SettingsSheet(
      state = state,
      onOpenThemePicker = {
        showSettings = false
        showThemePicker = true
      },
      onReopenOnboarding = {
        showSettings = false
        showOnboardingManual = true
      },
      onShowDisclaimer = {
        showSettings = false
        showDisclaimerReview = true
      },
      onSetNoAppMode = { enabled ->
        viewModel.setPreferNoAppMode(enabled)
        showToast(if (enabled) "已开启轻量无广告模式" else "已切换为智能优先模式")
      },
      onSetQuickDirectLaunch = { enabled ->
        viewModel.setQuickDirectLaunch(enabled)
        showToast(if (enabled) "已开启快捷直达（点击直接跳转）" else "已恢复跳转前二次确认")
      },
      onSetAutoLaunchKnownDevice = { enabled ->
        viewModel.setAutoLaunchKnownDevice(enabled)
        showToast(if (enabled) "已开启已收藏设备扫码自动秒跳" else "扫码时将先展示设备确认面板")
      },
      onOpenAdShield = {
        showSettings = false
        viewModel.refreshAdShieldStatus()
        showAdShield = true
      },
      onOpenUpdateCenter = {
        showSettings = false
        showUpdateCenter = true
      },
      onUpdateTileBindings = { bindings ->
        viewModel.updateTileBindings(bindings)
        showToast("已更新快捷入口与磁贴绑定")
      },
      onExportBackup = {
        val json = viewModel.exportConfigJson()
        ServiceLauncher.copyToClipboard(context, "希望校园配置备份", json)
        showToast("配置备份已复制到剪贴板")
      },
      onImportBackup = { raw ->
        viewModel.importConfigJson(raw)
          .onSuccess { showToast("配置恢复成功") }
          .onFailure { showToast("配置格式无效，请检查粘贴内容") }
      },
      onResetDefaults = {
        viewModel.resetDefaultServices()
        showToast("已恢复默认服务列表")
      },
      onDismiss = { showSettings = false }
    )
  }

  if (showOnboarding) {
    OnboardingCampusSheet(
      catalogInstalledIds = catalogInstalledIds,
      onComplete = { selectedIds ->
        viewModel.completeOnboarding(selectedIds)
        showOnboardingManual = false
        showToast("已为你定制专属一码校园首页与下拉磁贴")
      },
      onSkip = {
        viewModel.skipOnboarding()
        showOnboardingManual = false
      }
    )
  }

  if (showAdShield) {
    val captureActive = captureUntilMs > System.currentTimeMillis()
    AdShieldSheet(
      serviceEnabled = adSkipServiceEnabled,
      batteryIgnored = batteryOptimizationIgnored,
      config = adSkipConfig,
      hasZeroAd798Client = hasZeroAd798Client,
      installedApps = allInstalledApps,
      captureActive = captureActive,
      capturedCandidates = capturedCandidates,
      onRequestLoadApps = { viewModel.loadInstalledAppsList(force = false) },
      onOpenAccessibilitySettings = {
        if (!AdShieldSystemHelper.openAccessibilitySettings(context)) {
          showToast("无法自动打开无障碍设置，请手动前往系统设置 → 无障碍")
        }
      },
      onOpenBatterySettings = {
        if (!AdShieldSystemHelper.openBatteryOptimizationSettings(context)) {
          showToast("请手动在系统电池设置中将「希望校园」设为无限制")
        } else {
          showToast("请在列表找到「希望校园」并设为无限制/不优化")
        }
      },
      onToggleEnabled = viewModel::setAdSkipEnabled,
      onToggleGestureFallback = viewModel::setAdSkipGestureFallback,
      onToggleSkipToast = viewModel::setAdSkipToast,
      onToggleMonitoredPackage = viewModel::toggleMonitoredPackage,
      onAddCustomKeyword = { kw ->
        viewModel.addCustomSkipKeyword(kw)
        showToast("已添加跳过词「$kw」")
      },
      onRemoveCustomKeyword = viewModel::removeCustomSkipKeyword,
      onAddCustomViewId = { vid ->
        viewModel.addCustomSkipViewId(vid)
        showToast("已添加控件规则 id/$vid")
      },
      onRemoveCustomViewId = viewModel::removeCustomSkipViewId,
      onStartCaptureWindow = {
        viewModel.startAdCaptureWindow()
        showToast("已开启 35 秒捕获，现在去打开目标 App 触发新广告再切回来即可")
      },
      onStopCaptureWindow = {
        viewModel.stopAdCaptureWindow()
        showToast("已停止捕获")
      },
      onClearCapturedCandidates = viewModel::clearCapturedCandidates,
      onClearLogs = {
        viewModel.clearAdSkipLogs()
        showToast("已清空拦截记录")
      },
      onOpenAppPermissions = { pkg, name ->
        if (!AdShieldSystemHelper.openAppDetailsSettings(context, pkg)) {
          showToast("本机未安装「$name」或无法打开设置页")
        } else {
          showToast("请点「权限」关闭传感器/动作与悬浮窗权限")
        }
      },
      onCopyAndOpenPrivateDns = {
        ServiceLauncher.copyToClipboard(context, "私人 DNS", AdShieldPresets.PRIVATE_DNS_HOST)
        AdShieldSystemHelper.openPrivateDnsSettings(context)
        showToast("已复制 ${AdShieldPresets.PRIVATE_DNS_HOST}，粘贴到私人 DNS 主机名即可")
      },
      onDismiss = { showAdShield = false }
    )
  }

  if (showUpdateCenter) {
    UpdateCenterSheet(
      uiState = updateUiState,
      adSkipConfig = adSkipConfig,
      updateSourceUrl = state.updateSourceUrl,
      allowNetworkUpdate = state.allowNetworkUpdate,
      autoCheckOnLaunch = state.autoCheckUpdateOnLaunch,
      onCheckAppUpdate = { viewModel.checkAppUpdate(silent = false) },
      onSyncRemoteRules = { viewModel.syncRemoteAdRules(silent = false) },
      onDownloadAndInstall = {
        viewModel.downloadAndInstallLatestApk(
          onNeedInstallPermission = {
            showToast("请先开启「允许安装来自此来源的应用」，返回后再点一次升级即可")
          },
          onFeedback = { msg -> showToast(msg) }
        )
      },
      onSaveUpdateSource = { url ->
        viewModel.setUpdateSourceUrl(url)
        showToast("更新源已保存")
      },
      onToggleAllowNetwork = viewModel::setAllowNetworkUpdate,
      onToggleAutoCheck = viewModel::setAutoCheckUpdateOnLaunch,
      onDismiss = { showUpdateCenter = false }
    )
  }

  // 设置页入口的复查模式：同一份声明全文，只读 + 项目支持入口，支持系统返回键关闭。
  if (showDisclaimerReview) {
    DisclaimerScreen(
      firstRun = false,
      onAccept = {},
      onDecline = {},
      onClose = { showDisclaimerReview = false },
      onOpenGithub = ::openGithubInSystemBrowser
    )
  }
}

@Composable
private fun GlassCircleIconButton(
  icon: ImageVector,
  contentDescription: String,
  tint: Color = MaterialTheme.colorScheme.onSurface,
  onClick: () -> Unit
) {
  LiquidGlassSurface(
    shape = CircleShape,
    elevation = 8.dp,
    modifier = Modifier
      .size(40.dp)
      .bounceClick(haptic = GlassHapticType.TAP, onClick = onClick)
  ) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = Modifier.size(19.dp)
      )
    }
  }
}

@Composable
private fun LiquidGlassHeroCard(
  alipayReady: Boolean,
  preferLightMode: Boolean,
  showerLabel: String,
  drinkLabel: String,
  laundryLabel: String,
  onQuickShower: () -> Unit,
  onQuickDrink: () -> Unit,
  onQuickLaundry: () -> Unit,
  onOpenScanner: () -> Unit
) {
  val isDark = LocalIsDarkTheme.current
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val style = defaultLiquidGlassStyle(
    isDark = isDark,
    accentTint = primary,
    elevated = true
  )

  LiquidGlassSurface(
    shape = RoundedCornerShape(28.dp),
    style = style,
    elevation = 16.dp,
    modifier = Modifier.fillMaxWidth()
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "洗澡 · 打水 · 洗衣，一扫直达",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = when {
            alipayReady && preferLightMode -> "希望学院专属版 · U净免App直达 · 住理/798自动跳广告"
            alipayReady -> "已预置住理生活、慧生活798、U净，扫一次永久免找App"
            else -> "一站集中管理住理生活、慧生活798与U净洗衣入口"
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }

      // 三场景独立直达胶囊：洗浴 / 饮水 / 洗衣
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        HeroScenarioTile(
          icon = Icons.Rounded.Shower,
          title = "洗浴",
          subtitle = showerLabel,
          accent = Color(0xFF0284C7),
          modifier = Modifier.weight(1f),
          onClick = onQuickShower
        )
        HeroScenarioTile(
          icon = Icons.Rounded.LocalDrink,
          title = "饮水",
          subtitle = drinkLabel,
          accent = Color(0xFF0D9488),
          modifier = Modifier.weight(1f),
          onClick = onQuickDrink
        )
        HeroScenarioTile(
          icon = Icons.Rounded.LocalLaundryService,
          title = "洗衣",
          subtitle = laundryLabel,
          accent = Color(0xFF6366F1),
          modifier = Modifier.weight(1f),
          onClick = onQuickLaundry
        )
      }

      // 主题联动主扫码按钮
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(46.dp)
          .bounceClick(haptic = GlassHapticType.CONFIRM, onClick = onOpenScanner)
          .clip(RoundedCornerShape(16.dp))
          .background(Brush.horizontalGradient(colors = listOf(primary, secondary))),
        contentAlignment = Alignment.Center
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Icon(
            imageVector = Icons.Rounded.QrCodeScanner,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(19.dp)
          )
          Text(
            text = "统一扫一扫 · 自动识别设备",
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold
          )
        }
      }
    }
  }
}

@Composable
private fun HeroScenarioTile(
  icon: ImageVector,
  title: String,
  subtitle: String,
  accent: Color,
  modifier: Modifier = Modifier,
  onClick: () -> Unit
) {
  val isDark = LocalIsDarkTheme.current
  Column(
    modifier = modifier
      .bounceClick(haptic = GlassHapticType.TAP, onClick = onClick)
      .clip(RoundedCornerShape(18.dp))
      .background(accent.copy(alpha = if (isDark) 0.19f else 0.10f))
      .padding(horizontal = 10.dp, vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Box(
      modifier = Modifier
        .size(34.dp)
        .clip(CircleShape)
        .background(accent.copy(alpha = if (isDark) 0.28f else 0.16f)),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = icon,
        contentDescription = title,
        tint = accent,
        modifier = Modifier.size(18.dp)
      )
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

@Composable
private fun SavedDeviceGlassCard(
  device: SavedDevice,
  onClick: () -> Unit,
  onEdit: () -> Unit
) {
  val accent = categoryAccent(device.category)
  val isDark = LocalIsDarkTheme.current
  LiquidGlassSurface(
    shape = RoundedCornerShape(22.dp),
    style = defaultLiquidGlassStyle(isDark = isDark, accentTint = accent),
    elevation = 10.dp,
    modifier = Modifier
      .width(176.dp)
      .bounceCombinedClick(
        onClick = onClick,
        onLongClick = onEdit
      )
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = if (isDark) 0.24f else 0.14f)),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = categoryIcon(device.category),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp)
          )
        }
        Box(
          modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .bounceClick(haptic = GlassHapticType.TICK, onClick = onEdit),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = Icons.Rounded.MoreHoriz,
            contentDescription = "编辑设备",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
          )
        }
      }

      Text(
        text = device.name,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )

      Text(
        text = "${device.serviceLabel} · ${device.openVia.label}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }
  }
}

@Composable
private fun ServiceLiquidGlassCard(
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
  val accent = Color(service.accentHex)
  val isDark = LocalIsDarkTheme.current
  val badgeText = when {
    boundDeviceName != null -> "直达 · ${boundDeviceName.take(5)}"
    service.id == "zhuli_shower" -> when {
      installedPkg != null && adGuardActive -> "已装直开 · 护航中"
      installedPkg != null -> "已装直开 · 待开护航"
      else -> "未检测到 · 长按绑定"
    }
    service.id == "life798" -> when {
      hasZeroAd798Client -> "零广告客户端"
      installedPkg != null && adGuardActive -> "已装直开 · 护航中"
      installedPkg != null -> "已装直开"
      else -> "轻量直达"
    }
    service.id == "ujing" -> when {
      installedPkg != null && !preferLightMode && service.preferredMode != LaunchMode.ALIPAY_MINI_APP ->
        if (adGuardActive) "已装直开 · 护航中" else "已装直开"
      else -> "支付宝免App · 0广告"
    }
    service.preferredMode == LaunchMode.ALIPAY_SCAN -> "支付宝扫码"
    service.preferredMode == LaunchMode.WECHAT_SCAN -> "微信扫码"
    service.preferredMode == LaunchMode.WEBVIEW -> "浏览器打开"
    service.preferredMode == LaunchMode.ALIPAY_MINI_APP ->
      if (service.alipayAppId.isNotBlank()) "轻量 · 小程序" else "轻量直达"
    preferLightMode && service.preferredMode == LaunchMode.AUTO_SMART -> "轻量直达"
    installedPkg != null -> "已装应用"
    service.alipayAppId.isNotBlank() -> "轻量 · 小程序"
    else -> "轻量直达"
  }

  LiquidGlassSurface(
    shape = RoundedCornerShape(24.dp),
    style = defaultLiquidGlassStyle(isDark = isDark, accentTint = accent),
    elevation = 10.dp,
    modifier = modifier.bounceCombinedClick(
      onClick = onClick,
      onLongClick = onConfig
    )
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = if (isDark) 0.24f else 0.14f)),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = categoryIcon(service.category),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(21.dp)
          )
        }

        Box(
          modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .bounceClick(haptic = GlassHapticType.TICK, onClick = onConfig),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = Icons.Rounded.MoreHoriz,
            contentDescription = "配置服务",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
          )
        }
      }

      // 统一使用本应用自带的场景图标与中性排版，避免仿冒第三方应用标识
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = service.name,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = service.category.label,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }

      Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = if (isDark) 0.22f else 0.12f)
      ) {
        Text(
          text = badgeText,
          style = MaterialTheme.typography.labelSmall,
          color = if (isDark) accent.copy(alpha = 0.96f) else accent,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
      }
    }
  }
}

@Composable
private fun FloatingLiquidGlassDock(
  onShower: () -> Unit,
  onDrink: () -> Unit,
  onLaundry: () -> Unit,
  onScan: () -> Unit,
  modifier: Modifier = Modifier
) {
  val isDark = LocalIsDarkTheme.current
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val dockShape = RoundedCornerShape(999.dp)

  LiquidGlassSurface(
    shape = dockShape,
    style = defaultLiquidGlassStyle(isDark = isDark, accentTint = primary, elevated = true),
    elevation = 20.dp,
    rimWidth = 1.dp,
    modifier = modifier
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
      DockCompactItem(
        icon = Icons.Rounded.Shower,
        label = "洗浴",
        tint = Color(0xFF0284C7),
        onClick = onShower
      )
      DockCompactItem(
        icon = Icons.Rounded.LocalDrink,
        label = "饮水",
        tint = Color(0xFF0D9488),
        onClick = onDrink
      )
      DockCompactItem(
        icon = Icons.Rounded.LocalLaundryService,
        label = "洗衣",
        tint = Color(0xFF6366F1),
        onClick = onLaundry
      )

      // 右侧主色液态玻璃扫一扫胶囊（联动主题色）
      val scanStyle = LiquidGlassStyle(
        topTint = primary,
        bottomTint = secondary,
        sheenColor = Color.White.copy(alpha = 0.28f),
        rimStartColor = Color.White.copy(alpha = 0.78f),
        rimMidColor = Color.White.copy(alpha = 0.18f),
        rimEndColor = primary.copy(alpha = 0.45f),
        ambientGlowColor = primary.copy(alpha = 0.45f),
        shadowColor = primary.copy(alpha = 0.35f)
      )
      Box(
        modifier = Modifier
          .bounceClick(haptic = GlassHapticType.CONFIRM, onClick = onScan)
          .liquidGlass(
            shape = RoundedCornerShape(999.dp),
            style = scanStyle,
            elevation = 10.dp,
            rimWidth = 0.9.dp
          )
          .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
          Icon(
            imageVector = Icons.Rounded.QrCodeScanner,
            contentDescription = "统一扫一扫",
            tint = Color.White,
            modifier = Modifier.size(18.dp)
          )
          Text(
            text = "扫一扫",
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            maxLines = 1
          )
        }
      }
    }
  }
}

@Composable
private fun DockCompactItem(
  icon: ImageVector,
  label: String,
  tint: Color,
  onClick: () -> Unit
) {
  Column(
    modifier = Modifier
      .width(56.dp)
      .bounceClick(haptic = GlassHapticType.TAP, onClick = onClick)
      .clip(RoundedCornerShape(999.dp))
      .padding(vertical = 6.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(2.dp)
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = tint,
      modifier = Modifier.size(19.dp)
    )
    Text(
      text = label,
      fontSize = 11.sp,
      lineHeight = 13.sp,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1
    )
  }
}

private fun categoryIcon(category: ServiceCategory): ImageVector = when (category) {
  ServiceCategory.SHOWER -> Icons.Rounded.Shower
  ServiceCategory.DRINK -> Icons.Rounded.LocalDrink
  ServiceCategory.LAUNDRY -> Icons.Rounded.LocalLaundryService
  ServiceCategory.CAMPUS -> Icons.Rounded.School
  ServiceCategory.TOOL -> Icons.Rounded.QrCodeScanner
}

private fun buildServiceExitDetail(service: LifeServiceItem?): String {
  if (service == null) return "将打开对应的第三方服务"
  return if (ServiceLauncher.isCleartextHttpUrl(service.webUrl) &&
    service.preferredMode == LaunchMode.WEBVIEW
  ) {
    "该网页链接使用未加密的 http:// 协议，交由系统浏览器打开时请注意网络安全"
  } else {
    "将通过系统标准接口打开该服务的第三方入口"
  }
}

private fun buildDeviceExitDetail(rawContent: String, fallback: String): String {
  return if (ServiceLauncher.isCleartextHttpUrl(rawContent)) {
    "该链接使用未加密的 http:// 协议，交由外部应用或系统浏览器打开时请注意网络安全"
  } else {
    fallback
  }
}

private fun categoryAccent(category: ServiceCategory): Color = when (category) {
  ServiceCategory.SHOWER -> Color(0xFF0284C7)
  ServiceCategory.DRINK -> Color(0xFF0D9488)
  ServiceCategory.LAUNDRY -> Color(0xFF6366F1)
  ServiceCategory.CAMPUS -> Color(0xFFD97706)
  ServiceCategory.TOOL -> Color(0xFF0891B2)
}

@Composable
private fun AdShieldBannerCard(
  serviceEnabled: Boolean,
  ruleEnabled: Boolean,
  batteryIgnored: Boolean,
  totalSkippedCount: Int,
  monitoredCount: Int,
  onClick: () -> Unit
) {
  val active = serviceEnabled && ruleEnabled
  val needBatteryHint = active && !batteryIgnored
  val accent = if (active) Color(0xFF0D9488) else Color(0xFFD97706)
  val isDark = LocalIsDarkTheme.current
  LiquidGlassSurface(
    shape = RoundedCornerShape(22.dp),
    style = defaultLiquidGlassStyle(isDark = isDark, accentTint = accent),
    elevation = 10.dp,
    modifier = Modifier
      .fillMaxWidth()
      .bounceClick(haptic = GlassHapticType.TAP, onClick = onClick)
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 13.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Box(
        modifier = Modifier
          .size(38.dp)
          .clip(CircleShape)
          .background(accent.copy(alpha = if (isDark) 0.25f else 0.14f)),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = if (active) Icons.Rounded.GppGood else Icons.Rounded.GppMaybe,
          contentDescription = null,
          tint = accent,
          modifier = Modifier.size(21.dp)
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = when {
            active && needBatteryHint -> "五层护航中 · 建议设电池无限制"
            active -> "五层零广告护航运行中"
            else -> "开启内置自动跳广告护航"
          },
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          text = if (active) {
            "正保护 $monitoredCount 个应用 · 已自动跳过 $totalSkippedCount 次广告"
          } else {
            "专治住理生活/798开屏、摇一摇与居中弹窗 · 点此一键配置"
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = if (isDark) 0.25f else 0.14f)
      ) {
        Text(
          text = when {
            needBatteryHint -> "保活"
            active -> "管理"
            else -> "去开启"
          },
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = accent,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
      }
    }
  }
}
