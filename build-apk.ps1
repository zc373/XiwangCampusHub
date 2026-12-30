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

Push-Location $linkPath
try {
  & gradle.bat testDebugUnitTest lintDebug assembleRelease --no-daemon --no-configuration-cache
  $apk = Join-Path $linkPath "app\build\outputs\apk\release\app-release.apk"
  $out = Join-Path $PSScriptRoot "希望校园-西交希望学院专属零广告版-v1.3.0.apk"
  Copy-Item -Force $apk $out
  Write-Host "BUILD_OK: $out"
} finally {
  Pop-Location
}
