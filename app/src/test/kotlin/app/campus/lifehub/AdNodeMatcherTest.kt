package app.campus.lifehub

import app.campus.lifehub.adblock.AdNodeMatcher
import app.campus.lifehub.adblock.AdShieldPresets
import app.campus.lifehub.adblock.UiNodeSnapshot
import app.campus.lifehub.adblock.UiRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdNodeMatcherTest {

  private val screenW = 1080
  private val screenH = 2400

  private fun node(
    id: Int,
    parentId: Int? = null,
    text: String = "",
    desc: String = "",
    viewId: String = "",
    clickable: Boolean = true,
    visible: Boolean = true,
    rect: UiRect = UiRect(820, 80, 1020, 160)
  ) = UiNodeSnapshot(
    nodeId = id,
    parentId = parentId,
    text = text,
    contentDesc = desc,
    viewId = viewId,
    className = "android.widget.TextView",
    clickable = clickable,
    visibleToUser = visible,
    bounds = rect,
    childCount = 0
  )

  @Test
  fun matchesStandardSplashSkipVariants() {
    val variants = listOf("跳过", "跳过 3s", "3s 跳过", "跳过广告", "Skip", "5秒跳过", "跳过|4")
    for (label in variants) {
      val hit = AdNodeMatcher.findAdSkipTarget(
        nodes = listOf(node(1, text = label)),
        screenWidth = screenW,
        screenHeight = screenH
      )
      assertNotNull("应命中跳过按钮：$label", hit)
      assertEquals(1, hit?.targetNodeId)
    }
  }

  @Test
  fun matchesKnownAdSdkViewIdsEvenWithoutText() {
    val hit = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(
        node(1, text = "", viewId = "com.whxinna.userplatform:id/tt_splash_skip_btn")
      ),
      screenWidth = screenW,
      screenHeight = screenH
    )
    assertNotNull(hit)
    assertTrue(hit!!.reason.contains("tt_splash_skip_btn"))
  }

  @Test
  fun resolvesClickableParentWhenTextLeafIsNotClickable() {
    val parent = node(10, clickable = true, rect = UiRect(800, 70, 1040, 170))
    val leaf = node(11, parentId = 10, text = "跳过 4s", clickable = false, rect = UiRect(830, 90, 1010, 150))
    val hit = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(parent, leaf),
      screenWidth = screenW,
      screenHeight = screenH
    )
    assertNotNull(hit)
    assertEquals(11, hit?.targetNodeId)
    assertEquals(10, hit?.clickableAncestorId)
    assertEquals(parent.bounds, hit?.clickBounds)
  }

  @Test
  fun matchesShakeInteractiveAdTopRightCloseIcon() {
    val shakeHint = node(
      id = 1,
      text = "摇一摇或点击跳转第三方应用",
      clickable = false,
      rect = UiRect(200, 1800, 880, 1920)
    )
    val closeBtn = node(
      id = 2,
      text = "",
      desc = "",
      clickable = true,
      rect = UiRect(940, 100, 1020, 180)
    )
    val hit = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(shakeHint, closeBtn),
      screenWidth = screenW,
      screenHeight = screenH
    )
    assertNotNull(hit)
    assertEquals(2, hit?.targetNodeId)
    assertTrue(hit!!.reason.contains("互动广告"))
  }

  @Test
  fun supportsUserCustomSkipKeywords() {
    val hit = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(node(1, text = "关闭推广页")),
      screenWidth = screenW,
      screenHeight = screenH,
      customKeywords = listOf("关闭推广页")
    )
    assertNotNull(hit)
    assertEquals(1, hit?.targetNodeId)
  }

  @Test
  fun neverClicksNormalCampusBusinessButtons() {
    val normalLabels = listOf(
      "立即开水", "开始洗澡", "停止用水", "立即充值", "确认支付",
      "跳过片头", "搜索", "设置", "下一步", "阅读并同意", "取消", "蓝牙连接"
    )
    for (label in normalLabels) {
      val hit = AdNodeMatcher.findAdSkipTarget(
        nodes = listOf(node(1, text = label)),
        screenWidth = screenW,
        screenHeight = screenH
      )
      assertNull("绝不能误触正常业务按钮：$label", hit)
    }
  }

  @Test
  fun ignoresOversizedOrInvisibleNodes() {
    val invisible = node(1, text = "跳过", visible = false)
    val fullBanner = node(2, text = "跳过", rect = UiRect(0, 0, 1080, 900))
    val hit = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(invisible, fullBanner),
      screenWidth = screenW,
      screenHeight = screenH
    )
    assertNull(hit)
  }

  @Test
  fun defaultMonitoredPackagesCoverXiwangCoreAppsOnly() {
    val defaults = AdShieldPresets.defaultMonitoredPackages()
    assertTrue("com.whxinna.userplatform" in defaults)
    assertTrue("com.cloudora.android" in defaults)
    assertTrue("com.midea.vm.washer" in defaults)
    assertTrue("com.ujing.app" in defaults)
    // 绝不默认监控微信和支付宝
    assertTrue("com.tencent.mm" !in defaults)
    assertTrue("com.eg.android.AlipayGphone" !in defaults)
    assertTrue("com.tencent.mm" in AdShieldPresets.protectedSensitivePackages)
    assertTrue("com.eg.android.AlipayGphone" in AdShieldPresets.protectedSensitivePackages)
  }

  @Test
  fun matchesTopRightPureCountdownButIgnoresCenterBodyTime() {
    val topRight = node(1, text = "3s", rect = UiRect(900, 100, 1030, 170))
    val hit = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(topRight),
      screenWidth = screenW,
      screenHeight = screenH
    )
    assertNotNull("右上角 3s 开屏倒计时应命中", hit)
    assertEquals(1, hit?.targetNodeId)

    val centerText = node(2, text = "3s", rect = UiRect(360, 1100, 500, 1180))
    val miss = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(centerText),
      screenWidth = screenW,
      screenHeight = screenH
    )
    assertNull("屏幕正中普通计时文本不得误触", miss)
  }

  @Test
  fun matchesPromoPopupCloseButtonAndProtectsBusinessDialogs() {
    val promoTitle = node(1, text = "新人专享优惠券 立即领取", clickable = false, rect = UiRect(200, 900, 880, 1000))
    val closeIcon = node(2, text = "", viewId = "com.whxinna.userplatform:id/iv_close", clickable = true, rect = UiRect(500, 1620, 580, 1700))
    val promoHit = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(promoTitle, closeIcon),
      screenWidth = screenW,
      screenHeight = screenH
    )
    assertNotNull("商业推广弹窗底部关闭图标应命中", promoHit)
    assertEquals(2, promoHit?.targetNodeId)

    // 同屏存在敏感业务弹窗（如钱包充值/蓝牙连接）时，即使带 close 图标也绝不误点
    val businessMsg = node(10, text = "账户余额不足，请先钱包充值", clickable = false, rect = UiRect(200, 900, 880, 1000))
    val bizClose = node(11, text = "×", viewId = "com.whxinna.userplatform:id/iv_close", clickable = true, rect = UiRect(900, 820, 960, 880))
    val promoWord = node(12, text = "优惠券", clickable = false, rect = UiRect(200, 1050, 400, 1100))
    val bizMiss = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(businessMsg, bizClose, promoWord),
      screenWidth = screenW,
      screenHeight = screenH
    )
    assertNull("存在敏感业务信号时绝不能误关正常弹窗", bizMiss)
  }

  @Test
  fun supportsCustomViewIdRulesAndGeneratesStableSignature() {
    val iconOnlyBtn = node(
      id = 7,
      text = "",
      desc = "",
      viewId = "com.whxinna.userplatform:id/custom_promo_dismiss_x",
      clickable = true,
      rect = UiRect(920, 120, 1000, 200)
    )
    val hit1 = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(iconOnlyBtn),
      screenWidth = screenW,
      screenHeight = screenH,
      customViewIds = listOf("custom_promo_dismiss_x")
    )
    val hit2 = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(iconOnlyBtn),
      screenWidth = screenW,
      screenHeight = screenH,
      customViewIds = listOf("custom_promo_dismiss_x")
    )
    assertNotNull("自定义 viewId 应命中无文字关闭图标", hit1)
    assertEquals(7, hit1?.targetNodeId)
    assertEquals(hit1?.signature, hit2?.signature)
    assertTrue(hit1!!.signature.isNotBlank())
  }

  @Test
  fun extractCaptureCandidatesFiltersBusinessButtonsAndTagsPosition() {
    val nodes = listOf(
      node(1, text = "立即充值", viewId = "com.whxinna.userplatform:id/btn_pay", rect = UiRect(100, 1800, 400, 1920)),
      node(2, text = "", viewId = "com.whxinna.userplatform:id/iv_weird_ad_x", rect = UiRect(900, 100, 980, 180)),
      node(3, text = "跳过本页", viewId = "", rect = UiRect(860, 120, 1020, 190))
    )
    val candidates = AdNodeMatcher.extractCaptureCandidates(
      packageName = "com.whxinna.userplatform",
      nodes = nodes,
      screenWidth = screenW,
      screenHeight = screenH
    )
    assertEquals(2, candidates.size)
    assertTrue(candidates.none { it.label.contains("充值") })
    assertEquals("iv_weird_ad_x", candidates[0].viewIdShort)
    assertEquals("右上区域", candidates[0].positionHint)
    assertEquals("跳过本页", candidates[1].label)
  }

  @Test
  fun protectsSensitiveSmsVerificationAndPaymentScreensAcrossAllLayers() {
    // 短信验证码页含右上角 5s 倒计时与用户自定义词，绝不能误触
    val smsHint = node(1, text = "请输入短信验证码", clickable = false, rect = UiRect(80, 420, 620, 500))
    val countdown = node(2, text = "5s", clickable = true, rect = UiRect(900, 100, 1020, 170))
    val customBtn = node(3, text = "立即关闭", clickable = true, rect = UiRect(860, 200, 1020, 270))
    val hit = AdNodeMatcher.findAdSkipTarget(
      nodes = listOf(smsHint, countdown, customBtn),
      screenWidth = screenW,
      screenHeight = screenH,
      customKeywords = listOf("立即关闭")
    )
    assertNull("验证码敏感页面不得触发任何跳过或自定义词点击", hit)
  }

  @Test
  fun ignoresNormalDontShowAgainAndDetailPageTopBarCloseIcon() {
    // 普通通知弹窗的“不再提示”不得无条件误点
    val dontShowAgain = node(1, text = "不再提示", clickable = true, rect = UiRect(200, 1400, 440, 1480))
    assertNull(
      "通用“不再提示”不应触发误触",
      AdNodeMatcher.findAdSkipTarget(listOf(dontShowAgain), screenW, screenH)
    )

    // 普通详情页包含“查看详情”+ 顶部标题栏 ic_close，绝不能误关详情页
    val detailText = node(10, text = "水控设备故障说明 查看详情", clickable = false, rect = UiRect(100, 500, 800, 580))
    val topBarClose = node(
      11,
      text = "",
      viewId = "com.whxinna.userplatform:id/ic_close",
      clickable = true,
      rect = UiRect(940, 80, 1020, 160) // centerY = 120 < 2400 * 0.14 = 336（顶部导航栏区域）
    )
    assertNull(
      "普通详情页与顶部导航栏关闭图标绝不能误关",
      AdNodeMatcher.findAdSkipTarget(listOf(detailText, topBarClose), screenW, screenH)
    )

    // 即使页面出现“优惠券”词，顶部导航栏区域的通用 iv_close 也不应被误关
    val couponText = node(20, text = "我的优惠券", clickable = false, rect = UiRect(120, 360, 460, 420))
    assertNull(
      "顶部导航栏通用关闭图标绝不能在业务页误关",
      AdNodeMatcher.findAdSkipTarget(listOf(couponText, topBarClose), screenW, screenH)
    )
  }
}
