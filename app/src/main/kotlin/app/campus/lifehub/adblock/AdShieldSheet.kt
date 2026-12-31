package app.campus.lifehub.adblock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.campus.lifehub.model.InstalledAppInfo
import app.campus.lifehub.ui.components.HubDivider
import app.campus.lifehub.ui.components.HubToggleRow
import app.campus.lifehub.ui.theme.LifeHubDesign

/**
 * 零广告护航轻量兼容弹窗：
 * 完整的护航体检、白名单、35 秒漏网广告捕获与日志已升格为 Tab 3「护航与设置」原生页，
 * 避免长弹窗嵌套滚动；保留本方法签名以维持向后兼容。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdShieldSheet(
  serviceEnabled: Boolean,
  batteryIgnored: Boolean,
  config: AdSkipRuleConfig,
  hasZeroAd798Client: Boolean,
  installedApps: List<InstalledAppInfo>,
  captureActive: Boolean,
  capturedCandidates: List<CapturedCandidateNode>,
  onRequestLoadApps: () -> Unit,
  onOpenAccessibilitySettings: () -> Unit,
  onOpenBatterySettings: () -> Unit,
  onToggleEnabled: (Boolean) -> Unit,
  onToggleGestureFallback: (Boolean) -> Unit,
  onToggleSkipToast: (Boolean) -> Unit,
  onToggleMonitoredPackage: (String) -> Unit,
  onAddCustomKeyword: (String) -> Unit,
  onRemoveCustomKeyword: (String) -> Unit,
  onAddCustomViewId: (String) -> Unit,
  onRemoveCustomViewId: (String) -> Unit,
  onStartCaptureWindow: () -> Unit,
  onStopCaptureWindow: () -> Unit,
  onClearCapturedCandidates: () -> Unit,
  onClearLogs: () -> Unit,
  onOpenAppPermissions: (String, String) -> Unit,
  onCopyAndOpenPrivateDns: () -> Unit,
  onDismiss: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
        .padding(horizontal = 20.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Text(
        text = "零广告护航状态",
        style = MaterialTheme.typography.titleMedium,
        color = colors.textPrimary
      )
      Text(
        text = if (serviceEnabled && config.enabled) {
          "护航运行中 · 已拦截 ${config.totalSkippedCount} 次广告 · 白名单 ${config.monitoredPackages.size} 个应用"
        } else {
          "未就绪 · 可前往底部「护航与设置」标签页进行完整体检与规则捕获"
        },
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        Button(
          onClick = onOpenAccessibilitySettings,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.weight(1f)
        ) {
          Text(if (serviceEnabled) "检查无障碍" else "开启无障碍")
        }
        if (!batteryIgnored) {
          FilledTonalButton(
            onClick = onOpenBatterySettings,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          ) {
            Text("电池保活")
          }
        }
      }

      HubDivider()

      HubToggleRow(
        title = "启用自动跳过广告",
        subtitle = "仅对白名单校园软件生效",
        checked = config.enabled,
        onCheckedChange = onToggleEnabled
      )
      HubToggleRow(
        title = "手势坐标兜底点击",
        subtitle = "屏蔽无障碍点击时改用模拟轻触",
        checked = config.enableGestureFallback,
        onCheckedChange = onToggleGestureFallback
      )
      HubToggleRow(
        title = "跳过成功轻提示",
        subtitle = "每次拦截广告后轻提示",
        checked = config.showSkipToast,
        onCheckedChange = onToggleSkipToast
      )

      Spacer(Modifier.height(8.dp))
    }
  }
}
