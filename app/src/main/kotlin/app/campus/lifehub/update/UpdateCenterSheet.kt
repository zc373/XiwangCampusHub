package app.campus.lifehub.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.campus.lifehub.adblock.AdSkipRuleConfig
import app.campus.lifehub.ui.components.HubDivider
import app.campus.lifehub.ui.components.HubToggleRow
import app.campus.lifehub.ui.theme.LifeHubDesign

data class UpdateUiState(
  val localVersionCode: Int = 1,
  val localVersionName: String = "",
  val checkingUpdate: Boolean = false,
  val syncingRules: Boolean = false,
  val downloadingApk: Boolean = false,
  val downloadProgress: Float = 0f,
  val latestCheck: UpdateCheckOutcome? = null,
  val readyApkPath: String? = null,
  val readyApkSha256: String? = null,
  val statusMessage: String = ""
)

/**
 * 远程更新轻量化弹窗（核心入口已升格为 Tab 3「护航与设置」原生分区，本弹窗仅作为兼容快捷面板保留）。
 */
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
  val colors = LifeHubDesign.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var sourceDraft by remember(updateSourceUrl) { mutableStateOf(updateSourceUrl) }
  var showSourceEditor by remember { mutableStateOf(false) }

  val hasNewer = uiState.latestCheck?.hasNewerApk == true
  val manifest = uiState.latestCheck?.manifest

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = colors.card,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "远程更新与云端规则热更",
          style = MaterialTheme.typography.titleMedium,
          color = colors.textPrimary
        )
        Text(
          text = "当前 v${uiState.localVersionName.ifBlank { "未知" }} (build ${uiState.localVersionCode}) · 云端规则 v${adSkipConfig.remoteRuleVersion}",
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary
        )
      }

      if (uiState.statusMessage.isNotBlank()) {
        Text(
          text = uiState.statusMessage,
          style = MaterialTheme.typography.bodySmall,
          color = colors.accent,
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.accentSoft)
            .padding(horizontal = 12.dp, vertical = 8.dp)
        )
      }

      if (hasNewer && manifest != null && manifest.changelog.isNotEmpty()) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceSubtle)
            .border(BorderStroke(0.8.dp, colors.border), RoundedCornerShape(12.dp))
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
          Text("新版本 v${manifest.versionName} 更新内容", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
          manifest.changelog.forEach { line ->
            Text("• $line", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
          }
        }
      }

      if (uiState.downloadingApk) {
        LinearProgressIndicator(
          progress = { uiState.downloadProgress.coerceIn(0f, 1f) },
          modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(999.dp))
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        if (hasNewer) {
          Button(
            onClick = onDownloadAndInstall,
            enabled = allowNetworkUpdate && !uiState.downloadingApk,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          ) {
            Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (uiState.readyApkPath != null) "立即安装" else "下载并升级")
          }
        } else {
          FilledTonalButton(
            onClick = onCheckAppUpdate,
            enabled = allowNetworkUpdate && !uiState.checkingUpdate && !uiState.downloadingApk,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (uiState.checkingUpdate) "检查中…" else "检查新版本")
          }
        }

        OutlinedButton(
          onClick = onSyncRemoteRules,
          enabled = allowNetworkUpdate && !uiState.syncingRules,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.weight(1f)
        ) {
          Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(5.dp))
          Text(if (uiState.syncingRules) "同步中…" else "同步规则")
        }
      }

      HubDivider()

      HubToggleRow(
        title = "允许联网远程更新",
        subtitle = "关闭后恢复纯离线模式",
        checked = allowNetworkUpdate,
        onCheckedChange = onToggleAllowNetwork
      )
      HubToggleRow(
        title = "启动时自动静默检查更新",
        subtitle = "仅拉取清单判断，不自动下载安装包",
        checked = autoCheckOnLaunch && allowNetworkUpdate,
        enabled = allowNetworkUpdate,
        onCheckedChange = onToggleAutoCheck
      )

      TextButton(onClick = { showSourceEditor = !showSourceEditor }) {
        Text(if (showSourceEditor) "收起更新源设置" else "更新源：$updateSourceUrl")
      }
      if (showSourceEditor) {
        OutlinedTextField(
          value = sourceDraft,
          onValueChange = { sourceDraft = it },
          label = { Text("更新源（github:用户名/仓库 或 https://...）") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )
        Button(
          onClick = { onSaveUpdateSource(sourceDraft.trim()) },
          enabled = sourceDraft.trim().isNotBlank(),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth()
        ) { Text("保存更新源") }
      }
      Spacer(Modifier.height(8.dp))
    }
  }
}
