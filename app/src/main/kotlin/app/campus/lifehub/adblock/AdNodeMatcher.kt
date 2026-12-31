package app.campus.lifehub.adblock

/**
 * 轻量不可变界面节点快照：与 Android AccessibilityNodeInfo 解耦，
 * 使全部跳广告与防误触规则可以在 JVM 单元测试中 100% 确定性验证。
 */
data class UiRect(
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int
) {
  val width: Int get() = (right - left).coerceAtLeast(0)
  val height: Int get() = (bottom - top).coerceAtLeast(0)
  val centerX: Int get() = left + width / 2
  val centerY: Int get() = top + height / 2
}

data class UiNodeSnapshot(
  val nodeId: Int,
  val parentId: Int?,
  val text: String,
  val contentDesc: String,
  val viewId: String,
  val className: String,
  val clickable: Boolean,
  val visibleToUser: Boolean,
  val bounds: UiRect,
  val childCount: Int
)

data class AdMatchResult(
  val targetNodeId: Int,
  val clickableAncestorId: Int?,
  val clickBounds: UiRect,
  val reason: String,
  val signature: String
)

/**
 * 捕获模式下从目标校园 App 屏幕提取的可疑关闭/跳过候选控件，
 * 供用户在「护航中心」一键点选加入永久跳过规则（支持文本或纯图标 viewId）。
 */
data class CapturedCandidateNode(
  val packageName: String,
  val label: String,
  val viewIdShort: String,
  val positionHint: String
)

/**
 * 五层高精度校园 App 开屏 & 弹窗广告节点匹配引擎（v1.2 深度优化版）。
 *
 * 策略分层（严格防误触）：
 * 0. 用户自定义 viewId 规则（专治无文字纯图标的新广告关闭钮）
 * 1. 广告 SDK 专用控件 ID（穿山甲 / 优量汇 / 快手 / 百度 / 倍孜 / AnyThink / Sigmob / TopOn 等）
 * 2. 用户自定义跳过词（显式配置，支持随时热更新）
 * 3. 开屏「跳过 / Skip / 倒计时跳过」及右上角纯倒计时（如 3s / 4秒）
 * 4. 全屏摇一摇 / 扭一扭 / 跳转第三方应用互动广告页的角落小关闭图标
 * 5. 首页居中领券 / 商城 / 推广营销弹窗的纯图标关闭按钮（必须同屏有商业推广信号且无敏感业务词）
 */
object AdNodeMatcher {

  private const val MAX_SKIP_LABEL_LEN = 12
  private const val MAX_SKIP_WIDTH_RATIO = 0.48f
  private const val MAX_SKIP_HEIGHT_RATIO = 0.16f

  private val excludedSubstrings = listOf(
    "搜索", "历史记录", "在搜", "设置", "选好了", "下一步", "完成",
    "跳过片头", "跳过片尾", "阅读并同意", "同意并继续", "取消", "退出",
    "帮助", "充值", "支付", "付款", "开水", "出水", "开始洗", "立即启动",
    "停止", "结算", "余额", "蓝牙", "扫码", "扫一扫", "登录", "注册", "确认",
    "确定", "绑定", "提交", "保存", "选择", "偏好", "兴趣"
  )

  private val sensitiveBusinessScreenSignals = listOf(
    "确认支付", "立即支付", "确认付款", "钱包充值", "账户余额",
    "蓝牙连接", "正在连接设备", "开始洗澡", "开始用水", "停止用水",
    "订单结算", "立即启动洗衣", "选择洗涤模式", "短信验证码",
    "获取验证码", "重新发送", "输入验证码", "微信支付", "支付宝支付",
    "绑定水表", "启动设备"
  )

  private val knownAdSkipViewIdHints = listOf(
    "tt_splash_skip_btn",
    "tt_reward_full_count_down",
    "tt_video_ad_close",
    "tt_insert_dislike_icon_img",
    "tt_dislike_close",
    "ksad_splash_skip_view",
    "ksad_skip_view",
    "ksad_end_close_btn",
    "gdt_splash_skip",
    "bd_splash_skip",
    "beizi_skip",
    "anythink_splash_btn_skip",
    "anythink_myoffer_btn_close",
    "sigmob_skip",
    "splash_skip",
    "ad_skip",
    "skip_ad",
    "btn_skip_ad",
    "iv_ad_close",
    "ad_close_btn",
    "ad_dismiss",
    "splash_close"
  )

  private val explicitCloseLabels = listOf(
    "关闭广告", "跳过广告", "关闭推广"
  )

  private val promoDismissLabels = listOf(
    "关闭弹窗", "残忍拒绝"
  )

  private val interactiveAdSignals = listOf(
    "摇一摇", "摇动手机", "扭动手机", "扭一扭", "点击或上滑",
    "跳转第三方应用", "前往第三方应用", "互动广告", "省钱好物",
    "点击查看详情", "摇一摇或点击"
  )

  private val promoPopupSignals = listOf(
    "优惠券", "领红包", "立即领取", "去逛逛", "广告", "推广",
    "免费领", "限时福利", "会员特惠", "前往淘宝",
    "前往京东", "前往拼多多", "新人专享", "专享好礼"
  )

  private val strongPopupCloseIdHints = listOf(
    "dialog_close", "popup_close", "cancel_ad", "ad_close", "close_ad"
  )

  private val genericCloseIdHints = listOf(
    "iv_close", "img_close", "btn_close", "close_btn", "ic_close"
  )

  private val skipTextRegex = Regex(
    pattern = """^(\d+\s*[sS秒]?\s*)?(跳\s*过|跳\s*過|skip)(\s*广\s*告)?(\s*[|｜·]?\s*\d+\s*[sS秒]?)?$""",
    option = RegexOption.IGNORE_CASE
  )

  private val pureCountdownRegex = Regex(
    pattern = """^[1-9]\s*[sS秒]$"""
  )

  fun findAdSkipTarget(
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int,
    customKeywords: List<String> = emptyList(),
    customViewIds: List<String> = emptyList()
  ): AdMatchResult? {
    if (nodes.isEmpty() || screenWidth <= 0 || screenHeight <= 0) return null

    val byId = nodes.associateBy { it.nodeId }
    val cleanCustomKw = customKeywords.map { it.trim() }.filter { it.length in 1..16 }
    val cleanCustomIds = customViewIds.map { it.trim().lowercase() }.filter { it.length >= 3 }
    val visibleNodes = nodes.filter { it.visibleToUser && it.bounds.width > 0 && it.bounds.height > 0 }
    if (visibleNodes.isEmpty()) return null

    // 全局安全闸门：当前屏幕处于支付、充值、蓝牙水控、启动洗衣或验证码等敏感业务页面时，
    // 第 0~5 层全部短路跳过，彻底杜绝验证码倒计时或业务弹窗被误触。
    val hasBusinessSignal = visibleNodes.any { node ->
      val label = primaryLabel(node)
      label.isNotBlank() && sensitiveBusinessScreenSignals.any { sig -> label.contains(sig, ignoreCase = true) }
    }
    if (hasBusinessSignal) return null

    // 第 0 层：用户自定义控件 viewId（精准匹配纯图标无文字按钮）
    if (cleanCustomIds.isNotEmpty()) {
      for (node in visibleNodes) {
        val vid = node.viewId.lowercase()
        if (vid.isBlank()) continue
        val hitId = cleanCustomIds.firstOrNull { vid.endsWith(":id/$it") || vid.contains(it) } ?: continue
        if (isReasonableSkipBox(node.bounds, screenWidth, screenHeight) && !isExcludedText(node)) {
          return buildResult(node, byId, "自定义控件 ($hitId)")
        }
      }
    }

    // 第 1 层：命中主流广告 SDK 专用控件 ID（最高精度）
    for (node in visibleNodes) {
      val vid = node.viewId.lowercase()
      if (vid.isBlank()) continue
      val hitHint = knownAdSkipViewIdHints.firstOrNull { vid.contains(it) } ?: continue
      if (isReasonableSkipBox(node.bounds, screenWidth, screenHeight) && !isExcludedText(node)) {
        return buildResult(node, byId, "SDK 广告控件 ($hitHint)")
      }
    }

    // 第 2 层：用户自定义跳过词（显式配置，优先于通用启发式）
    if (cleanCustomKw.isNotEmpty()) {
      for (node in visibleNodes) {
        val label = primaryLabel(node)
        if (label.isBlank() || label.length > MAX_SKIP_LABEL_LEN) continue
        if (isExcludedText(node)) continue
        val hitKw = cleanCustomKw.firstOrNull { label.contains(it, ignoreCase = true) } ?: continue
        if (isReasonableSkipBox(node.bounds, screenWidth, screenHeight)) {
          return buildResult(node, byId, "自定义词「$hitKw」")
        }
      }
    }

    // 第 3 层：标准开屏「跳过」/ 显式「关闭广告」/ 右上角纯倒计时（3s / 4秒）
    for (node in visibleNodes) {
      val label = primaryLabel(node)
      if (label.isBlank() || label.length > MAX_SKIP_LABEL_LEN) continue
      if (isExcludedText(node)) continue
      if (!isReasonableSkipBox(node.bounds, screenWidth, screenHeight)) continue

      val compact = label.replace("\n", " ").trim()
      if (explicitCloseLabels.any { compact.equals(it, ignoreCase = true) }) {
        return buildResult(node, byId, "关闭按钮「$compact」")
      }
      if (skipTextRegex.matches(compact)) {
        return buildResult(node, byId, "开屏跳过「$compact」")
      }
      if (pureCountdownRegex.matches(compact) && isNearTopRight(node.bounds, screenWidth, screenHeight, maxTopRatio = 0.18f)) {
        return buildResult(node, byId, "倒计时跳过「$compact」")
      }
    }

    // 第 4 层：全屏摇一摇 / 互动插屏广告页面特征 + 右上角无文字小尺寸关闭图标
    val hasInteractiveAdSignal = visibleNodes.any { node ->
      val label = primaryLabel(node)
      label.isNotBlank() && interactiveAdSignals.any { sig -> label.contains(sig, ignoreCase = true) }
    }
    if (hasInteractiveAdSignal) {
      val cornerClose = visibleNodes.firstOrNull { node ->
        val b = node.bounds
        val smallIcon = b.width in 24..(screenWidth * 0.16f).toInt() &&
          b.height in 24..(screenHeight * 0.10f).toInt()
        val label = primaryLabel(node)
        val looksLikeClose = label.isBlank() || isCloseIconLabel(label)
        smallIcon &&
          isNearTopRight(b, screenWidth, screenHeight, maxTopRatio = 0.25f) &&
          looksLikeClose &&
          (node.clickable || findClickableAncestor(node, byId) != null)
      }
      if (cornerClose != null) {
        return buildResult(cornerClose, byId, "互动广告右上角关闭")
      }
    }

    // 第 5 层：居中商业推广/领券弹窗的关闭按钮（严格收敛，避免误关普通页面顶部标题栏的关闭/返回按钮）
    val hasPromoSignal = visibleNodes.any { node ->
      val label = primaryLabel(node)
      label.isNotBlank() && promoPopupSignals.any { sig -> label.contains(sig, ignoreCase = true) }
    }
    if (hasPromoSignal) {
      val popupClose = visibleNodes.firstOrNull { node ->
        val b = node.bounds
        if (isExcludedText(node)) return@firstOrNull false
        val label = primaryLabel(node)
        val compact = label.replace("\n", " ").trim()
        val isPromoDismissText = promoDismissLabels.any { compact.equals(it, ignoreCase = true) } &&
          isReasonableSkipBox(b, screenWidth, screenHeight)
        if (isPromoDismissText) {
          return@firstOrNull node.clickable || findClickableAncestor(node, byId) != null
        }

        val smallIcon = b.width in 24..(screenWidth * 0.15f).toInt() &&
          b.height in 24..(screenHeight * 0.09f).toInt()
        if (!smallIcon) return@firstOrNull false
        val vid = node.viewId.lowercase()
        val isStrongDialogCloseId = strongPopupCloseIdHints.any { vid.contains(it) }
        val isGenericClose = genericCloseIdHints.any { vid.contains(it) } || isCloseIconLabel(label)
        // 通用 iv_close/ic_close 或 × 号必须不在页面最顶部导航栏（前 14% 高度），防止误关普通详情页
        val notInTopAppBar = b.centerY > (screenHeight * 0.14f).toInt()
        val matched = isStrongDialogCloseId || (isGenericClose && notInTopAppBar)
        matched && (node.clickable || findClickableAncestor(node, byId) != null)
      }
      if (popupClose != null) {
        return buildResult(popupClose, byId, "推广弹窗关闭图标")
      }
    }

    return null
  }

  /**
   * 诊断捕获模式：提取当前屏幕上所有可能作为广告“跳过/关闭”按钮的小尺寸可点击控件，
   * 方便用户切回希望校园后一键把漏网弹窗的文案或 viewId 加进永久规则。
   */
  fun extractCaptureCandidates(
    packageName: String,
    nodes: List<UiNodeSnapshot>,
    screenWidth: Int,
    screenHeight: Int
  ): List<CapturedCandidateNode> {
    if (nodes.isEmpty() || screenWidth <= 0 || screenHeight <= 0) return emptyList()
    val byId = nodes.associateBy { it.nodeId }
    val out = ArrayList<CapturedCandidateNode>()
    val seenKeys = HashSet<String>()

    for (node in nodes) {
      if (!node.visibleToUser) continue
      if (!isReasonableSkipBox(node.bounds, screenWidth, screenHeight)) continue
      if (isExcludedText(node)) continue
      if (!node.clickable && findClickableAncestor(node, byId) == null) continue

      val label = primaryLabel(node).take(14)
      val vidShort = node.viewId.substringAfter(":id/", missingDelimiterValue = "").trim()
      if (label.isBlank() && vidShort.isBlank()) continue

      val key = "$label|$vidShort"
      if (!seenKeys.add(key)) continue

      val pos = buildPositionHint(node.bounds, screenWidth, screenHeight)
      out.add(
        CapturedCandidateNode(
          packageName = packageName,
          label = label,
          viewIdShort = vidShort,
          positionHint = pos
        )
      )
      if (out.size >= 16) break
    }
    return out
  }

  private fun buildPositionHint(b: UiRect, sw: Int, sh: Int): String {
    val horiz = when {
      b.centerX < sw * 0.35f -> "左"
      b.centerX > sw * 0.65f -> "右"
      else -> "中"
    }
    val vert = when {
      b.centerY < sh * 0.25f -> "上"
      b.centerY > sh * 0.72f -> "下"
      else -> "中"
    }
    return "${horiz}${vert}区域"
  }

  private fun isNearTopRight(
    b: UiRect,
    screenWidth: Int,
    screenHeight: Int,
    maxTopRatio: Float
  ): Boolean = b.centerX >= (screenWidth * 0.65f).toInt() &&
    b.centerY <= (screenHeight * maxTopRatio).toInt()

  private fun isCloseIconLabel(label: String): Boolean {
    if (label.isBlank()) return false
    val c = label.trim()
    return c == "×" || c == "✕" || c == "✖" ||
      c.equals("x", ignoreCase = true) ||
      c == "关闭" ||
      c.equals("close", ignoreCase = true)
  }

  private fun primaryLabel(node: UiNodeSnapshot): String =
    node.text.trim().ifBlank { node.contentDesc.trim() }

  private fun isExcludedText(node: UiNodeSnapshot): Boolean {
    val combined = "${node.text} ${node.contentDesc}".trim()
    if (combined.isBlank()) return false
    return excludedSubstrings.any { combined.contains(it, ignoreCase = true) }
  }

  private fun isReasonableSkipBox(bounds: UiRect, screenWidth: Int, screenHeight: Int): Boolean {
    if (bounds.width < 12 || bounds.height < 12) return false
    return bounds.width <= (screenWidth * MAX_SKIP_WIDTH_RATIO).toInt() &&
      bounds.height <= (screenHeight * MAX_SKIP_HEIGHT_RATIO).toInt()
  }

  private fun findClickableAncestor(
    node: UiNodeSnapshot,
    byId: Map<Int, UiNodeSnapshot>
  ): Int? {
    if (node.clickable) return node.nodeId
    var currentParent = node.parentId
    repeat(3) {
      val parent = currentParent?.let { byId[it] } ?: return null
      if (parent.clickable) return parent.nodeId
      currentParent = parent.parentId
    }
    return null
  }

  private fun buildResult(
    node: UiNodeSnapshot,
    byId: Map<Int, UiNodeSnapshot>,
    reason: String
  ): AdMatchResult {
    val clickableId = findClickableAncestor(node, byId)
    val clickRect = clickableId?.let { byId[it]?.bounds } ?: node.bounds
    val sig = "${node.viewId}|${primaryLabel(node)}|${clickRect.centerX / 20},${clickRect.centerY / 20}"
    return AdMatchResult(
      targetNodeId = node.nodeId,
      clickableAncestorId = clickableId,
      clickBounds = clickRect,
      reason = reason,
      signature = sig
    )
  }
}
