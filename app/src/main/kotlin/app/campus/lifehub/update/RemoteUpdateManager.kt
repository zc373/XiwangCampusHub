package app.campus.lifehub.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

@Serializable
data class RemoteUpdateManifest(
  val versionCode: Int,
  val versionName: String,
  val releasedAt: String = "",
  val changelog: List<String> = emptyList(),
  val apkUrl: String = "",
  val mirrorApkUrls: List<String> = emptyList(),
  val apkSha256: String = "",
  val apkSizeBytes: Long = 0L,
  val minAndroidSdk: Int = 26,
  val rulesVersion: Int = 0,
  val rulesUrl: String = "ad_rules.json"
)

@Serializable
data class RemoteAdRulesPayload(
  val rulesVersion: Int,
  val updatedAt: String = "",
  val description: String = "",
  val skipKeywords: List<String> = emptyList(),
  val skipViewIds: List<String> = emptyList(),
  val recommendedPackages: List<String> = emptyList()
)

data class UpdateCheckOutcome(
  val manifest: RemoteUpdateManifest,
  val resolvedSourceUrl: String,
  val hasNewerApk: Boolean,
  val localVersionCode: Int,
  val localVersionName: String
)

data class RuleSyncOutcome(
  val payload: RemoteAdRulesPayload,
  val resolvedSourceUrl: String
)

sealed interface ApkInstallOutcome {
  data object LaunchedInstaller : ApkInstallOutcome
  data object NeedInstallPermission : ApkInstallOutcome
  data class Failed(val message: String) : ApkInstallOutcome
}

/**
 * 希望校园远程更新与规则热更新引擎：
 * - 零第三方网络库（纯 JDK HttpURLConnection），包体轻量；
 * - 严格 HTTPS 协议白名单，杜绝明文劫持；
 * - 多源自动兜底（自定义 HTTPS 源 / GitHub Pages / jsDelivr 国内 CDN / GitHub Raw）；
 * - APK 安装前强制 SHA-256 完整性校验，防篡改。
 */
object RemoteUpdateManager {

  const val DEFAULT_UPDATE_SOURCE = "github:zc373/XiwangCampusHub"
  private const val CONNECT_TIMEOUT_MS = 8_000
  private const val READ_TIMEOUT_MS = 20_000
  private const val MAX_JSON_BYTES = 512 * 1024
  private const val MAX_APK_BYTES = 40L * 1024 * 1024

  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
  }

  private val githubShorthandRegex = Regex("""^github:([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$""")
  private val sha256HexRegex = Regex("""^[0-9a-fA-F]{64}$""")

  fun isValidHttpsUrl(raw: String): Boolean {
    val clean = raw.trim()
    return clean.startsWith("https://", ignoreCase = true) && clean.length > 10 && !clean.contains(" ")
  }

  fun isUpdateAvailable(localVersionCode: Int, remoteVersionCode: Int): Boolean =
    remoteVersionCode > localVersionCode

  fun parseManifest(rawJson: String): Result<RemoteUpdateManifest> = runCatching {
    val parsed = json.decodeFromString(RemoteUpdateManifest.serializer(), rawJson.trim())
    require(parsed.versionCode > 0) { "无效的远端版本号" }
    require(parsed.versionName.isNotBlank()) { "缺少版本名" }
    parsed
  }

  fun parseRemoteRules(rawJson: String): Result<RemoteAdRulesPayload> = runCatching {
    val parsed = json.decodeFromString(RemoteAdRulesPayload.serializer(), rawJson.trim())
    require(parsed.rulesVersion > 0) { "无效的规则版本号" }
    parsed
  }

  /**
   * 根据用户填写的更新源生成按优先级排序的 HTTPS 候选地址：
   * - 支持 `github:owner/repo` 简写：自动展开为 GitHub Pages + jsDelivr 国内加速 + GitHub Raw；
   * - 支持直接填写 `https://your-site.pages.dev/`（目录基址）或直接指向 `.json` 文件。
   */
  fun buildCandidateUrls(sourceInput: String, fileName: String): List<String> {
    val clean = sourceInput.trim().ifBlank { DEFAULT_UPDATE_SOURCE }
    val cleanFile = fileName.trim().trimStart('/')
    val ghMatch = githubShorthandRegex.matchEntire(clean)
    if (ghMatch != null) {
      val owner = ghMatch.groupValues[1]
      val repo = ghMatch.groupValues[2]
      return listOf(
        "https://fastly.jsdelivr.net/gh/$owner/$repo@main/update/$cleanFile",
        "https://$owner.github.io/$repo/$cleanFile",
        "https://cdn.jsdelivr.net/gh/$owner/$repo@main/update/$cleanFile",
        "https://raw.githubusercontent.com/$owner/$repo/main/update/$cleanFile"
      )
    }

    if (!isValidHttpsUrl(clean)) return emptyList()
    if (clean.endsWith(".json", ignoreCase = true)) {
      if (clean.endsWith("/$cleanFile", ignoreCase = true)) return listOf(clean)
      val parentDir = clean.substringBeforeLast('/')
      return listOf("$parentDir/$cleanFile")
    }
    val base = clean.trimEnd('/')
    return listOf("$base/$cleanFile")
  }

  /**
   * 展开新版 APK 下载候选链：主链接 + 备用镜像 + 若主链接是 GitHub Release 自动附加国内加速代理兜底。
   */
  fun buildApkDownloadUrls(manifest: RemoteUpdateManifest, sourceBaseUrl: String): List<String> {
    val rawUrls = ArrayList<String>()
    fun resolveOne(u: String) {
      val trimmed = u.trim()
      if (trimmed.isBlank()) return
      if (isValidHttpsUrl(trimmed)) {
        rawUrls.add(trimmed)
      } else if (!trimmed.contains("://") && isValidHttpsUrl(sourceBaseUrl)) {
        val baseDir = sourceBaseUrl.substringBeforeLast('/')
        val joined = "$baseDir/${trimmed.trimStart('/')}"
        if (isValidHttpsUrl(joined)) rawUrls.add(joined)
      }
    }

    resolveOne(manifest.apkUrl)
    manifest.mirrorApkUrls.forEach(::resolveOne)

    val expanded = LinkedHashSet<String>()
    for (u in rawUrls) {
      expanded.add(u)
      if (u.startsWith("https://github.com/", ignoreCase = true)) {
        expanded.add("https://gh-proxy.com/$u")
      }
    }
    return expanded.toList()
  }

  fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
  }

  fun verifyFileSha256(file: File, expectedHex: String): Boolean {
    val cleanExpected = expectedHex.trim()
    if (!sha256HexRegex.matches(cleanExpected)) return false
    if (!file.exists() || !file.isFile) return false
    val md = MessageDigest.getInstance("SHA-256")
    val buf = ByteArray(16 * 1024)
    file.inputStream().use { input ->
      while (true) {
        val read = input.read(buf)
        if (read <= 0) break
        md.update(buf, 0, read)
      }
    }
    val actual = md.digest().joinToString("") { "%02x".format(it) }
    return actual.equals(cleanExpected, ignoreCase = true)
  }

  fun getLocalVersion(context: Context): Pair<Int, String> {
    val info = runCatching {
      context.packageManager.getPackageInfo(context.packageName, 0)
    }.getOrNull()
    val code = if (info == null) {
      1
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      info.longVersionCode.toInt()
    } else {
      @Suppress("DEPRECATION")
      info.versionCode
    }
    val name = info?.versionName.orEmpty().ifBlank { "1.0.0" }
    return code to name
  }

  fun checkAppUpdate(context: Context, sourceInput: String): Result<UpdateCheckOutcome> {
    val candidates = buildCandidateUrls(sourceInput, "update.json")
    if (candidates.isEmpty()) {
      return Result.failure(IllegalArgumentException("更新源地址必须是 https:// 开头或 github:用户名/仓库名"))
    }
    val (localCode, localName) = getLocalVersion(context)
    var lastError: Throwable? = null

    for (url in candidates) {
      val fetched = fetchText(url)
      if (fetched.isFailure) {
        lastError = fetched.exceptionOrNull()
        continue
      }
      val parsed = parseManifest(fetched.getOrThrow())
      if (parsed.isSuccess) {
        val manifest = parsed.getOrThrow()
        return Result.success(
          UpdateCheckOutcome(
            manifest = manifest,
            resolvedSourceUrl = url,
            hasNewerApk = isUpdateAvailable(localCode, manifest.versionCode),
            localVersionCode = localCode,
            localVersionName = localName
          )
        )
      } else {
        lastError = parsed.exceptionOrNull()
      }
    }
    return Result.failure(lastError ?: IllegalStateException("所有更新源均无法连接，请检查网络或更新源地址"))
  }

  fun fetchRemoteAdRules(sourceInput: String): Result<RuleSyncOutcome> {
    val candidates = buildCandidateUrls(sourceInput, "ad_rules.json")
    if (candidates.isEmpty()) {
      return Result.failure(IllegalArgumentException("更新源地址无效，请检查设置"))
    }
    var lastError: Throwable? = null
    for (url in candidates) {
      val fetched = fetchText(url)
      if (fetched.isFailure) {
        lastError = fetched.exceptionOrNull()
        continue
      }
      val parsed = parseRemoteRules(fetched.getOrThrow())
      if (parsed.isSuccess) {
        return Result.success(
          RuleSyncOutcome(
            payload = parsed.getOrThrow(),
            resolvedSourceUrl = url
          )
        )
      } else {
        lastError = parsed.exceptionOrNull()
      }
    }
    return Result.failure(lastError ?: IllegalStateException("无法获取云端跳广告规则，请检查网络或更新源"))
  }

  fun downloadAndVerifyApk(
    context: Context,
    manifest: RemoteUpdateManifest,
    sourceBaseUrl: String,
    onProgress: (Float) -> Unit
  ): Result<File> {
    val expectedSha = manifest.apkSha256.trim()
    if (!sha256HexRegex.matches(expectedSha)) {
      return Result.failure(IllegalStateException("云端更新清单缺少合法的 SHA-256 安全校验码，出于安全原因拒绝下载"))
    }
    val urls = buildApkDownloadUrls(manifest, sourceBaseUrl)
    if (urls.isEmpty()) {
      return Result.failure(IllegalStateException("更新清单未提供有效的 HTTPS 下载地址"))
    }

    val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
    val targetFile = File(updatesDir, "xiwang-v${manifest.versionCode}.apk")
    // 若本地已下好且校验码完全匹配，直接复用免重复下载
    if (targetFile.exists() && verifyFileSha256(targetFile, expectedSha)) {
      onProgress(1f)
      return Result.success(targetFile)
    }

    val tempFile = File(updatesDir, "xiwang-download.tmp")
    var lastError: Throwable? = null

    for (url in urls) {
      onProgress(0f)
      val dl = downloadToFile(url, tempFile, manifest.apkSizeBytes, onProgress)
      if (dl.isFailure) {
        lastError = dl.exceptionOrNull()
        tempFile.delete()
        continue
      }
      if (!verifyFileSha256(tempFile, expectedSha)) {
        tempFile.delete()
        lastError = SecurityException("安装包 SHA-256 校验不匹配（可能被劫持或下载损坏），已自动丢弃")
        continue
      }
      if (targetFile.exists()) targetFile.delete()
      if (!tempFile.renameTo(targetFile)) {
        tempFile.copyTo(targetFile, overwrite = true)
        tempFile.delete()
      }
      onProgress(1f)
      return Result.success(targetFile)
    }
    return Result.failure(lastError ?: IllegalStateException("所有下载地址均失败，请稍后重试"))
  }

  fun launchApkInstaller(context: Context, apkFile: File): ApkInstallOutcome {
    if (!apkFile.exists()) {
      return ApkInstallOutcome.Failed("安装包文件不存在，请重新下载")
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
      val permIntent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}")
      ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      runCatching { context.startActivity(permIntent) }
      return ApkInstallOutcome.NeedInstallPermission
    }
    return runCatching {
      val contentUri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        apkFile
      )
      val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(contentUri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      context.startActivity(installIntent)
      ApkInstallOutcome.LaunchedInstaller
    }.getOrElse { e ->
      ApkInstallOutcome.Failed("拉起系统安装器失败：${e.localizedMessage ?: "未知错误"}")
    }
  }

  private fun fetchText(urlString: String): Result<String> = runCatching {
    require(isValidHttpsUrl(urlString)) { "仅支持 HTTPS 链接" }
    val conn = openConnectionWithRedirect(urlString)
    try {
      val code = conn.responseCode
      if (code !in 200..299) error("HTTP $code")
      conn.inputStream.use { input ->
        val bytes = input.readNBytesCompat(MAX_JSON_BYTES)
        String(bytes, Charsets.UTF_8)
      }
    } finally {
      conn.disconnect()
    }
  }

  private fun downloadToFile(
    urlString: String,
    dest: File,
    expectedBytes: Long,
    onProgress: (Float) -> Unit
  ): Result<Unit> = runCatching {
    require(isValidHttpsUrl(urlString)) { "仅支持 HTTPS 下载地址" }
    val conn = openConnectionWithRedirect(urlString)
    try {
      val code = conn.responseCode
      if (code !in 200..299) error("HTTP $code")
      val total = conn.contentLengthLong.takeIf { it > 0L } ?: expectedBytes
      var downloaded = 0L
      val buffer = ByteArray(16 * 1024)
      var lastEmitPercent = -1

      conn.inputStream.use { input ->
        FileOutputStream(dest).use { out ->
          while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            downloaded += read
            if (downloaded > MAX_APK_BYTES) error("安装包体积超出安全限制")
            out.write(buffer, 0, read)
            if (total > 0L) {
              val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 99)
              if (pct != lastEmitPercent) {
                lastEmitPercent = pct
                onProgress(pct / 100f)
              }
            }
          }
          out.flush()
        }
      }
      require(downloaded > 50_000L) { "下载文件过小，可能不是有效 APK" }
    } finally {
      conn.disconnect()
    }
  }

  private fun openConnectionWithRedirect(initialUrl: String): HttpURLConnection {
    var currentUrl = initialUrl
    repeat(4) {
      require(isValidHttpsUrl(currentUrl)) { "拒绝跳转到非 HTTPS 链接" }
      val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
        connectTimeout = CONNECT_TIMEOUT_MS
        readTimeout = READ_TIMEOUT_MS
        instanceFollowRedirects = false
        setRequestProperty("User-Agent", "XiwangCampusHub-Updater/1.3")
        setRequestProperty("Cache-Control", "no-cache")
      }
      val status = conn.responseCode
      if (status in listOf(301, 302, 303, 307, 308)) {
        val loc = conn.getHeaderField("Location").orEmpty()
        conn.disconnect()
        require(loc.isNotBlank()) { "重定向缺少目标地址" }
        currentUrl = URL(URL(currentUrl), loc).toString()
      } else {
        return conn
      }
    }
    error("重定向次数过多")
  }

  private fun java.io.InputStream.readNBytesCompat(maxBytes: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    var total = 0
    while (true) {
      val n = read(buf)
      if (n <= 0) break
      total += n
      if (total > maxBytes) error("响应内容过大")
      out.write(buf, 0, n)
    }
    return out.toByteArray()
  }
}
