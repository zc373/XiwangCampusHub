package app.campus.lifehub.tools

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.serialization.Serializable

/**
 * 宿舍倒计时场景分类。
 */
@Serializable
enum class TimerCategory(
  val label: String,
  val doneTitle: String,
  val doneMessage: String
) {
  LAUNDRY(
    label = "洗衣 / 烘干",
    doneTitle = "洗衣已结束",
    doneMessage = "洗衣已结束，快去取衣防闷味！"
  ),
  SHOWER(
    label = "洗澡省水",
    doneTitle = "洗澡省水计时已到",
    doneMessage = "已达预设洗浴时长，记得及时关闭热水阀门省水省钱！"
  ),
  CUSTOM(
    label = "宿舍倒计时",
    doneTitle = "宿舍倒计时已到",
    doneMessage = "你设置的宿舍倒计时已结束，记得及时处理！"
  )
}

/**
 * 一键倒计时预设项。
 */
@Serializable
data class DormTimerPreset(
  val id: String,
  val label: String,
  val subtitle: String,
  val durationMinutes: Int,
  val category: TimerCategory
)

object DormTimerPresets {
  val defaults: List<DormTimerPreset> = listOf(
    DormTimerPreset(
      id = "ujing_quick",
      label = "U净快洗",
      subtitle = "25 分钟 · 日常轻污",
      durationMinutes = 25,
      category = TimerCategory.LAUNDRY
    ),
    DormTimerPreset(
      id = "ujing_standard",
      label = "标准洗",
      subtitle = "38 分钟 · 常规衣物",
      durationMinutes = 38,
      category = TimerCategory.LAUNDRY
    ),
    DormTimerPreset(
      id = "ujing_heavy",
      label = "大物洗",
      subtitle = "50 分钟 · 被套厚衣",
      durationMinutes = 50,
      category = TimerCategory.LAUNDRY
    ),
    DormTimerPreset(
      id = "ujing_dry",
      label = "烘干模式",
      subtitle = "45 分钟 · 暖风速干",
      durationMinutes = 45,
      category = TimerCategory.LAUNDRY
    ),
    DormTimerPreset(
      id = "shower_eco",
      label = "洗澡省水",
      subtitle = "15 分钟 · 节水提醒",
      durationMinutes = 15,
      category = TimerCategory.SHOWER
    )
  )

  fun findById(id: String): DormTimerPreset? = defaults.firstOrNull { it.id == id }
}

/**
 * 倒计时运行状态。
 */
@Serializable
enum class DormTimerStatus {
  IDLE,
  RUNNING,
  PAUSED,
  FINISHED
}

/**
 * 持久化到磁盘的倒计时记录。
 * 同时记录墙钟结束时间与单调开机时间，实现切后台/杀进程不断档，跨重启自动平滑兜底。
 */
@Serializable
data class DormTimerRecord(
  val id: String = "active_timer",
  val presetId: String = "",
  val label: String = "",
  val category: TimerCategory = TimerCategory.LAUNDRY,
  val totalDurationMs: Long = 0L,
  val startedWallMs: Long = 0L,
  val targetEndWallMs: Long = 0L,
  val startedElapsedMs: Long? = null,
  val targetEndElapsedMs: Long? = null,
  val pausedRemainingMs: Long = 0L,
  val status: DormTimerStatus = DormTimerStatus.IDLE,
  val notifyWhenDone: Boolean = true,
  val notified: Boolean = false
)

/**
 * 快递取件码快存条目。
 */
@Serializable
data class PickupMemoItem(
  val id: String,
  val stationName: String,
  val pickupCode: String,
  val courierBrand: String = "",
  val rawSmsSnippet: String = "",
  val createdAtMs: Long,
  val pickedUp: Boolean = false,
  val pickedUpAtMs: Long? = null
)

/**
 * 短信自动解析结果（纯逻辑输出，便于 UI 预填或直接保存）。
 */
data class ParsedPickupSms(
  val stationName: String,
  val pickupCode: String,
  val courierBrand: String,
  val confidence: Int,
  val rawSnippet: String
)

/**
 * 校园应急服务联系分类。
 */
@Serializable
enum class ContactCategory(val label: String) {
  DORM_ADMIN("宿管值班"),
  REPAIR("宿舍报修"),
  UTILITY("水电服务"),
  CLINIC("校医务室"),
  NETWORK("校园网报修"),
  SECURITY("校园安保"),
  CUSTOM("自定义联系")
}

/**
 * 西南交通大学希望学院常用服务应急联系备忘。
 * 严格遵循零虚假号码原则：默认 phoneNumber 为空，用户填入本栋/本人核实号码后一键拉起系统拨号盘。
 */
@Serializable
data class DormContactMemo(
  val id: String,
  val title: String,
  val category: ContactCategory,
  val phoneNumber: String = "",
  val placeholderHint: String = "点击填入常用联系电话",
  val locationOrNote: String = "",
  val updatedAtMs: Long = 0L,
  val isPreset: Boolean = true
) {
  val hasPhone: Boolean
    get() = DormContactHelper.isValidDialablePhone(phoneNumber)
}

object DormContactPresets {
  fun defaultContacts(): List<DormContactMemo> = listOf(
    DormContactMemo(
      id = "xiwang_dorm_admin",
      title = "本栋宿管值班室",
      category = ContactCategory.DORM_ADMIN,
      phoneNumber = "",
      placeholderHint = "点击填入本栋宿管/值班室电话",
      locationOrNote = "例：晚归登记、门禁钥匙、寝室突发情况",
      isPreset = true
    ),
    DormContactMemo(
      id = "xiwang_dorm_repair",
      title = "宿舍后勤报修",
      category = ContactCategory.REPAIR,
      phoneNumber = "",
      placeholderHint = "点击填入宿舍水电/空调/家具报修号",
      locationOrNote = "例：空调不制冷、花洒漏水、门锁灯管维修",
      isPreset = true
    ),
    DormContactMemo(
      id = "xiwang_utility",
      title = "水电卡 / 热水服务",
      category = ContactCategory.UTILITY,
      phoneNumber = "",
      placeholderHint = "点击填入水电充费或热水故障联系号",
      locationOrNote = "例：住理热水故障、饮水机异常、电费充值咨询",
      isPreset = true
    ),
    DormContactMemo(
      id = "xiwang_clinic",
      title = "校医务室",
      category = ContactCategory.CLINIC,
      phoneNumber = "",
      placeholderHint = "点击填入校医务室值班电话",
      locationOrNote = "例：发烧外伤应急、夜间急诊值班咨询",
      isPreset = true
    ),
    DormContactMemo(
      id = "xiwang_campus_net",
      title = "校园网运维报修",
      category = ContactCategory.NETWORK,
      phoneNumber = "",
      placeholderHint = "点击填入校园网故障报修电话",
      locationOrNote = "例：宿舍断网、宽带端口认证异常、运营商营业厅",
      isPreset = true
    ),
    DormContactMemo(
      id = "xiwang_security",
      title = "校园保卫处 / 应急",
      category = ContactCategory.SECURITY,
      phoneNumber = "",
      placeholderHint = "点击填入校园保卫处 24h 值班号",
      locationOrNote = "例：失物寻回、夜间安全协助与紧急联络",
      isPreset = true
    )
  )
}

/**
 * 宿舍生活使用统计维度（对应洗浴 / 打水 / 洗衣三大核心高频动作）。
 */
@Serializable
enum class DormUsageType(val label: String) {
  SHOWER("洗浴 · 热水"),
  DRINK("直饮 · 打水"),
  LAUNDRY("洗衣 · 烘干")
}

@Serializable
data class DormUsageEvent(
  val timestampMs: Long,
  val type: DormUsageType,
  val label: String = ""
)

/**
 * 超过明细保留窗口后的历史归档累加计数，保证“总计”永不缩水，同时 JSON 体积始终精简。
 */
@Serializable
data class ArchivedUsageCounts(
  val showerCount: Int = 0,
  val drinkCount: Int = 0,
  val laundryCount: Int = 0
)

/**
 * 工具箱持久化根状态（独立存储于 xiwang_dorm_tools_v1.json，与 LifeHubStore 零耦合）。
 */
@Serializable
data class DormToolsState(
  val schemaVersion: Int = 1,
  val activeTimer: DormTimerRecord? = null,
  val pickupMemos: List<PickupMemoItem> = emptyList(),
  val contacts: List<DormContactMemo> = DormContactPresets.defaultContacts(),
  val usageEvents: List<DormUsageEvent> = emptyList(),
  val archivedUsage: ArchivedUsageCounts = ArchivedUsageCounts()
)

/**
 * 应急电话号码清洗与系统拨号盘跳转辅助。
 * 仅使用 ACTION_DIAL，不需要危险权限 CALL_PHONE，用户确认后再拨号。
 */
object DormContactHelper {

  fun normalizePhone(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val sb = StringBuilder(trimmed.length)
    for (ch in trimmed) {
      when {
        ch.isDigit() -> sb.append(ch)
        ch == '+' && sb.isEmpty() -> sb.append(ch)
        ch == '*' || ch == '#' -> sb.append(ch)
      }
    }
    return sb.toString()
  }

  fun isValidDialablePhone(raw: String): Boolean {
    val normalized = normalizePhone(raw)
    val digitCount = normalized.count { it.isDigit() }
    return digitCount in 3..20
  }

  fun buildDialUri(rawPhone: String): String? {
    if (!isValidDialablePhone(rawPhone)) return null
    val normalized = normalizePhone(rawPhone)
    return "tel:${Uri.encode(normalized)}"
  }

  /**
   * 纯 JVM 安全版本（供单元测试验证 URI 组装，不依赖 android.net.Uri）。
   */
  internal fun buildDialUriPure(rawPhone: String): String? {
    if (!isValidDialablePhone(rawPhone)) return null
    val normalized = normalizePhone(rawPhone)
      .replace("#", "%23")
    return "tel:$normalized"
  }

  fun openDialer(context: Context, rawPhone: String): Boolean {
    val uriStr = buildDialUri(rawPhone) ?: return false
    val intent = Intent(Intent.ACTION_DIAL, Uri.parse(uriStr)).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }
}

/**
 * 快递取件短信自动解析引擎（100% 纯 JVM 可测）。
 *
 * 支持菜鸟驿站、丰巢、妈妈驿站、兔喜生活、熊猫快收、近邻宝、速递易、中通/顺丰/圆通/申通/韵达/极兔/京东/邮政等
 * 各类取件短信，精准识别多段货架码（1-2-3045）、字母货架码（A308）、纯数字开柜码（668214），
 * 并自动排除手机号、尾号、运单号、日期时间与客服热线。
 */
object PickupCodeParser {

  private val courierBrands = listOf(
    "顺丰速运" to "顺丰",
    "顺丰" to "顺丰",
    "京东快递" to "京东",
    "京东物流" to "京东",
    "中通快递" to "中通",
    "中通" to "中通",
    "圆通速递" to "圆通",
    "圆通快递" to "圆通",
    "圆通" to "圆通",
    "申通快递" to "申通",
    "申通" to "申通",
    "韵达快递" to "韵达",
    "韵达" to "韵达",
    "极兔速递" to "极兔",
    "极兔" to "极兔",
    "邮政快递" to "邮政",
    "中国邮政" to "邮政",
    "EMS" to "EMS",
    "德邦快递" to "德邦",
    "德邦" to "德邦",
    "丹鸟" to "丹鸟",
    "菜鸟直送" to "菜鸟直送"
  )

  private val knownStations = listOf(
    "菜鸟驿站", "菜鸟裹裹", "丰巢快递柜", "丰巢智能柜", "丰巢柜", "丰巢",
    "妈妈驿站", "兔喜生活", "兔喜快递超市", "熊猫快收", "近邻宝",
    "速递易", "中邮速递易", "格格货栈", "蓝店", "快递超市", "菜鸟",
    "蜂巢", "校内驿站", "校园驿站", "蜜蜂箱", "驿站", "快递柜", "智能柜"
  )

  private val signatureRegex = Regex("""[【\[]([^】\]]{2,24})[】\]]""")

  // 显式地点短语（如“已到希望学院南门菜鸟驿站”“放入3号楼丰巢快递柜”）
  private val locationRegex = Regex(
    """(?:已到(?:达)?|放入|送至|抵达|存放在?|放至|到达|派送至|到)\s*([^\s，,。；;！!：:()（）]{2,26}?(?:菜鸟驿站|妈妈驿站|快递超市|丰巢(?:智能|快递)?柜|智能柜|快递柜|驿站|速递易|近邻宝|兔喜(?:生活)?|熊猫快收|菜鸟))"""
  )

  // 显式引导词 + 取件码（最高优先级）
  private val explicitCodeRegex = Regex(
    """(?:凭取件码|凭取货码|凭提货码|取件码|取货码|提货码|领取码|开箱码|开柜码|取件密码|提货密码|凭码|验证码|取件号|货架号|货号)\s*[:：为是]?\s*[【\[「"'“]?\s*([A-Za-z0-9]{1,4}(?:[-－—][A-Za-z0-9]{1,6}){1,3}|[A-Za-z]{1,2}\d{2,6}|\d{4,8})\s*[】\]」"'”]?"""
  )

  // 多段货架码，例如 1-2-3045 / 12-3-108 / A2-104 / 3-2045（排除年份 2024-05-12）
  private val dashedRackCodeRegex = Regex(
    """(?<![A-Za-z0-9-])([A-Za-z]?\d{1,3}[-－]\d{1,3}[-－][A-Za-z0-9]{2,6}|[A-Za-z]?\d{1,2}[-－][A-Za-z]?\d{2,5})(?![A-Za-z0-9-])"""
  )

  // 字母 + 数字货架码，例如 A308 / B1024 / C058（排除运单号前缀 SF/YT/JT/ZT/YD/ST/JD + 8位以上数字）
  private val alphaNumericCodeRegex = Regex(
    """(?<![A-Za-z0-9])([A-Za-z]{1,2}\d{3,6})(?![A-Za-z0-9])"""
  )

  // 纯数字 6~8 位码（需上下文具备快递语义）
  private val plainDigitsCodeRegex = Regex("""(?<!\d)(\d{6,8})(?!\d)""")

  // 需要提前屏蔽的干扰片段（日期、时间、手机号、尾号、运单号、客服热线）
  private val noiseDateRegex = Regex("""20\d{2}[-/.年]\d{1,2}[-/.月]\d{1,2}日?""")
  private val noiseTimeRegex = Regex("""\b\d{1,2}:\d{2}(?::\d{2})?\b""")
  private val noiseTailRegex = Regex("""(?:尾号|手机尾号|后四位)\s*[:：为是]?\s*\d{4,6}""")
  private val noiseWaybillRegex = Regex("""(?:运单号|快递单号|单号|订单号)\s*[:：为是]?\s*[A-Za-z0-9]{6,24}""")
  private val noisePhoneRegex = Regex("""(?<!\d)(?:1[3-9]\d{9}|(?:400|800)[-\s]?\d{3}[-\s]?\d{4}|95\d{3,4}|0\d{2,3}-\d{7,8})(?!\d)""")
  private val noiseContactPrefixRegex = Regex("""(?:电话|热线|客服|联系|致电|投诉)\s*[:：]?\s*\d[\d-\s]{4,14}""")

  private val courierContextKeywords = listOf(
    "取件", "取货", "提货", "驿站", "快递", "包裹", "快件", "丰巢", "菜鸟",
    "妈妈驿站", "快递柜", "智能柜", "速递易", "近邻宝", "兔喜", "熊猫快收",
    "顺丰", "中通", "圆通", "申通", "韵达", "极兔", "京东", "邮政", "货架"
  )

  /**
   * 解析单条短信中置信度最高的一条取件码；若无法识别有效取件码返回 null。
   */
  fun parse(rawText: String): ParsedPickupSms? = parseAll(rawText).firstOrNull()

  /**
   * 解析短信中的全部取件码（支持合并短信中出现多个包裹取件码的场景）。
   */
  fun parseAll(rawText: String): List<ParsedPickupSms> {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) return emptyList()

    val normalizedText = trimmed
      .replace('－', '-')
      .replace('—', '-')
      .replace('\u3000', ' ')

    val cleanedForMatch = maskNoise(normalizedText)
    val courierBrand = detectCourierBrand(normalizedText)
    val stationName = detectStationName(normalizedText, courierBrand)
    val hasContext = hasCourierContext(normalizedText)
    val snippet = buildSnippet(normalizedText)

    val foundCodes = LinkedHashMap<String, Int>() // code -> confidence

    // 1. 显式关键词后紧跟的取件码（最高置信度 95）
    for (m in explicitCodeRegex.findAll(cleanedForMatch)) {
      val code = normalizeCode(m.groupValues[1])
      if (isAcceptableCode(code, strict = false)) {
        foundCodes.putIfAbsent(code, 95)
      }
    }

    // 2. 多段横杠货架码（高置信度 88）
    if (foundCodes.isEmpty() || hasContext) {
      for (m in dashedRackCodeRegex.findAll(cleanedForMatch)) {
        val code = normalizeCode(m.groupValues[1])
        if (isAcceptableCode(code, strict = true) && !looksLikeDateOrRatio(code)) {
          foundCodes.putIfAbsent(code, 88)
        }
      }
    }

    // 3. 字母+数字货架码（如 A308 / B1024）
    if (foundCodes.isEmpty()) {
      for (m in alphaNumericCodeRegex.findAll(cleanedForMatch)) {
        val code = normalizeCode(m.groupValues[1])
        if (isAcceptableCode(code, strict = true) && (hasContext || isStandaloneShortCode(normalizedText, code))) {
          foundCodes.putIfAbsent(code, 80)
        }
      }
    }

    // 4. 具备明确快递语义时的 6~8 位纯数字开柜码（如丰巢 668214）
    if (foundCodes.isEmpty() && hasContext) {
      for (m in plainDigitsCodeRegex.findAll(cleanedForMatch)) {
        val code = normalizeCode(m.groupValues[1])
        if (isAcceptableCode(code, strict = true)) {
          foundCodes.putIfAbsent(code, 72)
        }
      }
    }

    return foundCodes.entries.map { (code, confidence) ->
      ParsedPickupSms(
        stationName = stationName,
        pickupCode = code,
        courierBrand = courierBrand,
        confidence = confidence,
        rawSnippet = snippet
      )
    }
  }

  private fun maskNoise(text: String): String {
    var result = text
    result = noiseWaybillRegex.replace(result) { " ".repeat(it.value.length) }
    result = noiseTailRegex.replace(result) { " ".repeat(it.value.length) }
    result = noiseContactPrefixRegex.replace(result) { " ".repeat(it.value.length) }
    result = noiseDateRegex.replace(result) { " ".repeat(it.value.length) }
    result = noiseTimeRegex.replace(result) { " ".repeat(it.value.length) }
    result = noisePhoneRegex.replace(result) { " ".repeat(it.value.length) }
    return result
  }

  private fun detectCourierBrand(text: String): String {
    val upper = text.uppercase()
    for ((keyword, normalized) in courierBrands) {
      if (upper.contains(keyword.uppercase())) {
        return normalized
      }
    }
    return ""
  }

  private fun detectStationName(text: String, courierBrand: String): String {
    // 1. 优先提取正文具体地址/驿站名（如“希望学院南门菜鸟驿站”、“3栋楼下丰巢快递柜”）
    locationRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.let { loc ->
      val cleanLoc = loc.trimStart('的', '在', '于')
      if (cleanLoc.length in 2..24) return cleanLoc
    }

    // 2. 提取短信签名【...】
    val signature = signatureRegex.find(text)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    if (signature.isNotBlank()) {
      // 如果签名本身就是驿站/快递柜名，直接采用
      if (knownStations.any { signature.contains(it) }) {
        return normalizeStationLabel(signature)
      }
    }

    // 3. 正文中出现知名驿站/柜名
    for (st in knownStations) {
      if (text.contains(st)) {
        return normalizeStationLabel(st)
      }
    }

    // 4. 退回到签名或快递品牌
    if (signature.isNotBlank()) return signature
    if (courierBrand.isNotBlank()) return "${courierBrand}代收点"
    return "校园驿站"
  }

  private fun normalizeStationLabel(raw: String): String {
    return when (raw) {
      "菜鸟" -> "菜鸟驿站"
      "丰巢", "蜂巢" -> "丰巢快递柜"
      else -> raw
    }
  }

  private fun hasCourierContext(text: String): Boolean {
    return courierContextKeywords.any { text.contains(it, ignoreCase = true) }
  }

  private fun normalizeCode(raw: String): String {
    return raw.trim()
      .replace('－', '-')
      .replace('—', '-')
      .uppercase()
  }

  private fun isAcceptableCode(code: String, strict: Boolean): Boolean {
    if (code.length !in 3..16) return false
    if (!code.any { it.isDigit() }) return false
    if (strict && code.all { it.isDigit() } && code.length < 6) return false
    // 排除像 2025 / 2026 这种纯年份四位数
    if (code.length == 4 && (code.startsWith("202") || code.startsWith("199"))) return false
    return true
  }

  private fun looksLikeDateOrRatio(code: String): Boolean {
    val parts = code.split('-')
    if (parts.size == 2) {
      val a = parts[0].toIntOrNull()
      val b = parts[1].toIntOrNull()
      if (a != null && b != null && a in 1..12 && b in 1..31 && parts[1].length <= 2) {
        return true
      }
    }
    return false
  }

  private fun isStandaloneShortCode(fullText: String, code: String): Boolean {
    val compact = fullText.trim()
    return compact.equals(code, ignoreCase = true) || compact.length <= code.length + 10
  }

  private fun buildSnippet(text: String): String {
    val compact = text.replace(Regex("\\s+"), " ").trim()
    return if (compact.length <= 140) compact else compact.take(140) + "…"
  }
}
