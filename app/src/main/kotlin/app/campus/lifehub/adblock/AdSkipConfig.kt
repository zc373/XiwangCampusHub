package app.campus.lifehub.adblock

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executors

@Serializable
data class AdSkipLogEntry(
  val timestampMs: Long,
  val packageName: String,
  val appLabel: String,
  val reason: String
)

@Serializable
data class AdSkipRuleConfig(
  val enabled: Boolean = true,
  val monitoredPackages: Set<String> = AdShieldPresets.defaultMonitoredPackages(),
  val customSkipKeywords: List<String> = emptyList(),
  val customSkipViewIds: List<String> = emptyList(),
  // 远程热更新规则（与本地自定义规则隔离，同步时不会覆盖用户手动加的规则）
  val remoteSkipKeywords: List<String> = emptyList(),
  val remoteSkipViewIds: List<String> = emptyList(),
  val remoteRuleVersion: Int = 0,
  val remoteRuleUpdatedAt: String = "",
  val enableGestureFallback: Boolean = true,
  val showSkipToast: Boolean = true,
  val totalSkippedCount: Int = 0,
  val recentLogs: List<AdSkipLogEntry> = emptyList()
) {
  fun mergedSkipKeywords(): List<String> =
    (customSkipKeywords + remoteSkipKeywords).map { it.trim() }.filter { it.isNotBlank() }.distinct()

  fun mergedSkipViewIds(): List<String> =
    (customSkipViewIds + remoteSkipViewIds).map { it.trim() }.filter { it.length >= 3 }.distinct()
}

data class MonitoredAppPreset(
  val packageName: String,
  val label: String,
  val roleHint: String,
  val isXiwangCore: Boolean = false
)

object AdShieldPresets {

  const val PRIVATE_DNS_HOST = "dns.adguard-dns.com"

  val campusAppPresets: List<MonitoredAppPreset> = listOf(
    MonitoredAppPreset(
      packageName = "com.whxinna.userplatform",
      label = "住理生活",
      roleHint = "希望学院 · 宿舍洗澡蓝牙水控（重点拦截）",
      isXiwangCore = true
    ),
    MonitoredAppPreset(
      packageName = "com.school.water",
      label = "住理 / 校园水控",
      roleHint = "希望学院 · 兼容旧版水控包名",
      isXiwangCore = true
    ),
    MonitoredAppPreset(
      packageName = "com.cloudora.android",
      label = "慧生活798",
      roleHint = "希望学院 · 宿舍打水官方版",
      isXiwangCore = true
    ),
    MonitoredAppPreset(
      packageName = "com.midea.vm.washer",
      label = "U净洗衣（美的）",
      roleHint = "希望学院 · 如未卸载 App 可自动跳过开屏",
      isXiwangCore = true
    ),
    MonitoredAppPreset(
      packageName = "com.ujing.app",
      label = "U净洗衣（独立版）",
      roleHint = "希望学院 · U净独立客户端包名",
      isXiwangCore = true
    ),
    MonitoredAppPreset(
      packageName = "com.qiekj.user",
      label = "胖乖生活",
      roleHint = "其他高校常见洗浴 / 吹风",
      isXiwangCore = false
    ),
    MonitoredAppPreset(
      packageName = "com.klcxkj.zqxy",
      label = "趣智校园",
      roleHint = "其他高校常见热水淋浴",
      isXiwangCore = false
    ),
    MonitoredAppPreset(
      packageName = "com.haier.uhome.washer",
      label = "海尔洗衣",
      roleHint = "其他高校常见自助洗衣",
      isXiwangCore = false
    )
  )

  fun defaultMonitoredPackages(): Set<String> =
    campusAppPresets.filter { it.isXiwangCore }.map { it.packageName }.toSet()

  /** 绝不允许加入监控白名单的系统/支付敏感包名，保护隐私与资金安全。 */
  val protectedSensitivePackages: Set<String> = setOf(
    "com.tencent.mm",
    "com.eg.android.AlipayGphone",
    "com.android.settings",
    "com.android.systemui"
  )

  fun labelForPackage(pkg: String): String =
    campusAppPresets.firstOrNull { it.packageName == pkg }?.label ?: pkg
}

/**
 * 进程内共享的去广告配置、拦截日志与 30 秒漏网广告捕获状态。
 * 内存 StateFlow 实时同步，磁盘写入全部走单线程后台队列，绝不阻塞无障碍主线程。
 */
object AdSkipStore {

  private const val FILE_NAME = "xiwang_ad_skip_v1.json"
  private const val MAX_LOG_ENTRIES = 20

  private val json = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  private val ioExecutor = Executors.newSingleThreadExecutor { r ->
    Thread(r, "adskip-store-io").apply { isDaemon = true }
  }

  // 内存状态锁与后台磁盘写入锁严格分离，避免磁盘 IO 阻塞无障碍主线程
  private val stateLock = Any()
  private val diskLock = Any()
  @Volatile
  private var initialized = false

  private val _config = MutableStateFlow(AdSkipRuleConfig())
  val config: StateFlow<AdSkipRuleConfig> = _config.asStateFlow()

  // 30 秒诊断捕获状态：仅存在于内存，退出进程自动清空，绝不落盘
  private val _captureUntilMs = MutableStateFlow(0L)
  val captureUntilMs: StateFlow<Long> = _captureUntilMs.asStateFlow()

  private val _capturedCandidates = MutableStateFlow<List<CapturedCandidateNode>>(emptyList())
  val capturedCandidates: StateFlow<List<CapturedCandidateNode>> = _capturedCandidates.asStateFlow()

  fun isCaptureWindowActive(nowMs: Long = System.currentTimeMillis()): Boolean =
    _captureUntilMs.value > nowMs

  fun startCaptureWindow(durationMs: Long = 35_000L) {
    _capturedCandidates.value = emptyList()
    _captureUntilMs.value = System.currentTimeMillis() + durationMs
  }

  fun stopCaptureWindow() {
    _captureUntilMs.value = 0L
  }

  fun updateCapturedCandidates(candidates: List<CapturedCandidateNode>) {
    if (candidates.isEmpty()) return
    val existing = _capturedCandidates.value
    val merged = (candidates + existing)
      .distinctBy { "${it.packageName}|${it.label}|${it.viewIdShort}" }
      .take(24)
    _capturedCandidates.value = merged
  }

  fun clearCapturedCandidates() {
    _capturedCandidates.value = emptyList()
  }

  fun ensureLoaded(context: Context): AdSkipRuleConfig {
    if (initialized) return _config.value
    synchronized(stateLock) {
      if (initialized) return _config.value
      val loaded = synchronized(diskLock) {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (file.exists() && file.length() > 0L) {
          runCatching { json.decodeFromString(AdSkipRuleConfig.serializer(), file.readText()) }
            .getOrElse { AdSkipRuleConfig() }
        } else {
          AdSkipRuleConfig()
        }
      }
      _config.value = loaded
      initialized = true
      return loaded
    }
  }

  fun update(context: Context, transform: (AdSkipRuleConfig) -> AdSkipRuleConfig): AdSkipRuleConfig {
    val next = synchronized(stateLock) {
      val current = ensureLoaded(context)
      val updated = transform(current)
      _config.value = updated
      updated
    }
    val appCtx = context.applicationContext
    ioExecutor.execute { saveSnapshot(appCtx, next) }
    return next
  }

  fun applyRemoteRules(
    context: Context,
    version: Int,
    updatedAt: String,
    keywords: List<String>,
    viewIds: List<String>,
    extraMonitoredPackages: List<String> = emptyList()
  ): AdSkipRuleConfig {
    val safeExtra = extraMonitoredPackages
      .map { it.trim() }
      .filter { it.isNotBlank() && it !in AdShieldPresets.protectedSensitivePackages }
    return update(context) { st ->
      st.copy(
        remoteRuleVersion = version,
        remoteRuleUpdatedAt = updatedAt,
        remoteSkipKeywords = keywords.map { it.trim() }.filter { it.length in 1..16 }.distinct(),
        remoteSkipViewIds = viewIds.map { it.trim() }.filter { it.length >= 3 }.distinct(),
        monitoredPackages = st.monitoredPackages + safeExtra
      )
    }
  }

  fun recordSkip(context: Context, packageName: String, reason: String) {
    val label = AdShieldPresets.labelForPackage(packageName)
    val entry = AdSkipLogEntry(
      timestampMs = System.currentTimeMillis(),
      packageName = packageName,
      appLabel = label,
      reason = reason
    )
    update(context) { st ->
      st.copy(
        totalSkippedCount = st.totalSkippedCount + 1,
        recentLogs = (listOf(entry) + st.recentLogs).take(MAX_LOG_ENTRIES)
      )
    }
  }

  private fun saveSnapshot(appCtx: Context, state: AdSkipRuleConfig) {
    synchronized(diskLock) {
      runCatching {
        val file = File(appCtx.filesDir, FILE_NAME)
        val tmp = File(appCtx.filesDir, "$FILE_NAME.tmp")
        tmp.writeText(json.encodeToString(AdSkipRuleConfig.serializer(), state))
        runCatching {
          Files.move(
            tmp.toPath(),
            file.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE
          )
        }.recoverCatching {
          Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        file.setReadable(false, false)
        file.setWritable(false, false)
        file.setReadable(true, true)
        file.setWritable(true, true)
      }
    }
  }
}

object AdShieldSystemHelper {

  fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val expected = ComponentName(context, AdSkipAccessibilityService::class.java).flattenToString()
    val expectedShort = ComponentName(context, AdSkipAccessibilityService::class.java).flattenToShortString()
    val enabled = runCatching {
      Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
      )
    }.getOrNull().orEmpty()
    if (enabled.isBlank()) return false
    return enabled.split(':').any { item ->
      item.equals(expected, ignoreCase = true) || item.equals(expectedShort, ignoreCase = true)
    }
  }

  /**
   * 检测无障碍服务是否真正存活（同时满足系统开关开启 + 进程内服务实例已连接未销毁），
   * 用于识别国产手机后台查杀后的“假死”状态。
   */
  fun isAccessibilityServiceAlive(context: Context): Boolean =
    isAccessibilityServiceEnabled(context) && AdSkipAccessibilityService.isServiceRunning

  fun openAccessibilitySettings(context: Context): Boolean {
    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  fun openAppDetailsSettings(context: Context, packageName: String): Boolean {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.parse("package:$packageName")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
  }

  fun openBatteryOptimizationSettings(context: Context): Boolean {
    val candidates = listOf(
      Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
      }
    )
    for (intent in candidates) {
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
        return true
      }
    }
    return false
  }

  fun openPrivateDnsSettings(context: Context): Boolean {
    val candidates = listOf(
      Intent("android.settings.PRIVATE_DNS_SETTINGS"),
      Intent(Settings.ACTION_WIRELESS_SETTINGS),
      Intent(Settings.ACTION_SETTINGS)
    )
    for (intent in candidates) {
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      val ok = runCatching {
        context.startActivity(intent)
        true
      }.getOrDefault(false)
      if (ok) return true
    }
    return false
  }
}
