package app.campus.lifehub

import app.campus.lifehub.adblock.AdSkipRuleConfig
import app.campus.lifehub.update.RemoteUpdateManager
import app.campus.lifehub.update.RemoteUpdateManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
}
