package app.campus.lifehub.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.campus.lifehub.adblock.AdShieldPresets
import app.campus.lifehub.adblock.AdShieldSystemHelper
import app.campus.lifehub.adblock.AdSkipRuleConfig
import app.campus.lifehub.adblock.AdSkipStore
import app.campus.lifehub.adblock.CapturedCandidateNode
import app.campus.lifehub.data.LifeHubStore
import app.campus.lifehub.data.ServicePresets
import app.campus.lifehub.model.AppThemeMode
import app.campus.lifehub.model.DeviceOpenChannel
import app.campus.lifehub.model.GlassThemePalette
import app.campus.lifehub.model.InstalledAppInfo
import app.campus.lifehub.model.LaunchMode
import app.campus.lifehub.model.LifeHubState
import app.campus.lifehub.model.LifeServiceItem
import app.campus.lifehub.model.SavedDevice
import app.campus.lifehub.model.ServiceCategory
import app.campus.lifehub.model.TileBindings
import app.campus.lifehub.routing.LaunchOutcome
import app.campus.lifehub.routing.QrParseResult
import app.campus.lifehub.routing.QrRouter
import app.campus.lifehub.routing.ServiceLauncher
import app.campus.lifehub.tile.BaseQuickLaunchTileService
import app.campus.lifehub.tools.BundleMergeResult
import app.campus.lifehub.tools.ContactCategory
import app.campus.lifehub.tools.DormBundleCodec
import app.campus.lifehub.tools.DormBundlePayload
import app.campus.lifehub.tools.DormContactHelper
import app.campus.lifehub.tools.DormContactMemo
import app.campus.lifehub.tools.DormTimerManager
import app.campus.lifehub.tools.DormToolsState
import app.campus.lifehub.tools.DormToolsStore
import app.campus.lifehub.tools.PickupMemoItem
import app.campus.lifehub.tools.TimerCategory
import app.campus.lifehub.tools.TimerTickSnapshot
import app.campus.lifehub.update.ApkInstallOutcome
import app.campus.lifehub.update.RemoteUpdateManager
import app.campus.lifehub.update.UpdateUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class LifeHubViewModel(application: Application) : AndroidViewModel(application) {

  private val store = LifeHubStore(application)

  private val _state = MutableStateFlow(store.load())
  val state: StateFlow<LifeHubState> = _state.asStateFlow()

  private val _installedPackages = MutableStateFlow<Map<String, String?>>(emptyMap())
  val installedPackages: StateFlow<Map<String, String?>> = _installedPackages.asStateFlow()

  private val _catalogInstalledIds = MutableStateFlow<Set<String>>(emptySet())
  val catalogInstalledIds: StateFlow<Set<String>> = _catalogInstalledIds.asStateFlow()

  private val _alipayInstalled = MutableStateFlow(false)
  val alipayInstalled: StateFlow<Boolean> = _alipayInstalled.asStateFlow()

  private val _wechatInstalled = MutableStateFlow(false)
  val wechatInstalled: StateFlow<Boolean> = _wechatInstalled.asStateFlow()

  private val _allInstalledApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
  val allInstalledApps: StateFlow<List<InstalledAppInfo>> = _allInstalledApps.asStateFlow()

  private val _adSkipServiceEnabled = MutableStateFlow(false)
  val adSkipServiceEnabled: StateFlow<Boolean> = _adSkipServiceEnabled.asStateFlow()

  private val _adSkipServiceAlive = MutableStateFlow(false)
  val adSkipServiceAlive: StateFlow<Boolean> = _adSkipServiceAlive.asStateFlow()

  private val _batteryOptimizationIgnored = MutableStateFlow(false)
  val batteryOptimizationIgnored: StateFlow<Boolean> = _batteryOptimizationIgnored.asStateFlow()

  private val _hasZeroAd798Client = MutableStateFlow(false)
  val hasZeroAd798Client: StateFlow<Boolean> = _hasZeroAd798Client.asStateFlow()

  val adSkipConfig: StateFlow<AdSkipRuleConfig> = AdSkipStore.config
  val captureUntilMs: StateFlow<Long> = AdSkipStore.captureUntilMs
  val capturedCandidates: StateFlow<List<CapturedCandidateNode>> = AdSkipStore.capturedCandidates

  // 宿舍实用工具箱状态流与倒计时实时流（独立于主配置状态，减少跨 Tab 无效重组）
  val dormToolsState: StateFlow<DormToolsState> = DormToolsStore.stateFlow(application)
  val timerSnapshot: StateFlow<TimerTickSnapshot> = DormTimerManager.snapshot

  private val _updateUiState = MutableStateFlow(
    RemoteUpdateManager.getLocalVersion(application).let { (code, name) ->
      UpdateUiState(localVersionCode = code, localVersionName = name)
    }
  )
  val updateUiState: StateFlow<UpdateUiState> = _updateUiState.asStateFlow()
  private var startupUpdateChecked = false

  private val persistQueue = Channel<LifeHubState>(Channel.CONFLATED)

  init {
    AdSkipStore.ensureLoaded(application)
    DormToolsStore.ensureLoaded(application)
    DormTimerManager.ensureInitialized(application)
    refreshAdShieldStatus()
    refreshInstallationStatus(force = true)
    viewModelScope.launch(Dispatchers.IO) {
      for (snapshot in persistQueue) {
        runCatching { store.save(snapshot) }
      }
    }
  }

  fun refreshAdShieldStatus() {
    val ctx = getApplication<Application>()
    _adSkipServiceEnabled.value = AdShieldSystemHelper.isAccessibilityServiceEnabled(ctx)
    _adSkipServiceAlive.value = AdShieldSystemHelper.isAccessibilityServiceAlive(ctx)
    _batteryOptimizationIgnored.value = AdShieldSystemHelper.isIgnoringBatteryOptimizations(ctx)
    DormTimerManager.refreshNow(ctx)
  }

  fun setAdSkipEnabled(enabled: Boolean) {
    AdSkipStore.update(getApplication()) { it.copy(enabled = enabled) }
  }

  fun setAdSkipGestureFallback(enabled: Boolean) {
    AdSkipStore.update(getApplication()) { it.copy(enableGestureFallback = enabled) }
  }

  fun setAdSkipToast(enabled: Boolean) {
    AdSkipStore.update(getApplication()) { it.copy(showSkipToast = enabled) }
  }

  fun toggleMonitoredPackage(pkg: String) {
    if (pkg in AdShieldPresets.protectedSensitivePackages) return
    AdSkipStore.update(getApplication()) { st ->
      val next = if (pkg in st.monitoredPackages) st.monitoredPackages - pkg else st.monitoredPackages + pkg
      st.copy(monitoredPackages = next)
    }
  }

  fun addCustomSkipKeyword(keyword: String) {
    val clean = keyword.trim()
    if (clean.isBlank()) return
    AdSkipStore.update(getApplication()) { st ->
      if (st.customSkipKeywords.any { it.equals(clean, ignoreCase = true) }) st
      else st.copy(customSkipKeywords = st.customSkipKeywords + clean)
    }
  }

  fun removeCustomSkipKeyword(keyword: String) {
    AdSkipStore.update(getApplication()) { st ->
      st.copy(customSkipKeywords = st.customSkipKeywords.filterNot { it == keyword })
    }
  }

  fun addCustomSkipViewId(viewIdShort: String) {
    val clean = viewIdShort.trim()
    if (clean.length < 3) return
    AdSkipStore.update(getApplication()) { st ->
      if (st.customSkipViewIds.any { it.equals(clean, ignoreCase = true) }) st
      else st.copy(customSkipViewIds = st.customSkipViewIds + clean)
    }
  }

  fun removeCustomSkipViewId(viewIdShort: String) {
    AdSkipStore.update(getApplication()) { st ->
      st.copy(customSkipViewIds = st.customSkipViewIds.filterNot { it == viewIdShort })
    }
  }

  fun startAdCaptureWindow() {
    AdSkipStore.startCaptureWindow(durationMs = 35_000L)
  }

  fun stopAdCaptureWindow() {
    AdSkipStore.stopCaptureWindow()
  }

  fun clearCapturedCandidates() {
    AdSkipStore.clearCapturedCandidates()
  }

  fun clearAdSkipLogs() {
    AdSkipStore.update(getApplication()) { it.copy(recentLogs = emptyList()) }
  }

  private var lastInstallScanAt = 0L

  fun refreshInstallationStatus(force: Boolean = false) {
    val ctx = getApplication<Application>()
    val now = SystemClock.elapsedRealtime()
    if (!force && lastInstallScanAt != 0L && now - lastInstallScanAt < INSTALL_SCAN_MIN_INTERVAL_MS) {
      return
    }
    lastInstallScanAt = now
    val currentServices = _state.value.services
    viewModelScope.launch(Dispatchers.IO) {
      val map = currentServices.associate { svc ->
        svc.id to ServiceLauncher.resolveInstalledPackageForService(ctx, svc)
      }
      _installedPackages.value = map
      val coreIds = setOf("zhuli_shower", "life798", "ujing")
      val detectedCorePkgs = coreIds.mapNotNull { map[it] }
        .filter { it !in AdShieldPresets.protectedSensitivePackages }
      if (detectedCorePkgs.isNotEmpty()) {
        AdSkipStore.update(ctx) { st ->
          if (detectedCorePkgs.all { it in st.monitoredPackages }) st
          else st.copy(monitoredPackages = st.monitoredPackages + detectedCorePkgs)
        }
      }
      _catalogInstalledIds.value = ServicePresets.allCampusCatalog()
        .filter { ServiceLauncher.resolveInstalledPackageForService(ctx, it) != null }
        .map { it.id }
        .toSet()
      _alipayInstalled.value = ServiceLauncher.isPackageInstalled(ctx, ServiceLauncher.ALIPAY_PACKAGE)
      _wechatInstalled.value = ServiceLauncher.isPackageInstalled(ctx, ServiceLauncher.WECHAT_PACKAGE)
      _hasZeroAd798Client.value = ServiceLauncher.hasZeroAdLife798Client(ctx)
    }
  }

  fun loadInstalledAppsList(force: Boolean = false) {
    if (!force && _allInstalledApps.value.isNotEmpty()) return
    val ctx = getApplication<Application>()
    viewModelScope.launch(Dispatchers.IO) {
      _allInstalledApps.value = ServiceLauncher.listLaunchableApps(ctx)
    }
  }

  private fun persistAsync(snapshot: LifeHubState) {
    persistQueue.trySend(snapshot)
  }

  private fun updateState(
    refreshPackages: Boolean = false,
    refreshTiles: Boolean = false,
    transform: (LifeHubState) -> LifeHubState
  ) {
    var updatedSnapshot: LifeHubState? = null
    _state.update { current ->
      transform(current).also { updatedSnapshot = it }
    }
    updatedSnapshot?.let(::persistAsync)
    if (refreshPackages) {
      refreshInstallationStatus(force = true)
    }
    if (refreshTiles) {
      BaseQuickLaunchTileService.requestRefreshAll(getApplication())
    }
  }

  fun setThemeMode(mode: AppThemeMode) {
    updateState { it.copy(themeMode = mode) }
  }

  fun setThemePalette(palette: GlassThemePalette) {
    updateState { it.copy(themePalette = palette, useDynamicColor = false) }
  }

  fun setUseDynamicColor(enabled: Boolean) {
    updateState { it.copy(useDynamicColor = enabled) }
  }

  fun setPreferNoAppMode(enabled: Boolean) {
    updateState { it.copy(preferNoAppMode = enabled) }
  }

  fun setQuickDirectLaunch(enabled: Boolean) {
    updateState { it.copy(quickDirectLaunch = enabled) }
  }

  fun setAutoLaunchKnownDevice(enabled: Boolean) {
    updateState { it.copy(autoLaunchKnownDevice = enabled) }
  }

  fun setUpdateSourceUrl(url: String) {
    val clean = url.trim().ifBlank { RemoteUpdateManager.DEFAULT_UPDATE_SOURCE }
    updateState { it.copy(updateSourceUrl = clean) }
    _updateUiState.update {
      it.copy(
        statusMessage = "已保存更新源：$clean",
        latestCheck = null,
        readyApkPath = null,
        readyApkSha256 = null
      )
    }
  }

  fun setAllowNetworkUpdate(enabled: Boolean) {
    updateState { it.copy(allowNetworkUpdate = enabled) }
    _updateUiState.update {
      it.copy(statusMessage = if (enabled) "已开启联网远程更新" else "已切回纯离线模式，不再发起网络请求")
    }
  }

  fun setAutoCheckUpdateOnLaunch(enabled: Boolean) {
    updateState { it.copy(autoCheckUpdateOnLaunch = enabled) }
  }

  fun triggerStartupAutoCheckIfEnabled() {
    if (startupUpdateChecked) return
    val st = _state.value
    if (!st.allowNetworkUpdate || !st.autoCheckUpdateOnLaunch) return
    startupUpdateChecked = true
    checkAppUpdate(silent = true)
    syncRemoteAdRules(silent = true)
  }

  fun checkAppUpdate(silent: Boolean = false) {
    val st = _state.value
    if (!st.allowNetworkUpdate) {
      if (!silent) {
        _updateUiState.update { it.copy(statusMessage = "当前处于纯离线模式，请先开启「允许联网远程更新」") }
      }
      return
    }
    if (_updateUiState.value.checkingUpdate) return
    _updateUiState.update {
      it.copy(
        checkingUpdate = true,
        statusMessage = if (silent) it.statusMessage else "正在并发检查多源最新版本…"
      )
    }
    val ctx = getApplication<Application>()
    viewModelScope.launch(Dispatchers.IO) {
      val result = RemoteUpdateManager.checkAppUpdate(ctx, st.updateSourceUrl)
      result.onSuccess { outcome ->
        _updateUiState.update { current ->
          val manifestSha = outcome.manifest.apkSha256.trim()
          val keepCachedApk = current.readyApkPath != null &&
            !current.readyApkSha256.isNullOrBlank() &&
            current.readyApkSha256.equals(manifestSha, ignoreCase = true)
          current.copy(
            checkingUpdate = false,
            latestCheck = outcome,
            readyApkPath = if (keepCachedApk) current.readyApkPath else null,
            readyApkSha256 = if (keepCachedApk) current.readyApkSha256 else null,
            statusMessage = when {
              outcome.hasNewerApk -> "发现新版 v${outcome.manifest.versionName}，可一键原地升级"
              outcome.manifest.versionCode > outcome.localVersionCode && !outcome.isSdkCompatible ->
                "发现新版 v${outcome.manifest.versionName}，但需要 Android API ${outcome.manifest.minAndroidSdk}+"
              silent -> current.statusMessage
              else -> "当前已是最新版本（v${outcome.localVersionName}）"
            }
          )
        }
      }.onFailure { err ->
        _updateUiState.update {
          it.copy(
            checkingUpdate = false,
            statusMessage = if (silent) it.statusMessage else "检查更新失败：${err.message ?: "请检查网络或更新源"}"
          )
        }
      }
    }
  }

  fun syncRemoteAdRules(silent: Boolean = false) {
    val st = _state.value
    if (!st.allowNetworkUpdate) {
      if (!silent) {
        _updateUiState.update { it.copy(statusMessage = "当前处于纯离线模式，无法拉取云端规则") }
      }
      return
    }
    if (_updateUiState.value.syncingRules) return
    _updateUiState.update {
      it.copy(
        syncingRules = true,
        statusMessage = if (silent) it.statusMessage else "正在并发同步云端跳广告规则…"
      )
    }
    val ctx = getApplication<Application>()
    viewModelScope.launch(Dispatchers.IO) {
      val result = RemoteUpdateManager.fetchRemoteAdRules(st.updateSourceUrl)
      result.onSuccess { synced ->
        val p = synced.payload
        AdSkipStore.applyRemoteRules(
          context = ctx,
          version = p.rulesVersion,
          updatedAt = p.updatedAt,
          keywords = p.skipKeywords,
          viewIds = p.skipViewIds,
          extraMonitoredPackages = p.recommendedPackages
        )
        _updateUiState.update {
          it.copy(
            syncingRules = false,
            statusMessage = if (silent) {
              it.statusMessage
            } else {
              "云端跳广告规则已更新至 v${p.rulesVersion}（${p.skipKeywords.size} 词 / ${p.skipViewIds.size} ID），立即生效"
            }
          )
        }
      }.onFailure { err ->
        _updateUiState.update {
          it.copy(
            syncingRules = false,
            statusMessage = if (silent) it.statusMessage else "同步规则失败：${err.message ?: "请检查网络"}"
          )
        }
      }
    }
  }

  fun downloadAndInstallLatestApk(onNeedInstallPermission: () -> Unit, onFeedback: (String) -> Unit) {
    val st = _state.value
    val ui = _updateUiState.value
    val check = ui.latestCheck ?: run {
      onFeedback("请先检查新版本")
      return
    }
    val ctx = getApplication<Application>()
    val expectedSha = check.manifest.apkSha256.trim()
    val cachedPath = ui.readyApkPath
    if (!cachedPath.isNullOrBlank()) {
      val cachedFile = File(cachedPath)
      // 复用缓存安装前强制重新核验 SHA-256，防止旧包残留或文件损坏
      if (cachedFile.exists() && RemoteUpdateManager.verifyFileSha256(cachedFile, expectedSha)) {
        when (val outcome = RemoteUpdateManager.launchApkInstaller(ctx, cachedFile, expectedSha256 = expectedSha)) {
          ApkInstallOutcome.LaunchedInstaller -> onFeedback("已唤起系统安装器，请点更新完成原地升级")
          ApkInstallOutcome.NeedInstallPermission -> onNeedInstallPermission()
          is ApkInstallOutcome.Failed -> onFeedback(outcome.message)
        }
        return
      } else {
        runCatching { cachedFile.delete() }
        _updateUiState.update { it.copy(readyApkPath = null, readyApkSha256 = null) }
      }
    }
    if (!st.allowNetworkUpdate || ui.downloadingApk) return

    _updateUiState.update {
      it.copy(downloadingApk = true, downloadProgress = 0f, statusMessage = "正在下载新版安装包…")
    }
    viewModelScope.launch(Dispatchers.IO) {
      val dl = RemoteUpdateManager.downloadAndVerifyApk(
        context = ctx,
        manifest = check.manifest,
        sourceBaseUrl = check.resolvedSourceUrl,
        onProgress = { pct ->
          _updateUiState.update { it.copy(downloadProgress = pct) }
        }
      )
      dl.onSuccess { file ->
        _updateUiState.update {
          it.copy(
            downloadingApk = false,
            downloadProgress = 1f,
            readyApkPath = file.absolutePath,
            readyApkSha256 = expectedSha,
            statusMessage = "下载完成且 SHA-256 校验通过，正在调起安装器…"
          )
        }
        when (val installOutcome = RemoteUpdateManager.launchApkInstaller(ctx, file, expectedSha256 = expectedSha)) {
          ApkInstallOutcome.LaunchedInstaller -> onFeedback("SHA-256 校验通过，已唤起系统安装器")
          ApkInstallOutcome.NeedInstallPermission -> onNeedInstallPermission()
          is ApkInstallOutcome.Failed -> onFeedback(installOutcome.message)
        }
      }.onFailure { err ->
        _updateUiState.update {
          it.copy(
            downloadingApk = false,
            downloadProgress = 0f,
            readyApkPath = null,
            readyApkSha256 = null,
            statusMessage = "下载/校验失败：${err.message ?: "请稍后重试"}"
          )
        }
      }
    }
  }

  // ==================== 宿舍实用工具箱（倒计时 / 取件码 / 应急备忘 / 分享码） ====================

  fun startTimerPreset(presetId: String): TimerTickSnapshot =
    DormTimerManager.startPreset(getApplication(), presetId)

  fun startCustomTimer(minutes: Int, label: String, category: TimerCategory = TimerCategory.CUSTOM): TimerTickSnapshot =
    DormTimerManager.startCustom(getApplication(), minutes, label, category)

  fun pauseTimer(): TimerTickSnapshot = DormTimerManager.pause(getApplication())

  fun resumeTimer(): TimerTickSnapshot = DormTimerManager.resume(getApplication())

  fun extendTimerMinutes(extraMinutes: Int = 5): TimerTickSnapshot =
    DormTimerManager.extendMinutes(getApplication(), extraMinutes)

  fun cancelTimer() = DormTimerManager.cancel(getApplication())

  fun acknowledgeFinishedTimer() = DormTimerManager.acknowledgeFinished(getApplication())

  fun addPickupFromSms(rawText: String): Result<List<PickupMemoItem>> =
    DormToolsStore.addPickupFromSms(getApplication(), rawText)

  fun addPickupManual(stationName: String, pickupCode: String, courierBrand: String = ""): Result<PickupMemoItem> =
    DormToolsStore.addPickupManual(getApplication(), stationName, pickupCode, courierBrand)

  fun setPickupDone(id: String, pickedUp: Boolean) =
    DormToolsStore.setPickupDone(getApplication(), id, pickedUp)

  fun deletePickupMemo(id: String) =
    DormToolsStore.deletePickupMemo(getApplication(), id)

  fun archiveCompletedPickups(): Int =
    DormToolsStore.archiveCompletedPickups(getApplication())

  fun updateContactMemo(id: String, phoneNumber: String, locationOrNote: String? = null, title: String? = null) =
    DormToolsStore.updateContactMemo(getApplication(), id, phoneNumber, locationOrNote, title)

  fun addCustomContactMemo(
    title: String,
    phoneNumber: String,
    locationOrNote: String = "",
    category: ContactCategory = ContactCategory.CUSTOM
  ): Result<DormContactMemo> =
    DormToolsStore.addCustomContactMemo(getApplication(), title, phoneNumber, locationOrNote, category)

  fun deleteContactMemo(id: String) =
    DormToolsStore.deleteContactMemo(getApplication(), id)

  fun openContactDialer(phoneNumber: String): Boolean =
    DormContactHelper.openDialer(getApplication(), phoneNumber)

  fun encodeDormShareBundle(dormLabel: String = ""): Result<String> =
    DormBundleCodec.encodeBundle(_state.value.devices, dormLabel = dormLabel)

  fun isDormBundlePayload(raw: String): Boolean = DormBundleCodec.isBundlePayload(raw)

  fun decodeDormBundle(raw: String): Result<DormBundlePayload> = DormBundleCodec.decodeBundle(raw)

  fun importDormBundleDevices(payload: DormBundlePayload): BundleMergeResult {
    val result = DormBundleCodec.mergeDevices(
      existing = _state.value.devices,
      incoming = payload.devices
    )
    if (result.addedCount > 0) {
      updateState(refreshTiles = true) { st ->
        st.copy(devices = result.mergedDevices)
      }
    }
    return result
  }

  // ==================== 校园服务与收藏设备核心逻辑 ====================

  fun findSavedDeviceByQr(rawQr: String): SavedDevice? {
    val clean = rawQr.trim()
    if (clean.isBlank()) return null
    return _state.value.devices.firstOrNull { it.rawQrContent.trim() == clean }
  }

  fun updateTileBindings(bindings: TileBindings) {
    updateState(refreshTiles = true) { it.copy(tileBindings = bindings) }
  }

  fun completeOnboarding(selectedIds: Set<String>) {
    val catalog = ServicePresets.allCampusCatalog()
    val picked = catalog.filter { it.id in selectedIds }
    val scanTools = catalog.filter { it.id == "alipay_scan" || it.id == "wechat_scan" }
    val finalServices = (picked + scanTools).distinctBy { it.id }
      .ifEmpty { ServicePresets.defaultServices() }

    val showerTarget = finalServices.firstOrNull { it.category == ServiceCategory.SHOWER }?.id
      ?: _state.value.tileBindings.showerTargetServiceId
    val drinkTarget = finalServices.firstOrNull { it.category == ServiceCategory.DRINK }?.id
      ?: _state.value.tileBindings.drinkTargetServiceId
    val laundryTarget = finalServices.firstOrNull { it.category == ServiceCategory.LAUNDRY }?.id
      ?: _state.value.tileBindings.laundryTargetServiceId

    updateState(refreshPackages = true, refreshTiles = true) { st ->
      st.copy(
        onboardingCompleted = true,
        services = finalServices,
        tileBindings = st.tileBindings.copy(
          showerTargetServiceId = showerTarget,
          showerTargetDeviceId = null,
          drinkTargetServiceId = drinkTarget,
          drinkTargetDeviceId = null,
          laundryTargetServiceId = laundryTarget,
          laundryTargetDeviceId = null
        )
      )
    }
  }

  fun skipOnboarding() {
    updateState { it.copy(onboardingCompleted = true) }
  }

  fun acceptDisclaimer() {
    updateState { it.copy(disclaimerAccepted = true) }
  }

  fun bindAlipayAppIdToService(serviceId: String, appId: String): Boolean {
    val cleanId = appId.trim()
    if (cleanId.isBlank()) return false
    var matched = false
    updateState { st ->
      st.copy(
        services = st.services.map { svc ->
          if (svc.id == serviceId) {
            matched = true
            svc.copy(alipayAppId = cleanId)
          } else {
            svc
          }
        }
      )
    }
    return matched
  }

  fun parseQr(raw: String): QrParseResult = QrRouter.parse(raw, _state.value.services)

  fun launchService(service: LifeServiceItem): LaunchOutcome {
    val ctx = getApplication<Application>()
    val boundDevice = service.boundDeviceId?.let { id ->
      _state.value.devices.firstOrNull { it.id == id }
    }
    val outcome = ServiceLauncher.launchService(
      context = ctx,
      service = service,
      boundDevice = boundDevice,
      preferNoAppMode = _state.value.preferNoAppMode
    )
    if (outcome.success) {
      DormToolsStore.recordUsageForCategory(ctx, service.category, service.name)
      updateState { st ->
        st.copy(
          services = st.services.map {
            if (it.id == service.id) it.copy(useCount = it.useCount + 1) else it
          }
        )
      }
    }
    return outcome
  }

  fun launchServiceById(serviceId: String): LaunchOutcome {
    val svc = _state.value.services.firstOrNull { it.id == serviceId }
      ?: return LaunchOutcome(false, "未找到对应的服务卡片")
    return launchService(svc)
  }

  fun launchDevice(device: SavedDevice): LaunchOutcome {
    val ctx = getApplication<Application>()
    val linked = device.serviceId?.let { sid ->
      _state.value.services.firstOrNull { it.id == sid }
    }
    val outcome = ServiceLauncher.launchDevice(ctx, device, linked)
    if (outcome.success) {
      DormToolsStore.recordUsageForCategory(ctx, device.category, device.name)
      val now = System.currentTimeMillis()
      updateState { st ->
        st.copy(
          devices = st.devices.map {
            if (it.id == device.id) it.copy(useCount = it.useCount + 1, lastUsedAt = now) else it
          }
        )
      }
    }
    return outcome
  }

  fun launchDeviceById(deviceId: String): LaunchOutcome {
    val dev = _state.value.devices.firstOrNull { it.id == deviceId }
      ?: return LaunchOutcome(false, "未找到该收藏设备")
    return launchDevice(dev)
  }

  fun launchShowerShortcut(): LaunchOutcome {
    val binding = _state.value.tileBindings
    binding.showerTargetDeviceId?.let { devId ->
      val dev = _state.value.devices.firstOrNull { it.id == devId }
      if (dev != null) return launchDevice(dev)
    }
    val svc = _state.value.services.firstOrNull { it.id == binding.showerTargetServiceId }
      ?: _state.value.services.firstOrNull { it.category == ServiceCategory.SHOWER }
      ?: return LaunchOutcome(false, "尚未配置洗浴热水服务")
    return launchService(svc)
  }

  fun launchDrinkShortcut(): LaunchOutcome {
    val binding = _state.value.tileBindings
    binding.drinkTargetDeviceId?.let { devId ->
      val dev = _state.value.devices.firstOrNull { it.id == devId }
      if (dev != null) return launchDevice(dev)
    }
    val svc = _state.value.services.firstOrNull { it.id == binding.drinkTargetServiceId }
      ?: _state.value.services.firstOrNull { it.category == ServiceCategory.DRINK }
      ?: return LaunchOutcome(false, "尚未配置直饮开水服务")
    return launchService(svc)
  }

  fun launchLaundryShortcut(): LaunchOutcome {
    val binding = _state.value.tileBindings
    binding.laundryTargetDeviceId?.let { devId ->
      val dev = _state.value.devices.firstOrNull { it.id == devId }
      if (dev != null) return launchDevice(dev)
    }
    val svc = _state.value.services.firstOrNull { it.id == binding.laundryTargetServiceId }
      ?: _state.value.services.firstOrNull { it.category == ServiceCategory.LAUNDRY }
      ?: return LaunchOutcome(false, "尚未配置洗衣服务")
    return launchService(svc)
  }

  fun saveDeviceFromQr(
    name: String,
    parseResult: QrParseResult,
    channel: DeviceOpenChannel
  ): SavedDevice {
    val device = SavedDevice(
      id = "dev_${UUID.randomUUID().toString().take(8)}",
      name = name.trim().ifBlank { "${parseResult.platformLabel}设备" },
      serviceId = parseResult.matchedService?.id,
      serviceLabel = parseResult.platformLabel,
      category = parseResult.category,
      rawQrContent = parseResult.rawContent,
      deviceHint = parseResult.deviceHint,
      openVia = channel,
      useCount = 0,
      lastUsedAt = System.currentTimeMillis()
    )
    updateState { st ->
      st.copy(devices = listOf(device) + st.devices)
    }
    return device
  }

  fun updateDevice(updated: SavedDevice) {
    updateState(refreshTiles = true) { st ->
      st.copy(devices = st.devices.map { if (it.id == updated.id) updated else it })
    }
  }

  fun deleteDevice(deviceId: String) {
    updateState(refreshTiles = true) { st ->
      st.copy(
        devices = st.devices.filterNot { it.id == deviceId },
        services = st.services.map {
          if (it.boundDeviceId == deviceId) it.copy(boundDeviceId = null) else it
        },
        tileBindings = st.tileBindings.copy(
          showerTargetDeviceId = if (st.tileBindings.showerTargetDeviceId == deviceId) null else st.tileBindings.showerTargetDeviceId,
          drinkTargetDeviceId = if (st.tileBindings.drinkTargetDeviceId == deviceId) null else st.tileBindings.drinkTargetDeviceId,
          laundryTargetDeviceId = if (st.tileBindings.laundryTargetDeviceId == deviceId) null else st.tileBindings.laundryTargetDeviceId
        )
      )
    }
  }

  fun updateService(updated: LifeServiceItem) {
    updateState(refreshPackages = true, refreshTiles = true) { st ->
      st.copy(services = st.services.map { if (it.id == updated.id) updated else it })
    }
  }

  fun addService(item: LifeServiceItem) {
    updateState(refreshPackages = true) { st ->
      val exists = st.services.any { it.id == item.id }
      val finalItem = if (exists) item.copy(id = "svc_${UUID.randomUUID().toString().take(8)}") else item
      st.copy(services = st.services + finalItem)
    }
  }

  fun addFromInstalledApp(app: InstalledAppInfo, category: ServiceCategory) {
    val accent = when (category) {
      ServiceCategory.SHOWER -> 0xFF0284C7
      ServiceCategory.DRINK -> 0xFF0D9488
      ServiceCategory.LAUNDRY -> 0xFF6366F1
      ServiceCategory.CAMPUS -> 0xFFD97706
      ServiceCategory.TOOL -> 0xFF0891B2
    }
    addService(
      LifeServiceItem(
        id = "app_${UUID.randomUUID().toString().take(8)}",
        name = app.label,
        subtitle = "本机已收编应用",
        category = category,
        accentHex = accent,
        packageNames = listOf(app.packageName),
        alipaySearchKeyword = app.label,
        preferredMode = LaunchMode.NATIVE_APP
      )
    )
  }

  fun deleteService(serviceId: String) {
    updateState(refreshPackages = true, refreshTiles = true) { st ->
      val remaining = st.services.filterNot { it.id == serviceId }
      val tb = st.tileBindings
      st.copy(
        services = remaining,
        tileBindings = tb.copy(
          showerTargetServiceId = if (tb.showerTargetServiceId == serviceId) {
            remaining.firstOrNull { it.category == ServiceCategory.SHOWER }?.id ?: ""
          } else tb.showerTargetServiceId,
          drinkTargetServiceId = if (tb.drinkTargetServiceId == serviceId) {
            remaining.firstOrNull { it.category == ServiceCategory.DRINK }?.id ?: ""
          } else tb.drinkTargetServiceId,
          laundryTargetServiceId = if (tb.laundryTargetServiceId == serviceId) {
            remaining.firstOrNull { it.category == ServiceCategory.LAUNDRY }?.id ?: ""
          } else tb.laundryTargetServiceId
        )
      )
    }
  }

  fun resetDefaultServices() {
    updateState(refreshPackages = true, refreshTiles = true) { st ->
      st.copy(services = ServicePresets.defaultServices())
    }
  }

  fun exportConfigJson(): String = store.exportJson(_state.value)

  fun importConfigJson(raw: String): Result<Unit> {
    return store.importJson(raw).map { imported ->
      val merged = imported.copy(
        disclaimerAccepted = _state.value.disclaimerAccepted || imported.disclaimerAccepted
      )
      _state.value = merged
      persistAsync(merged)
      refreshInstallationStatus(force = true)
      BaseQuickLaunchTileService.requestRefreshAll(getApplication())
    }
  }

  private companion object {
    const val INSTALL_SCAN_MIN_INTERVAL_MS = 30_000L
  }
}
