package app.campus.lifehub.tools

import android.content.Context
import android.util.Log
import app.campus.lifehub.model.ServiceCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 宿舍工具箱本地 JSON 持久化仓库（可独立实例化，100% JVM 可测）。
 *
 * 设计要点：
 * 1. 与 LifeHubStore / AdSkipStore 完全隔离，独立落盘到 xiwang_dorm_tools_v1.json；
 * 2. 所有磁盘写入通过后台单线程队列 FIFO 串行执行 + 原子重命名（ATOMIC_MOVE），防止乱序覆盖与半写损坏；
 * 3. 若磁盘文件损坏，先隔离改名为 .corrupt-<timestamp> 保留抢救可能，再安全回落默认状态；
 * 4. 写盘后收紧文件属主读写权限。
 */
class DormToolsRepository(
  private val storageFile: File,
  private val ioExecutor: ExecutorService = newSingleIoExecutor(),
  private val onPersistError: ((Throwable) -> Unit)? = null
) {

  private val json = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  private val stateLock = Any()
  private val diskLock = Any()

  @Volatile
  private var loaded = false

  private val _state = MutableStateFlow(defaultState())
  val state: StateFlow<DormToolsState> = _state.asStateFlow()

  fun ensureLoaded(): DormToolsState {
    if (loaded) return _state.value
    synchronized(stateLock) {
      if (loaded) return _state.value
      val restored = readFromDisk()
      _state.value = restored
      loaded = true
      return restored
    }
  }

  fun currentState(): DormToolsState = ensureLoaded()

  fun update(transform: (DormToolsState) -> DormToolsState): DormToolsState {
    val next = synchronized(stateLock) {
      val cur = ensureLoaded()
      val updated = sanitizeState(transform(cur))
      _state.value = updated
      updated
    }
    ioExecutor.execute { writeSnapshotToDisk(next) }
    return next
  }

  /**
   * 同步更新（主要用于测试或进程退出前的关键同步保存，确保不丢数据）。
   */
  fun updateBlocking(transform: (DormToolsState) -> DormToolsState): DormToolsState {
    val next = synchronized(stateLock) {
      val cur = ensureLoaded()
      val updated = sanitizeState(transform(cur))
      _state.value = updated
      updated
    }
    writeSnapshotToDisk(next)
    return next
  }

  /**
   * 等待所有排队中的异步写盘任务完成（便于单元测试精准断言磁盘内容）。
   */
  fun flushBlocking(timeoutMs: Long = 5_000L): Boolean {
    val future = ioExecutor.submit {}
    return runCatching {
      future.get(timeoutMs, TimeUnit.MILLISECONDS)
      true
    }.getOrDefault(false)
  }

  // -------------------- 取件码快存 --------------------

  fun addPickupFromSms(rawText: String, nowMs: Long = System.currentTimeMillis()): Result<List<PickupMemoItem>> {
    val parsedList = PickupCodeParser.parseAll(rawText)
    if (parsedList.isEmpty()) {
      return Result.failure(IllegalArgumentException("未在文本中识别到有效取件码，可尝试手动输入"))
    }
    val added = mutableListOf<PickupMemoItem>()
    update { st ->
      val currentPending = st.pickupMemos.filterNot { it.pickedUp }
      val newItems = parsedList.mapNotNull { parsed ->
        val alreadyExists = currentPending.any {
          it.pickupCode.equals(parsed.pickupCode, ignoreCase = true) &&
            it.stationName.equals(parsed.stationName, ignoreCase = true)
        }
        if (alreadyExists) {
          null
        } else {
          PickupMemoItem(
            id = "pk_${UUID.randomUUID().toString().take(8)}",
            stationName = parsed.stationName,
            pickupCode = parsed.pickupCode,
            courierBrand = parsed.courierBrand,
            rawSmsSnippet = parsed.rawSnippet,
            createdAtMs = nowMs,
            pickedUp = false
          )
        }
      }
      added.addAll(newItems)
      if (newItems.isEmpty()) {
        st
      } else {
        st.copy(pickupMemos = (newItems + st.pickupMemos).take(MAX_PICKUP_ITEMS))
      }
    }
    return if (added.isEmpty()) {
      Result.failure(IllegalStateException("该取件码已在待取列表中，无需重复添加"))
    } else {
      Result.success(added)
    }
  }

  fun addPickupManual(
    stationName: String,
    pickupCode: String,
    courierBrand: String = "",
    note: String = "",
    nowMs: Long = System.currentTimeMillis()
  ): Result<PickupMemoItem> {
    val cleanCode = pickupCode.trim().replace('－', '-').uppercase()
    if (cleanCode.isBlank()) {
      return Result.failure(IllegalArgumentException("取件码不能为空"))
    }
    val cleanStation = stationName.trim().ifBlank { "校园驿站" }
    val item = PickupMemoItem(
      id = "pk_${UUID.randomUUID().toString().take(8)}",
      stationName = cleanStation.take(32),
      pickupCode = cleanCode.take(24),
      courierBrand = courierBrand.trim().take(16),
      rawSmsSnippet = note.trim().take(140),
      createdAtMs = nowMs,
      pickedUp = false
    )
    update { st ->
      st.copy(pickupMemos = (listOf(item) + st.pickupMemos).take(MAX_PICKUP_ITEMS))
    }
    return Result.success(item)
  }

  fun setPickupDone(id: String, pickedUp: Boolean, nowMs: Long = System.currentTimeMillis()) {
    update { st ->
      st.copy(
        pickupMemos = st.pickupMemos.map { item ->
          if (item.id == id) {
            item.copy(
              pickedUp = pickedUp,
              pickedUpAtMs = if (pickedUp) nowMs else null
            )
          } else {
            item
          }
        }
      )
    }
  }

  fun deletePickupMemo(id: String) {
    update { st ->
      st.copy(pickupMemos = st.pickupMemos.filterNot { it.id == id })
    }
  }

  /**
   * 归档清理全部已取件条目，返回被清理的条数。
   */
  fun archiveCompletedPickups(): Int {
    var removedCount = 0
    update { st ->
      val remaining = st.pickupMemos.filterNot { it.pickedUp }
      removedCount = st.pickupMemos.size - remaining.size
      if (removedCount == 0) st else st.copy(pickupMemos = remaining)
    }
    return removedCount
  }

  // -------------------- 应急联系备忘 --------------------

  fun updateContactMemo(
    id: String,
    phoneNumber: String,
    locationOrNote: String? = null,
    title: String? = null,
    nowMs: Long = System.currentTimeMillis()
  ) {
    val cleanPhone = phoneNumber.trim().take(32)
    update { st ->
      st.copy(
        contacts = st.contacts.map { contact ->
          if (contact.id == id) {
            contact.copy(
              title = title?.trim()?.takeIf { it.isNotBlank() }?.take(28) ?: contact.title,
              phoneNumber = cleanPhone,
              locationOrNote = locationOrNote?.trim()?.take(80) ?: contact.locationOrNote,
              updatedAtMs = nowMs
            )
          } else {
            contact
          }
        }
      )
    }
  }

  fun addCustomContactMemo(
    title: String,
    phoneNumber: String,
    locationOrNote: String = "",
    category: ContactCategory = ContactCategory.CUSTOM,
    nowMs: Long = System.currentTimeMillis()
  ): Result<DormContactMemo> {
    val cleanTitle = title.trim()
    if (cleanTitle.isBlank()) {
      return Result.failure(IllegalArgumentException("联系名称不能为空"))
    }
    val memo = DormContactMemo(
      id = "ct_${UUID.randomUUID().toString().take(8)}",
      title = cleanTitle.take(28),
      category = category,
      phoneNumber = phoneNumber.trim().take(32),
      placeholderHint = "点击填入常用联系电话",
      locationOrNote = locationOrNote.trim().take(80),
      updatedAtMs = nowMs,
      isPreset = false
    )
    update { st ->
      st.copy(contacts = st.contacts + memo)
    }
    return Result.success(memo)
  }

  fun deleteContactMemo(id: String) {
    update { st ->
      st.copy(contacts = st.contacts.filterNot { it.id == id && !it.isPreset })
    }
  }

  fun resetPresetContacts() {
    update { st ->
      val customs = st.contacts.filterNot { it.isPreset }
      st.copy(contacts = DormContactPresets.defaultContacts() + customs)
    }
  }

  // -------------------- 生活统计记账 --------------------

  fun recordUsage(
    type: DormUsageType,
    label: String = "",
    nowMs: Long = System.currentTimeMillis()
  ) {
    val event = DormUsageEvent(
      timestampMs = nowMs,
      type = type,
      label = label.trim().take(32)
    )
    update { st ->
      val combined = st.usageEvents + event
      compactUsageHistory(st.copy(usageEvents = combined), nowMs)
    }
  }

  fun recordUsageForCategory(
    category: ServiceCategory,
    label: String = "",
    nowMs: Long = System.currentTimeMillis()
  ) {
    val type = DormUsageStatsCalculator.mapServiceCategoryToUsageType(category) ?: return
    recordUsage(type = type, label = label, nowMs = nowMs)
  }

  fun clearUsageHistory() {
    update { st ->
      st.copy(usageEvents = emptyList(), archivedUsage = ArchivedUsageCounts())
    }
  }

  // -------------------- 计时器状态落盘 --------------------

  fun saveTimerRecord(record: DormTimerRecord?) {
    update { st -> st.copy(activeTimer = record) }
  }

  fun saveTimerRecordBlocking(record: DormTimerRecord?) {
    updateBlocking { st -> st.copy(activeTimer = record) }
  }

  // -------------------- 内部持久化细节 --------------------

  private fun compactUsageHistory(state: DormToolsState, nowMs: Long): DormToolsState {
    val cutoffMs = nowMs - USAGE_RETENTION_DAYS * 86_400_000L
    if (state.usageEvents.size <= MAX_USAGE_EVENTS &&
      state.usageEvents.all { it.timestampMs >= cutoffMs }
    ) {
      return state
    }
    val sorted = state.usageEvents.sortedBy { it.timestampMs }
    val kept = mutableListOf<DormUsageEvent>()
    var addShower = 0
    var addDrink = 0
    var addLaundry = 0
    val overflowCount = (sorted.size - MAX_USAGE_EVENTS).coerceAtLeast(0)
    sorted.forEachIndexed { idx, ev ->
      if (idx < overflowCount || ev.timestampMs < cutoffMs) {
        when (ev.type) {
          DormUsageType.SHOWER -> addShower++
          DormUsageType.DRINK -> addDrink++
          DormUsageType.LAUNDRY -> addLaundry++
        }
      } else {
        kept.add(ev)
      }
    }
    val oldArchive = state.archivedUsage
    return state.copy(
      usageEvents = kept,
      archivedUsage = ArchivedUsageCounts(
        showerCount = oldArchive.showerCount + addShower,
        drinkCount = oldArchive.drinkCount + addDrink,
        laundryCount = oldArchive.laundryCount + addLaundry
      )
    )
  }

  private fun readFromDisk(): DormToolsState {
    synchronized(diskLock) {
      restrictToOwner()
      if (!storageFile.exists() || storageFile.length() == 0L) {
        return defaultState()
      }
      return runCatching {
        val raw = storageFile.readText()
        val decoded = json.decodeFromString(DormToolsState.serializer(), raw)
        sanitizeState(decoded)
      }.getOrElse { err ->
        quarantineCorruptFile()
        onPersistError?.invoke(err)
        defaultState()
      }
    }
  }

  private fun writeSnapshotToDisk(snapshot: DormToolsState) {
    synchronized(diskLock) {
      val failure = runCatching {
        val parent = storageFile.parentFile
        if (parent != null && !parent.exists()) {
          parent.mkdirs()
        }
        val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
        tmp.writeText(json.encodeToString(DormToolsState.serializer(), snapshot))
        runCatching {
          Files.move(
            tmp.toPath(),
            storageFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE
          )
        }.recoverCatching {
          Files.move(
            tmp.toPath(),
            storageFile.toPath(),
            StandardCopyOption.REPLACE_EXISTING
          )
        }.getOrThrow()
      }.exceptionOrNull()
      if (failure != null) {
        onPersistError?.invoke(failure)
      }
      restrictToOwner()
    }
  }

  private fun quarantineCorruptFile() {
    runCatching {
      if (!storageFile.exists()) return@runCatching
      val stamp = System.currentTimeMillis()
      val backup = File(storageFile.parentFile, "${storageFile.name}.corrupt-$stamp")
      storageFile.renameTo(backup)
    }
  }

  private fun restrictToOwner() {
    runCatching {
      if (!storageFile.exists()) return@runCatching
      storageFile.setReadable(false, false)
      storageFile.setWritable(false, false)
      storageFile.setReadable(true, true)
      storageFile.setWritable(true, true)
    }
  }

  private fun sanitizeState(raw: DormToolsState): DormToolsState {
    // 保证预置应急联系卡片始终完整（升级新增预置时自动补齐，但不覆盖用户已填号码）
    val mergedContacts = if (raw.contacts.isEmpty()) {
      DormContactPresets.defaultContacts()
    } else {
      val existingById = raw.contacts.associateBy { it.id }
      val presets = DormContactPresets.defaultContacts().map { preset ->
        existingById[preset.id] ?: preset
      }
      val presetIds = presets.mapTo(mutableSetOf()) { it.id }
      presets + raw.contacts.filterNot { it.id in presetIds }
    }
    return raw.copy(
      schemaVersion = CURRENT_SCHEMA_VERSION,
      contacts = mergedContacts
    )
  }

  companion object {
    const val FILE_NAME = "xiwang_dorm_tools_v1.json"
    private const val CURRENT_SCHEMA_VERSION = 1
    private const val MAX_PICKUP_ITEMS = 120
    private const val MAX_USAGE_EVENTS = 2000
    private const val USAGE_RETENTION_DAYS = 180L

    fun defaultState(): DormToolsState = DormToolsState(
      schemaVersion = CURRENT_SCHEMA_VERSION,
      contacts = DormContactPresets.defaultContacts()
    )

    internal fun newSingleIoExecutor(): ExecutorService =
      Executors.newSingleThreadExecutor { r ->
        Thread(r, "dorm-tools-store-io").apply { isDaemon = true }
      }
  }
}

/**
 * 进程级单例入口，与 AdSkipStore 风格保持一致，方便 ViewModel 与 BroadcastReceiver 共享同一份响应式状态。
 */
object DormToolsStore {

  private const val TAG = "DormToolsStore"
  private val initLock = Any()

  @Volatile
  private var repository: DormToolsRepository? = null

  private val fallbackState = MutableStateFlow(DormToolsRepository.defaultState())

  private fun getOrCreate(context: Context): DormToolsRepository {
    repository?.let { return it }
    return synchronized(initLock) {
      repository ?: DormToolsRepository(
        storageFile = File(context.applicationContext.filesDir, DormToolsRepository.FILE_NAME),
        onPersistError = { err ->
          Log.e(TAG, "工具箱持久化异常：${err.javaClass.simpleName}: ${err.message}", err)
        }
      ).also { repo ->
        repo.ensureLoaded()
        repository = repo
      }
    }
  }

  fun ensureLoaded(context: Context): DormToolsState = getOrCreate(context).ensureLoaded()

  fun stateFlow(context: Context): StateFlow<DormToolsState> = getOrCreate(context).state

  /** 若已初始化则暴露实时 StateFlow，便于非 Context 场景读取。 */
  val state: StateFlow<DormToolsState>
    get() = repository?.state ?: fallbackState.asStateFlow()

  fun addPickupFromSms(context: Context, rawText: String): Result<List<PickupMemoItem>> =
    getOrCreate(context).addPickupFromSms(rawText)

  fun addPickupManual(
    context: Context,
    stationName: String,
    pickupCode: String,
    courierBrand: String = "",
    note: String = ""
  ): Result<PickupMemoItem> =
    getOrCreate(context).addPickupManual(stationName, pickupCode, courierBrand, note)

  fun setPickupDone(context: Context, id: String, pickedUp: Boolean) =
    getOrCreate(context).setPickupDone(id, pickedUp)

  fun deletePickupMemo(context: Context, id: String) =
    getOrCreate(context).deletePickupMemo(id)

  fun archiveCompletedPickups(context: Context): Int =
    getOrCreate(context).archiveCompletedPickups()

  fun updateContactMemo(
    context: Context,
    id: String,
    phoneNumber: String,
    locationOrNote: String? = null,
    title: String? = null
  ) = getOrCreate(context).updateContactMemo(id, phoneNumber, locationOrNote, title)

  fun addCustomContactMemo(
    context: Context,
    title: String,
    phoneNumber: String,
    locationOrNote: String = "",
    category: ContactCategory = ContactCategory.CUSTOM
  ): Result<DormContactMemo> =
    getOrCreate(context).addCustomContactMemo(title, phoneNumber, locationOrNote, category)

  fun deleteContactMemo(context: Context, id: String) =
    getOrCreate(context).deleteContactMemo(id)

  fun resetPresetContacts(context: Context) =
    getOrCreate(context).resetPresetContacts()

  fun recordUsage(context: Context, type: DormUsageType, label: String = "") =
    getOrCreate(context).recordUsage(type, label)

  fun recordUsageForCategory(context: Context, category: ServiceCategory, label: String = "") =
    getOrCreate(context).recordUsageForCategory(category, label)

  fun clearUsageHistory(context: Context) =
    getOrCreate(context).clearUsageHistory()

  fun saveTimerRecord(context: Context, record: DormTimerRecord?) =
    getOrCreate(context).saveTimerRecord(record)

  fun saveTimerRecordBlocking(context: Context, record: DormTimerRecord?) =
    getOrCreate(context).saveTimerRecordBlocking(record)

  fun currentTimerRecord(context: Context): DormTimerRecord? =
    getOrCreate(context).currentState().activeTimer
}
