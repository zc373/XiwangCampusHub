package app.campus.lifehub.ui.tabs

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.campus.lifehub.routing.ServiceLauncher
import app.campus.lifehub.tools.DormContactMemo
import app.campus.lifehub.tools.DormTimerManager
import app.campus.lifehub.tools.DormTimerNotifier
import app.campus.lifehub.tools.DormTimerStatus
import app.campus.lifehub.tools.DormUsageStatsCalculator
import app.campus.lifehub.tools.PickupMemoItem
import app.campus.lifehub.tools.TimerCategory
import app.campus.lifehub.tools.TimerTickSnapshot
import app.campus.lifehub.ui.LifeHubViewModel
import app.campus.lifehub.ui.components.HubBadge
import app.campus.lifehub.ui.components.HubCard
import app.campus.lifehub.ui.components.HubDivider
import app.campus.lifehub.ui.components.HubSectionHeader
import app.campus.lifehub.ui.glass.GlassHapticType
import app.campus.lifehub.ui.glass.bounceClick
import app.campus.lifehub.ui.theme.LifeHubDesign

/**
 * Tab 2「工具箱」：
 * 1. 洗衣 / 洗澡倒计时面板（预设一键启动 + 自定义分钟 + 实时进度与通知权限检测）
 * 2. 快递取件码快存（剪贴板短信一键正则提取 + 大号等宽取件码 + 标记已取与清理）
 * 3. 宿舍一键分享与希望学院应急联系备忘（零虚假号码占位 + 一键系统拨号）
 * 4. 宿舍生活统计微看板（本周/本月/累计护航省时 + 三场景比例与 7 日柱图）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolboxTab(
  viewModel: LifeHubViewModel,
  onShareDormBundle: () -> Unit,
  onImportBundleText: () -> Unit,
  onShowToast: (String) -> Unit
) {
  val colors = LifeHubDesign.colors
  val context = LocalContext.current

  val hubState by viewModel.state.collectAsState()
  val toolsState by viewModel.dormToolsState.collectAsState()
  val timerSnapshot by viewModel.timerSnapshot.collectAsState()
  val adConfig by viewModel.adSkipConfig.collectAsState()

  var hasNotifPermission by remember { mutableStateOf(DormTimerNotifier.hasNotificationPermission(context)) }
  val notifPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    hasNotifPermission = granted || DormTimerNotifier.hasNotificationPermission(context)
    onShowToast(if (hasNotifPermission) "已开启到点通知提醒" else "未授予通知权限，计时仍可正常显示")
  }

  var showCustomTimerDialog by remember { mutableStateOf(false) }
  var showManualPickupDialog by remember { mutableStateOf(false) }
  var showPickedUpHistory by remember { mutableStateOf(false) }
  var editingContact by remember { mutableStateOf<DormContactMemo?>(null) }
  var showAddContactDialog by remember { mutableStateOf(false) }

  val pendingPickups = remember(toolsState.pickupMemos) {
    toolsState.pickupMemos.filterNot { it.pickedUp }
  }
  val completedPickups = remember(toolsState.pickupMemos) {
    toolsState.pickupMemos.filter { it.pickedUp }
  }

  val dashboard = remember(toolsState.usageEvents, toolsState.archivedUsage, adConfig.totalSkippedCount) {
    DormUsageStatsCalculator.calculateDashboard(
      events = toolsState.usageEvents,
      totalAdSkips = adConfig.totalSkippedCount,
      archivedCounts = toolsState.archivedUsage
    )
  }

  fun requestNotifPermissionOrSettings() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      DormTimerNotifier.openNotificationSettings(context)
    }
  }

  fun readClipboardText(): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val clip = cm.primaryClip ?: return ""
    if (clip.itemCount <= 0) return ""
    return clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
  }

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
    item(key = "toolbox_header") {
      Column(
        modifier = Modifier.padding(horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
      ) {
        Text(
          text = "宿舍工具箱",
          style = MaterialTheme.typography.headlineMedium,
          color = colors.textPrimary
        )
        Text(
          text = "洗衣计时 · 取件码快存 · 室友设备分享 · 生活统计",
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary
        )
      }
    }

    // 板块 1：洗衣 / 洗澡倒计时面板
    item(key = "dorm_timer_card") {
      HubCard(contentPadding = PaddingValues(16.dp)) {
        HubSectionHeader(
          title = "洗衣 / 洗澡倒计时",
          subtitle = "退后台与重启不丢进度，到点响铃防衣物闷味",
          trailing = {
            Row(
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(if (hasNotifPermission) colors.successSoft else colors.warningSoft)
                .bounceClick(haptic = GlassHapticType.TICK) {
                  if (!hasNotifPermission) {
                    requestNotifPermissionOrSettings()
                  } else {
                    onShowToast("到点通知提醒已就绪")
                  }
                }
                .padding(horizontal = 9.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
              Icon(
                imageVector = if (hasNotifPermission) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                contentDescription = null,
                tint = if (hasNotifPermission) colors.success else colors.warning,
                modifier = Modifier.size(13.dp)
              )
              Text(
                text = if (hasNotifPermission) "通知已开" else "开提醒",
                style = MaterialTheme.typography.labelSmall,
                color = if (hasNotifPermission) colors.success else colors.warning
              )
            }
          }
        )

        Spacer(Modifier.height(14.dp))

        if (timerSnapshot.isActive) {
          TimerActiveDisplay(
            snapshot = timerSnapshot,
            onPause = { viewModel.pauseTimer() },
            onResume = { viewModel.resumeTimer() },
            onExtend5Min = {
              viewModel.extendTimerMinutes(5)
              onShowToast("已延长 5 分钟")
            },
            onCancel = {
              viewModel.cancelTimer()
              onShowToast("已结束倒计时")
            },
            onAcknowledge = { viewModel.acknowledgeFinishedTimer() }
          )
          Spacer(Modifier.height(14.dp))
          HubDivider()
          Spacer(Modifier.height(12.dp))
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          DormTimerManager.presets.forEach { preset ->
            val isCurrent = timerSnapshot.isActive && timerSnapshot.presetId == preset.id
            Column(
              modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(if (isCurrent) colors.accentSoft else colors.surfaceSubtle)
                .border(
                  BorderStroke(0.8.dp, if (isCurrent) colors.accent else colors.border),
                  RoundedCornerShape(12.dp)
                )
                .bounceClick(haptic = GlassHapticType.TAP) {
                  viewModel.startTimerPreset(preset.id)
                  onShowToast("已启动「${preset.label}」${preset.durationMinutes} 分钟倒计时")
                }
                .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
              Text(
                text = preset.label,
                style = MaterialTheme.typography.labelLarge,
                color = if (isCurrent) colors.accent else colors.textPrimary
              )
              Text(
                text = "${preset.durationMinutes} 分钟",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = colors.textSecondary
              )
            }
          }

          Column(
            modifier = Modifier
              .clip(RoundedCornerShape(12.dp))
              .background(colors.card)
              .border(BorderStroke(0.8.dp, colors.borderStrong), RoundedCornerShape(12.dp))
              .bounceClick(haptic = GlassHapticType.TAP) { showCustomTimerDialog = true }
              .padding(horizontal = 12.dp, vertical = 9.dp)
          ) {
            Text(
              text = "自定义",
              style = MaterialTheme.typography.labelLarge,
              color = colors.accent
            )
            Text(
              text = "输入分钟",
              style = MaterialTheme.typography.labelSmall,
              color = colors.textSecondary
            )
          }
        }
      }
    }

    // 板块 2：快递取件码快存
    item(key = "pickup_code_card") {
      HubCard(contentPadding = PaddingValues(16.dp)) {
        HubSectionHeader(
          title = "快递取件码快存",
          subtitle = if (pendingPickups.isEmpty()) "粘贴菜鸟/丰巢/中通短信，自动提取取件码" else "待取 ${pendingPickups.size} 件",
          trailing = {
            TextButton(
              onClick = { showManualPickupDialog = true },
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
              Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(2.dp))
              Text("手动填")
            }
          }
        )

        Spacer(Modifier.height(10.dp))

        // 主操作：一键从剪贴板粘贴短信自动提取
        Button(
          onClick = {
            val clipText = readClipboardText()
            if (clipText.isBlank()) {
              onShowToast("剪贴板为空，请先复制取件短信或点右上角手动填写")
            } else {
              viewModel.addPickupFromSms(clipText)
                .onSuccess { list ->
                  val codes = list.joinToString("、") { it.pickupCode }
                  onShowToast("已提取 ${list.size} 个取件码：$codes")
                }
                .onFailure { err ->
                  onShowToast(err.message ?: "未识别到取件码，请尝试手动填写")
                }
            }
          },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(17.dp))
          Spacer(Modifier.width(6.dp))
          Text("粘贴短信一键提取取件码")
        }

        if (pendingPickups.isEmpty()) {
          Spacer(Modifier.height(12.dp))
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .background(colors.surfaceSubtle)
              .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Icon(Icons.Rounded.LocalShipping, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(20.dp))
            Text(
              text = "当前没有待取快递。复制短信后点上方按钮，支持 1-2-3045、A308、668214 等格式。",
              style = MaterialTheme.typography.bodySmall,
              color = colors.textSecondary
            )
          }
        } else {
          Spacer(Modifier.height(12.dp))
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            pendingPickups.forEach { item ->
              PickupItemRow(
                item = item,
                onCopy = {
                  ServiceLauncher.copyToClipboard(context, item.stationName, item.pickupCode)
                  onShowToast("已复制取件码 ${item.pickupCode}")
                },
                onToggleDone = {
                  viewModel.setPickupDone(item.id, true)
                  onShowToast("已标记「${item.pickupCode}」为已取")
                },
                onDelete = { viewModel.deletePickupMemo(item.id) }
              )
            }
          }
        }

        if (completedPickups.isNotEmpty()) {
          Spacer(Modifier.height(10.dp))
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .clickable { showPickedUpHistory = !showPickedUpHistory }
              .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
          ) {
            Text(
              text = "已取件历史（${completedPickups.size}）",
              style = MaterialTheme.typography.labelMedium,
              color = colors.textSecondary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              TextButton(
                onClick = {
                  val count = viewModel.archiveCompletedPickups()
                  onShowToast("已清理 $count 条已取件记录")
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
              ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(3.dp))
                Text("清空已取")
              }
              Icon(
                imageVector = if (showPickedUpHistory) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.textTertiary
              )
            }
          }

          AnimatedVisibility(visible = showPickedUpHistory) {
            Column(
              modifier = Modifier.padding(top = 6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
              completedPickups.take(10).forEach { item ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surfaceSubtle)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = item.pickupCode,
                      style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        textDecoration = TextDecoration.LineThrough
                      ),
                      color = colors.textTertiary
                    )
                    Text(
                      text = item.stationName,
                      style = MaterialTheme.typography.labelSmall,
                      color = colors.textTertiary
                    )
                  }
                  TextButton(onClick = { viewModel.setPickupDone(item.id, false) }) {
                    Text("还原")
                  }
                }
              }
            }
          }
        }
      }
    }

    // 板块 3：宿舍设备一键分享 + 希望学院应急备忘
    item(key = "dorm_share_and_contacts") {
      HubCard(contentPadding = PaddingValues(16.dp)) {
        HubSectionHeader(
          title = "宿舍设备分享",
          subtitle = "已收藏 ${hubState.devices.size} 台设备，可生成单个二维码给室友批量导入"
        )
        Spacer(Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FilledTonalButton(
            onClick = onShareDormBundle,
            enabled = hubState.devices.isNotEmpty(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          ) {
            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text("亮宿舍分享码")
          }
          OutlinedButton(
            onClick = onImportBundleText,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f)
          ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text("粘贴室友码")
          }
        }

        Spacer(Modifier.height(16.dp))
        HubDivider()
        Spacer(Modifier.height(14.dp))

        HubSectionHeader(
          title = "希望学院常用服务备忘",
          subtitle = "填入本栋宿管、报修或校医号码，点右侧直达系统拨号",
          trailing = {
            TextButton(
              onClick = { showAddContactDialog = true },
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
              Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(2.dp))
              Text("新增")
            }
          }
        )
        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          toolsState.contacts.forEach { contact ->
            ContactMemoRow(
              contact = contact,
              onEdit = { editingContact = contact },
              onDial = {
                if (!viewModel.openContactDialer(contact.phoneNumber)) {
                  onShowToast("无法打开系统拨号盘，请检查号码格式")
                }
              }
            )
          }
        }
      }
    }

    // 板块 4：宿舍生活统计微看板
    item(key = "dorm_usage_stats_card") {
      HubCard(contentPadding = PaddingValues(16.dp)) {
        HubSectionHeader(
          title = "宿舍生活统计",
          subtitle = "本地记录，不上传云端 · 每次跳广告按 4 秒估算省时"
        )
        Spacer(Modifier.height(14.dp))

        // 三格核心指标
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          StatMetricCell(
            label = "本周使用",
            value = "${dashboard.thisWeek.totalCount} 次",
            modifier = Modifier.weight(1f)
          )
          StatMetricCell(
            label = "本月使用",
            value = "${dashboard.thisMonth.totalCount} 次",
            modifier = Modifier.weight(1f)
          )
          StatMetricCell(
            label = "护航省时",
            value = dashboard.formattedTimeSaved,
            highlight = dashboard.totalAdSkips > 0,
            modifier = Modifier.weight(1f)
          )
        }

        Spacer(Modifier.height(14.dp))

        // 洗浴 / 打水 / 洗衣 分类进度条
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          UsageCategoryBar(
            label = "洗浴 · 热水",
            count = dashboard.thisMonth.showerCount,
            ratio = dashboard.thisMonth.showerRatio
          )
          UsageCategoryBar(
            label = "直饮 · 打水",
            count = dashboard.thisMonth.drinkCount,
            ratio = dashboard.thisMonth.drinkRatio
          )
          UsageCategoryBar(
            label = "洗衣 · 烘干",
            count = dashboard.thisMonth.laundryCount,
            ratio = dashboard.thisMonth.laundryRatio
          )
        }

        Spacer(Modifier.height(16.dp))
        HubDivider()
        Spacer(Modifier.height(12.dp))

        // 近 7 日极简柱状微图表
        Text(
          text = "近 7 日活跃度",
          style = MaterialTheme.typography.labelMedium,
          color = colors.textSecondary
        )
        Spacer(Modifier.height(10.dp))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(74.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.Bottom
        ) {
          dashboard.last7Days.forEach { bucket ->
            val fraction = if (dashboard.maxDailyCount <= 0) 0f
            else (bucket.totalCount.toFloat() / dashboard.maxDailyCount.toFloat()).coerceIn(0f, 1f)
            val barHeightDp = if (bucket.totalCount == 0) 4.dp else (8 + fraction * 36).dp
            Column(
              modifier = Modifier.weight(1f),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Bottom
            ) {
              if (bucket.totalCount > 0) {
                Text(
                  text = "${bucket.totalCount}",
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                  color = if (bucket.isToday) colors.accent else colors.textTertiary
                )
              }
              Spacer(Modifier.height(4.dp))
              Box(
                modifier = Modifier
                  .width(14.dp)
                  .height(barHeightDp)
                  .clip(RoundedCornerShape(4.dp))
                  .background(
                    when {
                      bucket.totalCount == 0 -> colors.surfaceSubtle
                      bucket.isToday -> colors.accent
                      else -> colors.accent.copy(alpha = 0.48f)
                    }
                  )
              )
              Spacer(Modifier.height(5.dp))
              Text(
                text = bucket.dayLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (bucket.isToday) colors.textPrimary else colors.textTertiary,
                fontWeight = if (bucket.isToday) FontWeight.SemiBold else FontWeight.Normal
              )
            }
          }
        }
      }
    }
  }

  // 自定义倒计时分钟对话框
  if (showCustomTimerDialog) {
    var minutesText by remember { mutableStateOf("30") }
    var labelText by remember { mutableStateOf("宿舍倒计时") }
    AlertDialog(
      onDismissRequest = { showCustomTimerDialog = false },
      shape = RoundedCornerShape(22.dp),
      title = { Text("自定义倒计时") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = labelText,
            onValueChange = { labelText = it },
            label = { Text("名称") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = minutesText,
            onValueChange = { minutesText = it.filter { c -> c.isDigit() }.take(3) },
            label = { Text("时长（1 ~ 360 分钟）") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val mins = minutesText.toIntOrNull()?.coerceIn(1, 360) ?: 30
            viewModel.startCustomTimer(mins, labelText.trim().ifBlank { "宿舍倒计时" }, TimerCategory.CUSTOM)
            showCustomTimerDialog = false
            onShowToast("已启动 $mins 分钟倒计时")
          },
          enabled = (minutesText.toIntOrNull() ?: 0) >= 1
        ) { Text("开始计时") }
      },
      dismissButton = {
        TextButton(onClick = { showCustomTimerDialog = false }) { Text("取消") }
      }
    )
  }

  // 手动录入取件码对话框
  if (showManualPickupDialog) {
    var station by remember { mutableStateOf("菜鸟驿站") }
    var code by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showManualPickupDialog = false },
      shape = RoundedCornerShape(22.dp),
      title = { Text("手动录入取件码") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = code,
            onValueChange = { code = it },
            label = { Text("取件码 *（如 1-2-3045）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = station,
            onValueChange = { station = it },
            label = { Text("驿站或快递柜名称") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = brand,
            onValueChange = { brand = it },
            label = { Text("快递品牌（可选，如中通/顺丰）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.addPickupManual(station, code, brand)
              .onSuccess {
                showManualPickupDialog = false
                onShowToast("已添加取件码 ${it.pickupCode}")
              }
              .onFailure { onShowToast(it.message ?: "添加失败") }
          },
          enabled = code.trim().isNotBlank()
        ) { Text("保存") }
      },
      dismissButton = {
        TextButton(onClick = { showManualPickupDialog = false }) { Text("取消") }
      }
    )
  }

  // 编辑应急联系对话框
  editingContact?.let { contact ->
    var title by remember(contact) { mutableStateOf(contact.title) }
    var phone by remember(contact) { mutableStateOf(contact.phoneNumber) }
    var note by remember(contact) { mutableStateOf(contact.locationOrNote) }
    AlertDialog(
      onDismissRequest = { editingContact = null },
      shape = RoundedCornerShape(22.dp),
      title = { Text("编辑应急联系") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          if (!contact.isPreset) {
            OutlinedTextField(
              value = title,
              onValueChange = { title = it },
              label = { Text("名称") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth()
            )
          } else {
            Text(contact.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
          }
          OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text("联系电话（请填入本栋或官方核实号码）") },
            placeholder = { Text(contact.placeholderHint) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("备注 / 位置") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
        }
      },
      confirmButton = {
        Button(onClick = {
          viewModel.updateContactMemo(
            id = contact.id,
            phoneNumber = phone,
            locationOrNote = note,
            title = if (contact.isPreset) null else title
          )
          editingContact = null
          onShowToast("已保存「${title.ifBlank { contact.title }}」")
        }) { Text("保存") }
      },
      dismissButton = {
        Row {
          if (!contact.isPreset) {
            TextButton(onClick = {
              viewModel.deleteContactMemo(contact.id)
              editingContact = null
              onShowToast("已删除联系人")
            }) { Text("删除", color = colors.danger) }
          }
          TextButton(onClick = { editingContact = null }) { Text("取消") }
        }
      }
    )
  }

  // 新增自定义应急联系对话框
  if (showAddContactDialog) {
    var title by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showAddContactDialog = false },
      shape = RoundedCornerShape(22.dp),
      title = { Text("新增校园应急联系") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("名称 *（如：辅导员 / 班长）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("联系电话") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("备注（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.addCustomContactMemo(title, phone, note)
              .onSuccess {
                showAddContactDialog = false
                onShowToast("已新增联系「${it.title}」")
              }
              .onFailure { onShowToast(it.message ?: "新增失败") }
          },
          enabled = title.trim().isNotBlank()
        ) { Text("添加") }
      },
      dismissButton = {
        TextButton(onClick = { showAddContactDialog = false }) { Text("取消") }
      }
    )
  }
}

@Composable
private fun TimerActiveDisplay(
  snapshot: TimerTickSnapshot,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onExtend5Min: () -> Unit,
  onCancel: () -> Unit,
  onAcknowledge: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val isDone = snapshot.status == DormTimerStatus.FINISHED
  val accentColor = if (isDone) colors.success else colors.accent

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(colors.surfaceSubtle)
      .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Icon(Icons.Rounded.Timer, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
        Text(
          text = snapshot.label,
          style = MaterialTheme.typography.titleSmall,
          color = colors.textPrimary
        )
      }
      HubBadge(
        text = when (snapshot.status) {
          DormTimerStatus.RUNNING -> "计时中"
          DormTimerStatus.PAUSED -> "已暂停"
          DormTimerStatus.FINISHED -> "已到点"
          DormTimerStatus.IDLE -> ""
        },
        containerColor = accentColor.copy(alpha = 0.15f),
        contentColor = accentColor
      )
    }

    Text(
      text = if (isDone) "00:00" else snapshot.formattedRemaining,
      fontSize = 36.sp,
      lineHeight = 42.sp,
      fontWeight = FontWeight.SemiBold,
      fontFamily = FontFamily.Monospace,
      color = accentColor
    )

    LinearProgressIndicator(
      progress = { snapshot.progress.coerceIn(0f, 1f) },
      color = accentColor,
      trackColor = colors.card,
      modifier = Modifier
        .fillMaxWidth()
        .height(6.dp)
        .clip(RoundedCornerShape(999.dp))
    )

    if (isDone) {
      Text(
        text = snapshot.category.doneMessage,
        style = MaterialTheme.typography.bodySmall,
        color = colors.textSecondary
      )
      Button(
        onClick = onAcknowledge,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
      ) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(6.dp))
        Text("知道了，已完成处理")
      }
    } else {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        FilledTonalButton(
          onClick = if (snapshot.isPaused) onResume else onPause,
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.weight(1f)
        ) {
          Icon(
            imageVector = if (snapshot.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
            contentDescription = null,
            modifier = Modifier.size(17.dp)
          )
          Spacer(Modifier.width(4.dp))
          Text(if (snapshot.isPaused) "继续" else "暂停")
        }
        OutlinedButton(
          onClick = onExtend5Min,
          shape = RoundedCornerShape(10.dp)
        ) { Text("+5分") }
        OutlinedButton(
          onClick = onCancel,
          shape = RoundedCornerShape(10.dp)
        ) {
          Icon(Icons.Rounded.Close, contentDescription = "取消", modifier = Modifier.size(16.dp))
        }
      }
    }
  }
}

@Composable
private fun PickupItemRow(
  item: PickupMemoItem,
  onCopy: () -> Unit,
  onToggleDone: () -> Unit,
  onDelete: () -> Unit
) {
  val colors = LifeHubDesign.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(colors.surfaceSubtle)
      .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(
        text = item.pickupCode,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Text(
          text = item.stationName,
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        if (item.courierBrand.isNotBlank()) {
          HubBadge(text = item.courierBrand)
        }
      }
    }

    // 复制热区 ≥44dp
    Box(
      modifier = Modifier
        .size(44.dp)
        .clip(CircleShape)
        .bounceClick(haptic = GlassHapticType.TICK, onClick = onCopy),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = Icons.Rounded.ContentCopy,
        contentDescription = "复制取件码",
        tint = colors.textSecondary,
        modifier = Modifier.size(18.dp)
      )
    }

    FilledTonalButton(
      onClick = onToggleDone,
      shape = RoundedCornerShape(10.dp),
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
    ) {
      Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(15.dp))
      Spacer(Modifier.width(3.dp))
      Text("已取")
    }

    Box(
      modifier = Modifier
        .size(36.dp)
        .clip(CircleShape)
        .bounceClick(haptic = GlassHapticType.TICK, onClick = onDelete),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = Icons.Rounded.DeleteOutline,
        contentDescription = "删除",
        tint = colors.textTertiary,
        modifier = Modifier.size(17.dp)
      )
    }
  }
}

@Composable
private fun ContactMemoRow(
  contact: DormContactMemo,
  onEdit: () -> Unit,
  onDial: () -> Unit
) {
  val colors = LifeHubDesign.colors
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(13.dp))
      .background(colors.surfaceSubtle)
      .clickable(onClick = onEdit)
      .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = contact.title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
      Text(
        text = if (contact.hasPhone) contact.phoneNumber else contact.placeholderHint,
        style = if (contact.hasPhone) {
          MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
        } else {
          MaterialTheme.typography.bodySmall
        },
        color = if (contact.hasPhone) colors.accent else colors.textTertiary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }

    Box(
      modifier = Modifier
        .size(44.dp)
        .clip(CircleShape)
        .bounceClick(haptic = GlassHapticType.TICK, onClick = onEdit),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = Icons.Rounded.Edit,
        contentDescription = "编辑号码",
        tint = colors.textSecondary,
        modifier = Modifier.size(17.dp)
      )
    }

    if (contact.hasPhone) {
      Box(
        modifier = Modifier
          .size(44.dp)
          .clip(CircleShape)
          .background(colors.accentSoft)
          .bounceClick(haptic = GlassHapticType.TAP, onClick = onDial),
        contentAlignment = Alignment.Center
      ) {
        Icon(
          imageVector = Icons.Rounded.Call,
          contentDescription = "一键拨号",
          tint = colors.accent,
          modifier = Modifier.size(19.dp)
        )
      }
    }
  }
}

@Composable
private fun StatMetricCell(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
  highlight: Boolean = false
) {
  val colors = LifeHubDesign.colors
  Column(
    modifier = modifier
      .clip(RoundedCornerShape(12.dp))
      .background(if (highlight) colors.accentSoft else colors.surfaceSubtle)
      .padding(horizontal = 10.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(3.dp)
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = colors.textSecondary
    )
    Text(
      text = value,
      style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
      fontWeight = FontWeight.SemiBold,
      color = if (highlight) colors.accent else colors.textPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
private fun UsageCategoryBar(
  label: String,
  count: Int,
  ratio: Float
) {
  val colors = LifeHubDesign.colors
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween
    ) {
      Text(label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
      Text(
        text = "$count 次",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
        color = colors.textPrimary
      )
    }
    LinearProgressIndicator(
      progress = { ratio.coerceIn(0f, 1f) },
      color = colors.accent,
      trackColor = colors.surfaceSubtle,
      modifier = Modifier
        .fillMaxWidth()
        .height(5.dp)
        .clip(RoundedCornerShape(999.dp))
    )
  }
}
