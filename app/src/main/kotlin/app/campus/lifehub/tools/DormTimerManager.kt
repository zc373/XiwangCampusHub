package app.campus.lifehub.tools

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.campus.lifehub.MainActivity
import app.campus.lifehub.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 可注入时钟接口，确保倒计时引擎 100% 纯 JVM 可测。
 */
interface DormClock {
  fun wallTimeMs(): Long
  fun elapsedRealtimeMs(): Long
}

object SystemDormClock : DormClock {
  override fun wallTimeMs(): Long = System.currentTimeMillis()
  override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()
}

/**
 * 面向 UI 的倒计时实时快照。
 */
data class TimerTickSnapshot(
  val status: DormTimerStatus = DormTimerStatus.IDLE,
  val presetId: String = "",
  val label: String = "",
  val category: TimerCategory = TimerCategory.LAUNDRY,
  val totalSeconds: Int = 0,
  val remainingSeconds: Int = 0,
  val remainingMs: Long = 0L,
  val progress: Float = 0f,
  val formattedRemaining: String = "00:00",
  val targetEndWallMs: Long = 0L,
  val notified: Boolean = false
) {
  val isRunning: Boolean get() = status == DormTimerStatus.RUNNING
  val isPaused: Boolean get() = status == DormTimerStatus.PAUSED
  val isFinished: Boolean get() = status == DormTimerStatus.FINISHED
  val isActive: Boolean get() = status != DormTimerStatus.IDLE
}

/**
 * 倒计时纯逻辑引擎（无任何 Android 运行时依赖，100% JVM 单元测试覆盖）。
 */
object DormTimerEngine {

  const val MIN_CUSTOM_MINUTES = 1
  const val MAX_CUSTOM_MINUTES = 360
  private const val BOOT_EPOCH_DRIFT_TOLERANCE_MS = 30_000L

  fun createStartedRecord(
    label: String,
    durationMinutes: Int,
    category: TimerCategory,
    presetId: String = "",
    clock: DormClock,
    notifyWhenDone: Boolean = true
  ): DormTimerRecord {
    val safeMinutes = durationMinutes.coerceIn(MIN_CUSTOM_MINUTES, MAX_CUSTOM_MINUTES)
    val durationMs = safeMinutes * 60_000L
    val nowWall = clock.wallTimeMs()
    val nowElapsed = clock.elapsedRealtimeMs()
    return DormTimerRecord(
      id = "active_timer",
      presetId = presetId,
      label = label.trim().ifBlank { category.label },
      category = category,
      totalDurationMs = durationMs,
      startedWallMs = nowWall,
      targetEndWallMs = nowWall + durationMs,
      startedElapsedMs = nowElapsed,
      targetEndElapsedMs = nowElapsed + durationMs,
      pausedRemainingMs = 0L,
      status = DormTimerStatus.RUNNING,
      notifyWhenDone = notifyWhenDone,
      notified = false
    )
  }

  /**
   * 计算当前剩余毫秒数：
   * - 同一次开机周期内（即使 App 切后台或进程被杀重启），优先使用单调时钟 elapsedRealtime 抵抗墙钟微调；
   * - 若检测到设备重启（elapsedRealtime 回绕或开机基准时间明显后移），自动无缝回退到持久化墙钟 targetEndWallMs。
   */
  fun computeRemainingMs(
    record: DormTimerRecord?,
    nowWallMs: Long,
    nowElapsedMs: Long
  ): Long {
    if (record == null) return 0L
    return when (record.status) {
      DormTimerStatus.IDLE, DormTimerStatus.FINISHED -> 0L
      DormTimerStatus.PAUSED -> record.pausedRemainingMs.coerceAtLeast(0L)
      DormTimerStatus.RUNNING -> {
        val startedElapsed = record.startedElapsedMs
        val targetElapsed = record.targetEndElapsedMs
        val useMonotonic = startedElapsed != null &&
          targetElapsed != null &&
          nowElapsedMs >= startedElapsed &&
          isSameBootSession(
            startedWallMs = record.startedWallMs,
            startedElapsedMs = startedElapsed,
            nowWallMs = nowWallMs,
            nowElapsedMs = nowElapsedMs
          )
        val rawRemaining = if (useMonotonic) {
          targetElapsed - nowElapsedMs
        } else {
          record.targetEndWallMs - nowWallMs
        }
        rawRemaining.coerceAtLeast(0L)
      }
    }
  }

  private fun isSameBootSession(
    startedWallMs: Long,
    startedElapsedMs: Long,
    nowWallMs: Long,
    nowElapsedMs: Long
  ): Boolean {
    val startBootEpoch = startedWallMs - startedElapsedMs
    val currentBootEpoch = nowWallMs - nowElapsedMs
    val drift = kotlin.math.abs(currentBootEpoch - startBootEpoch)
    return drift <= BOOT_EPOCH_DRIFT_TOLERANCE_MS
  }

  fun pauseRecord(record: DormTimerRecord, clock: DormClock): DormTimerRecord {
    if (record.status != DormTimerStatus.RUNNING) return record
    val rem = computeRemainingMs(record, clock.wallTimeMs(), clock.elapsedRealtimeMs())
    if (rem <= 0L) {
      return record.copy(status = DormTimerStatus.FINISHED, pausedRemainingMs = 0L)
    }
    return record.copy(
      status = DormTimerStatus.PAUSED,
      pausedRemainingMs = rem
    )
  }

  fun resumeRecord(record: DormTimerRecord, clock: DormClock): DormTimerRecord {
    if (record.status != DormTimerStatus.PAUSED) return record
    val rem = record.pausedRemainingMs.coerceAtLeast(0L)
    if (rem <= 0L) {
      return record.copy(status = DormTimerStatus.FINISHED, pausedRemainingMs = 0L)
    }
    val nowWall = clock.wallTimeMs()
    val nowElapsed = clock.elapsedRealtimeMs()
    return record.copy(
      startedWallMs = nowWall,
      targetEndWallMs = nowWall + rem,
      startedElapsedMs = nowElapsed,
      targetEndElapsedMs = nowElapsed + rem,
      pausedRemainingMs = 0L,
      status = DormTimerStatus.RUNNING,
      notified = false
    )
  }

  /**
   * 运行中或暂停时临时追加分钟（例如洗衣/烘干延长 5 分钟）。
   */
  fun extendMinutes(record: DormTimerRecord, deltaMinutes: Int, clock: DormClock): DormTimerRecord {
    if (deltaMinutes <= 0) return record
    val deltaMs = deltaMinutes * 60_000L
    val maxTotalMs = MAX_CUSTOM_MINUTES * 60_000L
    return when (record.status) {
      DormTimerStatus.RUNNING -> {
        val rem = computeRemainingMs(record, clock.wallTimeMs(), clock.elapsedRealtimeMs())
        val nextRem = (rem + deltaMs).coerceAtMost(maxTotalMs)
        val nowWall = clock.wallTimeMs()
        val nowElapsed = clock.elapsedRealtimeMs()
        record.copy(
          totalDurationMs = (record.totalDurationMs + deltaMs).coerceAtMost(maxTotalMs),
          startedWallMs = nowWall,
          targetEndWallMs = nowWall + nextRem,
          startedElapsedMs = nowElapsed,
          targetEndElapsedMs = nowElapsed + nextRem,
          notified = false
        )
      }
      DormTimerStatus.PAUSED -> {
        val nextRem = (record.pausedRemainingMs + deltaMs).coerceAtMost(maxTotalMs)
        record.copy(
          totalDurationMs = (record.totalDurationMs + deltaMs).coerceAtMost(maxTotalMs),
          pausedRemainingMs = nextRem,
          notified = false
        )
      }
      else -> record
    }
  }

  fun markFinished(record: DormTimerRecord, notified: Boolean): DormTimerRecord {
    return record.copy(
      status = DormTimerStatus.FINISHED,
      pausedRemainingMs = 0L,
      notified = record.notified || notified
    )
  }

  fun toSnapshot(record: DormTimerRecord?, clock: DormClock): TimerTickSnapshot {
    if (record == null || record.status == DormTimerStatus.IDLE) {
      return TimerTickSnapshot()
    }
    val remainingMs = computeRemainingMs(record, clock.wallTimeMs(), clock.elapsedRealtimeMs())
    val effectiveStatus = if (record.status == DormTimerStatus.RUNNING && remainingMs <= 0L) {
      DormTimerStatus.FINISHED
    } else {
      record.status
    }
    val totalSec = ((record.totalDurationMs + 999L) / 1000L).toInt().coerceAtLeast(1)
    val remainingSec = if (effectiveStatus == DormTimerStatus.FINISHED) {
      0
    } else {
      ((remainingMs + 999L) / 1000L).toInt().coerceIn(0, totalSec)
    }
    val progress = if (record.totalDurationMs <= 0L) {
      if (effectiveStatus == DormTimerStatus.FINISHED) 1f else 0f
    } else {
      (1f - remainingMs.toFloat() / record.totalDurationMs.toFloat()).coerceIn(0f, 1f)
    }
    return TimerTickSnapshot(
      status = effectiveStatus,
      presetId = record.presetId,
      label = record.label,
      category = record.category,
      totalSeconds = totalSec,
      remainingSeconds = remainingSec,
      remainingMs = remainingMs,
      progress = progress,
      formattedRemaining = formatSeconds(remainingSec),
      targetEndWallMs = record.targetEndWallMs,
      notified = record.notified
    )
  }

  fun formatSeconds(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return if (hours > 0) {
      "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
      "%02d:%02d".format(minutes, seconds)
    }
  }
}

/**
 * 洗衣 / 洗澡倒计时提醒引擎（状态流 + 持久化恢复 + AlarmManager 后台唤醒 + 通知提醒）。
 */
object DormTimerManager {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val lock = Any()

  @Volatile
  private var initialized = false

  @Volatile
  private var tickerJob: Job? = null

  private val _activeRecord = MutableStateFlow<DormTimerRecord?>(null)
  val activeRecord: StateFlow<DormTimerRecord?> = _activeRecord.asStateFlow()

  private val _snapshot = MutableStateFlow(TimerTickSnapshot())
  val snapshot: StateFlow<TimerTickSnapshot> = _snapshot.asStateFlow()

  val presets: List<DormTimerPreset> = DormTimerPresets.defaults

  /**
   * 进程冷启动或进入页面时调用，从本地 JSON 恢复未完成/刚结束的倒计时，保证切后台或进程重启进度零丢失。
   */
  fun ensureInitialized(context: Context) {
    val appCtx = context.applicationContext
    synchronized(lock) {
      if (initialized) {
        refreshNow(appCtx)
        return
      }
      DormTimerNotifier.ensureChannel(appCtx)
      val saved = DormToolsStore.currentTimerRecord(appCtx)
      _activeRecord.value = saved
      initialized = true
      syncSnapshotAndTickerLocked(appCtx, rescheduleAlarm = false)
    }
  }

  fun startPreset(context: Context, presetId: String, notifyWhenDone: Boolean = true): TimerTickSnapshot {
    val preset = DormTimerPresets.findById(presetId)
      ?: DormTimerPresets.defaults.first()
    return startInternal(
      context = context,
      label = preset.label,
      durationMinutes = preset.durationMinutes,
      category = preset.category,
      presetId = preset.id,
      notifyWhenDone = notifyWhenDone
    )
  }

  fun startCustom(
    context: Context,
    minutes: Int,
    label: String = "宿舍倒计时",
    category: TimerCategory = TimerCategory.CUSTOM,
    notifyWhenDone: Boolean = true
  ): TimerTickSnapshot {
    return startInternal(
      context = context,
      label = label,
      durationMinutes = minutes,
      category = category,
      presetId = "custom",
      notifyWhenDone = notifyWhenDone
    )
  }

  private fun startInternal(
    context: Context,
    label: String,
    durationMinutes: Int,
    category: TimerCategory,
    presetId: String,
    notifyWhenDone: Boolean
  ): TimerTickSnapshot {
    val appCtx = context.applicationContext
    synchronized(lock) {
      initialized = true
      DormTimerNotifier.ensureChannel(appCtx)
      DormTimerNotifier.cancelDoneNotification(appCtx)
      val record = DormTimerEngine.createStartedRecord(
        label = label,
        durationMinutes = durationMinutes,
        category = category,
        presetId = presetId,
        clock = SystemDormClock,
        notifyWhenDone = notifyWhenDone
      )
      _activeRecord.value = record
      DormToolsStore.saveTimerRecord(appCtx, record)
      syncSnapshotAndTickerLocked(appCtx, rescheduleAlarm = true)
      return _snapshot.value
    }
  }

  fun pause(context: Context): TimerTickSnapshot {
    val appCtx = context.applicationContext
    synchronized(lock) {
      val current = _activeRecord.value ?: return _snapshot.value
      val paused = DormTimerEngine.pauseRecord(current, SystemDormClock)
      _activeRecord.value = paused
      DormToolsStore.saveTimerRecord(appCtx, paused)
      DormTimerNotifier.cancelAlarm(appCtx)
      syncSnapshotAndTickerLocked(appCtx, rescheduleAlarm = false)
      return _snapshot.value
    }
  }

  fun resume(context: Context): TimerTickSnapshot {
    val appCtx = context.applicationContext
    synchronized(lock) {
      val current = _activeRecord.value ?: return _snapshot.value
      val resumed = DormTimerEngine.resumeRecord(current, SystemDormClock)
      _activeRecord.value = resumed
      DormToolsStore.saveTimerRecord(appCtx, resumed)
      syncSnapshotAndTickerLocked(appCtx, rescheduleAlarm = true)
      return _snapshot.value
    }
  }

  fun extendMinutes(context: Context, extraMinutes: Int = 5): TimerTickSnapshot {
    val appCtx = context.applicationContext
    synchronized(lock) {
      val current = _activeRecord.value ?: return _snapshot.value
      val extended = DormTimerEngine.extendMinutes(current, extraMinutes, SystemDormClock)
      _activeRecord.value = extended
      DormToolsStore.saveTimerRecord(appCtx, extended)
      syncSnapshotAndTickerLocked(appCtx, rescheduleAlarm = extended.status == DormTimerStatus.RUNNING)
      return _snapshot.value
    }
  }

  fun cancel(context: Context) {
    val appCtx = context.applicationContext
    synchronized(lock) {
      tickerJob?.cancel()
      tickerJob = null
      _activeRecord.value = null
      _snapshot.value = TimerTickSnapshot()
      DormToolsStore.saveTimerRecord(appCtx, null)
      DormTimerNotifier.cancelAlarm(appCtx)
      DormTimerNotifier.cancelDoneNotification(appCtx)
    }
  }

  fun acknowledgeFinished(context: Context) = cancel(context)

  /**
   * 回到前台时立刻重新对齐一次剩余秒数（避免息屏协程降频带来的 1~2 秒显示滞后）。
   */
  fun refreshNow(context: Context) {
    val appCtx = context.applicationContext
    synchronized(lock) {
      if (!initialized) {
        ensureInitialized(appCtx)
        return
      }
      syncSnapshotAndTickerLocked(appCtx, rescheduleAlarm = false)
    }
  }

  /**
   * 供 AlarmManager 广播触发时调用：标记已到点并弹出响铃震动提醒（幂等，防重复弹两次）。
   */
  internal fun onAlarmTriggered(context: Context, labelExtra: String?, categoryName: String?) {
    val appCtx = context.applicationContext
    val toNotify: Pair<String, TimerCategory>? = synchronized(lock) {
      val persisted = _activeRecord.value ?: DormToolsStore.currentTimerRecord(appCtx)
      if (persisted == null || persisted.status == DormTimerStatus.IDLE || persisted.status == DormTimerStatus.PAUSED) {
        return@synchronized null
      }
      if (persisted.notified) {
        return@synchronized null
      }
      val finished = DormTimerEngine.markFinished(persisted, notified = true)
      _activeRecord.value = finished
      _snapshot.value = DormTimerEngine.toSnapshot(finished, SystemDormClock)
      tickerJob?.cancel()
      tickerJob = null
      DormToolsStore.saveTimerRecordBlocking(appCtx, finished)
      if (finished.notifyWhenDone) {
        val cat = categoryName?.let { runCatching { TimerCategory.valueOf(it) }.getOrNull() } ?: finished.category
        (labelExtra?.takeIf { it.isNotBlank() } ?: finished.label) to cat
      } else {
        null
      }
    }
    if (toNotify != null) {
      DormTimerNotifier.showDoneNotification(appCtx, toNotify.first, toNotify.second)
    }
  }

  private fun syncSnapshotAndTickerLocked(appCtx: Context, rescheduleAlarm: Boolean) {
    val record = _activeRecord.value
    if (record == null || record.status == DormTimerStatus.IDLE) {
      tickerJob?.cancel()
      tickerJob = null
      _snapshot.value = TimerTickSnapshot()
      return
    }
    val snap = DormTimerEngine.toSnapshot(record, SystemDormClock)
    if (snap.status == DormTimerStatus.FINISHED) {
      tickerJob?.cancel()
      tickerJob = null
      val shouldNotify = record.notifyWhenDone && !record.notified
      val updated = DormTimerEngine.markFinished(record, notified = shouldNotify)
      _activeRecord.value = updated
      _snapshot.value = DormTimerEngine.toSnapshot(updated, SystemDormClock)
      DormToolsStore.saveTimerRecord(appCtx, updated)
      DormTimerNotifier.cancelAlarm(appCtx)
      if (shouldNotify) {
        DormTimerNotifier.showDoneNotification(appCtx, updated.label, updated.category)
      }
      return
    }

    _snapshot.value = snap

    if (record.status == DormTimerStatus.RUNNING) {
      if (rescheduleAlarm && record.notifyWhenDone) {
        DormTimerNotifier.scheduleAlarm(
          context = appCtx,
          triggerAtWallMs = record.targetEndWallMs,
          label = record.label,
          category = record.category
        )
      }
      startTickerLocked(appCtx)
    } else {
      tickerJob?.cancel()
      tickerJob = null
    }
  }

  private fun startTickerLocked(appCtx: Context) {
    if (tickerJob?.isActive == true) return
    tickerJob = scope.launch {
      while (isActive) {
        delay(500L)
        val shouldStop = synchronized(lock) {
          val rec = _activeRecord.value
          if (rec == null || rec.status != DormTimerStatus.RUNNING) {
            true
          } else {
            val snap = DormTimerEngine.toSnapshot(rec, SystemDormClock)
            if (snap.status == DormTimerStatus.FINISHED) {
              val shouldNotify = rec.notifyWhenDone && !rec.notified
              val finished = DormTimerEngine.markFinished(rec, notified = shouldNotify)
              _activeRecord.value = finished
              _snapshot.value = DormTimerEngine.toSnapshot(finished, SystemDormClock)
              DormToolsStore.saveTimerRecord(appCtx, finished)
              DormTimerNotifier.cancelAlarm(appCtx)
              if (shouldNotify) {
                DormTimerNotifier.showDoneNotification(appCtx, finished.label, finished.category)
              }
              true
            } else {
              _snapshot.value = snap
              false
            }
          }
        }
        if (shouldStop) break
      }
    }
  }
}

/**
 * Android 8~16 (API 26~36) 兼容的高优先级通知与 AlarmManager 调度辅助类。
 * 无通知权限或无精确闹钟权限时均优雅降级，绝不崩溃。
 */
object DormTimerNotifier {

  const val CHANNEL_ID = "xiwang_dorm_timer_done"
  const val NOTIFICATION_ID = 4201
  const val ACTION_TIMER_ALARM = "app.campus.lifehub.tools.ACTION_DORM_TIMER_ALARM"
  const val EXTRA_TIMER_LABEL = "extra_timer_label"
  const val EXTRA_TIMER_CATEGORY = "extra_timer_category"
  private const val ALARM_REQUEST_CODE = 4201

  fun ensureChannel(context: Context) {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (nm.getNotificationChannel(CHANNEL_ID) != null) return
    val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    val audioAttrs = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
      .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
      .build()
    val channel = NotificationChannel(
      CHANNEL_ID,
      "洗衣与洗澡倒计时提醒",
      NotificationManager.IMPORTANCE_HIGH
    ).apply {
      description = "宿舍洗衣、烘干或洗澡倒计时结束时响铃震动提醒，防止忘取衣物产生闷味"
      enableVibration(true)
      vibrationPattern = longArrayOf(0L, 350L, 180L, 450L)
      setSound(soundUri, audioAttrs)
      setShowBadge(true)
    }
    runCatching { nm.createNotificationChannel(channel) }
  }

  /**
   * 检测当前是否具备发通知的权限（Android 13+ 检查 POST_NOTIFICATIONS，低版本检查系统通知总开关）。
   */
  fun hasNotificationPermission(context: Context): Boolean {
    val enabled = runCatching {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }.getOrDefault(false)
    if (!enabled) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
      ) == PackageManager.PERMISSION_GRANTED
    }
    return true
  }

  /**
   * 跳转到本应用系统通知设置页，便于用户开启到点提醒。
   */
  fun openNotificationSettings(context: Context): Boolean {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
      putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching {
      context.startActivity(intent)
      true
    }.getOrDefault(false)
  }

  /**
   * 调度到点唤醒广播：
   * - Android 12+ 先检查 canScheduleExactAlarms()，已授权走精确闹钟，未授权优雅降级为 setAndAllowWhileIdle；
   * - 全程异常捕获，兼容各类国产 ROM 限制。
   */
  fun scheduleAlarm(
    context: Context,
    triggerAtWallMs: Long,
    label: String,
    category: TimerCategory
  ): Boolean {
    val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
    val pi = buildAlarmPendingIntent(context, label, category)
    val safeTrigger = triggerAtWallMs.coerceAtLeast(System.currentTimeMillis() + 1_000L)
    return runCatching {
      val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        am.canScheduleExactAlarms()
      } else {
        true
      }
      if (canExact) {
        runCatching {
          am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, pi)
        }.recoverCatching {
          am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, pi)
        }.getOrThrow()
      } else {
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, pi)
      }
      true
    }.getOrDefault(false)
  }

  fun cancelAlarm(context: Context) {
    val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    val pi = buildAlarmPendingIntent(context, "", TimerCategory.LAUNDRY)
    runCatching { am.cancel(pi) }
  }

  @SuppressLint("MissingPermission")
  fun showDoneNotification(
    context: Context,
    label: String,
    category: TimerCategory
  ): Boolean {
    ensureChannel(context)
    if (!hasNotificationPermission(context)) {
      return false
    }
    val openIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val contentPi = PendingIntent.getActivity(
      context,
      ALARM_REQUEST_CODE + 1,
      openIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val iconRes = when (category) {
      TimerCategory.LAUNDRY -> R.drawable.ic_tile_laundry
      TimerCategory.SHOWER -> R.drawable.ic_tile_water
      TimerCategory.CUSTOM -> R.drawable.ic_splash_icon
    }
    val title = if (label.isNotBlank()) "$label · ${category.doneTitle}" else category.doneTitle
    val notification = NotificationCompat.Builder(context, CHANNEL_ID)
      .setSmallIcon(iconRes)
      .setContentTitle(title)
      .setContentText(category.doneMessage)
      .setStyle(NotificationCompat.BigTextStyle().bigText(category.doneMessage))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_ALARM)
      .setAutoCancel(true)
      .setDefaults(NotificationCompat.DEFAULT_ALL)
      .setContentIntent(contentPi)
      .build()
    return runCatching {
      NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
      true
    }.getOrDefault(false)
  }

  fun cancelDoneNotification(context: Context) {
    runCatching {
      NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
  }

  private fun buildAlarmPendingIntent(
    context: Context,
    label: String,
    category: TimerCategory
  ): PendingIntent {
    val intent = Intent(context, DormTimerAlarmReceiver::class.java).apply {
      action = ACTION_TIMER_ALARM
      putExtra(EXTRA_TIMER_LABEL, label)
      putExtra(EXTRA_TIMER_CATEGORY, category.name)
    }
    return PendingIntent.getBroadcast(
      context,
      ALARM_REQUEST_CODE,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
  }
}

/**
 * 接收 AlarmManager 到点广播，在后台拉起响铃震动提醒并同步持久化状态。
 * 需在 AndroidManifest.xml 中注册（exported="false"）。
 */
class DormTimerAlarmReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context?, intent: Intent?) {
    if (context == null) return
    val label = intent?.getStringExtra(DormTimerNotifier.EXTRA_TIMER_LABEL)
    val category = intent?.getStringExtra(DormTimerNotifier.EXTRA_TIMER_CATEGORY)
    DormTimerManager.onAlarmTriggered(context.applicationContext, label, category)
  }
}
