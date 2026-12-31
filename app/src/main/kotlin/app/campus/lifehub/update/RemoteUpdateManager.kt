package app.campus.lifehub.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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

data class UpdateSourceHit(
  val sourceUrl: String,
  val versionCode: Int,
  val versionName: String,
  val latencyMs: Long = 0L
)

data class RuleSourceHit(
  val sourceUrl: String,
  val rulesVersion: Int,
  val latencyMs: Long = 0L
)

data class UpdateCheckOutcome(
  val manifest: RemoteUpdateManifest,
  val resolvedSourceUrl: String,
  val hasNewerApk: Boolean,
  val localVersionCode: Int,
  val localVersionName: String,
  val matchedSources: List<UpdateSourceHit> = emptyList(),
  val failedSourceCount: Int = 0,
  val isSdkCompatible: Boolean = true
)

data class RuleSyncOutcome(
  val payload: RemoteAdRulesPayload,
  val resolvedSourceUrl: String,
  val matchedSources: List<RuleSourceHit> = emptyList(),
  val failedSourceCount: Int = 0
)

sealed interface ApkInstallOutcome {
  data object LaunchedInstaller : ApkInstallOutcome
  data object NeedInstallPermission : ApkInstallOutcome
  data class Failed(val message: String) : ApkInstallOutcome
}

/**
 * 希望校园远程更新与规则热更新引擎：
 * - 零第三方网络库（纯 JDK HttpURLConnection + ExecutorService），包体轻量；
 * - 严格 HTTPS 协议白名单，杜绝明文劫持与非 HTTPS 重定向；
 * - 多源并发探测并严格选取最高版本号（杜绝单一 CDN 旧缓存卡死更新）；
 * - 同版本优先非代理直连 / 国内稳定源；
 * - APK 安装前强制 SHA-256 完整性校验，防篡改。
 */
object RemoteUpdateManager {

  const val DEFAULT_UPDATE_SOURCE = "github:zc373/XiwangCampusHub"
  const val PROBE_TIMEOUT_MS = 6_000L

  private const val PROBE_CONNECT_TIMEOUT_MS = 4_000
  private const val PROBE_READ_TIMEOUT_MS = 5_000
  private const val DOWNLOAD_CONNECT_TIMEOUT_MS = 10_000
  private const val DOWNLOAD_READ_TIMEOUT_MS = 25_000
  private const val MAX_PROBE_THREADS = 6
  private const val MAX_JSON_BYTES = 512 * 1024
  private const val MAX_APK_BYTES = 40L * 1024 * 1024
  private const val MIN_APK_BYTES = 50_000L

  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
  }

  private val githubShorthandRegex = Regex("""^github:([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$""")
  private val sha256HexRegex = Regex("""^[0-9a-fA-F]{64}$""")
  private val probeThreadCounter = AtomicInteger(1)

  private data class ProbeCandidateHit<T>(
    val sourceUrl: String,
    val candidateIndex: Int,
    val value: T,
    val latencyMs: Long
  )

  private sealed interface SingleProbeResult<out T> {
    data class Success<T>(val hit: ProbeCandidateHit<T>) : SingleProbeResult<T>
    data class Failure(val sourceUrl: String, val error: Throwable) : SingleProbeResult<Nothing>
  }

  private data class MultiProbeAggregate<T>(
    val hits: List<ProbeCandidateHit<T>>,
    val failedCount: Int,
    val lastError: Throwable?
  )

  fun isValidHttpsUrl(raw: String): Boolean {
    val clean = raw.trim()
    if (!clean.startsWith("https://", ignoreCase = true)) return false
    if (clean.length <= 10 || clean.any { it.isWhitespace() || it.isISOControl() }) return false
    return runCatching {
      val uri = URI(clean)
      uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
    }.getOrDefault(false)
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
   * 根据用户填写的更新源生成 HTTPS 候选地址列表：
   * - 支持 `github:owner/repo` 简写：自动展开为 jsDelivr 国内加速 + GitHub Pages + GitHub Raw；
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
   * 同版本号时的源优先级（值越小越优先）：
   * - 自定义非代理直连 HTTPS 源（如 Cloudflare Pages / Gitee / 自建域名）：0
   * - GitHub Pages 官方直连（`*.github.io`，推送秒更且无 CDN 旧缓存）：1
   * - 国内高速 CDN（`fastly.jsdelivr.net` / `cdn.jsdelivr.net`）：2 / 3
   * - GitHub Raw 直连（`raw.githubusercontent.com`）：4
   * - 第三方反代 / 代理镜像（如 `gh-proxy.com`）：10
   */
  internal fun sourcePriorityRank(url: String): Int {
    val lower = url.trim().lowercase()
    val host = runCatching { URI(lower).host.orEmpty() }.getOrDefault("")
    val isProxy = host.contains("gh-proxy") ||
      host.contains("ghproxy") ||
      lower.contains("/https://") ||
      lower.contains("/http://")
    if (isProxy) return 10
    return when {
      host.endsWith(".github.io") -> 1
      host == "fastly.jsdelivr.net" -> 2
      host == "cdn.jsdelivr.net" -> 3
      host == "raw.githubusercontent.com" -> 4
      else -> 0
    }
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
    return checkAppUpdateFromCandidates(
      candidates = candidates,
      localVersionCode = localCode,
      localVersionName = localName,
      currentAndroidSdk = Build.VERSION.SDK_INT,
      timeoutMs = PROBE_TIMEOUT_MS,
      fetcher = { url -> fetchText(url, PROBE_CONNECT_TIMEOUT_MS, PROBE_READ_TIMEOUT_MS) }
    )
  }

  internal fun checkAppUpdateFromCandidates(
    candidates: List<String>,
    localVersionCode: Int,
    localVersionName: String,
    currentAndroidSdk: Int = Build.VERSION.SDK_INT,
    timeoutMs: Long = PROBE_TIMEOUT_MS,
    fetcher: (String) -> Result<String>
  ): Result<UpdateCheckOutcome> {
    if (candidates.isEmpty()) {
      return Result.failure(IllegalArgumentException("更新源地址必须是 https:// 开头或 github:用户名/仓库名"))
    }
    val aggregate = probeCandidatesConcurrently(
      candidates = candidates,
      timeoutMs = timeoutMs,
      fetcher = fetcher,
      parser = ::parseManifest
    )
    if (aggregate.hits.isEmpty()) {
      return Result.failure(
        aggregate.lastError ?: IllegalStateException("所有更新源均无法连接，请检查网络或更新源地址")
      )
    }
    val ranked = aggregate.hits.sortedWith(
      compareByDescending<ProbeCandidateHit<RemoteUpdateManifest>> { it.value.versionCode }
        .thenBy { sourcePriorityRank(it.sourceUrl) }
        .thenBy { it.latencyMs }
        .thenBy { it.candidateIndex }
    )
    val best = ranked.first()
    val sdkCompatible = currentAndroidSdk <= 0 || currentAndroidSdk >= best.value.minAndroidSdk
    val matchedSources = ranked.map {
      UpdateSourceHit(
        sourceUrl = it.sourceUrl,
        versionCode = it.value.versionCode,
        versionName = it.value.versionName,
        latencyMs = it.latencyMs
      )
    }
    return Result.success(
      UpdateCheckOutcome(
        manifest = best.value,
        resolvedSourceUrl = best.sourceUrl,
        hasNewerApk = isUpdateAvailable(localVersionCode, best.value.versionCode) && sdkCompatible,
        localVersionCode = localVersionCode,
        localVersionName = localVersionName,
        matchedSources = matchedSources,
        failedSourceCount = aggregate.failedCount,
        isSdkCompatible = sdkCompatible
      )
    )
  }

  fun fetchRemoteAdRules(sourceInput: String): Result<RuleSyncOutcome> {
    val candidates = buildCandidateUrls(sourceInput, "ad_rules.json")
    if (candidates.isEmpty()) {
      return Result.failure(IllegalArgumentException("更新源地址无效，请检查设置"))
    }
    return fetchRemoteAdRulesFromCandidates(
      candidates = candidates,
      timeoutMs = PROBE_TIMEOUT_MS,
      fetcher = { url -> fetchText(url, PROBE_CONNECT_TIMEOUT_MS, PROBE_READ_TIMEOUT_MS) }
    )
  }

  internal fun fetchRemoteAdRulesFromCandidates(
    candidates: List<String>,
    timeoutMs: Long = PROBE_TIMEOUT_MS,
    fetcher: (String) -> Result<String>
  ): Result<RuleSyncOutcome> {
    if (candidates.isEmpty()) {
      return Result.failure(IllegalArgumentException("更新源地址无效，请检查设置"))
    }
    val aggregate = probeCandidatesConcurrently(
      candidates = candidates,
      timeoutMs = timeoutMs,
      fetcher = fetcher,
      parser = ::parseRemoteRules
    )
    if (aggregate.hits.isEmpty()) {
      return Result.failure(
        aggregate.lastError ?: IllegalStateException("无法获取云端跳广告规则，请检查网络或更新源")
      )
    }
    val ranked = aggregate.hits.sortedWith(
      compareByDescending<ProbeCandidateHit<RemoteAdRulesPayload>> { it.value.rulesVersion }
        .thenBy { sourcePriorityRank(it.sourceUrl) }
        .thenBy { it.latencyMs }
        .thenBy { it.candidateIndex }
    )
    val best = ranked.first()
    val matchedSources = ranked.map {
      RuleSourceHit(
        sourceUrl = it.sourceUrl,
        rulesVersion = it.value.rulesVersion,
        latencyMs = it.latencyMs
      )
    }
    return Result.success(
      RuleSyncOutcome(
        payload = best.value,
        resolvedSourceUrl = best.sourceUrl,
        matchedSources = matchedSources,
        failedSourceCount = aggregate.failedCount
      )
    )
  }

  private fun <T> probeCandidatesConcurrently(
    candidates: List<String>,
    timeoutMs: Long,
    fetcher: (String) -> Result<String>,
    parser: (String) -> Result<T>
  ): MultiProbeAggregate<T> {
    val distinctCandidates = candidates.distinct()
    val poolSize = distinctCandidates.size.coerceIn(1, MAX_PROBE_THREADS)
    val executor = Executors.newFixedThreadPool(
      poolSize,
      ThreadFactory { runnable ->
        Thread(runnable, "xiwang-update-probe-${probeThreadCounter.getAndIncrement()}").apply {
          isDaemon = true
        }
      }
    )
    val completion = ExecutorCompletionService<SingleProbeResult<T>>(executor)
    val submitted = ArrayList<Future<SingleProbeResult<T>>>(distinctCandidates.size)
    val hits = ArrayList<ProbeCandidateHit<T>>()
    var failedCount = 0
    var lastError: Throwable? = null
    val effectiveTimeoutMs = timeoutMs.coerceAtLeast(100L)
    val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(effectiveTimeoutMs)

    try {
      distinctCandidates.forEachIndexed { index, url ->
        submitted += completion.submit(Callable {
          val started = System.nanoTime()
          val fetched = runCatching { fetcher(url) }.getOrElse { Result.failure(it) }
          if (fetched.isFailure) {
            return@Callable SingleProbeResult.Failure(
              url,
              fetched.exceptionOrNull() ?: IllegalStateException("请求失败")
            )
          }
          val parsed = runCatching { parser(fetched.getOrThrow()) }.getOrElse { Result.failure(it) }
          if (parsed.isFailure) {
            return@Callable SingleProbeResult.Failure(
              url,
              parsed.exceptionOrNull() ?: IllegalStateException("解析失败")
            )
          }
          val latencyMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(0L)
          SingleProbeResult.Success(
            ProbeCandidateHit(
              sourceUrl = url,
              candidateIndex = index,
              value = parsed.getOrThrow(),
              latencyMs = latencyMs
            )
          )
        })
      }

      var received = 0
      while (received < submitted.size) {
        val remainingNanos = deadlineNanos - System.nanoTime()
        if (remainingNanos <= 0L) {
          break
        }
        val completedFuture = try {
          completion.poll(remainingNanos, TimeUnit.NANOSECONDS)
        } catch (_: InterruptedException) {
          Thread.currentThread().interrupt()
          lastError = IllegalStateException("检查更新已取消")
          break
        }
        if (completedFuture == null) {
          break
        }
        received++
        try {
          when (val result = completedFuture.get()) {
            is SingleProbeResult.Success -> hits.add(result.hit)
            is SingleProbeResult.Failure -> {
              failedCount++
              lastError = result.error
            }
          }
        } catch (e: ExecutionException) {
          failedCount++
          lastError = e.cause ?: e
        } catch (e: Throwable) {
          failedCount++
          lastError = e
        }
      }

      val timedOutCount = submitted.size - received
      if (timedOutCount > 0) {
        failedCount += timedOutCount
        if (lastError == null) {
          lastError = IllegalStateException("部分更新源响应超时（>${effectiveTimeoutMs / 1000}s）")
        }
      }
    } finally {
      submitted.forEach { it.cancel(true) }
      executor.shutdownNow()
    }

    return MultiProbeAggregate(
      hits = hits,
      failedCount = failedCount,
      lastError = lastError
    )
  }

  fun downloadAndVerifyApk(
    context: Context,
    manifest: RemoteUpdateManifest,
    sourceBaseUrl: String,
    onProgress: (Float) -> Unit
  ): Result<File> {
    if (Build.VERSION.SDK_INT > 0 && manifest.minAndroidSdk > Build.VERSION.SDK_INT) {
      return Result.failure(
        IllegalStateException("该新版要求 Android API ${manifest.minAndroidSdk}+，当前系统版本暂不支持")
      )
    }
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
    cleanupStaleUpdateFiles(updatesDir, keepFileName = targetFile.name)

    // 若本地已下好且校验码完全匹配，直接复用免重复下载
    if (targetFile.exists() && verifyFileSha256(targetFile, expectedSha)) {
      onProgress(1f)
      return Result.success(targetFile)
    }

    val tempFile = File(updatesDir, "xiwang-v${manifest.versionCode}-${System.nanoTime()}.tmp")
    var lastError: Throwable? = null

    try {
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
    } finally {
      if (tempFile.exists()) tempFile.delete()
    }
  }

  private fun cleanupStaleUpdateFiles(updatesDir: File, keepFileName: String) {
    updatesDir.listFiles()?.forEach { file ->
      if (file.name != keepFileName && (file.name.endsWith(".apk") || file.name.endsWith(".tmp"))) {
        runCatching { file.delete() }
      }
    }
  }

  @JvmOverloads
  fun launchApkInstaller(
    context: Context,
    apkFile: File,
    expectedSha256: String? = null
  ): ApkInstallOutcome {
    if (!apkFile.exists() || !apkFile.isFile || apkFile.length() < MIN_APK_BYTES) {
      return ApkInstallOutcome.Failed("安装包文件不存在或已损坏，请重新下载")
    }
    if (!expectedSha256.isNullOrBlank() && !verifyFileSha256(apkFile, expectedSha256)) {
      return ApkInstallOutcome.Failed("安装包安装前 SHA-256 二次校验未通过，请重新下载")
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
      val permIntent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}")
      ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      return runCatching {
        context.startActivity(permIntent)
        ApkInstallOutcome.NeedInstallPermission
      }.getOrElse { e ->
        ApkInstallOutcome.Failed(
          "无法打开「安装未知应用」权限页面，请手动在系统设置中授权：${e.localizedMessage ?: "系统拒绝跳转"}"
        )
      }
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

  private fun fetchText(
    urlString: String,
    connectTimeoutMs: Int = PROBE_CONNECT_TIMEOUT_MS,
    readTimeoutMs: Int = PROBE_READ_TIMEOUT_MS
  ): Result<String> = runCatching {
    require(isValidHttpsUrl(urlString)) { "仅支持 HTTPS 链接" }
    val conn = openConnectionWithRedirect(urlString, connectTimeoutMs, readTimeoutMs)
    try {
      val code = conn.responseCode
      if (code !in 200..299) error("HTTP $code")
      val contentLength = conn.contentLengthLong
      if (contentLength > MAX_JSON_BYTES) error("响应内容过大")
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
    val conn = openConnectionWithRedirect(urlString, DOWNLOAD_CONNECT_TIMEOUT_MS, DOWNLOAD_READ_TIMEOUT_MS)
    try {
      val code = conn.responseCode
      if (code !in 200..299) error("HTTP $code")
      val serverLength = conn.contentLengthLong
      if (serverLength > MAX_APK_BYTES) error("安装包体积超出安全限制")
      val total = serverLength.takeIf { it > 0L } ?: expectedBytes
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
      require(downloaded >= MIN_APK_BYTES) { "下载文件过小，可能不是有效 APK" }
    } finally {
      conn.disconnect()
    }
  }

  private fun openConnectionWithRedirect(
    initialUrl: String,
    connectTimeoutMs: Int,
    readTimeoutMs: Int
  ): HttpURLConnection {
    var currentUrl = initialUrl
    val visited = HashSet<String>()
    repeat(4) {
      require(isValidHttpsUrl(currentUrl)) { "拒绝跳转到非 HTTPS 链接" }
      require(visited.add(currentUrl)) { "检测到循环重定向" }
      val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
        connectTimeout = connectTimeoutMs
        readTimeout = readTimeoutMs
        instanceFollowRedirects = false
        useCaches = false
        setRequestProperty("User-Agent", "XiwangCampusHub-Updater/1.4")
        setRequestProperty("Cache-Control", "no-cache, no-store")
        setRequestProperty("Pragma", "no-cache")
      }
      val status = try {
        conn.responseCode
      } catch (e: Throwable) {
        conn.disconnect()
        throw e
      }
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

  private fun InputStream.readNBytesCompat(maxBytes: Int): ByteArray {
    val out = ByteArrayOutputStream()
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
