package app.campus.lifehub

import app.campus.lifehub.adblock.AdSkipRuleConfig
import app.campus.lifehub.update.RemoteUpdateManager
import app.campus.lifehub.update.RemoteUpdateManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RemoteUpdateManagerTest {

  @Test
  fun githubShorthandExpandsToMultiMirrorHttpsCandidates() {
    val urls = RemoteUpdateManager.buildCandidateUrls("github:zc373/XiwangCampusHub", "update.json")
    assertEquals(4, urls.size)
    assertTrue(urls.all { it.startsWith("https://") })
    assertTrue(urls[0].contains("fastly.jsdelivr.net/gh/zc373/XiwangCampusHub@main/update/update.json"))
    assertTrue(urls[1].contains("zc373.github.io/XiwangCampusHub/update.json"))
    assertTrue(urls[3].contains("raw.githubusercontent.com/zc373/XiwangCampusHub/main/update/update.json"))
  }

  @Test
  fun customHttpsBaseAndFileUrlsResolveAndRejectCleartextHttp() {
    val fromDir = RemoteUpdateManager.buildCandidateUrls("https://xiwang.pages.dev/", "ad_rules.json")
    assertEquals(listOf("https://xiwang.pages.dev/ad_rules.json"), fromDir)

    val fromJson = RemoteUpdateManager.buildCandidateUrls("https://xiwang.pages.dev/update.json", "ad_rules.json")
    assertEquals(listOf("https://xiwang.pages.dev/ad_rules.json"), fromJson)

    val blockedHttp = RemoteUpdateManager.buildCandidateUrls("http://evil.example.com/", "update.json")
    assertTrue("必须拒绝明文 http:// 更新源", blockedHttp.isEmpty())
    assertFalse("必须拒绝含换行符的恶意 URL", RemoteUpdateManager.isValidHttpsUrl("https://evil.com/\r\nX-Inject: 1"))
  }

  @Test
  fun apkDownloadUrlsSupportRelativePathAndGithubProxyFallback() {
    val manifest = RemoteUpdateManifest(
      versionCode = 5,
      versionName = "1.4.0-xiwang",
      apkUrl = "https://github.com/zc373/XiwangCampusHub/releases/download/v1.4.0/app.apk",
      mirrorApkUrls = listOf("app-release.apk")
    )
    val urls = RemoteUpdateManager.buildApkDownloadUrls(manifest, "https://zc373.github.io/XiwangCampusHub/update.json")
    assertTrue(urls.contains("https://github.com/zc373/XiwangCampusHub/releases/download/v1.4.0/app.apk"))
    assertTrue(urls.contains("https://gh-proxy.com/https://github.com/zc373/XiwangCampusHub/releases/download/v1.4.0/app.apk"))
    assertTrue(urls.contains("https://zc373.github.io/XiwangCampusHub/app-release.apk"))
  }

  @Test
  fun parseManifestAndRemoteRulesValidateRequiredFields() {
    val manifestJson = """
      {
        "versionCode": 5,
        "versionName": "1.4.0-xiwang",
        "releasedAt": "2026-12-30",
        "changelog": ["修复广告规则"],
        "apkUrl": "https://example.com/a.apk",
        "apkSha256": "${"a".repeat(64)}",
        "rulesVersion": 2
      }
    """.trimIndent()
    val parsed = RemoteUpdateManager.parseManifest(manifestJson).getOrThrow()
    assertEquals(5, parsed.versionCode)
    assertTrue(RemoteUpdateManager.isUpdateAvailable(4, parsed.versionCode))
    assertFalse(RemoteUpdateManager.isUpdateAvailable(5, parsed.versionCode))

    val rulesJson = """
      {
        "rulesVersion": 3,
        "updatedAt": "2026-12-30",
        "skipKeywords": ["跳过本页"],
        "skipViewIds": ["iv_custom_close"]
      }
    """.trimIndent()
    val rules = RemoteUpdateManager.parseRemoteRules(rulesJson).getOrThrow()
    assertEquals(3, rules.rulesVersion)
    assertEquals(listOf("跳过本页"), rules.skipKeywords)
    assertEquals(listOf("iv_custom_close"), rules.skipViewIds)
  }

  @Test
  fun concurrentAppUpdatePicksHighestVersionAndPrefersDomesticOrDirectMirrorOnTie() {
    val fastly = "https://fastly.jsdelivr.net/gh/zc373/XiwangCampusHub@main/update/update.json"
    val cdn = "https://cdn.jsdelivr.net/gh/zc373/XiwangCampusHub@main/update/update.json"
    val raw = "https://raw.githubusercontent.com/zc373/XiwangCampusHub/main/update/update.json"
    val allStarted = CountDownLatch(3)

    val outcome = RemoteUpdateManager.checkAppUpdateFromCandidates(
      candidates = listOf(fastly, cdn, raw),
      localVersionCode = 4,
      localVersionName = "1.3.0-xiwang",
      timeoutMs = 3_000L
    ) { url ->
      allStarted.countDown()
      allStarted.await(1_000L, TimeUnit.MILLISECONDS)
      when (url) {
        fastly -> Result.success(manifestJson(versionCode = 4, versionName = "1.3.0-xiwang"))
        cdn -> {
          Thread.sleep(25)
          Result.success(manifestJson(versionCode = 5, versionName = "1.3.1-xiwang"))
        }
        raw -> Result.success(manifestJson(versionCode = 5, versionName = "1.3.1-xiwang"))
        else -> Result.failure(IllegalStateException("unknown url"))
      }
    }.getOrThrow()

    assertEquals("必须并行查询所有候选源", 0L, allStarted.count)
    assertEquals("即便 fastly 缓存了 v4，也必须选出最高版本 v5", 5, outcome.manifest.versionCode)
    assertEquals("1.3.1-xiwang", outcome.manifest.versionName)
    assertTrue(outcome.hasNewerApk)
    assertEquals("同为 v5 时优先国内可直连 CDN 而不是 GitHub Raw", cdn, outcome.resolvedSourceUrl)
    assertEquals("应汇总全部 3 个有效源命中记录", 3, outcome.matchedSources.size)
    assertEquals(0, outcome.failedSourceCount)
  }

  @Test
  fun concurrentAppUpdatePrefersDirectSourceOverProxyOnSameVersion() {
    val proxy = "https://gh-proxy.com/https://raw.githubusercontent.com/zc373/XiwangCampusHub/main/update/update.json"
    val pages = "https://zc373.github.io/XiwangCampusHub/update.json"

    val outcome = RemoteUpdateManager.checkAppUpdateFromCandidates(
      candidates = listOf(proxy, pages),
      localVersionCode = 5,
      localVersionName = "1.3.1-xiwang",
      timeoutMs = 2_000L
    ) { url ->
      when (url) {
        proxy -> Result.success(manifestJson(versionCode = 6, versionName = "1.4.0-xiwang"))
        pages -> {
          Thread.sleep(30)
          Result.success(manifestJson(versionCode = 6, versionName = "1.4.0-xiwang"))
        }
        else -> Result.failure(IllegalStateException("unexpected"))
      }
    }.getOrThrow()

    assertEquals(6, outcome.manifest.versionCode)
    assertEquals("同版本优先非代理直连源", pages, outcome.resolvedSourceUrl)
    assertEquals(2, outcome.matchedSources.size)
  }

  @Test
  fun concurrentAppUpdateIgnoresTimeoutBadJsonAndErrors() {
    val fastly = "https://fastly.jsdelivr.net/gh/zc373/XiwangCampusHub@main/update/update.json"
    val pages = "https://zc373.github.io/XiwangCampusHub/update.json"
    val cdn = "https://cdn.jsdelivr.net/gh/zc373/XiwangCampusHub@main/update/update.json"
    val raw = "https://raw.githubusercontent.com/zc373/XiwangCampusHub/main/update/update.json"

    val started = System.nanoTime()
    val outcome = RemoteUpdateManager.checkAppUpdateFromCandidates(
      candidates = listOf(fastly, pages, cdn, raw),
      localVersionCode = 4,
      localVersionName = "1.3.0-xiwang",
      timeoutMs = 600L
    ) { url ->
      when (url) {
        fastly -> Result.success("{broken json!!!")
        pages -> Result.success(manifestJson(versionCode = 5, versionName = "1.3.1-xiwang"))
        cdn -> Result.failure(IllegalStateException("HTTP 502"))
        raw -> {
          Thread.sleep(4_000L)
          Result.success(manifestJson(versionCode = 99, versionName = "9.9.9"))
        }
        else -> Result.failure(IllegalStateException("unexpected"))
      }
    }.getOrThrow()
    val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)

    assertEquals(5, outcome.manifest.versionCode)
    assertEquals(pages, outcome.resolvedSourceUrl)
    assertEquals(1, outcome.matchedSources.size)
    assertEquals(3, outcome.failedSourceCount)
    assertTrue("超时源不应拖慢整体响应超过预期窗口 (elapsed=${elapsedMs}ms)", elapsedMs < 2_500L)
  }

  @Test
  fun concurrentRemoteAdRulesPicksHighestRulesVersionAndToleratesFailures() {
    val fastly = "https://fastly.jsdelivr.net/gh/zc373/XiwangCampusHub@main/update/ad_rules.json"
    val pages = "https://zc373.github.io/XiwangCampusHub/ad_rules.json"
    val cdn = "https://cdn.jsdelivr.net/gh/zc373/XiwangCampusHub@main/update/ad_rules.json"
    val raw = "https://raw.githubusercontent.com/zc373/XiwangCampusHub/main/update/ad_rules.json"

    val synced = RemoteUpdateManager.fetchRemoteAdRulesFromCandidates(
      candidates = listOf(fastly, pages, cdn, raw),
      timeoutMs = 2_000L
    ) { url ->
      when (url) {
        fastly -> Result.success(rulesJson(rulesVersion = 2, keyword = "旧规则"))
        pages -> Result.success(rulesJson(rulesVersion = 4, keyword = "最新规则Pages"))
        cdn -> Result.success("not-valid-json")
        raw -> Result.success(rulesJson(rulesVersion = 4, keyword = "最新规则Raw"))
        else -> Result.failure(IllegalStateException("HTTP 500"))
      }
    }.getOrThrow()

    assertEquals(4, synced.payload.rulesVersion)
    assertEquals("同为 rulesVersion=4 时优先 GitHub Pages 直连", pages, synced.resolvedSourceUrl)
    assertEquals(listOf("最新规则Pages"), synced.payload.skipKeywords)
    assertEquals(3, synced.matchedSources.size)
    assertEquals(1, synced.failedSourceCount)
  }

  @Test
  fun concurrentUpdateReturnsFailureWhenAllSourcesFail() {
    val result = RemoteUpdateManager.checkAppUpdateFromCandidates(
      candidates = listOf(
        "https://fastly.jsdelivr.net/gh/zc373/XiwangCampusHub@main/update/update.json",
        "https://zc373.github.io/XiwangCampusHub/update.json"
      ),
      localVersionCode = 5,
      localVersionName = "1.3.1-xiwang",
      timeoutMs = 1_000L
    ) { Result.failure(IllegalStateException("网络不可达")) }

    assertTrue(result.isFailure)
  }

  @Test
  fun checkUpdateMarksIncompatibleWhenMinAndroidSdkExceedsCurrentDevice() {
    val pages = "https://zc373.github.io/XiwangCampusHub/update.json"
    val manifestRequiringApi31 = """
      {
        "versionCode": 9,
        "versionName": "2.0.0-xiwang",
        "releasedAt": "2026-12-30",
        "changelog": ["需要 Android 12+"],
        "apkUrl": "https://example.com/v9.apk",
        "apkSha256": "${"b".repeat(64)}",
        "apkSizeBytes": 2000000,
        "minAndroidSdk": 31
      }
    """.trimIndent()

    val incompatible = RemoteUpdateManager.checkAppUpdateFromCandidates(
      candidates = listOf(pages),
      localVersionCode = 5,
      localVersionName = "1.3.1-xiwang",
      currentAndroidSdk = 29,
      timeoutMs = 1_000L
    ) { Result.success(manifestRequiringApi31) }.getOrThrow()

    assertFalse("系统 API 低于 minAndroidSdk 时应标记不兼容", incompatible.isSdkCompatible)
    assertFalse("不兼容版本不应提示可原地升级", incompatible.hasNewerApk)

    val compatible = RemoteUpdateManager.checkAppUpdateFromCandidates(
      candidates = listOf(pages),
      localVersionCode = 5,
      localVersionName = "1.3.1-xiwang",
      currentAndroidSdk = 34,
      timeoutMs = 1_000L
    ) { Result.success(manifestRequiringApi31) }.getOrThrow()

    assertTrue("满足 minAndroidSdk 时应正常提示升级", compatible.isSdkCompatible)
    assertTrue(compatible.hasNewerApk)
  }

  @Test
  fun verifyFileSha256DetectsMatchAndTampering() {
    val tmp = File.createTempFile("xiwang-sha-test-", ".bin")
    try {
      val content = "xiwang-campus-hub-apk-payload".toByteArray()
      tmp.writeBytes(content)
      val expected = RemoteUpdateManager.sha256Hex(content)
      assertTrue(RemoteUpdateManager.verifyFileSha256(tmp, expected))
      assertTrue(RemoteUpdateManager.verifyFileSha256(tmp, expected.uppercase()))
      assertFalse("篡改后的哈希必须校验失败", RemoteUpdateManager.verifyFileSha256(tmp, "0".repeat(64)))
      assertFalse("非 64 位十六进制哈希必须拒绝", RemoteUpdateManager.verifyFileSha256(tmp, "not-a-sha256"))
    } finally {
      tmp.delete()
    }
  }

  @Test
  fun remoteRulesMergeWithoutOverwritingLocalCustomRules() {
    val config = AdSkipRuleConfig(
      customSkipKeywords = listOf("本地词A"),
      customSkipViewIds = listOf("local_id_1"),
      remoteSkipKeywords = listOf("云端词B", "本地词A"),
      remoteSkipViewIds = listOf("remote_id_2", "local_id_1")
    )
    assertEquals(listOf("本地词A", "云端词B"), config.mergedSkipKeywords())
    assertEquals(listOf("local_id_1", "remote_id_2"), config.mergedSkipViewIds())
  }

  private fun manifestJson(versionCode: Int, versionName: String): String = """
    {
      "versionCode": $versionCode,
      "versionName": "$versionName",
      "releasedAt": "2026-12-30",
      "changelog": ["测试版本 $versionName"],
      "apkUrl": "https://example.com/xiwang-v$versionCode.apk",
      "apkSha256": "${"a".repeat(64)}",
      "apkSizeBytes": 2000000,
      "rulesVersion": 2
    }
  """.trimIndent()

  private fun rulesJson(rulesVersion: Int, keyword: String): String = """
    {
      "rulesVersion": $rulesVersion,
      "updatedAt": "2026-12-30",
      "skipKeywords": ["$keyword"],
      "skipViewIds": ["iv_skip_$rulesVersion"]
    }
  """.trimIndent()
}
