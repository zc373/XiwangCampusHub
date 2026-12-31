package app.campus.lifehub.adblock

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import kotlin.random.Random

/**
 * 希望校园内置无障碍自动跳广告护航服务（v1.2 深度优化版）。
 *
 * 五大实战增强：
 * 1. 多窗口穿透扫描：遍历目标 App 所有活跃窗口（优先顶层 Dialog / PopupWindow），不漏插屏广告。
 * 2. 延时脉冲补扫：窗口刚切换且暂未命中时，在 +280ms 与 +750ms 补扫，专治广告 SDK 慢加载跳过钮。
 * 3. 反「假点击」自动升级：若上次 ACTION_CLICK 后 0.75s~2.8s 同一跳过钮仍在屏幕，自动升级为真实坐标轻触。
 * 4. 不可见分支剪枝：遍历深度 22 层但跳过不可见子树，更快且能穿透深层穿山甲/优量汇容器。
 * 5. 35 秒漏网广告捕获模式：按需收集未命中页面的可点击关闭候选，供用户回软件一键加规则。
 */
class AdSkipAccessibilityService : AccessibilityService() {

  private val mainHandler = Handler(Looper.getMainLooper())
  private var lastSkipAtMs = 0L
  private var lastScanAtMs = 0L
  private var lastPackageName = ""
  private var lastMatchedSignature = ""
  private var lastMatchedActionWasClick = false
  private var lastMatchedAtMs = 0L

  private val pendingPulses = ArrayList<Runnable>(2)

  override fun onServiceConnected() {
    super.onServiceConnected()
    isServiceRunning = true
    AdSkipStore.ensureLoaded(applicationContext)
  }

  override fun onUnbind(intent: android.content.Intent?): Boolean {
    isServiceRunning = false
    cancelPendingPulses()
    return super.onUnbind(intent)
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null) return
    val pkg = event.packageName?.toString().orEmpty()
    if (pkg.isBlank() || pkg == packageName) return

    val isWindowSwitch = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
    val config = AdSkipStore.ensureLoaded(applicationContext)
    if (!config.enabled || pkg !in config.monitoredPackages) {
      // 仅当真正切换到另一个非系统浮层/输入法的全屏前台应用时才取消脉冲，
      // 避免状态栏、输入法、音量条、通知横幅的短暂事件误杀刚排好的 +280ms/+750ms 补扫脉冲。
      if (isWindowSwitch && !isTransientOverlayPackage(pkg) && event.isFullScreen && pkg != lastPackageName) {
        cancelPendingPulses()
        lastPackageName = pkg
      }
      return
    }

    val now = SystemClock.elapsedRealtime()
    if (pkg != lastPackageName) {
      cancelPendingPulses()
      lastPackageName = pkg
    }

    if (!isWindowSwitch && now - lastScanAtMs < MIN_SCAN_INTERVAL_MS) return
    if (now - lastSkipAtMs < SKIP_COOLDOWN_MS) return
    lastScanAtMs = now

    val hit = scanTargetPackage(pkg, config, now)
    if (!hit && isWindowSwitch) {
      scheduleDelayedPulses(pkg)
    }
  }

  override fun onDestroy() {
    isServiceRunning = false
    cancelPendingPulses()
    super.onDestroy()
  }

  private fun isTransientOverlayPackage(pkg: String): Boolean {
    val lower = pkg.lowercase()
    return lower == "android" ||
      lower == "com.android.systemui" ||
      lower.contains("inputmethod") ||
      lower.contains(".ime") ||
      lower.contains("keyboard") ||
      lower.contains("sogou.input") ||
      lower.contains("baidu.input") ||
      lower.contains("iflytek.input")
  }

  override fun onInterrupt() {
    cancelPendingPulses()
  }

  private fun scheduleDelayedPulses(targetPkg: String) {
    cancelPendingPulses()
    for (delayMs in PULSE_DELAYS_MS) {
      val task = Runnable {
        val now = SystemClock.elapsedRealtime()
        if (lastPackageName != targetPkg) return@Runnable
        if (now - lastSkipAtMs < SKIP_COOLDOWN_MS) return@Runnable
        val cfg = AdSkipStore.ensureLoaded(applicationContext)
        if (!cfg.enabled || targetPkg !in cfg.monitoredPackages) return@Runnable
        scanTargetPackage(targetPkg, cfg, now)
      }
      pendingPulses.add(task)
      mainHandler.postDelayed(task, delayMs)
    }
  }

  private fun cancelPendingPulses() {
    pendingPulses.forEach { mainHandler.removeCallbacks(it) }
    pendingPulses.clear()
  }

  private fun scanTargetPackage(
    pkg: String,
    config: AdSkipRuleConfig,
    nowElapsedMs: Long
  ): Boolean {
    val roots = collectTargetRoots(pkg)
    if (roots.isEmpty()) return false

    val dm = resources.displayMetrics
    val captureActive = AdSkipStore.isCaptureWindowActive()
    var nextUnclaimedRootIndex = 0

    try {
      for (index in roots.indices) {
        val root = roots[index]
        nextUnclaimedRootIndex = index + 1
        val nodeRefs = HashMap<Int, AccessibilityNodeInfo>(96)
        val snapshots = ArrayList<UiNodeSnapshot>(96)
        try {
          collectSnapshots(
            node = root,
            parentId = null,
            depth = 0,
            snapshots = snapshots,
            nodeRefs = nodeRefs
          )

          if (captureActive) {
            val candidates = AdNodeMatcher.extractCaptureCandidates(
              packageName = pkg,
              nodes = snapshots,
              screenWidth = dm.widthPixels,
              screenHeight = dm.heightPixels
            )
            AdSkipStore.updateCapturedCandidates(candidates)
          }

          val match = AdNodeMatcher.findAdSkipTarget(
            nodes = snapshots,
            screenWidth = dm.widthPixels,
            screenHeight = dm.heightPixels,
            customKeywords = config.mergedSkipKeywords(),
            customViewIds = config.mergedSkipViewIds()
          ) ?: continue

          // 反「假点击」升级检测：若上次 ACTION_CLICK 后短时间内同一位置同一跳过钮仍在，直接升级为手势轻触
          val repeatedAfterClick = lastMatchedActionWasClick &&
            match.signature == lastMatchedSignature &&
            (nowElapsedMs - lastMatchedAtMs) in SKIP_COOLDOWN_MS..FAKE_CLICK_RETRY_WINDOW_MS

          val (performed, usedGesture) = performClickOrGesture(
            match = match,
            nodeRefs = nodeRefs,
            forceGesture = repeatedAfterClick,
            enableGestureFallback = config.enableGestureFallback
          )
          if (performed) {
            cancelPendingPulses()
            lastSkipAtMs = nowElapsedMs
            lastMatchedSignature = match.signature
            lastMatchedActionWasClick = !usedGesture
            lastMatchedAtMs = nowElapsedMs

            val reason = if (usedGesture && repeatedAfterClick) {
              "${match.reason} · 手势强关"
            } else {
              match.reason
            }
            AdSkipStore.recordSkip(applicationContext, pkg, reason)
            if (config.showSkipToast) {
              val label = AdShieldPresets.labelForPackage(pkg)
              mainHandler.post {
                Toast.makeText(
                  applicationContext,
                  "希望校园：已自动跳过「$label」广告",
                  Toast.LENGTH_SHORT
                ).show()
              }
            }
            return true
          }
        } finally {
          nodeRefs.values.forEach(::safeRecycle)
          nodeRefs.clear()
        }
      }
      return false
    } finally {
      // 无论提前命中返回还是中途抛异常，确保剩余尚未遍历的 root 全部安全回收，零泄漏
      for (i in nextUnclaimedRootIndex until roots.size) {
        safeRecycle(roots[i])
      }
    }
  }

  /**
   * 收集属于目标包名的所有可见应用窗口根节点（按 layer 从高到低，优先穿透顶层弹窗/插屏）。
   */
  private fun collectTargetRoots(targetPkg: String): List<AccessibilityNodeInfo> {
    val result = ArrayList<AccessibilityNodeInfo>(3)
    val appWindows = runCatching { windows }.getOrNull().orEmpty()
      .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
      .sortedByDescending { it.layer }

    for (win in appWindows) {
      val r = runCatching { win.root }.getOrNull() ?: continue
      val rootPkg = r.packageName?.toString().orEmpty()
      if (rootPkg == targetPkg) {
        result.add(r)
      } else {
        safeRecycle(r)
      }
    }

    if (result.isEmpty()) {
      val fallback = rootInActiveWindow
      if (fallback != null) {
        if (fallback.packageName?.toString().orEmpty() == targetPkg) {
          result.add(fallback)
        } else {
          safeRecycle(fallback)
        }
      }
    }
    return result
  }

  private fun collectSnapshots(
    node: AccessibilityNodeInfo,
    parentId: Int?,
    depth: Int,
    snapshots: MutableList<UiNodeSnapshot>,
    nodeRefs: MutableMap<Int, AccessibilityNodeInfo>
  ) {
    if (depth > MAX_TREE_DEPTH || snapshots.size >= MAX_NODE_COUNT) {
      // 未进入 nodeRefs 接管生命周期时必须立即回收，避免节点泄漏
      safeRecycle(node)
      return
    }
    val visible = node.isVisibleToUser
    val id = snapshots.size
    val rect = Rect()
    node.getBoundsInScreen(rect)
    val snapshot = UiNodeSnapshot(
      nodeId = id,
      parentId = parentId,
      text = node.text?.toString().orEmpty(),
      contentDesc = node.contentDescription?.toString().orEmpty(),
      viewId = node.viewIdResourceName.orEmpty(),
      className = node.className?.toString().orEmpty(),
      clickable = node.isClickable,
      visibleToUser = visible,
      bounds = UiRect(rect.left, rect.top, rect.right, rect.bottom),
      childCount = node.childCount
    )
    snapshots.add(snapshot)
    nodeRefs[id] = node

    // 不可见容器或已达深度上限时直接剪枝，避免多余 getChild 分配
    if ((!visible && depth > 0) || depth >= MAX_TREE_DEPTH) return

    val count = node.childCount
    for (i in 0 until count) {
      if (snapshots.size >= MAX_NODE_COUNT) break
      val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
      collectSnapshots(
        node = child,
        parentId = id,
        depth = depth + 1,
        snapshots = snapshots,
        nodeRefs = nodeRefs
      )
    }
  }

  private fun performClickOrGesture(
    match: AdMatchResult,
    nodeRefs: Map<Int, AccessibilityNodeInfo>,
    forceGesture: Boolean,
    enableGestureFallback: Boolean
  ): Pair<Boolean, Boolean> {
    if (!forceGesture) {
      val clickableNode = match.clickableAncestorId?.let { nodeRefs[it] } ?: nodeRefs[match.targetNodeId]
      if (clickableNode != null && clickableNode.isClickable) {
        val ok = runCatching {
          clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }.getOrDefault(false)
        if (ok) return true to false
      }
    }
    if (!enableGestureFallback) return false to false
    val rect = match.clickBounds
    if (rect.width <= 0 || rect.height <= 0) return false to false
    // 施加 ±2px 微小自然抖动，避免部分广告 SDK 过滤完全固定中心点的点击
    val jitterX = Random.nextInt(-2, 3)
    val jitterY = Random.nextInt(-2, 3)
    val x = (rect.centerX + jitterX).coerceIn(rect.left + 1, (rect.right - 1).coerceAtLeast(rect.left + 1))
    val y = (rect.centerY + jitterY).coerceIn(rect.top + 1, (rect.bottom - 1).coerceAtLeast(rect.top + 1))
    return dispatchTapGesture(x.toFloat(), y.toFloat()) to true
  }

  private fun dispatchTapGesture(x: Float, y: Float): Boolean {
    if (x <= 0f || y <= 0f) return false
    val path = Path().apply { moveTo(x, y) }
    val stroke = GestureDescription.StrokeDescription(path, 0L, 48L)
    val gesture = GestureDescription.Builder().addStroke(stroke).build()
    return runCatching { dispatchGesture(gesture, null, null) }.getOrDefault(false)
  }

  private fun safeRecycle(node: AccessibilityNodeInfo) {
    runCatching {
      @Suppress("DEPRECATION")
      node.recycle()
    }
  }

  companion object {
    /**
     * 实时进程运行标记：用于在国产手机上检测“系统无障碍开关显示开启，但服务进程已被杀（假死）”状态。
     */
    @Volatile
    var isServiceRunning: Boolean = false
      private set

    private const val MIN_SCAN_INTERVAL_MS = 140L
    private const val SKIP_COOLDOWN_MS = 700L
    private const val FAKE_CLICK_RETRY_WINDOW_MS = 2800L
    private const val MAX_TREE_DEPTH = 22
    private const val MAX_NODE_COUNT = 280
    private val PULSE_DELAYS_MS = longArrayOf(280L, 750L)
  }
}
