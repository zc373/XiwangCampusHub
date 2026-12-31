param(
  [string]$GithubRepo = "zc373/XiwangCampusHub",
  [string[]]$Changelog = @(
    "全新三栏极简高质感前端重铸：直达 / 工具箱 / 护航与设置清晰分区，告别拥挤堆砌",
    "新增四大宿舍实用工具：洗衣洗澡倒计时提醒、整套设备室友一键共享码、快递取件码快存与生活省时统计看板",
    "重构多源并发取最高版本号更新引擎：彻底告别旧缓存卡死，支持安装前双重 SHA-256 安全校验原地升级",
    "无障碍跳广告引擎深度加固：新增服务假死检测三态提示、支付/验证码页面全局防误触与零节点泄漏"
  ),
  [switch]$PushGithubRelease
)

$ErrorActionPreference = "Stop"
$linkPath = "E:\DevTools\XiwangCampusHub_build"
if (-not (Test-Path $linkPath)) {
  cmd /c mklink /J "$linkPath" "$PSScriptRoot" | Out-Null
}

$env:JAVA_HOME = "E:\DevTools\jdk-21"
$env:ANDROID_HOME = "E:\DevTools\android-sdk"
$env:GRADLE_USER_HOME = "E:\DevTools\.gradle"
$env:PATH = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;E:\DevTools\gradle-9.1.0\bin;$env:PATH"

$proxyOpts = ""
$reg = Get-ItemProperty -Path "HKCU:\Software\Microsoft\Windows\CurrentVersion\Internet Settings" -ErrorAction SilentlyContinue
if ($reg -and $reg.ProxyEnable -eq 1 -and $reg.ProxyServer -match '^([^:]+):(\d+)$') {
  $proxyOpts = "-Dhttp.proxyHost=$($Matches[1]) -Dhttp.proxyPort=$($Matches[2]) -Dhttps.proxyHost=$($Matches[1]) -Dhttps.proxyPort=$($Matches[2])"
}
$env:GRADLE_OPTS = $proxyOpts

# 读取 gradle.properties 中的单一版本号
$propsText = Get-Content -Raw (Join-Path $PSScriptRoot "gradle.properties")
$vCode = if ($propsText -match 'lifehub\.versionCode=(\d+)') { [int]$Matches[1] } else { 1 }
$vName = if ($propsText -match 'lifehub\.versionName=([^\r\n]+)') { $Matches[1].Trim() } else { "1.0.0" }
$tag = "v$vName"

Push-Location $linkPath
try {
  & gradle.bat testDebugUnitTest lintDebug assembleRelease --no-daemon --no-configuration-cache
  if ($LASTEXITCODE -ne 0) {
    throw "Gradle 构建或测试失败（exit=$LASTEXITCODE）"
  }

  $rawApk = Join-Path $linkPath "app\build\outputs\apk\release\app-release.apk"
  $apkFileName = "XiwangCampus-$tag.apk"
  $updateDir = Join-Path $PSScriptRoot "update"
  New-Item -ItemType Directory -Force -Path $updateDir | Out-Null

  $outApkRoot = Join-Path $PSScriptRoot "希望校园-西交希望学院专属零广告版-$tag.apk"
  $outApkUpdate = Join-Path $updateDir "app-release.apk"
  Copy-Item -Force $rawApk $outApkRoot
  Copy-Item -Force $rawApk $outApkUpdate

  $sha256 = (Get-FileHash -Algorithm SHA256 $rawApk).Hash.ToLower()
  $sizeBytes = (Get-Item $rawApk).Length
  $rulesObj = Get-Content -Raw (Join-Path $updateDir "ad_rules.json") | ConvertFrom-Json
  $rulesVer = if ($rulesObj.rulesVersion) { [int]$rulesObj.rulesVersion } else { 1 }

  $owner = $GithubRepo.Split('/')[0]
  $repo = $GithubRepo.Split('/')[1]

  # 使用泛型 List 防止 PowerShell ConvertTo-Json 将单元素数组扁平化为字符串
  $changelogList = [System.Collections.Generic.List[string]]::new()
  foreach ($line in $Changelog) {
    if (-not [string]::IsNullOrWhiteSpace($line)) {
      $changelogList.Add($line.Trim())
    }
  }
  $mirrorList = [System.Collections.Generic.List[string]]::new()
  $mirrorList.Add("https://$owner.github.io/$repo/app-release.apk")
  $mirrorList.Add("https://fastly.jsdelivr.net/gh/$owner/$repo@$tag/update/app-release.apk")
  $mirrorList.Add("https://cdn.jsdelivr.net/gh/$owner/$repo@$tag/update/app-release.apk")

  $manifest = [ordered]@{
    versionCode   = $vCode
    versionName   = $vName
    releasedAt    = (Get-Date -Format "yyyy-MM-dd")
    changelog     = $changelogList
    apkUrl        = "https://github.com/$owner/$repo/releases/download/$tag/$apkFileName"
    mirrorApkUrls = $mirrorList
    apkSha256     = $sha256
    apkSizeBytes  = $sizeBytes
    minAndroidSdk = 26
    rulesVersion  = $rulesVer
    rulesUrl      = "ad_rules.json"
  }
  $manifestJson = ($manifest | ConvertTo-Json -Depth 4) + "`n"
  [System.IO.File]::WriteAllText((Join-Path $updateDir "update.json"), $manifestJson, [System.Text.UTF8Encoding]::new($false))

  Write-Host "=========================================="
  Write-Host "LOCAL RELEASE READY!"
  Write-Host "APK        : $outApkRoot"
  Write-Host "Update Dir : $updateDir (推送 update/ 到 main 将自动秒更 GitHub Pages)"
  Write-Host "Version    : $vName (code=$vCode)"
  Write-Host "SHA-256    : $sha256"
  Write-Host "=========================================="

  if ($PushGithubRelease) {
    $releaseApkCopy = Join-Path $env:TEMP $apkFileName
    Copy-Item -Force $rawApk $releaseApkCopy
    try {
      & gh release view $tag --repo $GithubRepo *> $null
      if ($LASTEXITCODE -eq 0) {
        & gh release upload $tag $releaseApkCopy --repo $GithubRepo --clobber
      } else {
        & gh release create $tag $releaseApkCopy --repo $GithubRepo --title "希望校园 $tag" --notes ("- " + ($changelogList -join "`n- ")) --latest
      }
    } finally {
      Remove-Item -Force $releaseApkCopy -ErrorAction SilentlyContinue
    }
  }
} finally {
  Pop-Location
}
