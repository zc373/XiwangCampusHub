package app.campus.lifehub.adblock

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.campus.lifehub.model.InstalledAppInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var newKeyword by remember { mutableStateOf("") }
  var showAllAppsPicker by remember { mutableStateOf(false) }
  var appSearchQuery by remember { mutableStateOf("") }
  val timeFormatter = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA) }

  LaunchedEffect(showAllAppsPicker) {
    if (showAllAppsPicker) onRequestLoadApps()
  }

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
            .background(
              if (serviceEnabled && config.enabled) Color(0xFF0D9488).copy(alpha = 0.16f)
              else Color(0xFFD97706).copy(alpha = 0.16f)
            ),
          contentAlignment = Alignment.Center
        ) {
          Icon(
            imageVector = if (serviceEnabled && config.enabled) Icons.Rounded.GppGood else Icons.Rounded.GppMaybe,
            contentDescription = null,
            tint = if (serviceEnabled && config.enabled) Color(0xFF0D9488) else Color(0xFFD97706),
            modifier = Modifier.size(24.dp)
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "希望学院 · 零广告护航中心",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
          )
          Text(
            text = if (serviceEnabled && config.enabled) {
              "五层引擎运行中 · 累计已拦截 ${config.totalSkippedCount} 次广告"
            } else if (!serviceEnabled) {
              "未授权无障碍服务 · 开启后可自动秒跳住理生活/798开屏与弹窗"
            } else {
              "无障碍已授权，但护航总开关已暂停"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }

      // 1. 一键开启系统无障碍服务引导卡
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (serviceEnabled) {
          Color(0xFF0D9488).copy(alpha = 0.10f)
        } else {
          Color(0xFFD97706).copy(alpha = 0.12f)
        },
        border = BorderStroke(
          1.dp,
          if (serviceEnabled) Color(0xFF0D9488).copy(alpha = 0.35f)
          else Color(0xFFD97706).copy(alpha = 0.45f)
        ),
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
              imageVector = if (serviceEnabled) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
              contentDescription = null,
              tint = if (serviceEnabled) Color(0xFF0D9488) else Color(0xFFD97706),
              modifier = Modifier.size(20.dp)
            )
            Text(
              text = if (serviceEnabled) "第一步完成：系统无障碍已就绪" else "第一步：开启无障碍跳广告权限",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold
            )
          }
          Text(
            text = if (serviceEnabled) {
              "五层引擎已就绪（开屏跳过 + SDK 控件 + 倒计时 + 摇一摇广告 + 居中领券弹窗）。仅监控下方白名单应用，零联网、不碰微信/支付宝。"
            } else {
              "点下方按钮进入系统「无障碍 / 已下载的应用」，找到「希望校园 · 自动跳广告护航」打开即可。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Button(
            onClick = onOpenAccessibilitySettings,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
          ) {
            Text(if (serviceEnabled) "前往系统无障碍设置检查" else "一键前往开启无障碍护航")
          }
        }
      }

      // 2. 防杀后台电池保活检测卡（专治国产安卓第二天自动关掉无障碍）
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (batteryIgnored) {
          Color(0xFF0D9488).copy(alpha = 0.08f)
        } else {
          MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        border = if (!batteryIgnored && serviceEnabled) {
          BorderStroke(1.dp, Color(0xFFD97706).copy(alpha = 0.45f))
        } else null,
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(
              imageVector = Icons.Rounded.BatteryChargingFull,
              contentDescription = null,
              tint = if (batteryIgnored) Color(0xFF0D9488) else Color(0xFFD97706),
              modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = if (batteryIgnored) "后台保活已开启（电池优化已忽略）" else "第二步（防失效）：关闭电池限制",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
              )
              Text(
                text = if (batteryIgnored) {
                  "系统不会轻易杀掉无障碍护航，建议同时在最近任务卡片上锁定「希望校园」。"
                } else {
                  "小米/OPPO/vivo/华为若不关电池限制，隔天可能会自动关闭无障碍服务。点下方将「希望校园」设为无限制即可。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
          if (!batteryIgnored) {
            FilledTonalButton(
              onClick = onOpenBatterySettings,
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(14.dp)
            ) {
              Text("一键前往电池优化设置（设为无限制）")
            }
          }
        }
      }

      // 3. 引擎细项开关
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          ToggleRow(
            title = "启用自动跳过校园广告",
            subtitle = "覆盖开屏跳过、倒计时、摇一摇广告与首页领券推广弹窗",
            checked = config.enabled,
            onCheckedChange = onToggleEnabled
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
          ToggleRow(
            title = "手势坐标兜底点击",
            subtitle = "遇到穿山甲/优量汇屏蔽无障碍点击的跳过按钮时，改用模拟轻触",
            checked = config.enableGestureFallback,
            onCheckedChange = onToggleGestureFallback
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
          ToggleRow(
            title = "跳过成功轻提示",
            subtitle = "每次帮你干掉广告后底部轻提示一次",
            checked = config.showSkipToast,
            onCheckedChange = onToggleSkipToast
          )
        }
      }

      // 4. 住理生活防摇一摇 & 私人 DNS 三连击助手
      Text(
        text = "三连击彻底治广告（只需设置一次）",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
      )

      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Rounded.SettingsApplications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
              Text("废掉「摇一摇乱跳淘宝/京东」", fontWeight = FontWeight.SemiBold)
              Text(
                "点下方按钮直达对应 App 权限页 → 关掉「获取设备动作与方向 / 传感器」和「悬浮窗」",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            FilledTonalButton(
              onClick = { onOpenAppPermissions("com.whxinna.userplatform", "住理生活") }
            ) { Text("住理生活权限页") }
            OutlinedButton(
              onClick = { onOpenAppPermissions("com.cloudora.android", "慧生活798") }
            ) { Text("慧生活798权限页") }
            OutlinedButton(
              onClick = { onOpenAppPermissions("com.midea.vm.washer", "U净洗衣") }
            ) { Text("U净权限页") }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(Icons.Rounded.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
              Text("系统私人 DNS 从底层屏蔽广告", fontWeight = FontWeight.SemiBold)
              Text(
                "将系统私人 DNS 主机名设为 ${AdShieldPresets.PRIVATE_DNS_HOST}，穿山甲/优量汇广告直接加载失败",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
          FilledTonalButton(
            onClick = onCopyAndOpenPrivateDns,
            modifier = Modifier.fillMaxWidth()
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("复制域名并打开系统网络/私人 DNS 设置")
          }

          if (hasZeroAd798Client) {
            Text(
              text = "✓ 已检测到你安装了慧生活798 开源无广告客户端（Oasis / WaterWidget），打水将优先直达无广告版！",
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFF0D9488),
              fontWeight = FontWeight.SemiBold
            )
          } else {
            Text(
              text = "小贴士：洗衣机 U净 默认走支付宝小程序（可放心卸载 U净 App）；打水 798 同样支持支付宝直达或配合开源无广告客户端 Oasis / WaterWidget。",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }

      // 5. 受保护应用白名单（预设校园 App + 任意本机 App）
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "护航白名单（已选 ${config.monitoredPackages.size} 个）",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold
        )
        TextButton(onClick = { showAllAppsPicker = !showAllAppsPicker }) {
          Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text(if (showAllAppsPicker) "收起本机应用" else "添加其他 App")
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        AdShieldPresets.campusAppPresets.forEach { preset ->
          val checked = preset.packageName in config.monitoredPackages
          FilterChip(
            selected = checked,
            onClick = { onToggleMonitoredPackage(preset.packageName) },
            label = {
              Text(if (preset.isXiwangCore) "${preset.label} · 本校" else preset.label)
            }
          )
        }
      }

      // 展示已额外勾选的非预设本机应用
      val presetPkgSet = remember { AdShieldPresets.campusAppPresets.map { it.packageName }.toSet() }
      val extraSelected = remember(config.monitoredPackages) {
        config.monitoredPackages.filterNot { it in presetPkgSet }
      }
      if (extraSelected.isNotEmpty()) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          extraSelected.forEach { pkg ->
            val label = installedApps.firstOrNull { it.packageName == pkg }?.label ?: pkg
            InputChip(
              selected = true,
              onClick = { onToggleMonitoredPackage(pkg) },
              label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
              trailingIcon = {
                Icon(Icons.Rounded.Close, contentDescription = "移除", modifier = Modifier.size(16.dp))
              }
            )
          }
        }
      }

      if (showAllAppsPicker) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          modifier = Modifier.fillMaxWidth()
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text(
              text = "可把教务、校园跑、快递等其他广告多的 App 也加入护航（已自动锁定排除微信/支付宝/系统设置）",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
              value = appSearchQuery,
              onValueChange = { appSearchQuery = it },
              leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
              placeholder = { Text("搜索本机应用名或包名") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
            val filteredApps = remember(installedApps, appSearchQuery) {
              val q = appSearchQuery.trim().lowercase()
              installedApps
                .filterNot { it.packageName in AdShieldPresets.protectedSensitivePackages }
                .filter {
                  q.isBlank() ||
                    it.label.lowercase().contains(q) ||
                    it.packageName.lowercase().contains(q)
                }
            }
            LazyColumn(
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              if (filteredApps.isEmpty()) {
                item {
                  Text(
                    text = if (installedApps.isEmpty()) "正在读取本机应用…" else "未找到匹配应用",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp)
                  )
                }
              } else {
                items(filteredApps, key = { it.packageName }) { app ->
                  val checked = app.packageName in config.monitoredPackages
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (checked) {
                      MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    } else {
                      MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                    },
                    modifier = Modifier
                      .fillMaxWidth()
                      .clickable { onToggleMonitoredPackage(app.packageName) }
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = app.label,
                          style = MaterialTheme.typography.bodySmall,
                          fontWeight = FontWeight.SemiBold,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis
                        )
                        Text(
                          text = app.packageName,
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis
                        )
                      }
                      if (checked) {
                        Icon(
                          imageVector = Icons.Rounded.Check,
                          contentDescription = "已选中",
                          tint = MaterialTheme.colorScheme.primary,
                          modifier = Modifier.size(18.dp)
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }

      // 6. 自定义跳过词
      Text(
        text = "自定义跳过按钮词（遇到新广告文案随时补一条）",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        OutlinedTextField(
          value = newKeyword,
          onValueChange = { newKeyword = it },
          placeholder = { Text("例如：关闭广告 / 跳过本页") },
          singleLine = true,
          modifier = Modifier.weight(1f)
        )
        FilledTonalButton(
          onClick = {
            val clean = newKeyword.trim()
            if (clean.isNotBlank()) {
              onAddCustomKeyword(clean)
              newKeyword = ""
            }
          },
          enabled = newKeyword.trim().isNotBlank()
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Text("添加")
        }
      }
      if (config.customSkipKeywords.isNotEmpty()) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          config.customSkipKeywords.forEach { kw ->
            InputChip(
              selected = true,
              onClick = { onRemoveCustomKeyword(kw) },
              label = { Text(kw) },
              trailingIcon = {
                Icon(Icons.Rounded.Close, contentDescription = "删除", modifier = Modifier.size(16.dp))
              }
            )
          }
        }
      }

      // 6b. 35 秒漏网广告控件一键捕获向导（专治无文字纯图标的新弹窗）
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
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
            Icon(Icons.Rounded.BugReport, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
              Text("漏网新广告？35 秒一键捕获按钮", fontWeight = FontWeight.SemiBold)
              Text(
                "点下方开启捕获 → 切去打开住理生活/798触发新广告 → 切回这里把它的关闭按钮一键加入永久规则（连无文字图标也能按控件 ID 抓到）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Button(
              onClick = if (captureActive) onStopCaptureWindow else onStartCaptureWindow,
              enabled = serviceEnabled,
              modifier = Modifier.weight(1f),
              shape = RoundedCornerShape(14.dp)
            ) {
              Text(if (captureActive) "正在捕获中…（点此停止）" else "开启 35 秒捕获模式")
            }
            if (capturedCandidates.isNotEmpty()) {
              OutlinedButton(
                onClick = onClearCapturedCandidates,
                shape = RoundedCornerShape(14.dp)
              ) { Text("清空") }
            }
          }

          if (capturedCandidates.isNotEmpty()) {
            Text(
              text = "捕获到的候选按钮（点一下即可加入永久规则）：",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              capturedCandidates.take(10).forEach { cand ->
                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                  modifier = Modifier.fillMaxWidth()
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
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
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                      )
                      Text(
                        text = "${AdShieldPresets.labelForPackage(cand.packageName)} · ${cand.positionHint}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                      )
                    }
                    if (cand.viewIdShort.length >= 3) {
                      FilledTonalButton(
                        onClick = { onAddCustomViewId(cand.viewIdShort) }
                      ) { Text("加ID") }
                    } else if (cand.label.isNotBlank()) {
                      FilledTonalButton(
                        onClick = { onAddCustomKeyword(cand.label) }
                      ) { Text("加词") }
                    }
                  }
                }
              }
            }
          }

          if (config.customSkipViewIds.isNotEmpty()) {
            Text(
              text = "已保存的自定义控件 ID 规则：",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              config.customSkipViewIds.forEach { vid ->
                InputChip(
                  selected = true,
                  onClick = { onRemoveCustomViewId(vid) },
                  label = { Text("id/$vid") },
                  trailingIcon = {
                    Icon(Icons.Rounded.Close, contentDescription = "删除", modifier = Modifier.size(16.dp))
                  }
                )
              }
            }
          }
        }
      }

      // 7. 拦截战绩日志
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "最近自动跳过记录（累计 ${config.totalSkippedCount} 次）",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold
        )
        if (config.recentLogs.isNotEmpty()) {
          TextButton(onClick = onClearLogs) {
            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("清空")
          }
        }
      }

      if (config.recentLogs.isEmpty()) {
        Text(
          text = "开启无障碍护航后，每次打开住理生活 / 慧生活798 自动帮你干掉广告时，都会记录在这里。",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          config.recentLogs.take(8).forEach { log ->
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              modifier = Modifier.fillMaxWidth()
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "${log.appLabel} · ${log.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                  Text(
                    text = timeFormatter.format(Date(log.timestampMs)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
              }
            }
          }
        }
      }

      Spacer(Modifier.height(10.dp))
    }
  }
}

@Composable
private fun ToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onCheckedChange(!checked) },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
      Text(
        subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}
