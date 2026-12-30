package app.campus.lifehub.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.campus.lifehub.adblock.AdSkipRuleConfig

data class UpdateUiState(
  val localVersionCode: Int = 1,
  val localVersionName: String = "1.3.0-xiwang",
  val checkingUpdate: Boolean = false,
  val syncingRules: Boolean = false,
  val downloadingApk: Boolean = false,
  val downloadProgress: Float = 0f,
  val latestCheck: UpdateCheckOutcome? = null,
  val readyApkPath: String? = null,
  val statusMessage: String = ""
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateCenterSheet(
  uiState: UpdateUiState,
  adSkipConfig: AdSkipRuleConfig,
  updateSourceUrl: String,
  allowNetworkUpdate: Boolean,
  autoCheckOnLaunch: Boolean,
  onCheckAppUpdate: () -> Unit,
  onSyncRemoteRules: () -> Unit,
  onDownloadAndInstall: () -> Unit,
  onSaveUpdateSource: (String) -> Unit,
  onToggleAllowNetwork: (Boolean) -> Unit,
  onToggleAutoCheck: (Boolean) -> Unit,
  onDismiss: () -> Unit
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var sourceDraft by remember(updateSourceUrl) { mutableStateOf(updateSourceUrl) }
  var showSourceEditor by remember { mutableStateOf(false) }

  val hasNewer = uiState.latestCheck?.hasNewerApk == true
  val manifest = uiState.latestCheck?.manifest

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      // 标题栏
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Box(
          modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = Icons.Rounded.CloudSync,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(23.dp)
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "远程更新与云端规则热更",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = "当前 App v${uiState.localVersionName} (build ${uiState.localVersionCode}) · 云端规则 v${adSkipConfig.remoteRuleVersion}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      if (uiState.statusMessage.isNotBlank()) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
          modifier = Modifier.fillMaxWidth()
        ) {
          Text(
            text = uiState.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
          )
        }
      }

      // 1. 跳广告规则热更新卡片（免重装 APK，秒生效）
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFF0D9488))
            Column(modifier = Modifier.weight(1f)) {
              Text("云端跳广告规则热更新（免重装）", fontWeight = FontWeight.Bold)
              Text(
                text = if (adSkipConfig.remoteRuleVersion > 0) {
                  "已同步 v${adSkipConfig.remoteRuleVersion}（${adSkipConfig.remoteSkipKeywords.size} 个云端词 · ${adSkipConfig.remoteSkipViewIds.size} 个控件 ID），不覆盖你本地自定义规则"
                } else {
                  "住理生活 / 798 改版出新广告时，拉一下云端规则 1 秒生效，不用重装 APK"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
          FilledTonalButton(
            onClick = onSyncRemoteRules,
            enabled = allowNetworkUpdate && !uiState.syncingRules,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
          ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (uiState.syncingRules) "正在拉取云端规则…" else "立即同步云端跳广告规则")
          }
        }
      }

      // 2. App 整包检查与原地升级卡片
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (hasNewer) {
          Color(0xFF0D9488).copy(alpha = 0.11f)
        } else {
          MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f)
        },
        border = if (hasNewer) BorderStroke(1.dp, Color(0xFF0D9488).copy(alpha = 0.4f)) else null,
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(
              imageVector = if (hasNewer) Icons.Rounded.CloudDownload else Icons.Rounded.CheckCircle,
              contentDescription = null,
              tint = if (hasNewer) Color(0xFF0D9488) else MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = if (hasNewer && manifest != null) {
                  "发现新版本 v${manifest.versionName}"
                } else {
                  "应用整包在线检查与原地升级"
                },
                fontWeight = FontWeight.Bold
              )
              Text(
                text = if (hasNewer && manifest != null) {
                  buildString {
                    if (manifest.releasedAt.isNotBlank()) append("发布于 ${manifest.releasedAt}")
                    if (manifest.apkSizeBytes > 0L) {
                      if (isNotEmpty()) append(" · ")
                      append("%.2f MB".format(manifest.apkSizeBytes / 1024f / 1024f))
                    }
                    append(" · 同签名原地覆盖不丢数据")
                  }
                } else {
                  "支持多源国内加速下载 + 强制 SHA-256 防篡改校验，升级后收藏设备全保留"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }

          if (hasNewer && manifest != null && manifest.changelog.isNotEmpty()) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
              modifier = Modifier.fillMaxWidth()
            ) {
              Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
              ) {
                Text("本次更新内容：", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                manifest.changelog.forEach { line ->
                  Text("• $line", style = MaterialTheme.typography.bodySmall)
                }
              }
            }
          }

          if (uiState.downloadingApk) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              LinearProgressIndicator(
                progress = { uiState.downloadProgress.coerceIn(0f, 1f) },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(8.dp)
                  .clip(RoundedCornerShape(999.dp))
              )
              Text(
                text = "正在安全下载并校验安装包… ${(uiState.downloadProgress * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            if (hasNewer) {
              Button(
                onClick = onDownloadAndInstall,
                enabled = allowNetworkUpdate && !uiState.downloadingApk,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp)
              ) {
                Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (uiState.readyApkPath != null) "立即安装升级" else "下载并原地升级")
              }
            }
            OutlinedButton(
              onClick = onCheckAppUpdate,
              enabled = allowNetworkUpdate && !uiState.checkingUpdate && !uiState.downloadingApk,
              modifier = if (hasNewer) Modifier else Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(14.dp)
            ) {
              Text(if (uiState.checkingUpdate) "检查中…" else if (hasNewer) "重查" else "检查新版本")
            }
          }
        }
      }

      // 3. 隐私与网络开关
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { onToggleAllowNetwork(!allowNetworkUpdate) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
              Text("允许联网远程更新", fontWeight = FontWeight.SemiBold)
              Text(
                "关闭后恢复彻底纯离线运行；开启时仅访问下方你信任的更新源，不上传任何隐私。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
            Switch(checked = allowNetworkUpdate, onCheckedChange = onToggleAllowNetwork)
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { if (allowNetworkUpdate) onToggleAutoCheck(!autoCheckOnLaunch) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("启动时自动静默检查更新", fontWeight = FontWeight.SemiBold)
              Text(
                "仅拉取极小 JSON 判断有没有新版与新规则，绝不自动消耗流量下载安装包。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
            Switch(
              checked = autoCheckOnLaunch && allowNetworkUpdate,
              enabled = allowNetworkUpdate,
              onCheckedChange = onToggleAutoCheck
            )
          }
        }
      }

      // 4. 更新源配置（支持 github:owner/repo 或任意 Cloudflare/Gitee HTTPS 网址）
      TextButton(onClick = { showSourceEditor = !showSourceEditor }) {
        Text(if (showSourceEditor) "收起更新源设置" else "配置远程更新源地址（当前：$updateSourceUrl）")
      }

      if (showSourceEditor) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = sourceDraft,
            onValueChange = { sourceDraft = it },
            label = { Text("更新源（github:用户名/仓库 或 https://...）") },
            placeholder = { Text(RemoteUpdateManager.DEFAULT_UPDATE_SOURCE) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          Text(
            text = "填 github:用户名/仓库 会自动轮询 jsDelivr 国内 CDN + GitHub Pages + GitHub Raw；也可以填你自己部署的 Cloudflare Pages / Gitee Pages 的 HTTPS 网址。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedButton(
              onClick = {
                sourceDraft = RemoteUpdateManager.DEFAULT_UPDATE_SOURCE
                onSaveUpdateSource(RemoteUpdateManager.DEFAULT_UPDATE_SOURCE)
              },
              modifier = Modifier.weight(1f)
            ) { Text("恢复默认源") }
            Button(
              onClick = { onSaveUpdateSource(sourceDraft.trim()) },
              enabled = sourceDraft.trim().isNotBlank(),
              modifier = Modifier.weight(1f)
            ) { Text("保存更新源") }
          }
        }
      }

      Spacer(Modifier.height(8.dp))
    }
  }
}
