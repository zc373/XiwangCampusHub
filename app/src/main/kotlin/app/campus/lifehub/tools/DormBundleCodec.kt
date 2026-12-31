package app.campus.lifehub.tools

import android.graphics.Bitmap
import android.graphics.Color
import app.campus.lifehub.model.DeviceOpenChannel
import app.campus.lifehub.model.SavedDevice
import app.campus.lifehub.model.ServiceCategory
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * 解码后的宿舍整套设备分享包。
 */
data class DormBundlePayload(
  val version: Int = 1,
  val dormLabel: String = "",
  val devices: List<SavedDevice>
)

/**
 * 批量导入去重合并结果：严格保留室友现有设备（同二维码不覆盖、不同设备全保留）。
 */
data class BundleMergeResult(
  val mergedDevices: List<SavedDevice>,
  val addedDevices: List<SavedDevice>,
  val skippedDuplicates: List<SavedDevice>
) {
  val addedCount: Int get() = addedDevices.size
  val skippedCount: Int get() = skippedDuplicates.size
}

@Serializable
internal data class CompactBundleWireV1(
  @SerialName("v") val version: Int = 1,
  @SerialName("t") val dormLabel: String = "",
  @SerialName("d") val devices: List<CompactDeviceWireV1> = emptyList()
)

@Serializable
internal data class CompactDeviceWireV1(
  @SerialName("n") val name: String,
  @SerialName("q") val rawQr: String,
  @SerialName("c") val categoryCode: String = "S",
  @SerialName("o") val openChannelCode: String = "A",
  @SerialName("s") val serviceId: String = "",
  @SerialName("l") val serviceLabel: String = "",
  @SerialName("h") val deviceHint: String = ""
)

/**
 * 宿舍整套设备一键分享编解码器（100% 纯 JVM 可测）。
 *
 * 协议：`XWCB1:<UrlSafeBase64NoPad(Deflate(CompactJson))>`
 * - 紧凑短键名 + Zlib 压缩，3~6 台宿舍设备可轻松压进低版本高清二维码，室友一扫秒出；
 * - 解码内置最大解压字节限制（64 KB），彻底杜绝恶意 ZipBomb 内存溢出；
 * - 内置 `mergeDevices` 严格去重合并逻辑，绝不覆盖室友已有的不同设备或个人自定义名称。
 */
object DormBundleCodec {

  const val PREFIX_V1 = "XWCB1:"
  const val MAX_BUNDLE_DEVICES = 20
  private const val MAX_COMPRESSED_BYTES = 16 * 1024
  private const val MAX_DECOMPRESSED_BYTES = 64 * 1024

  private val tokenExtractRegex = Regex("""XWCB1:[A-Za-z0-9_-]{8,}""")

  private val compactJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
  }

  /**
   * 将收藏的宿舍设备编码为带版本头与压缩的紧凑离线分享码（`XWCB1:...`）。
   */
  fun encodeBundle(
    devices: List<SavedDevice>,
    dormLabel: String = ""
  ): Result<String> = runCatching {
    val validDevices = devices
      .filter { it.rawQrContent.trim().isNotBlank() }
      .distinctBy { normalizeQrKey(it.rawQrContent) }
      .take(MAX_BUNDLE_DEVICES)
    require(validDevices.isNotEmpty()) { "至少需要 1 台有效设备才能生成宿舍分享码" }

    val wire = CompactBundleWireV1(
      version = 1,
      dormLabel = dormLabel.trim().take(24),
      devices = validDevices.map { dev ->
        CompactDeviceWireV1(
          name = dev.name.trim().ifBlank { dev.serviceLabel.ifBlank { "宿舍设备" } }.take(32),
          rawQr = dev.rawQrContent.trim(),
          categoryCode = encodeCategory(dev.category),
          openChannelCode = encodeChannel(dev.openVia),
          serviceId = dev.serviceId.orEmpty().trim().take(32),
          serviceLabel = dev.serviceLabel.trim().take(24),
          deviceHint = dev.deviceHint.trim().take(32)
        )
      }
    )
    val jsonBytes = compactJson.encodeToString(CompactBundleWireV1.serializer(), wire)
      .toByteArray(StandardCharsets.UTF_8)
    val compressed = deflateBytes(jsonBytes)
    val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(compressed)
    "$PREFIX_V1$encoded"
  }

  /**
   * 判断一段扫码结果或剪贴板文本是否包含希望校园宿舍设备分享码。
   * 支持裸码 `XWCB1:...` 及夹杂在微信/QQ 聊天分享文案中的分享码。
   */
  fun isBundlePayload(raw: String): Boolean = extractBundleToken(raw) != null

  /**
   * 从裸码或聊天分享文案中提取标准 `XWCB1:...` 载荷。
   */
  fun extractBundleToken(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith(PREFIX_V1)) {
      val body = trimmed.removePrefix(PREFIX_V1)
      if (body.length >= 8 && body.all { it.isLetterOrDigit() || it == '-' || it == '_' }) {
        return trimmed
      }
    }
    return tokenExtractRegex.find(trimmed)?.value
  }

  /**
   * 解码宿舍设备分享码并还原为可直接导入的 `SavedDevice` 列表。
   */
  fun decodeBundle(raw: String): Result<DormBundlePayload> = runCatching {
    val token = extractBundleToken(raw)
      ?: throw IllegalArgumentException("不是有效的希望校园宿舍分享码（缺少 XWCB1: 版本头）")
    val body = token.removePrefix(PREFIX_V1)
    val compressed = try {
      Base64.getUrlDecoder().decode(body)
    } catch (e: IllegalArgumentException) {
      throw IllegalArgumentException("分享码编码已损坏或不完整", e)
    }
    require(compressed.isNotEmpty() && compressed.size <= MAX_COMPRESSED_BYTES) {
      "分享码体积超出安全上限"
    }
    val jsonBytes = inflateBytesWithLimit(compressed, MAX_DECOMPRESSED_BYTES)
    val wire = compactJson.decodeFromString(
      CompactBundleWireV1.serializer(),
      String(jsonBytes, StandardCharsets.UTF_8)
    )
    require(wire.version == 1) { "暂不支持的分享码版本：v${wire.version}" }

    val decodedDevices = wire.devices
      .filter { it.rawQr.trim().isNotBlank() }
      .distinctBy { normalizeQrKey(it.rawQr) }
      .take(MAX_BUNDLE_DEVICES)
      .map { item ->
        val cat = decodeCategory(item.categoryCode)
        val openVia = decodeChannel(item.openChannelCode)
        SavedDevice(
          id = "dev_${UUID.randomUUID().toString().take(8)}",
          name = item.name.trim().ifBlank { "室友分享设备" }.take(32),
          serviceId = item.serviceId.trim().takeIf { it.isNotBlank() },
          serviceLabel = item.serviceLabel.trim().ifBlank { cat.label },
          category = cat,
          rawQrContent = item.rawQr.trim(),
          deviceHint = item.deviceHint.trim().take(32),
          openVia = openVia,
          useCount = 0,
          lastUsedAt = 0L
        )
      }
    require(decodedDevices.isNotEmpty()) { "分享码中不包含可导入的有效设备" }

    DormBundlePayload(
      version = wire.version,
      dormLabel = wire.dormLabel.trim().take(24),
      devices = decodedDevices
    )
  }

  /**
   * 自动去重合并室友分享的设备列表：
   * - 按 `rawQrContent.trim()` 去重；
   * - 室友本地已收藏的同二维码设备保持原样（不覆盖自定义命名与使用记录）；
   * - 室友本地原有的其他不同设备全部保留；
   * - 新导入设备生成全新不冲突的本地 ID 并追加到列表前部，方便立即可见。
   */
  fun mergeDevices(
    existing: List<SavedDevice>,
    incoming: List<SavedDevice>
  ): BundleMergeResult {
    val existingKeys = existing.mapTo(mutableSetOf()) { normalizeQrKey(it.rawQrContent) }
    val usedIds = existing.mapTo(mutableSetOf()) { it.id }
    val added = mutableListOf<SavedDevice>()
    val skipped = mutableListOf<SavedDevice>()

    for (candidate in incoming) {
      val key = normalizeQrKey(candidate.rawQrContent)
      if (key.isBlank()) continue
      if (key in existingKeys) {
        skipped.add(candidate)
      } else {
        existingKeys.add(key)
        val uniqueId = if (candidate.id.isNotBlank() && candidate.id !in usedIds) {
          candidate.id
        } else {
          generateUniqueId(usedIds)
        }
        usedIds.add(uniqueId)
        added.add(
          candidate.copy(
            id = uniqueId,
            rawQrContent = candidate.rawQrContent.trim(),
            useCount = 0,
            lastUsedAt = 0L
          )
        )
      }
    }
    return BundleMergeResult(
      mergedDevices = added + existing,
      addedDevices = added,
      skippedDuplicates = skipped
    )
  }

  /**
   * 生成高清二维码布尔矩阵（纯 JVM 可测，供 Android 端直接渲染 Bitmap）。
   */
  fun generateQrMatrix(payload: String, sizePx: Int = 640): Result<BitMatrix> = runCatching {
    val clean = payload.trim()
    require(clean.isNotEmpty()) { "二维码内容不能为空" }
    val safeSize = sizePx.coerceIn(160, 1600)
    val hints = mapOf(
      EncodeHintType.CHARACTER_SET to "UTF-8",
      EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
      EncodeHintType.MARGIN to 2
    )
    QRCodeWriter().encode(clean, BarcodeFormat.QR_CODE, safeSize, safeSize, hints)
  }

  private fun generateUniqueId(usedIds: Set<String>): String {
    repeat(10) {
      val id = "dev_${UUID.randomUUID().toString().take(8)}"
      if (id !in usedIds) return id
    }
    return "dev_${System.nanoTime()}"
  }

  private fun normalizeQrKey(raw: String): String = raw.trim()

  private fun encodeCategory(cat: ServiceCategory): String = when (cat) {
    ServiceCategory.SHOWER -> "S"
    ServiceCategory.DRINK -> "D"
    ServiceCategory.LAUNDRY -> "L"
    ServiceCategory.CAMPUS -> "C"
    ServiceCategory.TOOL -> "T"
  }

  private fun decodeCategory(code: String): ServiceCategory = when (code.uppercase()) {
    "S" -> ServiceCategory.SHOWER
    "D" -> ServiceCategory.DRINK
    "L" -> ServiceCategory.LAUNDRY
    "C" -> ServiceCategory.CAMPUS
    "T" -> ServiceCategory.TOOL
    else -> ServiceCategory.SHOWER
  }

  private fun encodeChannel(channel: DeviceOpenChannel): String = when (channel) {
    DeviceOpenChannel.ALIPAY_QR -> "A"
    DeviceOpenChannel.NATIVE_APP -> "N"
    DeviceOpenChannel.WEBVIEW -> "W"
    DeviceOpenChannel.WECHAT_COPY_SCAN -> "X"
    DeviceOpenChannel.SYSTEM_BROWSER -> "B"
  }

  private fun decodeChannel(code: String): DeviceOpenChannel = when (code.uppercase()) {
    "A" -> DeviceOpenChannel.ALIPAY_QR
    "N" -> DeviceOpenChannel.NATIVE_APP
    "W" -> DeviceOpenChannel.WEBVIEW
    "X" -> DeviceOpenChannel.WECHAT_COPY_SCAN
    "B" -> DeviceOpenChannel.SYSTEM_BROWSER
    else -> DeviceOpenChannel.ALIPAY_QR
  }

  private fun deflateBytes(input: ByteArray): ByteArray {
    val deflater = Deflater(Deflater.BEST_COMPRESSION)
    return try {
      deflater.setInput(input)
      deflater.finish()
      val out = ByteArrayOutputStream(input.size)
      val buf = ByteArray(1024)
      while (!deflater.finished()) {
        val count = deflater.deflate(buf)
        if (count <= 0) break
        out.write(buf, 0, count)
      }
      out.toByteArray()
    } finally {
      deflater.end()
    }
  }

  private fun inflateBytesWithLimit(compressed: ByteArray, maxBytes: Int): ByteArray {
    val inflater = Inflater()
    return try {
      inflater.setInput(compressed)
      val out = ByteArrayOutputStream()
      val buf = ByteArray(1024)
      var total = 0
      while (!inflater.finished()) {
        val count = inflater.inflate(buf)
        if (count == 0) {
          if (inflater.needsInput() || inflater.needsDictionary()) break
        }
        total += count
        if (total > maxBytes) {
          throw IllegalArgumentException("分享码解压后超出安全大小上限")
        }
        out.write(buf, 0, count)
      }
      out.toByteArray()
    } finally {
      inflater.end()
    }
  }
}

/**
 * Android 端高清二维码 Bitmap 渲染辅助（供 UI 一行生成室友扫码图）。
 */
object DormBundleQrRenderer {
  fun renderBitmap(
    payload: String,
    sizePx: Int = 640,
    darkColor: Int = Color.BLACK,
    lightColor: Int = Color.WHITE
  ): Result<Bitmap> = DormBundleCodec.generateQrMatrix(payload, sizePx).map { matrix ->
    val w = matrix.width
    val h = matrix.height
    val pixels = IntArray(w * h)
    for (y in 0 until h) {
      val rowOffset = y * w
      for (x in 0 until w) {
        pixels[rowOffset + x] = if (matrix.get(x, y)) darkColor else lightColor
      }
    }
    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
      setPixels(pixels, 0, w, 0, 0, w, h)
    }
  }
}
