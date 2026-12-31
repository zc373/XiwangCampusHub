package app.campus.lifehub.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.campus.lifehub.data.ServicePresets
import app.campus.lifehub.model.DeviceOpenChannel
import app.campus.lifehub.model.InstalledAppInfo
import app.campus.lifehub.model.LaunchMode
import app.campus.lifehub.model.LifeServiceItem
import app.campus.lifehub.model.SavedDevice
import app.campus.lifehub.model.ServiceCategory
import app.campus.lifehub.routing.QrParseResult
import app.campus.lifehub.scanner.QrImageDecoder
import app.campus.lifehub.tools.DormBundleQrRenderer
import app.campus.lifehub.ui.components.HubBadge
import app.campus.lifehub.ui.components.HubDivider
import app.campus.lifehub.ui.theme.LifeHubDesign
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QrResultBottomSheet(
  result: QrParseResult,
  existingDevice: SavedDevice? = null,
  onOpenChannel: (DeviceOpenChannel) -> Unit,
  onOpenAndSave: (name: String, channel: DeviceOpenChannel) -> Unit,
  onSaveDevice: (name: String, channel: DeviceOpenChannel) -> Unit,
  onBindAlipayAppId: (serviceId: String, appId: String) -> Unit = { _, _ -> },
  onCopyRaw: () -> Unit,
  onDismiss: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var deviceName by remember(result, existingDevice) {
    if (existingDevice != null) {
      mutableStateOf(existingDevice.name)
    } else {
      val suffix = result.deviceHint.takeIf { it.isNotBlank() && it != result.host }?.takeLast(6)
      mutableStateOf(
        if (suffix != null) "${result.platformLabel} · $suffix" else "${result.platformLabel}设备"
      )
    }
  }
  var selectedChannel by remember(result, existingDevice) {
    mutableStateOf(existingDevice?.openVia ?: result.suggestedChannel)
  }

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
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.accentSoft
        ) {
          Icon(
            imageVector = Icons.Rounded.QrCode2,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.padding(10.dp)
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "已识别：${result.platformLabel}",
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary
          )
          Text(
            text = if (result.deviceHint.isNotBlank()) "设备标识：${result.deviceHint}" else result.category.label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
        TextButton(onClick = onCopyRaw) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("复制")
        }
      }

      Text(
        text = result.rawContent,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        color = colors.textSecondary,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .background(colors.surfaceSubtle)
          .padding(12.dp)
      )

      Text(
        text = "打开通道",
        style = MaterialTheme.typography.labelLarge,
        color = colors.textPrimary
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        val channels = buildList {
          add(DeviceOpenChannel.ALIPAY_QR)
          if (result.matchedService != null) add(DeviceOpenChannel.NATIVE_APP)
          add(DeviceOpenChannel.WECHAT_COPY_SCAN)
          if (result.isWebUrl) add(DeviceOpenChannel.SYSTEM_BROWSER)
        }
        channels.forEach { ch ->
          FilterChip(
            selected = selectedChannel == ch,
            onClick = { selectedChannel = ch },
            label = { Text(ch.label) },
            leadingIcon = if (selectedChannel == ch) {
              { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
            } else null
          )
        }
      }

      if (existingDevice != null) {
        Text(
          text = "已在常用设备中：「${existingDevice.name}」，日常可从首页或下拉磁贴一键直达",
          style = MaterialTheme.typography.bodySmall,
          color = colors.success,
          fontWeight = FontWeight.Medium,
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.successSoft)
            .padding(horizontal = 12.dp, vertical = 9.dp)
        )
        Button(
          onClick = { onOpenChannel(selectedChannel) },
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
          shape = RoundedCornerShape(14.dp)
        ) {
          Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("立即打开（${selectedChannel.label}）")
        }
      } else {
        OutlinedTextField(
          value = deviceName,
          onValueChange = { deviceName = it },
          label = { Text("给设备起个名（如：宿舍淋浴 / 3楼饮水机）") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth()
        )

        Button(
          onClick = { onOpenAndSave(deviceName, selectedChannel) },
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
          shape = RoundedCornerShape(14.dp)
        ) {
          Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(Modifier.width(8.dp))
          Text("立即打开并收藏（下次免扫）")
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
          FilledTonalButton(
            onClick = { onOpenChannel(selectedChannel) },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp)
          ) {
            Text("仅本次打开")
          }
          OutlinedButton(
            onClick = { onSaveDevice(deviceName, selectedChannel) },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp)
          ) {
            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("仅收藏")
          }
        }
      }

      val matchedSvc = result.matchedService
      val detectedAppId = result.detectedAlipayAppId
      if (matchedSvc != null && detectedAppId != null && matchedSvc.alipayAppId != detectedAppId) {
        OutlinedButton(
          onClick = { onBindAlipayAppId(matchedSvc.id, detectedAppId) },
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(12.dp)
        ) {
          Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text("记住「${matchedSvc.name}」小程序 ID（$detectedAppId）")
        }
      }

      Spacer(Modifier.height(8.dp))
    }
  }
}

@Composable
fun ManualQrDialog(
  onAnalyze: (String) -> Unit,
  onDismiss: () -> Unit
) {
  var text by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(22.dp),
    title = { Text("粘贴设备码或室友分享码") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "支持住理生活、慧生活798、U净、海尔洗衣二维码链接，以及希望校园室友分享码（XWCB1:...）。",
          style = MaterialTheme.typography.bodySmall,
          color = LifeHubDesign.colors.textSecondary
        )
        OutlinedTextField(
          value = text,
          onValueChange = { text = it },
          placeholder = { Text("https://... 或 XWCB1:...") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth()
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { if (text.isNotBlank()) onAnalyze(text.trim()) },
        enabled = text.isNotBlank()
      ) {
        Text("识别")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("取消") }
    }
  )
}

/**
 * 整套宿舍设备分享二维码弹窗：让室友扫一次即可批量导入并自动去重合并。
 */
@Composable
fun DormShareBundleDialog(
  deviceCount: Int,
  encodedPayload: String,
  onCopyPayload: () -> Unit,
  onDismiss: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val qrBitmap = remember(encodedPayload) {
    if (encodedPayload.isBlank()) null
    else DormBundleQrRenderer.renderBitmap(encodedPayload, sizePx = 680).getOrNull()
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = RoundedCornerShape(24.dp),
    title = { Text("分享整套宿舍设备（共 $deviceCount 台）") },
    text = {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
      ) {
        if (qrBitmap != null) {
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(0.8.dp, colors.border)
          ) {
            Image(
              bitmap = qrBitmap.asImageBitmap(),
              contentDescription = "宿舍设备一键分享二维码",
              contentScale = ContentScale.Fit,
              modifier = Modifier
                .size(228.dp)
                .padding(12.dp)
            )
          }
        } else {
          Text(
            text = "设备内容较长，无法生成单个二维码，请点下方「复制分享码」微信发给室友粘贴导入。",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
          )
        }
        Text(
          text = "让室友打开希望校园「扫一扫」扫描此码，即可一次批量导入全部宿舍设备，自动去重且绝不覆盖室友原有设备。",
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary,
          textAlign = TextAlign.Center
        )
      }
    },
    confirmButton = {
      Button(onClick = onDismiss) { Text("完成") }
    },
    dismissButton = {
      TextButton(onClick = onCopyPayload) {
        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text("复制分享码")
      }
    }
  )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ServiceConfigSheet(
  service: LifeServiceItem,
  installedPkg: String?,
  devices: List<SavedDevice>,
  installedApps: List<InstalledAppInfo> = emptyList(),
  onRequestLoadApps: () -> Unit = {},
  onSave: (LifeServiceItem) -> Unit,
  onPinToDesktop: () -> Unit,
  onDelete: () -> Unit,
  onDismiss: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var name by remember(service) { mutableStateOf(service.name) }
  var subtitle by remember(service) { mutableStateOf(service.subtitle) }
  var category by remember(service) { mutableStateOf(service.category) }
  var preferredMode by remember(service) { mutableStateOf(service.preferredMode) }
  var boundDeviceId by remember(service) { mutableStateOf(service.boundDeviceId) }
  var alipayAppId by remember(service) { mutableStateOf(service.alipayAppId) }
  var alipayKeyword by remember(service) { mutableStateOf(service.alipaySearchKeyword) }
  var webUrl by remember(service) { mutableStateOf(service.webUrl) }
  var customScheme by remember(service) { mutableStateOf(service.customScheme) }
  var pkgText by remember(service) { mutableStateOf(service.packageNames.joinToString(", ")) }
  var showAdvanced by remember { mutableStateOf(false) }
  var showPickApp by remember { mutableStateOf(false) }
  var pickAppQuery by remember { mutableStateOf("") }

  LaunchedEffect(showPickApp) {
    if (showPickApp) onRequestLoadApps()
  }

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
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "配置「${service.name}」",
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary
          )
          Text(
            text = if (installedPkg != null) "已关联应用：$installedPkg" else "暂未匹配到本机应用",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
          )
        }
        TextButton(onClick = onPinToDesktop) {
          Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text("放桌面")
        }
      }

      FilledTonalButton(
        onClick = { showPickApp = !showPickApp },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp)
      ) {
        Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (showPickApp) "收起本机应用列表" else "手动绑定手机里已安装的对应软件")
      }

      if (showPickApp) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceSubtle)
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          OutlinedTextField(
            value = pickAppQuery,
            onValueChange = { pickAppQuery = it },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = { Text("搜：住理 / 慧生活 / 798 / U净") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          val filtered = remember(installedApps, pickAppQuery) {
            val q = pickAppQuery.trim().lowercase()
            if (q.isBlank()) installedApps.take(12)
            else installedApps.filter {
              it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }.take(12)
          }
          filtered.forEach { app ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.card)
                .clickable {
                  val existing = pkgText.split(",", "，", " ").map { it.trim() }.filter { it.isNotBlank() }
                  pkgText = (listOf(app.packageName) + existing).distinct().joinToString(", ")
                  preferredMode = LaunchMode.NATIVE_APP
                  showPickApp = false
                }
                .padding(horizontal = 12.dp, vertical = 9.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              Text("绑定", style = MaterialTheme.typography.labelMedium, color = colors.accent)
            }
          }
        }
      }

      Text("所属分组", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ServiceCategory.entries.forEach { cat ->
          FilterChip(
            selected = category == cat,
            onClick = { category = cat },
            label = { Text(cat.label) }
          )
        }
      }

      Text("首选打开方式", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LaunchMode.entries.forEach { mode ->
          FilterChip(
            selected = preferredMode == mode,
            onClick = { preferredMode = mode },
            label = { Text(mode.label) }
          )
        }
      }
      Text(preferredMode.summary, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)

      if (devices.isNotEmpty()) {
        HubDivider()
        Text("绑定常用设备（点击直达）", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
          FilterChip(selected = boundDeviceId == null, onClick = { boundDeviceId = null }, label = { Text("不绑定") })
          devices.forEach { dev ->
            FilterChip(selected = boundDeviceId == dev.id, onClick = { boundDeviceId = dev.id }, label = { Text(dev.name) })
          }
        }
      }

      HubDivider()

      OutlinedTextField(
        value = alipayAppId,
        onValueChange = { alipayAppId = it },
        label = { Text("支付宝小程序 AppID（可选）") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
      )
      OutlinedTextField(
        value = webUrl,
        onValueChange = { webUrl = it },
        label = { Text("网页 H5 链接（浏览器打开时使用）") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
      )

      TextButton(onClick = { showAdvanced = !showAdvanced }) {
        Text(if (showAdvanced) "收起高级设置" else "展开名称、包名与自定义协议设置")
      }

      if (showAdvanced) {
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("卡片名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = subtitle, onValueChange = { subtitle = it }, label = { Text("副标题") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = alipayKeyword, onValueChange = { alipayKeyword = it }, label = { Text("支付宝兜底搜索词") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = pkgText, onValueChange = { pkgText = it }, label = { Text("Android 包名（多个逗号分隔）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = customScheme, onValueChange = { customScheme = it }, label = { Text("自定义 URL Scheme（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
          onClick = onDelete,
          colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.danger),
          border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.45f)),
          shape = RoundedCornerShape(12.dp)
        ) {
          Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(17.dp))
          Spacer(Modifier.width(4.dp))
          Text("移除")
        }
        Button(
          onClick = {
            val pkgs = pkgText.split(",", "，", " ").map { it.trim() }.filter { it.isNotBlank() }
            onSave(
              service.copy(
                name = name.trim().ifBlank { service.name },
                subtitle = subtitle.trim(),
                category = category,
                preferredMode = preferredMode,
                boundDeviceId = boundDeviceId,
                alipayAppId = alipayAppId.trim(),
                alipaySearchKeyword = alipayKeyword.trim(),
                webUrl = webUrl.trim(),
                customScheme = customScheme.trim(),
                packageNames = pkgs
              )
            )
          },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.weight(1f)
        ) {
          Text("保存配置")
        }
      }
      Spacer(Modifier.height(10.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DeviceEditSheet(
  device: SavedDevice,
  onSave: (SavedDevice) -> Unit,
  onPinToDesktop: () -> Unit,
  onCopyQr: () -> Unit,
  onDelete: () -> Unit,
  onDismiss: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var name by remember(device) { mutableStateOf(device.name) }
  var channel by remember(device) {
    mutableStateOf(
      if (device.openVia == DeviceOpenChannel.WEBVIEW) DeviceOpenChannel.SYSTEM_BROWSER else device.openVia
    )
  }
  var showQrDialog by remember { mutableStateOf(false) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = colors.card,
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text("管理常用设备", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
        Row {
          TextButton(onClick = { showQrDialog = true }) {
            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(3.dp))
            Text("亮码")
          }
          TextButton(onClick = onCopyQr) { Text("复制码") }
          TextButton(onClick = onPinToDesktop) {
            Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(3.dp))
            Text("放桌面")
          }
        }
      }

      OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("设备名称") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
      )

      Text("打开通道", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DeviceOpenChannel.entries
          .filterNot { it == DeviceOpenChannel.WEBVIEW }
          .forEach { ch ->
            FilterChip(
              selected = channel == ch,
              onClick = { channel = ch },
              label = { Text(ch.label) }
            )
          }
      }
      Text(channel.summary, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
          onClick = onDelete,
          colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.danger),
          border = BorderStroke(1.dp, colors.danger.copy(alpha = 0.45f)),
          shape = RoundedCornerShape(12.dp)
        ) { Text("删除") }
        Button(
          onClick = {
            onSave(device.copy(name = name.trim().ifBlank { device.name }, openVia = channel))
          },
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.weight(1f)
        ) { Text("保存") }
      }
      Spacer(Modifier.height(10.dp))
    }
  }

  if (showQrDialog) {
    val qrBitmap = remember(device.rawQrContent) {
      QrImageDecoder.encodeQrBitmap(device.rawQrContent, sizePx = 640)
    }
    AlertDialog(
      onDismissRequest = { showQrDialog = false },
      shape = RoundedCornerShape(22.dp),
      title = { Text("分享设备码 · ${device.name}") },
      text = {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.fillMaxWidth()
        ) {
          if (qrBitmap != null) {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = Color.White,
              border = BorderStroke(0.8.dp, colors.border)
            ) {
              Image(
                bitmap = qrBitmap.asImageBitmap(),
                contentDescription = "设备二维码",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .size(220.dp)
                  .padding(12.dp)
              )
            }
          } else {
            Text(
              text = "当前设备内容过长或无法生成二维码，可直接点“复制原码”发给室友。",
              style = MaterialTheme.typography.bodySmall,
              color = colors.textSecondary
            )
          }
          Text(
            text = "让室友打开希望校园「扫一扫」扫描此码，即可一键收藏这台${device.category.label}设备。",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            textAlign = TextAlign.Center
          )
        }
      },
      confirmButton = { TextButton(onClick = { showQrDialog = false }) { Text("关闭") } },
      dismissButton = {
        TextButton(onClick = {
          onCopyQr()
          showQrDialog = false
        }) { Text("复制原码") }
      }
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddServiceSheet(
  existingServiceIds: Set<String>,
  catalogInstalledIds: Set<String>,
  installedApps: List<InstalledAppInfo>,
  onRequestLoadApps: () -> Unit,
  onAddTemplate: (LifeServiceItem) -> Unit,
  onAddInstalledApp: (InstalledAppInfo, ServiceCategory) -> Unit,
  onAddCustom: (LifeServiceItem) -> Unit,
  onDismiss: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var tabIndex by remember { mutableIntStateOf(0) }
  var catalogFilter by remember { mutableStateOf<ServiceCategory?>(null) }
  var appQuery by remember { mutableStateOf("") }
  var appCategory by remember { mutableStateOf(ServiceCategory.CAMPUS) }

  var customName by remember { mutableStateOf("") }
  var customSubtitle by remember { mutableStateOf("自定义校园入口") }
  var customCategory by remember { mutableStateOf(ServiceCategory.CAMPUS) }
  var customWebUrl by remember { mutableStateOf("") }
  var customPkg by remember { mutableStateOf("") }
  var customAlipayId by remember { mutableStateOf("") }
  var customKeyword by remember { mutableStateOf("") }

  LaunchedEffect(tabIndex) {
    if (tabIndex == 1) onRequestLoadApps()
  }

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
      Text("添加校园服务", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)

      val tabs = listOf("主流校园库", "本机应用", "自定义")
      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        tabs.forEachIndexed { idx, label ->
          SegmentedButton(
            selected = tabIndex == idx,
            onClick = { tabIndex = idx },
            shape = SegmentedButtonDefaults.itemShape(index = idx, count = tabs.size)
          ) {
            Text(label, maxLines = 1)
          }
        }
      }

      when (tabIndex) {
        0 -> {
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            FilterChip(selected = catalogFilter == null, onClick = { catalogFilter = null }, label = { Text("全部") })
            ServiceCategory.entries.forEach { cat ->
              FilterChip(
                selected = catalogFilter == cat,
                onClick = { catalogFilter = if (catalogFilter == cat) null else cat },
                label = { Text(cat.label) }
              )
            }
          }

          val templates = remember(existingServiceIds, catalogInstalledIds, catalogFilter) {
            ServicePresets.allCampusCatalog()
              .filter { catalogFilter == null || it.category == catalogFilter }
              .sortedByDescending { it.id in catalogInstalledIds }
          }

          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            templates.forEach { tpl ->
              val alreadyAdded = tpl.id in existingServiceIds
              val installedOnPhone = tpl.id in catalogInstalledIds
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .background(colors.surfaceSubtle)
                  .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
              ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tpl.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = colors.textPrimary)
                    if (installedOnPhone) {
                      HubBadge(text = "已装", containerColor = colors.accentSoft, contentColor = colors.accent)
                    }
                  }
                  Text(
                    "${tpl.category.label} · ${tpl.subtitle}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                  )
                }
                FilledTonalButton(
                  onClick = { onAddTemplate(tpl) },
                  enabled = !alreadyAdded,
                  shape = RoundedCornerShape(10.dp)
                ) {
                  Text(if (alreadyAdded) "已添加" else "添加")
                }
              }
            }
          }
        }

        1 -> {
          OutlinedTextField(
            value = appQuery,
            onValueChange = { appQuery = it },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = { Text("搜索本机校园或生活应用") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
          )
          Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            ServiceCategory.entries.forEach { cat ->
              FilterChip(selected = appCategory == cat, onClick = { appCategory = cat }, label = { Text("分组：${cat.label}") })
            }
          }
          val filtered = remember(installedApps, appQuery) {
            val q = appQuery.trim().lowercase()
            val list = if (q.isBlank()) installedApps else installedApps.filter {
              it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
            list.take(20)
          }
          if (filtered.isEmpty()) {
            Text(
              text = if (installedApps.isEmpty()) "正在读取本机应用列表…" else "没有找到匹配应用",
              style = MaterialTheme.typography.bodySmall,
              color = colors.textSecondary
            )
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              filtered.forEach { app ->
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceSubtle)
                    .clickable { onAddInstalledApp(app, appCategory) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                  Icon(Icons.Rounded.Apps, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(app.label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                  Icon(Icons.Rounded.Add, contentDescription = "添加", tint = colors.textSecondary)
                }
              }
            }
          }
        }

        else -> {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(value = customName, onValueChange = { customName = it }, label = { Text("服务名称 *") }, placeholder = { Text("例如：宿舍电费 / 校内热水") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = customSubtitle, onValueChange = { customSubtitle = it }, label = { Text("简短说明") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              ServiceCategory.entries.forEach { cat ->
                FilterChip(selected = customCategory == cat, onClick = { customCategory = cat }, label = { Text(cat.label) })
              }
            }
            OutlinedTextField(value = customWebUrl, onValueChange = { customWebUrl = it }, label = { Text("网页链接（浏览器打开）") }, placeholder = { Text("https://...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = customAlipayId, onValueChange = { customAlipayId = it }, label = { Text("支付宝小程序 AppID（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = customKeyword, onValueChange = { customKeyword = it }, label = { Text("支付宝快捷搜索词（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = customPkg, onValueChange = { customPkg = it }, label = { Text("Android 包名（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(
              onClick = {
                val hasWeb = customWebUrl.trim().startsWith("http")
                val mode = when {
                  hasWeb && customPkg.isBlank() && customAlipayId.isBlank() -> LaunchMode.WEBVIEW
                  customAlipayId.isNotBlank() && customPkg.isBlank() -> LaunchMode.ALIPAY_MINI_APP
                  else -> LaunchMode.AUTO_SMART
                }
                val accent = when (customCategory) {
                  ServiceCategory.SHOWER -> 0xFF0284C7
                  ServiceCategory.DRINK -> 0xFF0D9488
                  ServiceCategory.LAUNDRY -> 0xFF6366F1
                  ServiceCategory.CAMPUS -> 0xFFD97706
                  ServiceCategory.TOOL -> 0xFF0891B2
                }
                onAddCustom(
                  LifeServiceItem(
                    id = "custom_${UUID.randomUUID().toString().take(8)}",
                    name = customName.trim(),
                    subtitle = customSubtitle.trim(),
                    category = customCategory,
                    accentHex = accent,
                    packageNames = customPkg.split(",", "，").map { it.trim() }.filter { it.isNotBlank() },
                    alipayAppId = customAlipayId.trim(),
                    alipaySearchKeyword = customKeyword.trim().ifBlank { customName.trim() },
                    webUrl = customWebUrl.trim(),
                    preferredMode = mode
                  )
                )
              },
              enabled = customName.isNotBlank(),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth()
            ) { Text("添加到首页") }
          }
        }
      }
      Spacer(Modifier.height(10.dp))
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OnboardingCampusSheet(
  catalogInstalledIds: Set<String>,
  onComplete: (Set<String>) -> Unit,
  onSkip: () -> Unit
) {
  val colors = LifeHubDesign.colors
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val selectableCatalog = remember {
    ServicePresets.allCampusCatalog().filterNot { it.category == ServiceCategory.TOOL }
  }
  val groupedCatalog = remember(selectableCatalog) {
    listOf(
      ServiceCategory.SHOWER,
      ServiceCategory.DRINK,
      ServiceCategory.LAUNDRY,
      ServiceCategory.CAMPUS
    ).map { cat -> cat to selectableCatalog.filter { it.category == cat } }
      .filter { it.second.isNotEmpty() }
  }

  var selectedIds by remember {
    val initial = catalogInstalledIds.filter { id -> selectableCatalog.any { it.id == id } }.toSet()
    mutableStateOf(if (initial.isNotEmpty()) initial else setOf("zhuli_shower", "life798", "ujing"))
  }

  ModalBottomSheet(
    onDismissRequest = onSkip,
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
      verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("定制你的希望校园首页", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
        Text(
          text = if (catalogInstalledIds.isNotEmpty()) {
            "已自动识别本机安装的校园服务并勾选，按实际使用情况增删即可。"
          } else {
            "勾选日常使用的洗浴、饮水与洗衣服务，希望校园将为你精简首页并绑定下拉磁贴。"
          },
          style = MaterialTheme.typography.bodySmall,
          color = colors.textSecondary
        )
      }

      groupedCatalog.forEach { (cat, items) ->
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(cat.label, style = MaterialTheme.typography.labelLarge, color = colors.accent)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { svc ->
              val isSelected = svc.id in selectedIds
              val isInstalled = svc.id in catalogInstalledIds
              FilterChip(
                selected = isSelected,
                onClick = { selectedIds = if (isSelected) selectedIds - svc.id else selectedIds + svc.id },
                label = { Text(if (isInstalled) "${svc.name} · 已装" else svc.name) },
                leadingIcon = if (isSelected) {
                  { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null
              )
            }
          }
        }
      }

      Button(
        onClick = { onComplete(selectedIds) },
        enabled = selectedIds.isNotEmpty(),
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp),
        shape = RoundedCornerShape(14.dp)
      ) {
        Text("生成我的希望校园首页（已选 ${selectedIds.size} 项）")
      }

      TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
        Text("跳过，先使用默认精选配置", color = colors.textSecondary)
      }
      Spacer(Modifier.height(6.dp))
    }
  }
}
