param(
  [string]$RepoName = "XiwangCampusHub",
  [ValidateSet("public", "private")]
  [string]$Visibility = "public"
)

$ErrorActionPreference = "Stop"
Push-Location $PSScriptRoot
try {
  $ghUser = (& gh api user --jq ".login").Trim()
  if (-not $ghUser) { throw "未检测到已登录的 GitHub CLI，请先运行 gh auth login" }
  $fullRepo = "$ghUser/$RepoName"
  Write-Host "准备初始化远程自动更新仓库：$fullRepo ($Visibility)"

  if (-not (Test-Path ".git")) {
    & git init -b main
  }

  # 确保签名密钥绝不进入 Git 提交历史
  $ignoreText = if (Test-Path ".gitignore") { Get-Content -Raw ".gitignore" } else { "" }
  foreach ($line in @("*.jks", "keystore.properties", "local.properties", "*.apk")) {
    if ($ignoreText -notmatch [regex]::Escape($line)) {
      Add-Content ".gitignore" $line
    }
  }

  & gh repo view $fullRepo *> $null
  if ($LASTEXITCODE -ne 0) {
    & gh repo create $fullRepo "--$Visibility" --description "西南交通大学希望学院专属零广告校园聚合工具与远程更新源"
    if ($LASTEXITCODE -ne 0) { throw "创建 GitHub 仓库失败" }
    Start-Sleep -Seconds 2
  }

  # 上传本机签名证书到 GitHub Encrypted Secrets（保证云端签出的包与本机完全同签名可覆盖升级）
  $jksPath = Join-Path $PSScriptRoot "xiwang-release.jks"
  $propsPath = Join-Path $PSScriptRoot "keystore.properties"
  if (-not (Test-Path $jksPath) -or -not (Test-Path $propsPath)) {
    throw "未找到 xiwang-release.jks 或 keystore.properties"
  }
  $props = @{}
  Get-Content $propsPath | ForEach-Object {
    if ($_ -match '^([^=]+)=(.*)$') { $props[$Matches[1].Trim()] = $Matches[2].Trim() }
  }
  $jksB64 = [Convert]::ToBase64String([System.IO.File]::ReadAllBytes($jksPath))
  $jksB64 | & gh secret set ANDROID_KEYSTORE_BASE64 --repo $fullRepo; if ($LASTEXITCODE -ne 0) { throw "写入 ANDROID_KEYSTORE_BASE64 失败" }
  $props["storePassword"] | & gh secret set ANDROID_KEYSTORE_PASSWORD --repo $fullRepo; if ($LASTEXITCODE -ne 0) { throw "写入 ANDROID_KEYSTORE_PASSWORD 失败" }
  $props["keyAlias"] | & gh secret set ANDROID_KEY_ALIAS --repo $fullRepo; if ($LASTEXITCODE -ne 0) { throw "写入 ANDROID_KEY_ALIAS 失败" }
  $props["keyPassword"] | & gh secret set ANDROID_KEY_PASSWORD --repo $fullRepo; if ($LASTEXITCODE -ne 0) { throw "写入 ANDROID_KEY_PASSWORD 失败" }
  Write-Host "已加密写入 4 项签名 Secrets 至 $fullRepo"

  $remoteUrl = "https://github.com/$fullRepo.git"
  $hasOrigin = (& git remote) -contains "origin"
  if ($hasOrigin) { & git remote set-url origin $remoteUrl } else { & git remote add origin $remoteUrl }

  & git add -A
  if (& git status --porcelain) {
    & git commit -m "feat: init XiwangCampusHub v1.3.0 with remote updater"
  }
  & git push -u origin main
  if ($LASTEXITCODE -ne 0) { throw "git push 失败（如果提示缺少 workflow 权限，请运行 gh auth refresh -s workflow 后重试）" }

  # 开启 GitHub Pages（使用 GitHub Actions 部署 update/ 目录）
  & gh api -X POST "repos/$fullRepo/pages" -f build_type=workflow *> $null
  if ($LASTEXITCODE -ne 0) {
    Write-Host "GitHub Pages 已开启或稍后由首次 workflow 自动启用"
  }

  Start-Sleep -Seconds 2
  # 触发首次云端发版流水线
  & gh workflow run release.yml --repo $fullRepo -f changelog="首版上线：远程规则热更新 + 原地升级支持"
  if ($LASTEXITCODE -ne 0) {
    Write-Host "提示：请稍等几秒 GitHub 识别 workflow 后在仓库 Actions 页手动点一次 Run workflow"
  }
  Write-Host "=========================================="
  Write-Host "全部配置完成！云端自动构建已触发："
  Write-Host "仓库地址  : https://github.com/$fullRepo"
  Write-Host "下载页    : https://$ghUser.github.io/$RepoName/"
  Write-Host "App 更新源: github:$fullRepo"
  Write-Host "=========================================="
} finally {
  Pop-Location
}
