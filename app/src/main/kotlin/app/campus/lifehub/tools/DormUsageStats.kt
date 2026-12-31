package app.campus.lifehub.tools

import app.campus.lifehub.model.ServiceCategory
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/**
 * 按周期聚合的宿舍高频操作分类计数，附带归一化比例方便前端直接驱动进度条或堆叠条。
 */
data class UsagePeriodBreakdown(
  val showerCount: Int = 0,
  val drinkCount: Int = 0,
  val laundryCount: Int = 0
) {
  val totalCount: Int get() = showerCount + drinkCount + laundryCount

  val showerRatio: Float
    get() = if (totalCount <= 0) 0f else showerCount.toFloat() / totalCount.toFloat()

  val drinkRatio: Float
    get() = if (totalCount <= 0) 0f else drinkCount.toFloat() / totalCount.toFloat()

  val laundryRatio: Float
    get() = if (totalCount <= 0) 0f else laundryCount.toFloat() / totalCount.toFloat()
}

/**
 * 单日使用桶（固定 7 天窗口，供前端直接渲染 7 柱微图表）。
 */
data class DailyUsageBucket(
  val epochDay: Long,
  val dayLabel: String,
  val isToday: Boolean,
  val showerCount: Int = 0,
  val drinkCount: Int = 0,
  val laundryCount: Int = 0
) {
  val totalCount: Int get() = showerCount + drinkCount + laundryCount
}

/**
 * 宿舍生活统计与省时看板汇总模型。
 */
data class DormUsageDashboard(
  val today: UsagePeriodBreakdown,
  val thisWeek: UsagePeriodBreakdown,
  val thisMonth: UsagePeriodBreakdown,
  val allTime: UsagePeriodBreakdown,
  val last7Days: List<DailyUsageBucket>,
  val maxDailyCount: Int,
  val totalAdSkips: Int,
  val estimatedSecondsSaved: Long,
  val formattedTimeSaved: String,
  val favoriteTypeThisMonth: DormUsageType?
)

/**
 * 宿舍生活统计与省时看板纯计算器（100% 纯 JVM 可测）。
 */
object DormUsageStatsCalculator {

  /** 每次自动跳过开屏/弹窗广告按 4 秒估算节省时长。 */
  const val SECONDS_SAVED_PER_AD_SKIP = 4L

  fun mapServiceCategoryToUsageType(category: ServiceCategory): DormUsageType? = when (category) {
    ServiceCategory.SHOWER -> DormUsageType.SHOWER
    ServiceCategory.DRINK -> DormUsageType.DRINK
    ServiceCategory.LAUNDRY -> DormUsageType.LAUNDRY
    ServiceCategory.CAMPUS, ServiceCategory.TOOL -> null
  }

  fun estimateSecondsSaved(totalAdSkips: Int): Long {
    val safe = totalAdSkips.coerceAtLeast(0).toLong()
    return safe * SECONDS_SAVED_PER_AD_SKIP
  }

  fun formatSavedDuration(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    if (safe < 60L) return "${safe} 秒"
    val hours = safe / 3600L
    val minutes = (safe % 3600L) / 60L
    val seconds = safe % 60L
    return when {
      hours > 0L && minutes > 0L -> "${hours} 小时 ${minutes} 分"
      hours > 0L -> "${hours} 小时"
      seconds > 0L -> "${minutes} 分 ${seconds} 秒"
      else -> "${minutes} 分钟"
    }
  }

  /**
   * 汇总今日、本周（自然周一至今）、本月（本月 1 日至今）、累计总计、近 7 日柱状桶及广告省时看板。
   */
  fun calculateDashboard(
    events: List<DormUsageEvent>,
    totalAdSkips: Int,
    archivedCounts: ArchivedUsageCounts = ArchivedUsageCounts(),
    nowMs: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault()
  ): DormUsageDashboard {
    val todayDate = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
    val weekStartDate = todayDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val monthStartDate = todayDate.withDayOfMonth(1)
    val sevenDayStartDate = todayDate.minusDays(6)

    var todayShower = 0
    var todayDrink = 0
    var todayLaundry = 0

    var weekShower = 0
    var weekDrink = 0
    var weekLaundry = 0

    var monthShower = 0
    var monthDrink = 0
    var monthLaundry = 0

    var allShower = archivedCounts.showerCount.coerceAtLeast(0)
    var allDrink = archivedCounts.drinkCount.coerceAtLeast(0)
    var allLaundry = archivedCounts.laundryCount.coerceAtLeast(0)

    val dailyCounts = HashMap<Long, IntArray>(8)

    for (event in events) {
      if (event.timestampMs <= 0L) continue
      val eventDate = Instant.ofEpochMilli(event.timestampMs).atZone(zoneId).toLocalDate()
      // 忽略异常未来日期（容忍 1 天时钟抖动外的脏数据，不影响累计总计）
      val isFutureBeyondTolerance = eventDate.isAfter(todayDate.plusDays(1))

      when (event.type) {
        DormUsageType.SHOWER -> allShower++
        DormUsageType.DRINK -> allDrink++
        DormUsageType.LAUNDRY -> allLaundry++
      }

      if (isFutureBeyondTolerance) continue

      if (eventDate == todayDate) {
        when (event.type) {
          DormUsageType.SHOWER -> todayShower++
          DormUsageType.DRINK -> todayDrink++
          DormUsageType.LAUNDRY -> todayLaundry++
        }
      }
      if (!eventDate.isBefore(weekStartDate) && !eventDate.isAfter(todayDate)) {
        when (event.type) {
          DormUsageType.SHOWER -> weekShower++
          DormUsageType.DRINK -> weekDrink++
          DormUsageType.LAUNDRY -> weekLaundry++
        }
      }
      if (!eventDate.isBefore(monthStartDate) && !eventDate.isAfter(todayDate)) {
        when (event.type) {
          DormUsageType.SHOWER -> monthShower++
          DormUsageType.DRINK -> monthDrink++
          DormUsageType.LAUNDRY -> monthLaundry++
        }
      }
      if (!eventDate.isBefore(sevenDayStartDate) && !eventDate.isAfter(todayDate)) {
        val bucket = dailyCounts.getOrPut(eventDate.toEpochDay()) { IntArray(3) }
        when (event.type) {
          DormUsageType.SHOWER -> bucket[0]++
          DormUsageType.DRINK -> bucket[1]++
          DormUsageType.LAUNDRY -> bucket[2]++
        }
      }
    }

    val last7Days = (0L..6L).map { offset ->
      val date = sevenDayStartDate.plusDays(offset)
      val counts = dailyCounts[date.toEpochDay()]
      val isToday = date == todayDate
      DailyUsageBucket(
        epochDay = date.toEpochDay(),
        dayLabel = if (isToday) "今天" else shortDayOfWeekLabel(date),
        isToday = isToday,
        showerCount = counts?.get(0) ?: 0,
        drinkCount = counts?.get(1) ?: 0,
        laundryCount = counts?.get(2) ?: 0
      )
    }

    val maxDaily = (last7Days.maxOfOrNull { it.totalCount } ?: 0).coerceAtLeast(1)
    val safeSkips = totalAdSkips.coerceAtLeast(0)
    val secondsSaved = estimateSecondsSaved(safeSkips)
    val monthBreakdown = UsagePeriodBreakdown(monthShower, monthDrink, monthLaundry)
    val favorite = resolveFavoriteType(monthBreakdown)

    return DormUsageDashboard(
      today = UsagePeriodBreakdown(todayShower, todayDrink, todayLaundry),
      thisWeek = UsagePeriodBreakdown(weekShower, weekDrink, weekLaundry),
      thisMonth = monthBreakdown,
      allTime = UsagePeriodBreakdown(allShower, allDrink, allLaundry),
      last7Days = last7Days,
      maxDailyCount = maxDaily,
      totalAdSkips = safeSkips,
      estimatedSecondsSaved = secondsSaved,
      formattedTimeSaved = formatSavedDuration(secondsSaved),
      favoriteTypeThisMonth = favorite
    )
  }

  private fun resolveFavoriteType(breakdown: UsagePeriodBreakdown): DormUsageType? {
    if (breakdown.totalCount <= 0) return null
    val candidates = listOf(
      DormUsageType.SHOWER to breakdown.showerCount,
      DormUsageType.DRINK to breakdown.drinkCount,
      DormUsageType.LAUNDRY to breakdown.laundryCount
    )
    return candidates.maxByOrNull { it.second }?.takeIf { it.second > 0 }?.first
  }

  private fun shortDayOfWeekLabel(date: LocalDate): String = when (date.dayOfWeek) {
    DayOfWeek.MONDAY -> "周一"
    DayOfWeek.TUESDAY -> "周二"
    DayOfWeek.WEDNESDAY -> "周三"
    DayOfWeek.THURSDAY -> "周四"
    DayOfWeek.FRIDAY -> "周五"
    DayOfWeek.SATURDAY -> "周六"
    DayOfWeek.SUNDAY -> "周日"
  }
}
