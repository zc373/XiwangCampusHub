package app.campus.lifehub.ui.tabs

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.campus.lifehub.adblock.AdShieldPresets
import app.campus.lifehub.adblock.AdShieldSystemHelper
import app.campus.lifehub.model.AppThemeMode
import app.campus.lifehub.model.GlassThemePalette
import app.campus.lifehub.routing.ServiceLauncher
import app.campus.lifehub.ui.LifeHubViewModel
import app.campus.lifehub.ui.components.HubActionRow
import app.campus.lifehub.ui.components.HubBadge
import app.campus.lifehub.ui.components.HubCard
import app.campus.lifehub.ui.components.HubDivider
import app.campus.lifehub.ui.components.HubSectionHeader
import app.campus.lifehub.ui.components.HubStatusLabel
import app.campus.lifehub.ui.components.HubToggleRow
import app.campus.lifehub.ui.glass.GlassHapticType
import app.campus.lifehub.ui.glass.bounceClick
import app.campus.lifehub.ui.theme.LifeHubDesign
import app.campus.lifehub.update.RemoteUpdateManager
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tab 3「护航与设置」：
 * 把原先深埋在多个超长弹窗里的「零广告护航中心」「远程更新与规则热更」「主题与偏好」
 * 升格为清晰分区、单列表流畅滚动的原生设置页，彻底告别弹窗嵌套与滚动冲突。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuardSettingsTab(
  viewModel: LifeHubViewModel,
  onShowToast: (String) -> Unit,
  onReopenOnboarding: () -> Unit,
  onShowDisclaimer: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val context = LocalContext.current

  val state by viewModel.state.collectAsState()
  val adSkipServiceEnabled by viewModel.adSkipServiceEnabled.collectAsState()
  val adSkipServiceAlive by viewModel.adSkipServiceAlive.collectAsState()
  val batteryIgnored by viewModel.batteryOptimizationIgnored.collectAsState()
  val adConfig by viewModel.adSkipConfig.collectAsState()
  val captureUntilMs by viewModel.captureUntilMs.collectAsState()
  val capturedCandidates by viewModel.capturedCandidates.collectAsState()
  val hasZeroAd798Client by viewModel.hasZeroAd798Client.collectAsState()
  val allInstalledApps by viewModel.allInstalledApps.collectAsState()
  val updateUiState by viewModel.updateUiState.collectAsState()

  // 响应式 35 秒漏网广告捕获倒计时（到期自动归零，彻底修复按钮卡死问题）
  var remainingCaptureSec by remember { mutableIntStateOf(0) }
  LaunchedEffect(captureUntilMs) {
    while (true) {
      val leftMs = captureUntilMs - System.currentTimeMillis()
      if (leftMs <= 0L) {
        remainingCaptureSec = 0
        break
      }
      remainingCaptureSec = ((leftMs + 999L) / 1000L).toInt()
      delay(500L)
    }
  }
  val captureActive = remainingCaptureSec > 0

  var showAllAppsPicker by remember { mutableStateOf(false) }
  var appSearchQuery by remember { mutableStateOf("") }
  var newKeyword by remember { mutableStateOf("") }
  var showAdLogs by remember { mutableStateOf(false) }
  var showSourceEditor by remember { mutableStateOf(false) }
  var sourceDraft by remember(state.updateSourceUrl) { mutableStateOf(state.updateSourceUrl) }
  var showTileBindings by remember { mutableStateOf(false) }
  var showImportBox by remember { mutableStateOf(false) }
  var importText by remember { mutableStateOf("") }
  var showAboutDialog by remember { mutableStateOf(false) }

  LaunchedEffect(showAllAppsPicker) {
    if (showAllAppsPicker) viewModel.loadInstalledAppsList(force = false)
  }

  val timeFormatter = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA) }
  val guardFrozen = adSkipServiceEnabled && !adSkipServiceAlive
  val guardActive = adSkipServiceAlive && adConfig.enabled
  val hasNewerApk = updateUiState.latestCheck?.hasNewerApk == true
  val manifest = updateUiState.latestCheck?.manifest

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .statusBarsPadding(),
    contentPadding = PaddingValues(
      start = 16.dp,
      end = 16.dp,
      top = 14.dp,
      bottom = 112.dp
    ),
    verticalArrangement = Arrangement.spacedBy(16.dp)
  ) {
    // 顶部极简标题
    item(key = "settings_title") {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "护航与设置",
            style = MaterialTheme.typography.headlineMedium,
            color = colors.textPrimary
          )
          Text(
            text = "零广告护航体检 · 云端更新 · 外观与直达偏好",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
          )
        }
        HubBadge(
          text = "v${updateUiState.localVersionName}",
          containerColor = colors.surfaceSubtle,
          contentColor = colors.textSecondary
        )
      }
    }

    // 分区 1：零广告护航健康度仪表卡
    item(key = "guard_health_card") {
      HubCard(contentPadding = PaddingValues(16.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Box(
            modifier = Modifier
              .size(42.dp)
              .clip(RoundedCornerShape(13.dp))
              .background(if (guardActive) colors.successSoft else colors.warningSoft),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = if (guardActive) Icons.Rounded.GppGood else Icons.Rounded.GppMaybe,
              contentDescription = null,
              tint = if (guardActive) colors.success else colors.warning,
              modifier = Modifier.size(22.dp)
            )
          }
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = when {
                guardActive -> "零广告护航运行中"
                guardFrozen -> "无障碍进程被系统休眠（假死）"
                !adSkipServiceEnabled -> "无障碍护航待开启"
                else -> "护航总开关已暂停"
              },
              style = MaterialTheme.typography.titleMedium,
              color = colors.textPrimary
            )
            Text(
              text = if (guardFrozen) {
                "系统开关虽开但服务已被后台查杀，请点下方关闭再重开无障碍"
              } else {
                "累计拦截 ${adConfig.totalSkippedCount} 次广告 · 规则 v${adConfig.remoteRuleVersion}"
              },
              style = MaterialTheme.typography.bodySmall,
              color = if (guardFrozen) colors.warning else colors.textSecondary
            )
          }
        }

        Spacer(Modifier.height(14.dp))

        // 三项绿灯体检栏：无障碍 / 电池保活 / 白名单
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceSubtle)
            .padding(horizontal = 12.dp, vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          HealthCheckColumn(
            label = "无障碍服务",
            value = when {
              adSkipServiceAlive -> "已就绪"
              guardFrozen -> "假死 · 请重开"
              else -> "未开启"
            },
            ok = adSkipServiceAlive,
            modifier = Modifier.weight(1f)
          )
          HealthCheckColumn(
            label = "电池保活",
            value = if (batteryIgnored) "无限制" else "建议开启",
            ok = batteryIgnored,
            modifier = Modifier.weight(1f)
          )
          HealthCheckColumn(
            label = "白名单应用",
            value = "${adConfig.monitoredPackages.size} 个",
            ok = adConfig.monitoredPackages.isNotEmpty(),
            modifier = Modifier.weight(1f)
          )
        }

        Spacer(Modifier.height(12.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Button(
            onClick = {
              if (!AdShieldSystemHelper.openAccessibilitySettings(context)) {
                onShowToast("无法自动打开无障碍设置，请手动前往系统设置 → 无障碍")
              }
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          ) {
            Text(
              text = when {
                adSkipServiceAlive -> "检查无障碍"
                guardFrozen -> "重开无障碍"
                else -> "开启无障碍护航"
              },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
          if (!batteryIgnored) {
            FilledTonalButton(
              onClick = {
                if (!AdShieldSystemHelper.openBatteryOptimizationSettings(context)) {
                  onShowToast("请在系统电池设置中将「希望校园」设为无限制")
                } else {
                  onShowToast("请找到「希望校园」设为无限制 / 不优化")
                }
              },
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.weight(1f)
            ) {
              Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text("电池保活", maxLines = 1)
            }
          }
        }

        Spacer(Modifier.height(12.dp))
        HubDivider()
        Spacer(Modifier.height(6.dp))

        HubToggleRow(
          title = "启用自动跳过校园广告",
          subtitle = "覆盖开屏跳过、倒计时、摇一摇广告与居中领券弹窗",
          checked = adConfig.enabled,
          onCheckedChange = viewModel::setAdSkipEnabled
        )
        HubDivider(modifier = Modifier.padding(vertical = 4.dp))
        HubToggleRow(
          title = "手势坐标兜底点击",
          subtitle = "遇广告 SDK 屏蔽无障碍点击时改用模拟轻触",
          checked = adConfig.enableGestureFallback,
          onCheckedChange = viewModel::setAdSkipGestureFallback
        )
        HubDivider(modifier = Modifier.padding(vertical = 4.dp))
        HubToggleRow(
          title = "跳过成功轻提示",
          subtitle = "拦截广告后底部提示一次",
          checked = adConfig.showSkipToast,
          onCheckedChange = viewModel::setAdSkipToast
        )
      }
    }

    // 分区 1B：35 秒漏网广告捕获 + 白名单与三连击工具
    item(key = "guard_capture_and_rules") {
      HubCard(contentPadding = PaddingValues(16.dp)) {
        HubSectionHeader(
          title = "漏网广告捕获与规则",
          subtitle = "抓不到纯图标关闭按钮时，开启 35 秒捕获切过去触发一次"
        )
        Spacer(Modifier.height(12.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Button(
            onClick = {
              if (captureActive) {
                viewModel.stopAdCaptureWindow()
                onShowToast("已停止捕获")
              } else {
                viewModel.startAdCaptureWindow()
                onShowToast("已开启 35 秒捕获，请切去目标 App 触发广告再切回")
              }
            },
            enabled = adSkipServiceAlive,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          ) {
            Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (captureActive) "正在捕获（${remainingCaptureSec}s · 点此停止）" else "开启 35 秒广告捕获")
          }
          if (capturedCandidates.isNotEmpty()) {
            OutlinedButton(
              onClick = viewModel::clearCapturedCandidates,
              shape = RoundedCornerShape(12.dp)
            ) {
              Text("清空")
            }
          }
        }

        if (capturedCandidates.isNotEmpty()) {
          Spacer(Modifier.height(10.dp))
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            capturedCandidates.take(8).forEach { cand ->
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .background(colors.surfaceSubtle)
                  .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  val title = buildString {
                    if (cand.label.isNotBlank()) append("「${cand.label}」")
                    if (cand.viewIdShort.isNotBlank()) {
                      if (isNotEmpty()) append(" · ")
                      append("id/${cand.viewIdShort}")
                    }
                  }
                  Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                  Text(
                    text = "${AdShieldPresets.labelForPackage(cand.packageName)} · ${cand.positionHint}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                  )
                }
                if (cand.viewIdShort.length >= 3) {
                  FilledTonalButton(
                    onClick = {
                      viewModel.addCustomSkipViewId(cand.viewIdShort)
                      onShowToast("已加入控件规则 id/${cand.viewIdShort}")
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                  ) { Text("加ID") }
                } else if (cand.label.isNotBlank()) {
                  FilledTonalButton(
                    onClick = {
                      viewModel.addCustomSkipKeyword(cand.label)
                      onShowToast("已加入跳过词「${cand.label}」")
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                  ) { Text("加词") }
                }
              }
            }
          }
        }

        if (adConfig.customSkipViewIds.isNotEmpty()) {
          Spacer(Modifier.height(10.dp))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            adConfig.customSkipViewIds.forEach { vid ->
              InputChip(
                selected = true,
                onClick = { viewModel.removeCustomSkipViewId(vid) },
                label = { Text("id/$vid") },
                trailingIcon = {
                  Icon(Icons.Rounded.Close, contentDescription = "删除", modifier = Modifier.size(15.dp))
                }
              )
            }
          }
        }

        Spacer(Modifier.height(14.dp))
        HubDivider()
        Spacer(Modifier.height(12.dp))

        // 白名单区域
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "护航白名单（仅监控已选应用）",
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary
          )
          TextButton(onClick = { showAllAppsPicker = !showAllAppsPicker }) {
            Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (showAllAppsPicker) "收起" else "添加 App")
          }
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          AdShieldPresets.campusAppPresets.forEach { preset ->
            val checked = preset.packageName in adConfig.monitoredPackages
            FilterChip(
              selected = checked,
              onClick = { viewModel.toggleMonitoredPackage(preset.packageName) },
              label = { Text(if (preset.isXiwangCore) "${preset.label} · 本校" else preset.label) }
            )
          }
        }

        val presetPkgSet = remember { AdShieldPresets.campusAppPresets.map { it.packageName }.toSet() }
        val extraSelected = remember(adConfig.monitoredPackages) {
          adConfig.monitoredPackages.filterNot { it in presetPkgSet }
        }
        if (extraSelected.isNotEmpty()) {
          Spacer(Modifier.height(6.dp))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            extraSelected.forEach { pkg ->
              val label = allInstalledApps.firstOrNull { it.packageName == pkg }?.label ?: pkg
              InputChip(
                selected = true,
                onClick = { viewModel.toggleMonitoredPackage(pkg) },
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "移除", modifier = Modifier.size(15.dp)) }
              )
            }
          }
        }

        AnimatedVisibility(visible = showAllAppsPicker) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 10.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(colors.surfaceSubtle)
              .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = appSearchQuery,
              onValueChange = { appSearchQuery = it },
              leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
              placeholder = { Text("搜索本机应用（已自动排除微信/支付宝）") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
            val filteredApps = remember(allInstalledApps, appSearchQuery) {
              val q = appSearchQuery.trim().lowercase()
              allInstalledApps
                .filterNot { it.packageName in AdShieldPresets.protectedSensitivePackages }
                .filter { q.isBlank() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
                .take(12)
            }
            if (filteredApps.isEmpty()) {
              Text(
                text = if (allInstalledApps.isEmpty()) "正在读取本机应用列表…" else "未找到匹配应用",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
              )
            } else {
              filteredApps.forEach { app ->
                val checked = app.packageName in adConfig.monitoredPackages
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (checked) colors.accentSoft else colors.card)
                    .clickable { viewModel.toggleMonitoredPackage(app.packageName) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(app.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                  if (checked) {
                    Icon(Icons.Rounded.Check, contentDescription = "已选", tint = colors.accent, modifier = Modifier.size(18.dp))
                  }
                }
              }
            }
          }
        }

        Spacer(Modifier.height(12.dp))
        // 自定义跳过词输入
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          OutlinedTextField(
            value = newKeyword,
            onValueChange = { newKeyword = it },
            placeholder = { Text("自定义跳过词，如：关闭广告") },
            singleLine = true,
            modifier = Modifier.weight(1f)
          )
          FilledTonalButton(
            onClick = {
              val clean = newKeyword.trim()
              if (clean.isNotBlank()) {
                viewModel.addCustomSkipKeyword(clean)
                onShowToast("已添加跳过词「$clean」")
                newKeyword = ""
              }
            },
            enabled = newKeyword.trim().isNotBlank(),
            shape = RoundedCornerShape(12.dp)
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
            Text("添加")
          }
        }
        if (adConfig.customSkipKeywords.isNotEmpty()) {
          Spacer(Modifier.height(8.dp))
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            adConfig.customSkipKeywords.forEach { kw ->
              InputChip(
                selected = true,
                onClick = { viewModel.removeCustomSkipKeyword(kw) },
                label = { Text(kw) },
                trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = "删除", modifier = Modifier.size(15.dp)) }
              )
            }
          }
        }

        Spacer(Modifier.height(14.dp))
        HubDivider()
        Spacer(Modifier.height(10.dp))

        // 防摇一摇 & 私人 DNS 三连击
        Text(
          text = "防摇一摇权限 & 私人 DNS 拦截",
          style = MaterialTheme.typography.labelLarge,
          color = colors.textPrimary
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          OutlinedButton(
            onClick = {
              if (!AdShieldSystemHelper.openAppDetailsSettings(context, "com.whxinna.userplatform")) {
                onShowToast("本机未安装住理生活")
              } else {
                onShowToast("请关闭「设备动作与方向 / 传感器」权限")
              }
            },
            shape = RoundedCornerShape(10.dp)
          ) {
            Icon(Icons.Rounded.SettingsApplications, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("住理权限")
          }
          OutlinedButton(
            onClick = {
              if (!AdShieldSystemHelper.openAppDetailsSettings(context, "com.cloudora.android")) {
                onShowToast("本机未安装慧生活798")
              } else {
                onShowToast("请关闭「设备动作与方向 / 传感器」权限")
              }
            },
            shape = RoundedCornerShape(10.dp)
          ) { Text("798 权限") }
          FilledTonalButton(
            onClick = {
              ServiceLauncher.copyToClipboard(context, "私人 DNS", AdShieldPresets.PRIVATE_DNS_HOST)
              AdShieldSystemHelper.openPrivateDnsSettings(context)
              onShowToast("已复制 ${AdShieldPresets.PRIVATE_DNS_HOST}，粘贴到私人 DNS 即可")
            },
            shape = RoundedCornerShape(10.dp)
          ) {
            Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("配置私人 DNS")
          }
        }
        if (hasZeroAd798Client) {
          Spacer(Modifier.height(8.dp))
          HubStatusLabel(
            text = "已检测到慧生活798 开源无广告客户端，打水将优先直开",
            dotColor = colors.success,
            textColor = colors.success
          )
        }

        // 折叠式拦截记录
        Spacer(Modifier.height(10.dp))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { showAdLogs = !showAdLogs }
            .padding(vertical = 6.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "最近拦截记录（${adConfig.recentLogs.size}）",
            style = MaterialTheme.typography.labelLarge,
            color = colors.textSecondary
          )
          Row(verticalAlignment = Alignment.CenterVertically) {
            if (adConfig.recentLogs.isNotEmpty() && showAdLogs) {
              TextButton(onClick = {
                viewModel.clearAdSkipLogs()
                onShowToast("已清空拦截记录")
              }) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                Text("清空")
              }
            }
            Icon(
              imageVector = if (showAdLogs) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
              contentDescription = null,
              tint = colors.textTertiary
            )
          }
        }

        AnimatedVisibility(visible = showAdLogs) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (adConfig.recentLogs.isEmpty()) {
              Text(
                text = "暂无拦截记录，开启无障碍后打开校园 App 自动跳过时会记在这里。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
              )
            } else {
              adConfig.recentLogs.take(8).forEach { log ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceSubtle)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically
                ) {
                  Text(
                    text = "${log.appLabel} · ${log.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                  )
                  Spacer(Modifier.width(8.dp))
                  Text(
                    text = timeFormatter.format(Date(log.timestampMs)),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = colors.textTertiary
                  )
                }
              }
            }
          }
        }
      }
    }

    // 分区 2：远程更新与云端规则热更
    item(key = "remote_update_card") {
      HubCard(
        borderColor = if (hasNewerApk) colors.accent.copy(alpha = 0.5f) else colors.border,
        contentPadding = PaddingValues(16.dp)
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          Box(
            modifier = Modifier
              .size(40.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(if (hasNewerApk) colors.accentSoft else colors.surfaceSubtle),
            contentAlignment = Alignment.Center
          ) {
            Icon(
              imageVector = if (hasNewerApk) Icons.Rounded.CloudDownload else Icons.Rounded.CloudSync,
              contentDescription = null,
              tint = if (hasNewerApk) colors.accent else colors.textSecondary,
              modifier = Modifier.size(21.dp)
            )
          }
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = if (hasNewerApk && manifest != null) {
                "发现新版本 v${manifest.versionName}"
              } else {
                "远程更新与规则热更"
              },
              style = MaterialTheme.typography.titleMedium,
              color = colors.textPrimary
            )
            Text(
              text = "当前 v${updateUiState.localVersionName} (build ${updateUiState.localVersionCode}) · 云端规则 v${adConfig.remoteRuleVersion}",
              style = MaterialTheme.typography.bodySmall,
              color = colors.textSecondary
            )
          }
        }

        if (updateUiState.statusMessage.isNotBlank()) {
          Spacer(Modifier.height(10.dp))
          Text(
            text = updateUiState.statusMessage,
            style = MaterialTheme.typography.bodySmall,
            color = colors.accent,
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .background(colors.accentSoft)
              .padding(horizontal = 12.dp, vertical = 8.dp)
          )
        }

        if (hasNewerApk && manifest != null && manifest.changelog.isNotEmpty()) {
          Spacer(Modifier.height(10.dp))
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(colors.surfaceSubtle)
              .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
          ) {
            Text("新版说明（SHA-256 校验 · 保留本地数据）", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
            manifest.changelog.forEach { line ->
              Text("• $line", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
            }
          }
        }

        if (updateUiState.downloadingApk) {
          Spacer(Modifier.height(10.dp))
          LinearProgressIndicator(
            progress = { updateUiState.downloadProgress.coerceIn(0f, 1f) },
            modifier = Modifier
              .fillMaxWidth()
              .height(6.dp)
              .clip(RoundedCornerShape(999.dp))
          )
          Spacer(Modifier.height(4.dp))
          Text(
            text = "正在安全下载并校验安装包… ${(updateUiState.downloadProgress * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary
          )
        }

        Spacer(Modifier.height(12.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          if (hasNewerApk) {
            Button(
              onClick = {
                viewModel.downloadAndInstallLatestApk(
                  onNeedInstallPermission = {
                    onShowToast("请先开启「允许安装来自此来源的应用」，返回后再点一次升级")
                  },
                  onFeedback = onShowToast
                )
              },
              enabled = state.allowNetworkUpdate && !updateUiState.downloadingApk,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.weight(1f)
            ) {
              Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(5.dp))
              Text(if (updateUiState.readyApkPath != null) "立即安装" else "原地升级")
            }
          } else {
            FilledTonalButton(
              onClick = { viewModel.checkAppUpdate(silent = false) },
              enabled = state.allowNetworkUpdate && !updateUiState.checkingUpdate && !updateUiState.downloadingApk,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.weight(1f)
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(5.dp))
              Text(if (updateUiState.checkingUpdate) "检查中…" else "检查新版")
            }
          }

          OutlinedButton(
            onClick = { viewModel.syncRemoteAdRules(silent = false) },
            enabled = state.allowNetworkUpdate && !updateUiState.syncingRules,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(if (updateUiState.syncingRules) "同步中…" else "同步广告规则")
          }
        }

        Spacer(Modifier.height(12.dp))
        HubDivider()
        Spacer(Modifier.height(6.dp))

        HubToggleRow(
          title = "允许联网远程更新",
          subtitle = "关闭后彻底纯离线运行；开启时仅访问下方信任更新源",
          checked = state.allowNetworkUpdate,
          onCheckedChange = viewModel::setAllowNetworkUpdate
        )
        HubDivider(modifier = Modifier.padding(vertical = 4.dp))
        HubToggleRow(
          title = "启动时静默检查更新",
          subtitle = "仅拉取极小清单判断是否新版，绝不自动下载安装包",
          checked = state.autoCheckUpdateOnLaunch && state.allowNetworkUpdate,
          enabled = state.allowNetworkUpdate,
          onCheckedChange = viewModel::setAutoCheckUpdateOnLaunch
        )

        TextButton(
          onClick = { showSourceEditor = !showSourceEditor },
          contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)
        ) {
          Text(
            text = if (showSourceEditor) "收起更新源配置" else "更新源：${state.updateSourceUrl}",
            style = MaterialTheme.typography.labelMedium
          )
        }

        AnimatedVisibility(visible = showSourceEditor) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = sourceDraft,
              onValueChange = { sourceDraft = it },
              label = { Text("更新源（github:用户名/仓库 或 https://...）") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
              OutlinedButton(
                onClick = {
                  sourceDraft = RemoteUpdateManager.DEFAULT_UPDATE_SOURCE
                  viewModel.setUpdateSourceUrl(RemoteUpdateManager.DEFAULT_UPDATE_SOURCE)
                  onShowToast("已恢复默认更新源")
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
              ) { Text("恢复默认") }
              Button(
                onClick = {
                  viewModel.setUpdateSourceUrl(sourceDraft.trim())
                  onShowToast("更新源已保存")
                  showSourceEditor = false
                },
                enabled = sourceDraft.trim().isNotBlank(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
              ) { Text("保存") }
            }
          }
        }
      }
    }

    // 分区 3：外观与主题配色（原生内联，无需再弹窗）
    item(key = "appearance_card") {
      HubCard(contentPadding = PaddingValues(16.dp)) {
        HubSectionHeader(
          title = "外观与强调色",
          subtitle = "克制暖白/炭黑画布，搭配单一主强调色"
        )
        Spacer(Modifier.height(12.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          AppThemeMode.entries.forEachIndexed { idx, mode ->
            SegmentedButton(
              selected = state.themeMode == mode,
              onClick = { viewModel.setThemeMode(mode) },
              shape = SegmentedButtonDefaults.itemShape(idx, AppThemeMode.entries.size)
            ) {
              Text(mode.label, maxLines = 1)
            }
          }
        }

        Spacer(Modifier.height(14.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          GlassThemePalette.entries.forEach { palette ->
            val active = !state.useDynamicColor && state.themePalette == palette
            val swatch = Color(palette.primaryHex)
            Column(
              modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .bounceClick(haptic = GlassHapticType.TICK) { viewModel.setThemePalette(palette) }
                .padding(horizontal = 6.dp, vertical = 6.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
              Box(
                modifier = Modifier
                  .size(34.dp)
                  .clip(CircleShape)
                  .background(swatch)
                  .then(
                    if (active) Modifier.border(BorderStroke(2.dp, colors.textPrimary), CircleShape)
                    else Modifier
                  ),
                contentAlignment = Alignment.Center
              ) {
                if (active) {
                  Icon(Icons.Rounded.Check, contentDescription = "已选", tint = Color.White, modifier = Modifier.size(17.dp))
                }
              }
              Text(
                text = palette.label.takeLast(2),
                style = MaterialTheme.typography.labelSmall,
                color = if (active) colors.textPrimary else colors.textSecondary,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
              )
            }
          }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          Spacer(Modifier.height(10.dp))
          HubDivider()
          Spacer(Modifier.height(6.dp))
          HubToggleRow(
            title = "壁纸动态取色（Material You）",
            subtitle = "跟随系统桌面壁纸自动生成强调色",
            checked = state.useDynamicColor,
            onCheckedChange = viewModel::setUseDynamicColor
          )
        }
      }
    }

    // 分区 4：直达偏好、磁贴绑定与数据备份
    item(key = "preferences_card") {
      HubCard(contentPadding = PaddingValues(16.dp)) {
        HubSectionHeader(title = "直达偏好与快捷磁贴")
        Spacer(Modifier.height(8.dp))

        HubToggleRow(
          title = "轻量聚合模式",
          subtitle = "智能直达优先通过支付宝小程序打开，减少多应用切换",
          checked = state.preferNoAppMode,
          onCheckedChange = {
            viewModel.setPreferNoAppMode(it)
            onShowToast(if (it) "已开启轻量聚合模式" else "已切换为智能优先模式")
          }
        )
        HubDivider(modifier = Modifier.padding(vertical = 4.dp))
        HubToggleRow(
          title = "快捷直达模式（免二次确认）",
          subtitle = "点击卡片、常用设备或下拉磁贴一步直达",
          checked = state.quickDirectLaunch,
          onCheckedChange = {
            viewModel.setQuickDirectLaunch(it)
            onShowToast(if (it) "已开启快捷直达" else "已恢复跳转前确认")
          }
        )
        HubDivider(modifier = Modifier.padding(vertical = 4.dp))
        HubToggleRow(
          title = "已收藏设备扫码自动秒跳",
          subtitle = "扫到已收藏的宿舍设备时 0 停留直接拉起",
          checked = state.autoLaunchKnownDevice,
          onCheckedChange = {
            viewModel.setAutoLaunchKnownDevice(it)
            onShowToast(if (it) "已开启收藏设备扫码秒跳" else "扫码时将先展示确认面板")
          }
        )

        Spacer(Modifier.height(8.dp))
        HubDivider()

        // 下拉磁贴绑定（可折叠）
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { showTileBindings = !showTileBindings }
            .padding(vertical = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text("三场景与下拉控制中心磁贴绑定", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = colors.textPrimary)
            Text("自定义「洗澡 / 打水 / 洗衣」默认触发的服务或设备", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
          }
          Icon(
            imageVector = if (showTileBindings) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = colors.textTertiary
          )
        }

        AnimatedVisibility(visible = showTileBindings) {
          Column(
            modifier = Modifier.padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            TileBindingRow(
              title = "洗浴 · 热水",
              selectedServiceId = state.tileBindings.showerTargetServiceId,
              selectedDeviceId = state.tileBindings.showerTargetDeviceId,
              services = state.services,
              devices = state.devices,
              onSelectService = { id ->
                viewModel.updateTileBindings(state.tileBindings.copy(showerTargetServiceId = id, showerTargetDeviceId = null))
                onShowToast("已更新洗浴快捷绑定")
              },
              onSelectDevice = { id ->
                viewModel.updateTileBindings(state.tileBindings.copy(showerTargetDeviceId = id))
                onShowToast("已绑定洗浴直达设备")
              }
            )
            TileBindingRow(
              title = "直饮 · 开水",
              selectedServiceId = state.tileBindings.drinkTargetServiceId,
              selectedDeviceId = state.tileBindings.drinkTargetDeviceId,
              services = state.services,
              devices = state.devices,
              onSelectService = { id ->
                viewModel.updateTileBindings(state.tileBindings.copy(drinkTargetServiceId = id, drinkTargetDeviceId = null))
                onShowToast("已更新打水快捷绑定")
              },
              onSelectDevice = { id ->
                viewModel.updateTileBindings(state.tileBindings.copy(drinkTargetDeviceId = id))
                onShowToast("已绑定打水直达设备")
              }
            )
            TileBindingRow(
              title = "校园洗衣",
              selectedServiceId = state.tileBindings.laundryTargetServiceId,
              selectedDeviceId = state.tileBindings.laundryTargetDeviceId,
              services = state.services,
              devices = state.devices,
              onSelectService = { id ->
                viewModel.updateTileBindings(state.tileBindings.copy(laundryTargetServiceId = id, laundryTargetDeviceId = null))
                onShowToast("已更新洗衣快捷绑定")
              },
              onSelectDevice = { id ->
                viewModel.updateTileBindings(state.tileBindings.copy(laundryTargetDeviceId = id))
                onShowToast("已绑定洗衣直达设备")
              }
            )
          }
        }

        HubDivider()
        Spacer(Modifier.height(10.dp))

        // 配置备份与恢复
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FilledTonalButton(
            onClick = {
              val json = viewModel.exportConfigJson()
              ServiceLauncher.copyToClipboard(context, "希望校园配置备份", json)
              onShowToast("配置备份已复制到剪贴板")
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text("复制配置备份")
          }
          OutlinedButton(
            onClick = { showImportBox = !showImportBox },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          ) {
            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text("粘贴恢复")
          }
        }

        AnimatedVisibility(visible = showImportBox) {
          Column(
            modifier = Modifier.padding(top = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            OutlinedTextField(
              value = importText,
              onValueChange = { importText = it },
              label = { Text("粘贴之前复制的配置 JSON") },
              minLines = 2,
              maxLines = 4,
              modifier = Modifier.fillMaxWidth()
            )
            Button(
              onClick = {
                viewModel.importConfigJson(importText)
                  .onSuccess {
                    onShowToast("配置恢复成功")
                    showImportBox = false
                    importText = ""
                  }
                  .onFailure { onShowToast("配置格式无效，请检查粘贴内容") }
              },
              enabled = importText.isNotBlank(),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth()
            ) { Text("确认导入覆盖") }
          }
        }
      }
    }

    // 分区 5：服务向导、合规声明与关于
    item(key = "about_and_legal_card") {
      HubCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        HubActionRow(
          title = "重新配置本校常用服务",
          subtitle = "10 秒重选首页卡片与下拉磁贴预设",
          leadingIcon = Icons.Rounded.Tune,
          onClick = onReopenOnboarding
        )
        HubDivider()
        HubActionRow(
          title = "免责声明与项目支持",
          subtitle = "完整条款、GitHub 开源仓库与自愿赞赏",
          leadingIcon = Icons.Rounded.PrivacyTip,
          onClick = onShowDisclaimer
        )
        HubDivider()
        HubActionRow(
          title = "关于希望校园",
          subtitle = "v${updateUiState.localVersionName} · 西交希望学院零广告定制",
          leadingIcon = Icons.Rounded.Info,
          onClick = { showAboutDialog = true }
        )
        HubDivider()
        HubActionRow(
          title = "恢复默认服务列表",
          subtitle = "重置服务卡片为默认精选（保留已收藏设备）",
          leadingIcon = Icons.Rounded.Restore,
          destructive = true,
          onClick = {
            viewModel.resetDefaultServices()
            onShowToast("已恢复默认服务列表")
          }
        )
      }
    }
  }

  if (showAboutDialog) {
    AlertDialog(
      onDismissRequest = { showAboutDialog = false },
      title = { Text("关于希望校园") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "版本：v${updateUiState.localVersionName}（MIT 开源协议）",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
          )
          Text(
            text = "1. 本地优先与透明网络：收藏设备、取件码、计时器与统计数据全部仅保存在本机应用私有目录，无统计 SDK 与商业广告；网络权限仅在你开启「允许联网远程更新」时用于访问信任更新源拉取新版或广告规则，随时可切纯离线。",
            style = MaterialTheme.typography.bodySmall
          )
          Text(
            text = "2. 相机与无障碍边界：相机仅用于本地扫码识别与导入室友分享码；无障碍服务仅在用户显式勾选的校园白名单应用内跳过开屏与弹窗广告，绝不触碰微信与支付宝。",
            style = MaterialTheme.typography.bodySmall
          )
          Text(
            text = "3. 独立工具声明：希望校园为面向西南交通大学希望学院定制的独立开源工具，与任何第三方服务平台无关联或隶属关系。",
            style = MaterialTheme.typography.bodySmall
          )
        }
      },
      dismissButton = {
        TextButton(onClick = {
          showAboutDialog = false
          onShowDisclaimer()
        }) { Text("查看完整声明") }
      },
      confirmButton = {
        TextButton(onClick = { showAboutDialog = false }) { Text("知道了") }
      }
    )
  }
}

@Composable
private fun HealthCheckColumn(
  label: String,
  value: String,
  ok: Boolean,
  modifier: Modifier = Modifier
) {
  val colors = LifeHubDesign.colors
  Column(
    modifier = modifier,
    horizontalAlignment = Alignment.Start,
    verticalArrangement = Arrangement.spacedBy(4.dp)
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = colors.textTertiary
    )
    HubStatusLabel(
      text = value,
      dotColor = if (ok) colors.success else colors.warning,
      textColor = if (ok) colors.textPrimary else colors.warning
    )
  }
}

@Composable
private fun TileBindingRow(
  title: String,
  selectedServiceId: String,
  selectedDeviceId: String?,
  services: List<app.campus.lifehub.model.LifeServiceItem>,
  devices: List<app.campus.lifehub.model.SavedDevice>,
  onSelectService: (String) -> Unit,
  onSelectDevice: (String) -> Unit
) {
  val colors = LifeHubDesign.colors
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(text = title, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
    Row(
      modifier = Modifier.horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
      services.forEach { svc ->
        FilterChip(
          selected = selectedDeviceId == null && selectedServiceId == svc.id,
          onClick = { onSelectService(svc.id) },
          label = { Text(svc.name) }
        )
      }
      devices.forEach { dev ->
        FilterChip(
          selected = selectedDeviceId == dev.id,
          onClick = { onSelectDevice(dev.id) },
          label = { Text("设备 · ${dev.name}") }
        )
      }
    }
  }
}
