package app.campus.lifehub.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.campus.lifehub.PendingShortcutAction
import app.campus.lifehub.model.LaunchMode
import app.campus.lifehub.model.LifeServiceItem
import app.campus.lifehub.model.SavedDevice
import app.campus.lifehub.routing.LaunchOutcome
import app.campus.lifehub.routing.QrParseResult
import app.campus.lifehub.routing.ServiceLauncher
import app.campus.lifehub.scanner.QrScannerScreen
import app.campus.lifehub.tools.DormBundlePayload
import app.campus.lifehub.ui.components.FloatingTabBar
import app.campus.lifehub.ui.components.HubTab
import app.campus.lifehub.ui.glass.AmbientGlassBackground
import app.campus.lifehub.ui.tabs.DirectTab
import app.campus.lifehub.ui.tabs.GuardSettingsTab
import app.campus.lifehub.ui.tabs.ToolboxTab
import app.campus.lifehub.ui.theme.LifeHubDesign
import kotlinx.coroutines.launch

private class PendingExit(
  val title: String,
  val detail: String,
  val confirmText: String,
  val action: () -> LaunchOutcome
)

/**
 * 希望校园主界面顶层容器：
 * - 三栏悬浮微磨砂导航（直达 / 工具箱 / 护航与设置），各 Tab 独立订阅状态，告别巨石文件与弹窗嵌套；
 * - 扫码与粘贴统一识别普通校园设备码与室友整套宿舍分享码（XWCB1:...）。
 */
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
  val allInstalledApps by viewModel.allInstalledApps.collectAsState()
  val adSkipServiceAlive by viewModel.adSkipServiceAlive.collectAsState()
  val adSkipConfig by viewModel.adSkipConfig.collectAsState()
  val updateUiState by viewModel.updateUiState.collectAsState()
  val timerSnapshot by viewModel.timerSnapshot.collectAsState()

  var selectedTab by rememberSaveable { mutableStateOf(HubTab.DIRECT) }
  var showScanner by rememberSaveable { mutableStateOf(false) }
  var showManualQr by rememberSaveable { mutableStateOf(false) }
  var showAddService by rememberSaveable { mutableStateOf(false) }
  var showDisclaimerReview by rememberSaveable { mutableStateOf(false) }
  var showOnboardingManual by rememberSaveable { mutableStateOf(false) }
  val showOnboarding = !state.onboardingCompleted || showOnboardingManual

  var qrParseResult by remember { mutableStateOf<QrParseResult?>(null) }
  var pendingBundleImport by remember { mutableStateOf<DormBundlePayload?>(null) }
  var shareBundlePayload by remember { mutableStateOf<String?>(null) }
  var editingService by remember { mutableStateOf<LifeServiceItem?>(null) }
  var editingDevice by remember { mutableStateOf<SavedDevice?>(null) }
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

  fun performExit() {
    val exit = pendingExit ?: return
    pendingExit = null
    val outcome = exit.action()
    showToast(outcome.message)
  }

  fun requestExit(exit: PendingExit, forceConfirm: Boolean = false) {
    if (state.quickDirectLaunch && !forceConfirm) {
      val outcome = exit.action()
      showToast(outcome.message)
    } else {
      pendingExit = exit
    }
  }

  /**
   * 统一处理扫码或粘贴的二维码文本：
   * 1. 若是室友整套宿舍分享码（XWCB1:...），弹出预览确认批量去重导入；
   * 2. 若已收藏且开启扫码秒跳，0 停留直接拉起；
   * 3. 其余走常规二维码识别结果面板。
   */
  fun handleDecodedQrOrShareCode(rawCode: String, fromCamera: Boolean) {
    if (viewModel.isDormBundlePayload(rawCode)) {
      viewModel.decodeDormBundle(rawCode)
        .onSuccess { payload ->
          pendingBundleImport = payload
        }
        .onFailure { err ->
          showToast("室友分享码无效：${err.message ?: "请重新扫描或复制"}")
        }
      return
    }
    if (fromCamera) {
      val known = viewModel.findSavedDeviceByQr(rawCode)
      if (known != null && state.autoLaunchKnownDevice) {
        val outcome = viewModel.launchDevice(known)
        showToast("已识别收藏设备「${known.name}」 · ${outcome.message}")
        return
      }
    }
    qrParseResult = viewModel.parseQr(rawCode)
  }

  fun openDormShareDialog() {
    viewModel.encodeDormShareBundle()
      .onSuccess { encoded ->
        shareBundlePayload = encoded
      }
      .onFailure { err ->
        showToast(err.message ?: "请先收藏至少 1 台宿舍设备")
      }
  }

  LaunchedEffect(state.disclaimerAccepted) {
    if (state.disclaimerAccepted) {
      viewModel.triggerStartupAutoCheckIfEnabled()
    }
  }

  // 处理下拉磁贴 / 桌面快捷图标传入的快捷指令
  LaunchedEffect(pendingAction, state.disclaimerAccepted, showOnboarding) {
    val action = pendingAction ?: return@LaunchedEffect
    if (!state.disclaimerAccepted || showOnboarding) return@LaunchedEffect
    onPendingActionConsumed()
    when (action) {
      PendingShortcutAction.OpenScanner -> showScanner = true
      PendingShortcutAction.TriggerShower -> requestExit(
        PendingExit("洗浴 · 热水", "将打开你为该场景绑定的服务", "打开") { viewModel.launchShowerShortcut() }
      )
      PendingShortcutAction.TriggerDrink -> requestExit(
        PendingExit("直饮 · 开水", "将打开你为该场景绑定的服务", "打开") { viewModel.launchDrinkShortcut() }
      )
      PendingShortcutAction.TriggerLaundry -> requestExit(
        PendingExit("校园洗衣", "将打开你为该场景绑定的服务", "打开") { viewModel.launchLaundryShortcut() }
      )
      is PendingShortcutAction.LaunchService -> {
        val svc = state.services.firstOrNull { it.id == action.serviceId }
        requestExit(
          PendingExit(svc?.name ?: "该服务", buildServiceExitDetail(svc), "打开") {
            viewModel.launchServiceById(action.serviceId)
          }
        )
      }
      is PendingShortcutAction.LaunchDevice -> {
        val dev = state.devices.firstOrNull { it.id == action.deviceId }
        requestExit(
          PendingExit(
            dev?.name ?: "该设备",
            buildDeviceExitDetail(dev?.rawQrContent.orEmpty(), "将用该设备的收藏记录交由对应应用打开"),
            "打开"
          ) { viewModel.launchDeviceById(action.deviceId) }
        )
      }
    }
  }

  // 首启免责声明闸门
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
        handleDecodedQrOrShareCode(code, fromCamera = true)
      },
      onOpenManualPaste = {
        showScanner = false
        showManualQr = true
      },
      onDismiss = { showScanner = false }
    )
    return
  }

  val hasSettingsBadge = (updateUiState.latestCheck?.hasNewerApk == true) ||
    !(adSkipServiceAlive && adSkipConfig.enabled)

  AmbientGlassBackground {
    Box(modifier = Modifier.fillMaxSize()) {
      when (selectedTab) {
        HubTab.DIRECT -> DirectTab(
          viewModel = viewModel,
          onOpenScanner = { showScanner = true },
          onOpenManualQr = { showManualQr = true },
          onQuickShower = {
            requestExit(
              PendingExit("洗浴 · 热水", "将打开你为该场景绑定的服务", "打开") {
                viewModel.launchShowerShortcut()
              }
            )
          },
          onQuickDrink = {
            requestExit(
              PendingExit("直饮 · 开水", "将打开你为该场景绑定的服务", "打开") {
                viewModel.launchDrinkShortcut()
              }
            )
          },
          onQuickLaundry = {
            requestExit(
              PendingExit("校园洗衣", "将打开你为该场景绑定的服务", "打开") {
                viewModel.launchLaundryShortcut()
              }
            )
          },
          onLaunchDevice = { device ->
            requestExit(
              PendingExit(
                title = device.name,
                detail = buildDeviceExitDetail(device.rawQrContent, "将用这台设备的收藏记录交由对应应用打开"),
                confirmText = "打开",
                action = { viewModel.launchDevice(device) }
              )
            )
          },
          onEditDevice = { editingDevice = it },
          onShareDormBundle = ::openDormShareDialog,
          onLaunchService = { svc ->
            requestExit(
              PendingExit(
                title = svc.name,
                detail = buildServiceExitDetail(svc),
                confirmText = "打开",
                action = { viewModel.launchService(svc) }
              )
            )
          },
          onEditService = { editingService = it },
          onOpenAddService = { showAddService = true },
          onNavigateToToolbox = { selectedTab = HubTab.TOOLBOX },
          onNavigateToGuardSettings = {
            viewModel.refreshAdShieldStatus()
            selectedTab = HubTab.GUARD_SETTINGS
          }
        )

        HubTab.TOOLBOX -> ToolboxTab(
          viewModel = viewModel,
          onShareDormBundle = ::openDormShareDialog,
          onImportBundleText = { showManualQr = true },
          onShowToast = ::showToast
        )

        HubTab.GUARD_SETTINGS -> GuardSettingsTab(
          viewModel = viewModel,
          onShowToast = ::showToast,
          onReopenOnboarding = { showOnboardingManual = true },
          onShowDisclaimer = { showDisclaimerReview = true }
        )
      }

      FloatingTabBar(
        selectedTab = selectedTab,
        onSelectTab = { tab ->
          if (tab == HubTab.GUARD_SETTINGS) {
            viewModel.refreshAdShieldStatus()
          }
          selectedTab = tab
        },
        hasActiveTimer = timerSnapshot.isActive,
        hasSettingsBadge = hasSettingsBadge,
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
      )

      SnackbarHost(
        hostState = snackbarHostState,
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(bottom = 78.dp, start = 16.dp, end = 16.dp)
      )
    }
  }

  // ===== 按需轻量交互弹窗 =====

  if (showManualQr) {
    ManualQrDialog(
      onAnalyze = { raw ->
        showManualQr = false
        handleDecodedQrOrShareCode(raw, fromCamera = false)
      },
      onDismiss = { showManualQr = false }
    )
  }

  shareBundlePayload?.let { payload ->
    DormShareBundleDialog(
      deviceCount = state.devices.size,
      encodedPayload = payload,
      onCopyPayload = {
        ServiceLauncher.copyToClipboard(context, "希望校园室友分享码", payload)
        showToast("已复制整套宿舍分享码，发给室友粘贴即可导入")
      },
      onDismiss = { shareBundlePayload = null }
    )
  }

  pendingBundleImport?.let { bundle ->
    val colors = LifeHubDesign.colors
    AlertDialog(
      onDismissRequest = { pendingBundleImport = null },
      shape = RoundedCornerShape(22.dp),
      title = {
        Text(
          if (bundle.dormLabel.isNotBlank()) "导入室友宿舍设备（${bundle.dormLabel}）"
          else "导入室友分享的宿舍设备"
        )
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "共包含 ${bundle.devices.size} 台设备，导入时会自动去重，绝不覆盖你原有的设备：",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
          )
          bundle.devices.take(8).forEach { dev ->
            Text(
              text = "• ${dev.name}（${dev.category.label}）",
              style = MaterialTheme.typography.bodyMedium,
              color = colors.textPrimary
            )
          }
          if (bundle.devices.size > 8) {
            Text(
              text = "…以及另外 ${bundle.devices.size - 8} 台设备",
              style = MaterialTheme.typography.bodySmall,
              color = colors.textTertiary
            )
          }
        }
      },
      confirmButton = {
        Button(onClick = {
          val merge = viewModel.importDormBundleDevices(bundle)
          pendingBundleImport = null
          selectedTab = HubTab.DIRECT
          showToast(
            when {
              merge.addedCount > 0 && merge.skippedCount > 0 ->
                "已导入 ${merge.addedCount} 台新设备（自动跳过 ${merge.skippedCount} 台重复）"
              merge.addedCount > 0 ->
                "成功导入 ${merge.addedCount} 台宿舍设备！"
              else ->
                "这 ${merge.skippedCount} 台设备你都收藏过了，无需重复导入"
            }
          )
        }) { Text("批量导入") }
      },
      dismissButton = {
        TextButton(onClick = { pendingBundleImport = null }) { Text("取消") }
      }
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
      shape = RoundedCornerShape(22.dp),
      title = { Text("即将离开本应用") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(exit.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
          Text(exit.detail, style = MaterialTheme.typography.bodySmall, color = LifeHubDesign.colors.textSecondary)
          Text("本应用仅通过系统标准接口跳转，不代操作任何第三方账号。", style = MaterialTheme.typography.bodySmall)
        }
      },
      confirmButton = { TextButton(onClick = { performExit() }) { Text(exit.confirmText) } },
      dismissButton = { TextButton(onClick = { pendingExit = null }) { Text("取消") } }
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

  if (showOnboarding) {
    OnboardingCampusSheet(
      catalogInstalledIds = catalogInstalledIds,
      onComplete = { selectedIds ->
        viewModel.completeOnboarding(selectedIds)
        showOnboardingManual = false
        showToast("已为你定制希望校园首页与下拉磁贴")
      },
      onSkip = {
        viewModel.skipOnboarding()
        showOnboardingManual = false
      }
    )
  }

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
