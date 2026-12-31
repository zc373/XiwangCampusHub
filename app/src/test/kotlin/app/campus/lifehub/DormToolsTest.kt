package app.campus.lifehub

import app.campus.lifehub.model.DeviceOpenChannel
import app.campus.lifehub.model.SavedDevice
import app.campus.lifehub.model.ServiceCategory
import app.campus.lifehub.tools.ArchivedUsageCounts
import app.campus.lifehub.tools.DormBundleCodec
import app.campus.lifehub.tools.DormClock
import app.campus.lifehub.tools.DormContactHelper
import app.campus.lifehub.tools.DormContactPresets
import app.campus.lifehub.tools.DormTimerEngine
import app.campus.lifehub.tools.DormTimerPresets
import app.campus.lifehub.tools.DormTimerStatus
import app.campus.lifehub.tools.DormToolsRepository
import app.campus.lifehub.tools.DormUsageEvent
import app.campus.lifehub.tools.DormUsageStatsCalculator
import app.campus.lifehub.tools.DormUsageType
import app.campus.lifehub.tools.PickupCodeParser
import app.campus.lifehub.tools.TimerCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Base64
import java.util.zip.Deflater

class DormToolsTest {

  @get:Rule
  val tempFolder = TemporaryFolder()

  private class FakeDormClock(
    var wallMs: Long,
    var elapsedMs: Long
  ) : DormClock {
    override fun wallTimeMs(): Long = wallMs
    override fun elapsedRealtimeMs(): Long = elapsedMs

    fun advance(deltaMs: Long) {
      wallMs += deltaMs
      elapsedMs += deltaMs
    }
  }

  // ==================== 1. 洗衣 / 洗澡倒计时引擎 ====================

  @Test
  fun timerPresetsCoverAllXiwangDormScenarios() {
    val presets = DormTimerPresets.defaults
    assertEquals(5, presets.size)
    assertEquals(25, DormTimerPresets.findById("ujing_quick")?.durationMinutes)
    assertEquals(38, DormTimerPresets.findById("ujing_standard")?.durationMinutes)
    assertEquals(50, DormTimerPresets.findById("ujing_heavy")?.durationMinutes)
    assertEquals(45, DormTimerPresets.findById("ujing_dry")?.durationMinutes)
    assertEquals(15, DormTimerPresets.findById("shower_eco")?.durationMinutes)
    assertEquals(TimerCategory.SHOWER, DormTimerPresets.findById("shower_eco")?.category)
    assertTrue(TimerCategory.LAUNDRY.doneMessage.contains("防闷味"))
  }

  @Test
  fun timerSurvivesProcessRestartAndDeviceReboot() {
    val clock = FakeDormClock(wallMs = 1_750_000_000_000L, elapsedMs = 500_000L)
    val started = DormTimerEngine.createStartedRecord(
      label = "U净快洗",
      durationMinutes = 25,
      category = TimerCategory.LAUNDRY,
      presetId = "ujing_quick",
      clock = clock
    )

    // 1) 同次开机周期内经过 10 分钟，即使系统墙钟被轻微 NTP 偏移 5 秒，仍走单调时钟保持精准 15:00
    clock.elapsedMs += 10 * 60_000L
    clock.wallMs += 10 * 60_000L + 5_000L
    val snapSameBoot = DormTimerEngine.toSnapshot(started, clock)
    assertEquals(DormTimerStatus.RUNNING, snapSameBoot.status)
    assertEquals(15 * 60, snapSameBoot.remainingSeconds)
    assertEquals("15:00", snapSameBoot.formattedRemaining)
    assertEquals(0.4f, snapSameBoot.progress, 0.01f)

    // 2) 模拟设备重启（elapsedRealtime 归零重置为 20_000L），墙钟又过 5 分钟 -> 自动回退墙钟剩余约 9:55
    clock.elapsedMs = 20_000L
    clock.wallMs = started.startedWallMs + 15 * 60_000L
    val snapAfterReboot = DormTimerEngine.toSnapshot(started, clock)
    assertEquals(DormTimerStatus.RUNNING, snapAfterReboot.status)
    assertEquals(10 * 60, snapAfterReboot.remainingSeconds)
    assertEquals("10:00", snapAfterReboot.formattedRemaining)

    // 3) 越过目标结束时间 -> 状态自动转为 FINISHED
    clock.wallMs = started.targetEndWallMs + 2_000L
    val snapDone = DormTimerEngine.toSnapshot(started, clock)
    assertEquals(DormTimerStatus.FINISHED, snapDone.status)
    assertEquals(0, snapDone.remainingSeconds)
    assertEquals(1f, snapDone.progress, 0.001f)
  }

  @Test
  fun timerPauseResumeExtendAndFormatWorkCorrectly() {
    val clock = FakeDormClock(wallMs = 1_750_000_000_000L, elapsedMs = 100_000L)
    val started = DormTimerEngine.createStartedRecord(
      label = "标准洗",
      durationMinutes = 38,
      category = TimerCategory.LAUNDRY,
      clock = clock
    )

    clock.advance(8 * 60_000L)
    val paused = DormTimerEngine.pauseRecord(started, clock)
    assertEquals(DormTimerStatus.PAUSED, paused.status)
    assertEquals(30 * 60_000L, paused.pausedRemainingMs)

    // 暂停期间时间流逝不影响剩余时间
    clock.advance(12 * 60_000L)
    val pausedSnap = DormTimerEngine.toSnapshot(paused, clock)
    assertEquals(30 * 60, pausedSnap.remainingSeconds)

    // 恢复并追加 5 分钟
    val resumed = DormTimerEngine.resumeRecord(paused, clock)
    val extended = DormTimerEngine.extendMinutes(resumed, 5, clock)
    val extSnap = DormTimerEngine.toSnapshot(extended, clock)
    assertEquals(DormTimerStatus.RUNNING, extSnap.status)
    assertEquals(35 * 60, extSnap.remainingSeconds)
    assertEquals("35:00", extSnap.formattedRemaining)

    // 小时级格式化与上下限裁剪
    assertEquals("1:05:09", DormTimerEngine.formatSeconds(3600 + 309))
    val clampedLow = DormTimerEngine.createStartedRecord("自定义", 0, TimerCategory.CUSTOM, clock = clock)
    assertEquals(60_000L, clampedLow.totalDurationMs)
    val clampedHigh = DormTimerEngine.createStartedRecord("自定义", 999, TimerCategory.CUSTOM, clock = clock)
    assertEquals(360 * 60_000L, clampedHigh.totalDurationMs)
  }

  // ==================== 2. 宿舍整套设备一键分享编解码器 ====================

  @Test
  fun bundleCodecRoundTripAndChatTextExtraction() {
    val devices = listOf(
      SavedDevice(
        id = "dev_a",
        name = "6栋408淋浴",
        serviceId = "zhuli_shower",
        serviceLabel = "住理生活",
        category = ServiceCategory.SHOWER,
        rawQrContent = "https://app.whxinna.com/water/scan?devNo=XN6408",
        deviceHint = "XN6408",
        openVia = DeviceOpenChannel.NATIVE_APP,
        useCount = 18
      ),
      SavedDevice(
        id = "dev_b",
        name = "3楼东侧饮水机",
        serviceId = "life798",
        serviceLabel = "慧生活798",
        category = ServiceCategory.DRINK,
        rawQrContent = "https://i.hnkzy.com/q/1/860000000000308",
        deviceHint = "860000000000308",
        openVia = DeviceOpenChannel.NATIVE_APP
      ),
      SavedDevice(
        id = "dev_c",
        name = "一楼2号U净洗衣机",
        serviceId = "ujing",
        serviceLabel = "U净洗衣",
        category = ServiceCategory.LAUNDRY,
        rawQrContent = "https://m.ujing.midea.com/start?sn=UJ1002",
        deviceHint = "UJ1002",
        openVia = DeviceOpenChannel.ALIPAY_QR
      )
    )

    val encoded = DormBundleCodec.encodeBundle(devices, dormLabel = "6栋408寝室").getOrThrow()
    assertTrue(encoded.startsWith(DormBundleCodec.PREFIX_V1))
    assertTrue(DormBundleCodec.isBundlePayload(encoded))

    // 支持嵌入在微信/QQ聊天分享文案中自动提取
    val chatMsg = "室友扫码一键导入我们寝室的水控和洗衣机：$encoded 打开希望校园扫一扫就行！"
    assertTrue(DormBundleCodec.isBundlePayload(chatMsg))

    val decoded = DormBundleCodec.decodeBundle(chatMsg).getOrThrow()
    assertEquals(1, decoded.version)
    assertEquals("6栋408寝室", decoded.dormLabel)
    assertEquals(3, decoded.devices.size)
    assertEquals("6栋408淋浴", decoded.devices[0].name)
    assertEquals(ServiceCategory.SHOWER, decoded.devices[0].category)
    assertEquals(DeviceOpenChannel.NATIVE_APP, decoded.devices[0].openVia)
    assertEquals("https://m.ujing.midea.com/start?sn=UJ1002", decoded.devices[2].rawQrContent)
    assertEquals(0, decoded.devices[0].useCount)

    // 确认可以生成高清二维码矩阵
    val matrix = DormBundleCodec.generateQrMatrix(encoded, 480).getOrThrow()
    assertEquals(480, matrix.width)
    assertEquals(480, matrix.height)
  }

  @Test
  fun bundleMergeDeduplicatesAndPreservesRoommateExistingDevices() {
    val roommateExisting = listOf(
      SavedDevice(
        id = "dev_mine_1",
        name = "我自己的408花洒（别动）",
        serviceId = "zhuli_shower",
        category = ServiceCategory.SHOWER,
        rawQrContent = "https://app.whxinna.com/water/scan?devNo=XN6408",
        openVia = DeviceOpenChannel.ALIPAY_QR,
        useCount = 42
      ),
      SavedDevice(
        id = "dev_mine_2",
        name = "图书馆二楼直饮水",
        serviceId = "life798",
        category = ServiceCategory.DRINK,
        rawQrContent = "https://i.hnkzy.com/q/1/9990001",
        openVia = DeviceOpenChannel.NATIVE_APP,
        useCount = 7
      )
    )

    val incoming = listOf(
      // 与室友已有设备相同 rawQrContent（带前后空格），应跳过且绝不覆盖室友命名和次数
      SavedDevice(
        id = "dev_mine_1",
        name = "室友起的名字",
        category = ServiceCategory.SHOWER,
        rawQrContent = "  https://app.whxinna.com/water/scan?devNo=XN6408 ",
        openVia = DeviceOpenChannel.NATIVE_APP
      ),
      // 新设备，应导入
      SavedDevice(
        id = "dev_mine_2", // 故意碰撞 ID，验证自动重生唯一 ID
        name = "1楼U净洗衣机",
        category = ServiceCategory.LAUNDRY,
        rawQrContent = "https://m.ujing.midea.com/start?sn=UJ1002",
        openVia = DeviceOpenChannel.ALIPAY_QR
      ),
      // 与上一条重复，应内部去重
      SavedDevice(
        id = "dev_dup",
        name = "重复洗衣机",
        category = ServiceCategory.LAUNDRY,
        rawQrContent = "https://m.ujing.midea.com/start?sn=UJ1002",
        openVia = DeviceOpenChannel.ALIPAY_QR
      )
    )

    val merged = DormBundleCodec.mergeDevices(roommateExisting, incoming)
    assertEquals(1, merged.addedCount)
    assertEquals(2, merged.skippedCount)
    assertEquals(3, merged.mergedDevices.size)

    // 原有设备完全不被覆盖
    val keptShower = merged.mergedDevices.first { it.id == "dev_mine_1" }
    assertEquals("我自己的408花洒（别动）", keptShower.name)
    assertEquals(42, keptShower.useCount)
    assertEquals(DeviceOpenChannel.ALIPAY_QR, keptShower.openVia)

    // 原有不同设备完好保留
    assertTrue(merged.mergedDevices.any { it.id == "dev_mine_2" && it.name == "图书馆二楼直饮水" })

    // 新导入设备分配了不冲突的新 ID
    val newlyAdded = merged.addedDevices.first()
    assertNotEquals("dev_mine_2", newlyAdded.id)
    assertEquals("1楼U净洗衣机", newlyAdded.name)
  }

  @Test
  fun bundleCodecRejectsMalformedAndZipBombPayloads() {
    assertFalse(DormBundleCodec.isBundlePayload("https://example.com/normal"))
    assertTrue(DormBundleCodec.encodeBundle(emptyList()).isFailure)
    assertTrue(DormBundleCodec.decodeBundle("XWCB1:!!!invalid_base64!!!").isFailure)
    assertTrue(DormBundleCodec.decodeBundle("NOT_A_BUNDLE").isFailure)

    // 构造高压缩比 128KB 零字节炸弹，验证解码器直接拦截拒绝（上限 64KB）
    val hugePlain = ByteArray(128 * 1024) { 'A'.code.toByte() }
    val deflater = Deflater(Deflater.BEST_COMPRESSION)
    deflater.setInput(hugePlain)
    deflater.finish()
    val out = ByteArrayOutputStream()
    val buf = ByteArray(1024)
    while (!deflater.finished()) {
      val n = deflater.deflate(buf)
      if (n <= 0) break
      out.write(buf, 0, n)
    }
    deflater.end()
    val bombPayload = DormBundleCodec.PREFIX_V1 + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    assertTrue(DormBundleCodec.decodeBundle(bombPayload).isFailure)
  }

  // ==================== 3. 取件码正则提取 + 希望学院应急备忘 ====================

  @Test
  fun pickupCodeParserExtractsMajorCampusCouriersAndIgnoresNoise() {
    // 菜鸟驿站多段货架码 + 电话干扰
    val cainiao = PickupCodeParser.parse(
      "【菜鸟驿站】您有包裹已到希望学院南门菜鸟驿站，凭取件码1-2-3045领取，2026-05-12 18:00前取走，咨询电话13800138000"
    )
    assertNotNull(cainiao)
    assertEquals("1-2-3045", cainiao!!.pickupCode)
    assertTrue(cainiao.stationName.contains("菜鸟驿站"))

    // 丰巢纯数字 6 位开柜码 + 快递品牌识别
    val fengchao = PickupCodeParser.parse(
      "【丰巢】请凭取件码668214到3栋楼下丰巢快递柜取中通快递包裹，超时将收费"
    )
    assertNotNull(fengchao)
    assertEquals("668214", fengchao!!.pickupCode)
    assertTrue(fengchao.stationName.contains("丰巢"))
    assertEquals("中通", fengchao.courierBrand)

    // 顺丰字母+数字码 + 95338 客服号干扰
    val sf = PickupCodeParser.parse(
      "【顺丰速运】您的快件单号SF1234567890已放入东门丰巢柜，取件码：A308，如有疑问致电95338"
    )
    assertNotNull(sf)
    assertEquals("A308", sf!!.pickupCode)
    assertEquals("顺丰", sf.courierBrand)

    // 妈妈驿站 + 尾号干扰
    val mama = PickupCodeParser.parse(
      "【妈妈驿站】您尾号4521的圆通包裹已到校内妈妈驿站，取货码 12-4-098，请及时领取"
    )
    assertNotNull(mama)
    assertEquals("12-4-098", mama!!.pickupCode)
    assertEquals("圆通", mama.courierBrand)

    // 一条短信里多个包裹取件码
    val multi = PickupCodeParser.parseAll(
      "【菜鸟驿站】您有2个包裹已到希望学院菜鸟驿站，凭取件码 2-3-108、5-1-209 领取"
    )
    assertEquals(2, multi.size)
    assertEquals("2-3-108", multi[0].pickupCode)
    assertEquals("5-1-209", multi[1].pickupCode)

    // 无关日常聊天消息绝不误识别
    val noise = PickupCodeParser.parse("兄弟今晚 18:30 去食堂吃饭吗，2026-05-12 考高数，打我电话13912345678")
    assertNull(noise)
  }

  @Test
  fun presetContactsContainNoFabricatedPhoneNumbersAndBuildValidDialUri() {
    val presets = DormContactPresets.defaultContacts()
    assertTrue(presets.size >= 5)
    assertTrue(presets.all { it.phoneNumber.isBlank() && !it.hasPhone })
    assertTrue(presets.all { it.placeholderHint.isNotBlank() })

    assertEquals("02882971234", DormContactHelper.normalizePhone("028-8297 1234"))
    assertTrue(DormContactHelper.isValidDialablePhone("028-8297 1234"))
    assertTrue(DormContactHelper.isValidDialablePhone("110"))
    assertFalse(DormContactHelper.isValidDialablePhone("12"))
    assertEquals("tel:02882971234", DormContactHelper.buildDialUriPure("028-8297 1234"))
    assertEquals("tel:*100%23", DormContactHelper.buildDialUriPure("*100#"))
  }

  // ==================== 4. 宿舍生活统计与省时看板 ====================

  @Test
  fun usageStatsDashboardAggregatesWeekMonth7DaysAndAdSavings() {
    val zone = ZoneId.of("Asia/Shanghai")
    // 选定 2026-05-14（周四）中午 12:00 作为基准时刻
    fun ts(year: Int, month: Int, day: Int, hour: Int = 10): Long =
      LocalDateTime.of(year, month, day, hour, 0).atZone(zone).toInstant().toEpochMilli()

    val nowMs = ts(2026, 5, 14, 12)
    val events = listOf(
      // 今天（周四 5/14）：洗澡1、打水2
      DormUsageEvent(ts(2026, 5, 14, 8), DormUsageType.DRINK, "798"),
      DormUsageEvent(ts(2026, 5, 14, 9), DormUsageType.DRINK, "798"),
      DormUsageEvent(ts(2026, 5, 14, 11), DormUsageType.SHOWER, "住理"),
      // 本周一（5/11）：洗衣1
      DormUsageEvent(ts(2026, 5, 11, 19), DormUsageType.LAUNDRY, "U净"),
      // 上周日（5/10，属于本月+近7天，但不属于本周）：洗澡1
      DormUsageEvent(ts(2026, 5, 10, 21), DormUsageType.SHOWER, "住理"),
      // 本月初（5/2，属于本月，不属于近7天）：打水1
      DormUsageEvent(ts(2026, 5, 2, 15), DormUsageType.DRINK, "798"),
      // 上个月（4/20，仅计入累计总计）：洗衣2
      DormUsageEvent(ts(2026, 4, 20, 14), DormUsageType.LAUNDRY, "U净"),
      DormUsageEvent(ts(2026, 4, 20, 18), DormUsageType.LAUNDRY, "U净")
    )

    val dashboard = DormUsageStatsCalculator.calculateDashboard(
      events = events,
      totalAdSkips = 25,
      archivedCounts = ArchivedUsageCounts(showerCount = 10, drinkCount = 5, laundryCount = 2),
      nowMs = nowMs,
      zoneId = zone
    )

    // 今日：1洗浴 + 2打水 = 3
    assertEquals(3, dashboard.today.totalCount)
    assertEquals(1, dashboard.today.showerCount)
    assertEquals(2, dashboard.today.drinkCount)
    assertEquals(0, dashboard.today.laundryCount)

    // 本周（5/11周一 ~ 5/14周四）：1洗浴 + 2打水 + 1洗衣 = 4
    assertEquals(4, dashboard.thisWeek.totalCount)
    assertEquals(1, dashboard.thisWeek.laundryCount)

    // 本月（5/1 ~ 5/14）：2洗浴 + 3打水 + 1洗衣 = 6
    assertEquals(6, dashboard.thisMonth.totalCount)
    assertEquals(DormUsageType.DRINK, dashboard.favoriteTypeThisMonth)
    assertEquals(0.5f, dashboard.thisMonth.drinkRatio, 0.001f)

    // 累计总计（含归档 10/5/2）：12洗浴 + 8打水 + 5洗衣 = 25
    assertEquals(25, dashboard.allTime.totalCount)
    assertEquals(12, dashboard.allTime.showerCount)
    assertEquals(8, dashboard.allTime.drinkCount)
    assertEquals(5, dashboard.allTime.laundryCount)

    // 近 7 天柱状图（5/8 ~ 5/14 共 7 桶，最后一天标记为今天）
    assertEquals(7, dashboard.last7Days.size)
    assertTrue(dashboard.last7Days.last().isToday)
    assertEquals("今天", dashboard.last7Days.last().dayLabel)
    assertEquals(3, dashboard.last7Days.last().totalCount)
    assertEquals(3, dashboard.maxDailyCount)

    // 广告省时：25 次 * 4 秒 = 100 秒 = "1 分 40 秒"
    assertEquals(25, dashboard.totalAdSkips)
    assertEquals(100L, dashboard.estimatedSecondsSaved)
    assertEquals("1 分 40 秒", dashboard.formattedTimeSaved)
    assertEquals("0 秒", DormUsageStatsCalculator.formatSavedDuration(0))
    assertEquals("1 小时 5 分", DormUsageStatsCalculator.formatSavedDuration(3900))
    assertEquals(DormUsageType.SHOWER, DormUsageStatsCalculator.mapServiceCategoryToUsageType(ServiceCategory.SHOWER))
    assertNull(DormUsageStatsCalculator.mapServiceCategoryToUsageType(ServiceCategory.CAMPUS))
  }

  // ==================== 5. 独立本地持久化仓库 ====================

  @Test
  fun repositoryPersistsAtomicallyDeduplicatesAndQuarantinesCorruptFile() {
    val file = File(tempFolder.root, "xiwang_dorm_tools_test.json")
    val repo = DormToolsRepository(file)

    val added = repo.addPickupFromSms(
      "【菜鸟驿站】已到希望学院菜鸟驿站，凭取件码 3-1-208 领取",
      nowMs = 1_750_000_000_000L
    ).getOrThrow()
    assertEquals(1, added.size)

    // 同码未取重复粘贴会被拦截
    val dup = repo.addPickupFromSms("【菜鸟驿站】已到希望学院菜鸟驿站，凭取件码 3-1-208 领取")
    assertTrue(dup.isFailure)

    // 更新预置应急电话与记录使用统计
    repo.updateContactMemo("xiwang_dorm_admin", phoneNumber = "028-88886666", locationOrNote = "6栋一楼值班室")
    repo.recordUsageForCategory(ServiceCategory.LAUNDRY, label = "U净洗衣", nowMs = 1_750_000_000_000L)
    assertTrue(repo.flushBlocking())

    // 新建仓库重新从磁盘加载，验证全部数据完整持久化
    val reloaded = DormToolsRepository(file)
    val state = reloaded.ensureLoaded()
    assertEquals(1, state.pickupMemos.size)
    assertEquals("3-1-208", state.pickupMemos.first().pickupCode)
    assertEquals("028-88886666", state.contacts.first { it.id == "xiwang_dorm_admin" }.phoneNumber)
    assertEquals(1, state.usageEvents.size)

    // 标记已取件并一键归档清理
    reloaded.setPickupDone(state.pickupMemos.first().id, true)
    assertEquals(1, reloaded.archiveCompletedPickups())
    assertTrue(reloaded.currentState().pickupMemos.isEmpty())

    // 模拟损坏 JSON，验证自动隔离为 .corrupt-* 并回落默认状态不崩溃
    val corruptFile = File(tempFolder.root, "corrupt_tools.json")
    corruptFile.writeText("{not_valid_json")
    val corruptRepo = DormToolsRepository(corruptFile)
    val fallback = corruptRepo.ensureLoaded()
    assertTrue(fallback.contacts.size >= 5)
    val quarantined = tempFolder.root.listFiles()?.any { it.name.startsWith("corrupt_tools.json.corrupt-") } == true
    assertTrue(quarantined)
  }
}
