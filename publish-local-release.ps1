param(
  [string]$GithubRepo = "zc373/XiwangCampusHub",
  [string[]]$Changelog = @(
    "新增远程更新中心：支持跳广告规则免重装热更新",
    "支持应用内 SHA-256 安全校验原地覆盖升级（收藏设备不丢失）",
    "支持多源国内 CDN 自动加速与自由切换 Cloudflare/Gitee 更新源"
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
  $manifest = [ordered]@{
    versionCode   = $vCode
    versionName   = $vName
    releasedAt    = (Get-Date -Format "yyyy-MM-dd")
    changelog     = $Changelog
    apkUrl        = "https://github.com/$owner/$repo/releases/download/$tag/$apkFileName"
    mirrorApkUrls = @(
      "https://$owner.github.io/$repo/app-release.apk",
      "https://fastly.jsdelivr.net/gh/$owner/$repo@main/update/app-release.apk"
    )
    apkSha256     = $sha256
    apkSizeBytes  = $sizeBytes
    minAndroidSdk = 26
    rulesVersion  = $rulesVer
    rulesUrl      = "ad_rules.json"
  }
  $manifestJson = $manifest | ConvertTo-Json -Depth 4
  [System.IO.File]::WriteAllText((Join-Path $updateDir "update.json"), $manifestJson, [System.Text.UTF8Encoding]::new($false))

  Write-Host "=========================================="
  Write-Host "LOCAL RELEASE READY!"
  Write-Host "APK        : $outApkRoot"
  Write-Host "Update Dir : $updateDir (可直接整包上传至 Cloudflare Pages / Gitee / GitHub Pages)"
  Write-Host "Version    : $vName (code=$vCode)"
  Write-Host "SHA-256    : $sha256"
  Write-Host "=========================================="

  if ($PushGithubRelease) {
    $releaseApkCopy = Join-Path $env:TEMP $apkFileName
    Copy-Item -Force $rawApk $releaseApkCopy
    & gh release create $tag $releaseApkCopy --repo $GithubRepo --title "希望校园 $tag" --notes ($Changelog -join "`n- ") --latest
    Remove-Item -Force $releaseApkCopy -ErrorAction SilentlyContinue
  }
} finally {
  Pop-Location
}
