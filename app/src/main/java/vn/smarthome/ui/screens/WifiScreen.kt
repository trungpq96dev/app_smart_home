package vn.smarthome.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SignalWifi4Bar
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import vn.smarthome.data.wifi.ConnectionLog
import vn.smarthome.data.wifi.SecuritySetting
import vn.smarthome.data.wifi.WifiDevice
import vn.smarthome.data.wifi.WifiState
import vn.smarthome.ui.components.BarChart
import vn.smarthome.ui.components.Dot
import vn.smarthome.ui.components.IconBadge
import vn.smarthome.ui.components.SmartCard
import vn.smarthome.ui.components.StatusPill
import vn.smarthome.ui.components.ThinBar
import vn.smarthome.ui.shell.TopBar
import vn.smarthome.ui.theme.Dim
import vn.smarthome.ui.theme.SH
import vn.smarthome.ui.theme.SHType
import vn.smarthome.ui.theme.tint

/**
 * Man quan ly WiFi & Router — 100% DU LIEU THAT (MQTT wifi/# + RSSI may tinh bang).
 * Khong nap so mau tu DemoData; muc nao router khong cap thi hien "—" hoac noi ro.
 *
 * 5 tab:
 *   0 - Tong quan
 *   1 - Thiet bi ket noi
 *   2 - Thong ke su dung
 *   3 - Bao mat
 *   4 - Quan ly nang cao
 */
@Composable
fun WifiScreen(
    wifi: WifiState = WifiState(),
    onBack: () -> Unit,
    onScan: () -> Unit = {},
    onReboot: () -> Unit = {},
    onToggleTrusted: (String) -> Unit = {},
    onAllowMac: (String) -> Unit = {},
    onDismissUnknown: (String) -> Unit = {},
    onToggleSecurity: (String) -> Unit = {},
    onClearLogs: () -> Unit = {},
    onNotice: (String) -> Unit = {},
    onYeuCauPinAdmin: (String, () -> Unit) -> Unit = { _, fn -> fn() },
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var daBamReboot by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {

        // ---- Top bar ----
        TopBar(title = "", onBack = onBack) {
            if (!wifi.isRealData) {
                StatusPill(
                    if (wifi.trangThai == "loi") "Lỗi đọc Router" else "Chưa có dữ liệu",
                    if (wifi.trangThai == "loi") SH.Red else SH.Amber,
                )
            } else {
                val online = wifi.info.isConnected
                StatusPill(if (online) "Đã kết nối" else "Mất kết nối", if (online) SH.Green else SH.Red)
                Spacer(Modifier.width(6.dp))
                Text(
                    "SSID: ${wifi.info.ssid.ifBlank { "—" }}  |  Bảo mật: ${wifi.info.security.ifBlank { "—" }}",
                    style = SHType.Caption,
                    color = SH.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!wifi.capNhat.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text("Cập nhật: ${wifi.capNhat}", style = SHType.Caption, color = SH.TextOff, maxLines = 1)
                }
            }
        }

        // Tieu de phu ngay duoi TopBar
        Row(
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(Icons.Filled.Wifi, SH.Purple, size = 34.dp, iconSize = 19.dp)
            Spacer(Modifier.width(8.dp))
            Text("WiFi gia đình", style = SHType.PageTitle, color = SH.Text, maxLines = 1)
            if (wifi.isRealData && wifi.info.model.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                StatusPill(wifi.info.model, SH.Blue, showDot = false)
            }
            if (daBamReboot) {
                Spacer(Modifier.width(10.dp))
                StatusPill("Đã gửi lệnh khởi động lại router...", SH.Amber)
            }
        }

        // ---- Body: tab trai + noi dung phai ----
        Row(
            Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
        ) {
            // Tab trai
            Column(
                Modifier.width(136.dp).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                val tabs = listOf(
                    "Tổng quan" to Icons.Filled.Assessment,
                    "Thiết bị kết nối" to Icons.Filled.Devices,
                    "Thống kê sử dụng" to Icons.Filled.BarChart,
                    "Bảo mật" to Icons.Filled.Security,
                    "Quản lý nâng cao" to Icons.Filled.Settings,
                )
                tabs.forEachIndexed { i, (label, icon) ->
                    WifiTab(
                        label = label,
                        icon = icon,
                        selected = i == selectedTab,
                        onClick = { selectedTab = i },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        badge = if (i == 3 && wifi.unknownDevices.isNotEmpty()) wifi.unknownDevices.size else null,
                    )
                }
            }

            // Noi dung phai
            Column(Modifier.weight(1f).fillMaxHeight()) {
                when (selectedTab) {
                    0 -> TongQuanContent(
                        wifi = wifi,
                        onOpenDevices = { selectedTab = 1 },
                        onOpenSecurity = { selectedTab = 3 },
                        onScanClick = onScan,
                        onRebootClick = {
                            onYeuCauPinAdmin("Khởi động lại Router WiFi") {
                                daBamReboot = true
                                onReboot()
                            }
                        },
                        onNotice = onNotice,
                    )
                    1 -> ThietBiKetNoiContent(
                        wifi = wifi,
                        onToggleTrusted = onToggleTrusted,
                    )
                    2 -> ThongKeSuDungContent(wifi = wifi)
                    3 -> BaoMatContent(
                        wifi = wifi,
                        onScanClick = onScan,
                        onAllowMac = onAllowMac,
                        onDismissUnknown = onDismissUnknown,
                        onToggleTrusted = onToggleTrusted,
                        onToggleSecurity = onToggleSecurity,
                        onClearLogs = onClearLogs,
                    )
                    4 -> QuanLyNangCaoContent(
                        wifi = wifi,
                        onScanClick = onScan,
                        onRebootClick = {
                            onYeuCauPinAdmin("Khởi động lại Router WiFi") {
                                daBamReboot = true
                                onReboot()
                            }
                        },
                    )
                }
            }
        }
    }
}

// =====================================================================
//  TAB 0: TONG QUAN
// =====================================================================

@Composable
private fun ColumnScope.TongQuanContent(
    wifi: WifiState,
    onOpenDevices: () -> Unit,
    onOpenSecurity: () -> Unit,
    onScanClick: () -> Unit,
    onRebootClick: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current

    // ---- Hang 1: 4 stat tile (100% so that, thieu thi hien "—") ----
    Row(
        Modifier.fillMaxWidth().height(84.dp),
        horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
    ) {
        // 1. Tin hieu WiFi do truc tiep tren may tinh bang Android
        val sig = wifi.effectiveSignalDbm
        val sigColor = when {
            sig == null -> SH.TextOff
            sig >= -67 -> SH.Green
            sig >= -79 -> SH.Amber
            else -> SH.Red
        }
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                IconBadge(Icons.Filled.Wifi, SH.Purple, size = 24.dp, iconSize = 14.dp)
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(sig?.toString() ?: "—", style = SHType.Value, color = SH.Text, maxLines = 1)
                    if (sig != null) {
                        Text("dBm", style = SHType.Label, color = SH.TextDim, modifier = Modifier.padding(start = 2.dp, bottom = 3.dp))
                    }
                }
                Text("Tín hiệu (Tablet)", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
                Spacer(Modifier.height(2.dp))
                StatusPill(
                    if (sig != null) wifi.effectiveSignalLabel else "Chưa đo",
                    sigColor,
                )
            }
        }

        // 2. Tai xuong WAN (neu router ho tro byte counter) hoac Link speed cua tablet
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                IconBadge(Icons.Filled.ArrowDownward, SH.Blue, size = 24.dp, iconSize = 14.dp)
                Spacer(Modifier.height(2.dp))
                val dl = wifi.info.downloadMbps
                if (dl != null) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("%.1f".format(dl), style = SHType.Value, color = SH.Text, maxLines = 1)
                        Text("Mb/s", style = SHType.Label, color = SH.TextDim, modifier = Modifier.padding(start = 2.dp, bottom = 3.dp))
                    }
                    Text("Tốc độ tải xuống", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
                } else {
                    val link = wifi.tabletSignal.linkSpeedMbps
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(link?.toString() ?: "—", style = SHType.Value, color = SH.Text, maxLines = 1)
                        if (link != null) {
                            Text("Mb/s", style = SHType.Label, color = SH.TextDim, modifier = Modifier.padding(start = 2.dp, bottom = 3.dp))
                        }
                    }
                    Text(
                        if (link != null) "Link WiFi (Tablet)" else "Tải xuống WAN",
                        style = SHType.Caption, color = SH.TextDim, maxLines = 1,
                    )
                    if (link == null && wifi.isRealData) {
                        Text("Router không báo", style = SHType.Caption, color = SH.TextOff, maxLines = 1)
                    }
                }
            }
        }

        // 3. Tai len WAN (chi hien so khi router bao, khong bia)
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                IconBadge(Icons.Filled.ArrowUpward, SH.Green, size = 24.dp, iconSize = 14.dp)
                Spacer(Modifier.height(2.dp))
                val ul = wifi.info.uploadMbps
                if (ul != null) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("%.1f".format(ul), style = SHType.Value, color = SH.Text, maxLines = 1)
                        Text("Mb/s", style = SHType.Label, color = SH.TextDim, modifier = Modifier.padding(start = 2.dp, bottom = 3.dp))
                    }
                    Text("Tốc độ tải lên", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
                } else {
                    Text(
                        if (wifi.isRealData) "${wifi.info.uptimeDays}d ${wifi.info.uptimeHours}h" else "—",
                        style = SHType.Value,
                        color = SH.Text,
                        maxLines = 1,
                    )
                    Text("Thời gian chạy Router", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
                }
            }
        }

        // 4. Thiet bi ket noi that
        val onlineCount = wifi.devices.count { it.isOnline && !it.blocked }
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                IconBadge(Icons.Filled.People, SH.Purple, size = 24.dp, iconSize = 14.dp)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (wifi.isRealData) "$onlineCount/${wifi.devices.size}" else "—",
                    style = SHType.Value,
                    color = SH.Text,
                    maxLines = 1,
                )
                Text("Thiết bị Online", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
            }
        }
    }

    Spacer(Modifier.height(Dim.CardGap))

    // ---- Hang 2: Bieu do 24h THAT (luu luong neu router cap, hoac so thiet bi online 24h) ----
    SmartCard(Modifier.fillMaxWidth().weight(1f), padding = 10.dp) {
        val hasTraffic = wifi.hasTrafficStats && wifi.usageChart24h.isNotEmpty()
        val hasOnlineHistory = wifi.onlineHistory24h.any { it > 0 }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.BarChart, null, tint = SH.TextDim, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                when {
                    hasTraffic -> "Biểu đồ lưu lượng WAN (24 giờ qua, MB)"
                    hasOnlineHistory -> "Biểu đồ thiết bị kết nối (24 giờ qua)"
                    else -> "Biểu đồ hoạt động mạng (24h)"
                },
                style = SHType.CardTitle,
                color = SH.Text,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            if (hasTraffic) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(SH.Blue, 6.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("Tổng MB/giờ", style = SHType.Caption, color = SH.TextDim)
                }
            } else if (hasOnlineHistory) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(SH.Teal, 6.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("Số thiết bị online", style = SHType.Caption, color = SH.TextDim)
                }
            }
        }
        Spacer(Modifier.height(6.dp))

        when {
            hasTraffic -> {
                BarChart(
                    values = wifi.usageChart24h,
                    labels = List(wifi.usageChart24h.size) { i -> if (i % 4 == 0) "%02d:00".format(i) else "" },
                    color = SH.Blue,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
            hasOnlineHistory -> {
                val labels = if (wifi.onlineHistory24hLabels.size == wifi.onlineHistory24h.size) {
                    wifi.onlineHistory24hLabels
                } else {
                    List(wifi.onlineHistory24h.size) { i -> if (i % 4 == 0) "%02dh".format(i) else "" }
                }
                BarChart(
                    values = wifi.onlineHistory24h.map { it.toFloat() },
                    labels = labels,
                    color = SH.Teal,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
            else -> {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Info, null, tint = SH.TextOff, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (!wifi.isRealData) "Chưa nhận dữ liệu từ wifi_collector (topic wifi/#)"
                            else "Đang tích lũy dữ liệu lịch sử 24 giờ từ Router...",
                            style = SHType.Body,
                            color = SH.TextDim,
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(Dim.CardGap))

    // ---- Hang 3: 3 cot duoi ----
    Row(
        Modifier.fillMaxWidth().height(150.dp),
        horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
    ) {
        // Cot 1: Danh sach thiet bi that
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (wifi.isRealData) "Thiết bị kết nối (${wifi.devices.size})" else "Thiết bị kết nối",
                    style = SHType.CardTitle,
                    color = SH.Text,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "Xem tất cả →",
                    style = SHType.Label,
                    color = SH.Blue,
                    maxLines = 1,
                    modifier = Modifier.clickable(onClick = onOpenDevices),
                )
            }
            Spacer(Modifier.height(4.dp))
            if (!wifi.isRealData || wifi.devices.isEmpty()) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        if (!wifi.isRealData) "Chưa có dữ liệu từ router" else "Không có thiết bị nào",
                        style = SHType.Caption,
                        color = SH.TextOff,
                    )
                }
            } else {
                val hienThi = wifi.devices.sortedByDescending { it.isOnline }.take(4)
                hienThi.forEach { dev ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(dev.icon, null, tint = SH.TextDim, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Column(Modifier.weight(1f)) {
                            Text(dev.name, style = SHType.Caption, color = SH.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(dev.ip, style = SHType.Caption, color = SH.TextOff, maxLines = 1, fontFamily = FontFamily.Monospace)
                        }
                        StatusPill(if (dev.isOnline) "Online" else "Offline", if (dev.isOnline) SH.Green else SH.TextOff)
                    }
                }
            }
        }

        // Cot 2: Thong tin mang + Trang thai Internet
        Column(
            Modifier.weight(0.75f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(Dim.CardGap),
        ) {
            SmartCard(Modifier.fillMaxWidth().weight(1f), padding = 8.dp) {
                Text("Thông tin mạng", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                Spacer(Modifier.height(3.dp))
                val info = listOf(
                    "SSID:" to wifi.info.ssid.ifBlank { "—" },
                    "IP Router:" to wifi.info.ipRouter.ifBlank { "—" },
                    "WAN IP:" to wifi.info.wanIp.ifBlank { "—" },
                    "DNS:" to wifi.info.dns.ifBlank { "—" },
                    "Gateway:" to wifi.info.gateway.ifBlank { "—" },
                )
                info.forEach { (k, v) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = v != "—") {
                                clipboard.setText(AnnotatedString(v))
                                onNotice("Đã sao chép $k $v")
                            }
                            .padding(vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(k, style = SHType.Caption, color = SH.TextDim, modifier = Modifier.width(56.dp))
                        Text(v, style = SHType.Caption, color = SH.Text, maxLines = 1, modifier = Modifier.weight(1f), overflow = TextOverflow.Ellipsis)
                        if (v != "—") {
                            Icon(Icons.Filled.ContentCopy, null, tint = SH.TextOff, modifier = Modifier.size(11.dp))
                        }
                    }
                }
            }
            SmartCard(Modifier.fillMaxWidth().weight(0.55f), padding = 8.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val hasData = wifi.isRealData
                    val online = hasData && wifi.info.isConnected
                    Icon(
                        if (!hasData) Icons.Filled.Info else Icons.Filled.CheckCircle,
                        null,
                        tint = when {
                            !hasData -> SH.Amber
                            online -> SH.Green
                            else -> SH.Red
                        },
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Column {
                        Text(
                            when {
                                !hasData -> "Chưa có dữ liệu WAN"
                                online -> "Internet trực tuyến"
                                else -> "Mất kết nối Internet"
                            },
                            style = SHType.BodyMed,
                            color = when {
                                !hasData -> SH.Amber
                                online -> SH.Green
                                else -> SH.Red
                            },
                            maxLines = 1,
                        )
                        Text(
                            if (hasData) "Uptime: ${wifi.info.uptimeDays} ngày ${wifi.info.uptimeHours} giờ"
                            else "Chờ wifi_collector gửi MQTT",
                            style = SHType.Caption,
                            color = SH.TextOff,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Cot 3: Cong cu nhanh + Canh bao
        Column(
            Modifier.weight(0.7f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(Dim.CardGap),
        ) {
            SmartCard(Modifier.fillMaxWidth().weight(1f), padding = 8.dp) {
                Text("Công cụ nhanh", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    WifiToolButton(Icons.Filled.Radar, "Quét\nngay", SH.Teal, onClick = onScanClick)
                    WifiToolButton(Icons.Filled.Refresh, "Khởi động\nlại", SH.Blue, onClick = onRebootClick)
                    WifiToolButton(Icons.Filled.Shield, "Mở tab\nbảo mật", SH.Green, onClick = onOpenSecurity)
                }
                Spacer(Modifier.weight(1f))
            }
            SmartCard(Modifier.fillMaxWidth().weight(0.55f), padding = 8.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Cảnh báo", style = SHType.CardTitle, color = SH.Text, maxLines = 1, modifier = Modifier.weight(1f))
                    Text(
                        "Xem thêm →",
                        style = SHType.Label,
                        color = SH.Blue,
                        maxLines = 1,
                        modifier = Modifier.clickable(onClick = onOpenSecurity),
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val ok = wifi.unknownDevices.isEmpty()
                    Icon(
                        if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                        null,
                        tint = if (ok) SH.Green else SH.Amber,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        when {
                            !wifi.isRealData -> "Chưa có dữ liệu giám sát"
                            ok -> "Không có thiết bị lạ"
                            else -> "Có ${wifi.unknownDevices.size} thiết bị mới cần duyệt"
                        },
                        style = SHType.Caption,
                        color = if (ok) SH.TextDim else SH.Amber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

// =====================================================================
//  TAB 1: THIET BI KET NOI
// =====================================================================

@Composable
private fun ColumnScope.ThietBiKetNoiContent(
    wifi: WifiState,
    onToggleTrusted: (String) -> Unit,
) {
    var filter by remember { mutableStateOf("all") }

    val allDevices = wifi.devices
    val onlineCount = allDevices.count { it.isOnline && !it.blocked }
    val offlineCount = allDevices.size - onlineCount
    val newCount = allDevices.count { it.isNew }

    // ---- Hang 1: 4 stat cards ----
    Row(
        Modifier.fillMaxWidth().height(68.dp),
        horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
    ) {
        MiniStatCard(Modifier.weight(1f), "Tổng thiết bị", if (wifi.isRealData) allDevices.size.toString() else "—", Icons.Filled.Devices, SH.Blue)
        MiniStatCard(Modifier.weight(1f), "Đang Online", if (wifi.isRealData) onlineCount.toString() else "—", Icons.Filled.Wifi, SH.Green)
        MiniStatCard(Modifier.weight(1f), "Offline", if (wifi.isRealData) offlineCount.toString() else "—", Icons.Filled.WifiOff, SH.TextDim)
        MiniStatCard(Modifier.weight(1f), "Thiết bị mới", if (wifi.isRealData) newCount.toString() else "—", Icons.Filled.Radar, SH.Teal)
    }

    Spacer(Modifier.height(Dim.CardGap))

    // ---- Bang danh sach thiet bi ----
    SmartCard(Modifier.fillMaxWidth().weight(1f), padding = 8.dp) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Danh sách thiết bị DHCP từ Router", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
            StatusPill(allDevices.size.toString(), SH.Blue, showDot = false)
            Spacer(Modifier.weight(1f))

            val filters = listOf("all" to "Tất cả", "online" to "Online", "offline" to "Offline", "new" to "Mới")
            Row(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(SH.Card2)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                filters.forEach { (key, label) ->
                    Text(
                        label,
                        style = SHType.Caption,
                        color = if (filter == key) Color.White else SH.TextDim,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (filter == key) SH.Blue else Color.Transparent)
                            .clickable { filter = key }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("THIẾT BỊ", style = SHType.Caption, color = SH.TextOff, modifier = Modifier.weight(2.1f))
            Text("ĐỊA CHỈ MAC", style = SHType.Caption, color = SH.TextOff, modifier = Modifier.weight(1.45f))
            Text("HÃNG", style = SHType.Caption, color = SH.TextOff, modifier = Modifier.weight(0.85f))
            Text("LOẠI", style = SHType.Caption, color = SH.TextOff, modifier = Modifier.weight(0.75f))
            Text("BĂNG TẦN", style = SHType.Caption, color = SH.TextOff, modifier = Modifier.weight(0.7f))
            Text("TRẠNG THÁI", style = SHType.Caption, color = SH.TextOff, modifier = Modifier.weight(0.85f))
            Text("TIN CẬY", style = SHType.Caption, color = SH.TextOff, modifier = Modifier.weight(0.7f))
        }

        Box(Modifier.fillMaxWidth().height(0.5.dp).background(SH.Border))

        val filtered = allDevices.filter { d ->
            when (filter) {
                "online" -> d.isOnline && !d.blocked
                "offline" -> !d.isOnline || d.blocked
                "new" -> d.isNew
                else -> true
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            if (!wifi.isRealData) {
                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                    Text("Chưa nhận được danh sách thiết bị từ topic wifi/devices", style = SHType.Body, color = SH.TextDim)
                }
            } else if (filtered.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                    Text("Không có thiết bị phù hợp với bộ lọc", style = SHType.Body, color = SH.TextDim)
                }
            } else {
                filtered.forEach { dev ->
                    DeviceRow(dev = dev, onToggleTrusted = { onToggleTrusted(dev.mac.ifBlank { dev.id }) })
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(
    dev: WifiDevice,
    onToggleTrusted: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(2.1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SH.Card2)
                    .border(Dim.BorderWidth, SH.Border, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(dev.icon, null, tint = if (dev.isOnline) SH.Blue else SH.TextOff, modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.width(6.dp))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(dev.name, style = SHType.Caption, color = SH.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (dev.trusted) {
                        Spacer(Modifier.width(3.dp))
                        Icon(Icons.Filled.Verified, null, tint = SH.Green, modifier = Modifier.size(10.dp))
                    }
                    if (dev.isNew) {
                        Spacer(Modifier.width(3.dp))
                        Text(
                            "MỚI",
                            style = SHType.Caption,
                            color = SH.Teal,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(SH.Teal.tint(0.15f))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(dev.ip.ifBlank { "—" }, style = SHType.Caption, color = SH.TextOff, maxLines = 1, fontFamily = FontFamily.Monospace)
            }
        }

        Text(
            dev.mac.ifEmpty { "—" },
            style = SHType.Caption,
            color = SH.TextDim,
            maxLines = 1,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1.45f),
        )

        Text(
            dev.brand.ifEmpty { "—" },
            style = SHType.Caption,
            color = SH.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.85f),
        )

        Text(
            dev.type.ifEmpty { "—" },
            style = SHType.Caption,
            color = SH.TextDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.75f),
        )

        Box(Modifier.weight(0.7f)) {
            val bandLabel = dev.band.ifEmpty { "—" }
            val is5g = bandLabel == "5GHz"
            Text(
                bandLabel,
                style = SHType.Caption,
                color = if (is5g) SH.Purple else SH.TextDim,
                maxLines = 1,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (is5g) SH.Purple.tint(0.12f) else SH.Card2)
                    .border(Dim.BorderWidth, if (is5g) SH.Purple.tint(0.3f) else SH.Border, RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }

        Box(Modifier.weight(0.85f)) {
            when {
                dev.blocked -> StatusPill("Đã chặn", SH.Red)
                dev.isOnline -> StatusPill("Online", SH.Green)
                else -> StatusPill("Offline", SH.TextOff)
            }
        }

        Box(Modifier.weight(0.7f)) {
            MiniActionButton(
                label = if (dev.trusted) "Tin cậy" else "Duyệt",
                color = if (dev.trusted) SH.Green else SH.Blue,
                onClick = onToggleTrusted,
            )
        }
    }
}

// =====================================================================
//  TAB 2: THONG KE SU DUNG
// =====================================================================

@Composable
private fun ColumnScope.ThongKeSuDungContent(wifi: WifiState) {
    var range by remember { mutableStateOf("day") }

    val ds = when (range) {
        "week" -> wifi.statsWeek
        "month" -> wifi.statsMonth
        else -> wifi.statsDay
    }

    // Tinh phan bo nhom thiet bi THAT (uu tien tu wifi/stats, fallback tinh truc tiep tu wifi.devices)
    val catLabels = listOf("Máy tính / Server", "Điện thoại & Tablet", "Smart TV", "IoT / Khác")
    val catColors = listOf(SH.Blue, SH.Green, SH.Purple, SH.Amber)
    val catCounts: List<Int> = remember(wifi.categoryCounts, wifi.devices) {
        if (wifi.categoryCounts.size == 4) {
            wifi.categoryCounts
        } else {
            val c = IntArray(4)
            wifi.devices.forEach { d ->
                when (d.type) {
                    "Máy tính", "Laptop", "Server" -> c[0]++
                    "Điện thoại", "Tablet" -> c[1]++
                    "Smart TV" -> c[2]++
                    else -> c[3]++
                }
            }
            c.toList()
        }
    }
    val totalCat = catCounts.sum()
    val catPct: List<Int> = remember(wifi.categoryPct, catCounts) {
        if (wifi.categoryPct.size == 4 && totalCat > 0) wifi.categoryPct
        else if (totalCat > 0) catCounts.map { (it * 100) / totalCat }
        else listOf(0, 0, 0, 0)
    }

    if (!wifi.isRealData) {
        SmartCard(Modifier.fillMaxSize(), padding = 16.dp) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.BarChart, null, tint = SH.TextOff, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("Chưa có số liệu thống kê WiFi", style = SHType.CardTitle, color = SH.Text)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Đang chờ wifi_collector trên serverubuntu gửi dữ liệu qua MQTT (wifi/stats).",
                        style = SHType.Caption,
                        color = SH.TextDim,
                    )
                }
            }
        }
        return
    }

    if (wifi.hasTrafficStats && ds != null) {
        // ---- Che do co bo dem luu luong WAN that ----
        SmartCard(Modifier.fillMaxWidth(), padding = 8.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Thống kê lưu lượng WAN", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                    Text("Số liệu đo trực tiếp từ bộ đếm WAN của Router & tích lũy trên serverubuntu", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
                }
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).background(SH.Card2).padding(2.dp),
                ) {
                    listOf("day" to "24 giờ", "week" to "7 ngày", "month" to "28 ngày").forEach { (key, label) ->
                        Text(
                            label,
                            style = SHType.Label,
                            color = if (range == key) Color.White else SH.TextDim,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (range == key) SH.Blue else Color.Transparent)
                                .clickable { range = key }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Dim.CardGap))

        Row(
            Modifier.fillMaxWidth().height(72.dp),
            horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
        ) {
            KpiCard(Modifier.weight(1f), ds.downLabel, ds.downVal, ds.downSub, Icons.Filled.ArrowDownward, SH.Blue)
            KpiCard(Modifier.weight(1f), ds.upLabel, ds.upVal, ds.upSub, Icons.Filled.ArrowUpward, SH.Green)
            KpiCard(Modifier.weight(1f), ds.totalLabel, ds.totalVal, ds.totalSub, Icons.Filled.Assessment, SH.Purple)
            KpiCard(Modifier.weight(1f), "Tốc độ đỉnh", ds.peakVal, ds.peakSub, Icons.Filled.FlashOn, SH.Amber)
        }

        Spacer(Modifier.height(Dim.CardGap))

        SmartCard(Modifier.fillMaxWidth().weight(1f), padding = 10.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.BarChart, null, tint = SH.Blue, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text(ds.title, style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Dot(SH.Blue, 6.dp); Spacer(Modifier.width(4.dp))
                Text("Tải xuống (MB)", style = SHType.Caption, color = SH.TextDim)
            }
            Spacer(Modifier.height(6.dp))
            BarChart(
                values = ds.down,
                labels = ds.labels,
                color = SH.Blue,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }

        Spacer(Modifier.height(Dim.CardGap))
    } else {
        // ---- Che do router khong cung cap bo dem bytes WAN (vd TL-WR840N v6) ----
        SmartCard(Modifier.fillMaxWidth(), padding = 10.dp, borderColor = SH.Amber.tint(0.35f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Filled.Info, SH.Amber, size = 30.dp, iconSize = 16.dp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Router không cung cấp bộ đếm lưu lượng WAN (MB/GB)", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                    Text(
                        "Theo nguyên tắc không bịa số, biểu đồ lưu lượng băng thông được ẩn. Bên dưới là lịch sử số thiết bị online và phân bố nhóm thiết bị thật.",
                        style = SHType.Caption,
                        color = SH.TextDim,
                        maxLines = 2,
                    )
                }
            }
        }

        Spacer(Modifier.height(Dim.CardGap))

        // Bieu do so thiet bi online 24h THAT
        SmartCard(Modifier.fillMaxWidth().weight(1f), padding = 10.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.BarChart, null, tint = SH.Teal, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
                Text("Số thiết bị online theo giờ (24 giờ qua)", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                Spacer(Modifier.weight(1f))
                Text("Tối đa: ${wifi.onlineHistory24h.maxOrNull() ?: 0} thiết bị", style = SHType.Caption, color = SH.TextDim)
            }
            Spacer(Modifier.height(6.dp))
            if (wifi.onlineHistory24h.any { it > 0 }) {
                val labels = if (wifi.onlineHistory24hLabels.size == wifi.onlineHistory24h.size) {
                    wifi.onlineHistory24hLabels
                } else {
                    List(wifi.onlineHistory24h.size) { i -> if (i % 4 == 0) "%02dh".format(i) else "" }
                }
                BarChart(
                    values = wifi.onlineHistory24h.map { it.toFloat() },
                    labels = labels,
                    color = SH.Teal,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            } else {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("Đang tích lũy lịch sử thiết bị online từ wifi_collector...", style = SHType.Caption, color = SH.TextDim)
                }
            }
        }

        Spacer(Modifier.height(Dim.CardGap))
    }

    // ---- Hang duoi: Phan bo theo nhom thiet bi THAT + Top hang san xuat THAT ----
    Row(
        Modifier.fillMaxWidth().height(135.dp),
        horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
    ) {
        // Phan bo nhom thiet bi that
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            Text("Phân bố theo nhóm thiết bị ($totalCat)", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                catLabels.forEachIndexed { i, lbl ->
                    val cnt = catCounts.getOrElse(i) { 0 }
                    val pct = catPct.getOrElse(i) { 0 }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(SH.Card2)
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Dot(catColors[i], 7.dp)
                        Spacer(Modifier.width(5.dp))
                        Text(lbl, style = SHType.Caption, color = SH.TextDim, maxLines = 1, modifier = Modifier.weight(1f))
                        Text("$cnt ($pct%)", style = SHType.Label, color = SH.Text, maxLines = 1)
                    }
                }
            }
        }

        // Thong ke theo hang (OUI MAC that)
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            val brandGroups = remember(wifi.devices) {
                wifi.devices
                    .groupingBy { it.brand.ifBlank { "Chưa xác định" } }
                    .eachCount()
                    .entries
                    .sortedByDescending { it.value }
                    .take(5)
            }
            val maxBrand = brandGroups.firstOrNull()?.value?.coerceAtLeast(1) ?: 1
            Text("Thiết bị theo hãng sản xuất (OUI MAC)", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (brandGroups.isEmpty()) {
                    Text("Chưa có thiết bị nào", style = SHType.Caption, color = SH.TextOff)
                } else {
                    val colors = listOf(SH.Blue, SH.Green, SH.Purple, SH.Amber, SH.Teal)
                    brandGroups.forEachIndexed { idx, (brand, count) ->
                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(brand, style = SHType.Caption, color = SH.Text, maxLines = 1)
                                Text("$count thiết bị", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
                            }
                            ThinBar((count.toFloat() / maxBrand).coerceIn(0.1f, 1f), colors[idx % colors.size], Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
//  TAB 3: BAO MAT
// =====================================================================

@Composable
private fun ColumnScope.BaoMatContent(
    wifi: WifiState,
    onScanClick: () -> Unit,
    onAllowMac: (String) -> Unit,
    onDismissUnknown: (String) -> Unit,
    onToggleTrusted: (String) -> Unit,
    onToggleSecurity: (String) -> Unit,
    onClearLogs: () -> Unit,
) {
    val hasUnknown = wifi.unknownDevices.isNotEmpty()

    // ---- Banner trang thai bao mat ----
    SmartCard(Modifier.fillMaxWidth(), padding = 10.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                when {
                    !wifi.isRealData -> Icons.Filled.Info
                    hasUnknown -> Icons.Filled.Warning
                    else -> Icons.Filled.Shield
                },
                when {
                    !wifi.isRealData -> SH.Amber
                    hasUnknown -> SH.Amber
                    else -> SH.Green
                },
                size = 38.dp,
                iconSize = 20.dp,
                shape = RoundedCornerShape(12.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        !wifi.isRealData -> "Chưa nhận dữ liệu bảo mật từ wifi_collector"
                        hasUnknown -> "Phát hiện ${wifi.unknownDevices.size} thiết bị mới chưa duyệt"
                        else -> "Không có thiết bị lạ chờ duyệt"
                    },
                    style = SHType.CardTitle,
                    color = SH.Text,
                    maxLines = 1,
                )
                Text(
                    when {
                        !wifi.isRealData -> "Kiểm tra wifi_collector trên serverubuntu đang chạy và nối MQTT."
                        hasUnknown -> "Xác nhận Cho phép (tin cậy) hoặc Bỏ qua cảnh báo bên dưới."
                        else -> "Mã hóa hiện tại: ${wifi.info.security.ifBlank { "—" }} · Đang theo dõi địa chỉ MAC mới."
                    },
                    style = SHType.Caption,
                    color = SH.TextDim,
                    maxLines = 2,
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(SH.Blue)
                    .clickable(onClick = onScanClick)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Refresh, null, tint = Color.White, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Quét Router ngay", style = SHType.Label, color = Color.White, maxLines = 1)
            }
        }
    }

    Spacer(Modifier.height(Dim.CardGap))

    // ---- 2 cot: Thiet bi la & Lich su ket noi ----
    Row(
        Modifier.fillMaxWidth().weight(1f),
        horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
    ) {
        // Cot 1: Thiet bi moi / chua duyet
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = SH.Amber, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Thiết bị mới & Cảnh báo", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                Spacer(Modifier.weight(1f))
                StatusPill(
                    "${wifi.unknownDevices.size} cảnh báo",
                    if (hasUnknown) SH.Red else SH.Green,
                )
            }
            Spacer(Modifier.height(4.dp))
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (wifi.unknownDevices.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.CheckCircle, null, tint = SH.Green, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (wifi.isRealData) "Không có thiết bị lạ nào cần xử lý."
                                else "Chưa có dữ liệu từ collector.",
                                style = SHType.Caption,
                                color = SH.TextDim,
                            )
                        }
                    }
                } else {
                    wifi.unknownDevices.forEach { unk ->
                        SmartCard(
                            Modifier.fillMaxWidth(),
                            padding = 8.dp,
                            borderColor = SH.Amber.tint(0.3f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Dot(SH.Amber, 6.dp)
                                Spacer(Modifier.width(5.dp))
                                Text(unk.name, style = SHType.Caption, color = SH.Text, maxLines = 1, modifier = Modifier.weight(1f), overflow = TextOverflow.Ellipsis)
                            }
                            Text("MAC: ${unk.mac} • IP: ${unk.ip}", style = SHType.Caption, color = SH.TextOff, maxLines = 1, fontFamily = FontFamily.Monospace)
                            Text(
                                if (unk.time.isNotBlank()) "${unk.reason} (${unk.time})" else unk.reason,
                                style = SHType.Caption,
                                color = SH.Amber,
                            )
                            Spacer(Modifier.height(3.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MiniActionButton("Cho phép (Tin cậy)", SH.Green) { onAllowMac(unk.mac) }
                                MiniActionButton("Bỏ qua", SH.TextDim) { onDismissUnknown(unk.mac) }
                            }
                        }
                    }
                }
            }
        }

        // Cot 2: Lich su ket noi that
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.History, null, tint = SH.Blue, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Lịch sử kết nối thật", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                Spacer(Modifier.weight(1f))
                if (wifi.connectionLogs.isNotEmpty()) {
                    Text(
                        "Xóa nhật ký",
                        style = SHType.Caption,
                        color = SH.Red,
                        maxLines = 1,
                        modifier = Modifier.clickable(onClick = onClearLogs),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (wifi.connectionLogs.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                        Text("Chưa có sự kiện kết nối nào được ghi nhận.", style = SHType.Caption, color = SH.TextDim)
                    }
                } else {
                    wifi.connectionLogs.forEach { log ->
                        ConnectionLogRow(log)
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(Dim.CardGap))

    // ---- 2 cot: Tin cay & Tuy chon giam sat that ----
    Row(
        Modifier.fillMaxWidth().weight(0.8f),
        horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
    ) {
        // Danh sach tin cay
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            val trustedList = wifi.devices.filter { it.trusted }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Danh sách thiết bị tin cậy", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                Spacer(Modifier.weight(1f))
                StatusPill("${trustedList.size} thiết bị", SH.Green)
            }
            Text("Lưu bền trên serverubuntu — đánh dấu ở tab Thiết bị hoặc tại đây", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
            Spacer(Modifier.height(3.dp))
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (trustedList.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text("Chưa có thiết bị tin cậy nào.", style = SHType.Caption, color = SH.TextOff)
                    }
                } else {
                    trustedList.forEach { dev ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(SH.Card2)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(dev.icon, null, tint = SH.Green, modifier = Modifier.size(12.dp))
                            Spacer(Modifier.width(5.dp))
                            Column(Modifier.weight(1f)) {
                                Text(dev.name, style = SHType.Caption, color = SH.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(dev.mac, style = SHType.Caption, color = SH.TextOff, maxLines = 1, fontFamily = FontFamily.Monospace)
                            }
                            Text(
                                "Gỡ bỏ",
                                style = SHType.Caption,
                                color = SH.Red,
                                modifier = Modifier.clickable { onToggleTrusted(dev.mac.ifBlank { dev.id }) },
                            )
                        }
                    }
                }
            }
        }

        // Cau hinh giam sat that (tu wifi/security)
        SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
            Text("Cấu hình giám sát (wifi_collector)", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
            Text("Đồng bộ trực tiếp với collector trên serverubuntu", style = SHType.Caption, color = SH.TextDim, maxLines = 1)
            Spacer(Modifier.height(3.dp))
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (wifi.securitySettings.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text("Chưa nhận được cấu hình giám sát từ wifi/security.", style = SHType.Caption, color = SH.TextOff)
                    }
                } else {
                    wifi.securitySettings.forEach { setting ->
                        SecurityToggleRow(setting = setting, onToggle = { onToggleSecurity(setting.key) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionLogRow(log: ConnectionLog) {
    val logColor = when (log.type) {
        "success" -> SH.Green
        "warning" -> SH.Amber
        "danger" -> SH.Red
        else -> SH.TextDim
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SH.Card2)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(log.device, style = SHType.Caption, color = SH.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(log.action, style = SHType.Caption, color = SH.TextOff, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            "${log.time} • ${log.date}",
            style = SHType.Caption,
            color = logColor,
            maxLines = 1,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(logColor.tint(0.12f))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun SecurityToggleRow(
    setting: SecuritySetting,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SH.Card2)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(setting.title, style = SHType.Caption, color = SH.Text, maxLines = 1)
            Text(setting.desc, style = SHType.Caption, color = SH.TextOff, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Switch(
            checked = setting.enabled,
            onCheckedChange = { onToggle() },
            modifier = Modifier.height(24.dp),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = SH.Blue,
                checkedBorderColor = SH.Blue,
                uncheckedThumbColor = SH.TextDim,
                uncheckedTrackColor = SH.Card2,
                uncheckedBorderColor = SH.Border,
            ),
        )
    }
}

// =====================================================================
//  TAB 4: QUAN LY NANG CAO (100% thong so THAT doc tu Router + Tablet)
// =====================================================================

@Composable
private fun ColumnScope.QuanLyNangCaoContent(
    wifi: WifiState,
    onScanClick: () -> Unit,
    onRebootClick: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Dim.CardGap),
    ) {
        // ---- Hang 1: Thong tin phan cung Router + LAN/DHCP ----
        Row(
            Modifier.fillMaxWidth().height(195.dp),
            horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
        ) {
            // The 1: Thong tin Router THAT (doc tu IGD_DEV_INFO)
            SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Filled.Router, SH.Blue, size = 26.dp, iconSize = 14.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Thông tin Router (đọc trực tiếp)", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    StatusPill(
                        when {
                            !wifi.isRealData -> "Chưa có số"
                            wifi.info.isConnected -> "Trực tuyến"
                            else -> "Mất WAN"
                        },
                        when {
                            !wifi.isRealData -> SH.Amber
                            wifi.info.isConnected -> SH.Green
                            else -> SH.Red
                        },
                    )
                }
                Spacer(Modifier.height(6.dp))

                val routerInfo = listOf(
                    "Model" to wifi.info.model.ifBlank { "—" },
                    "Phần cứng" to wifi.info.hardwareVersion.ifBlank { "—" },
                    "Firmware" to wifi.info.firmwareVersion.ifBlank { "—" },
                    "BSSID" to wifi.info.bssid.ifBlank { "—" },
                    "Uptime" to if (wifi.isRealData) "${wifi.info.uptimeDays} ngày, ${wifi.info.uptimeHours} giờ" else "—",
                )
                routerInfo.forEachIndexed { idx, (k, v) ->
                    InfoRow(k, v, mono = (k == "Firmware" || k == "BSSID"))
                    if (idx < routerInfo.lastIndex) {
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(SH.Border.tint(0.5f)))
                    }
                }
            }

            // The 2: Cau hinh LAN / DHCP THAT (chi doc tu LAN_HOST_CFG)
            SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Filled.NetworkCheck, SH.Purple, size = 26.dp, iconSize = 14.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Cấu hình LAN / DHCP", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    val dhcpLabel = when (wifi.info.dhcpEnabled) {
                        true -> "DHCP: Bật"
                        false -> "DHCP: Tắt"
                        null -> "DHCP: —"
                    }
                    Text(
                        dhcpLabel,
                        style = SHType.Caption,
                        color = if (wifi.info.dhcpEnabled == true) SH.Green else SH.TextDim,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(6.dp))

                val leaseStr = wifi.info.dhcpLeaseMinutes?.let { min ->
                    if (min >= 60) "${min / 60} giờ ($min phút)" else "$min phút"
                } ?: "—"
                val lanInfo = listOf(
                    "IP Router (LAN)" to wifi.info.ipRouter.ifBlank { "—" },
                    "Dải IP bắt đầu" to wifi.info.dhcpStart.ifBlank { "—" },
                    "Dải IP kết thúc" to wifi.info.dhcpEnd.ifBlank { "—" },
                    "Lease Time" to leaseStr,
                    "Subnet Mask" to wifi.info.subnetMask.ifBlank { "—" },
                )
                lanInfo.forEachIndexed { idx, (k, v) ->
                    InfoRow(k, v, mono = true)
                    if (idx < lanInfo.lastIndex) {
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(SH.Border.tint(0.5f)))
                    }
                }
            }
        }

        // ---- Hang 2: Cau hinh WAN & Song WiFi + Do tin hieu Tablet ----
        Row(
            Modifier.fillMaxWidth().height(195.dp),
            horizontalArrangement = Arrangement.spacedBy(Dim.CardGap),
        ) {
            // The 3: WAN & Song WiFi (doc tu WAN_IP_CONN + LAN_WLAN)
            SmartCard(Modifier.weight(1f).fillMaxHeight(), padding = 8.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Filled.Settings, SH.Teal, size = 26.dp, iconSize = 14.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("WAN & Sóng phát WiFi", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                }
                Spacer(Modifier.height(6.dp))

                val chText = when {
                    wifi.info.channel != null && wifi.info.autoChannel == true -> "Kênh ${wifi.info.channel} (Tự động)"
                    wifi.info.channel != null -> "Kênh ${wifi.info.channel}"
                    else -> "—"
                }
                val dnsText = listOf(wifi.info.dns, wifi.info.dnsSecondary)
                    .filter { it.isNotBlank() && it != "—" }
                    .joinToString(", ")
                    .ifBlank { "—" }

                val wanInfo = listOf(
                    "Kiểu kết nối WAN" to wifi.info.wanType.ifBlank { "—" },
                    "WAN IP / Gateway" to listOf(wifi.info.wanIp, wifi.info.gateway).filter { it.isNotBlank() && it != "—" }.joinToString(" / ").ifBlank { "—" },
                    "Máy chủ DNS" to dnsText,
                    "Băng tần / Chuẩn" to listOf(wifi.info.band, wifi.info.standard).filter { it.isNotBlank() && it != "—" }.joinToString(" · ").ifBlank { "—" },
                    "Kênh / Độ rộng" to "$chText · ${wifi.info.bandwidth.ifBlank { "—" }}",
                )
                wanInfo.forEachIndexed { idx, (k, v) ->
                    InfoRow(k, v, mono = (k == "Máy chủ DNS" || k == "WAN IP / Gateway"))
                    if (idx < wanInfo.lastIndex) {
                        Box(Modifier.fillMaxWidth().height(0.5.dp).background(SH.Border.tint(0.5f)))
                    }
                }
            }

            // The 4: Tin hieu WiFi do truc tiep tren may tinh bang + Cong cu he thong
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(Dim.CardGap),
            ) {
                SmartCard(Modifier.fillMaxWidth().weight(1f), padding = 8.dp) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Filled.SignalWifi4Bar, SH.Amber, size = 24.dp, iconSize = 14.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Đo sóng trực tiếp tại máy tính bảng", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                    }
                    Spacer(Modifier.height(4.dp))
                    val t = wifi.tabletSignal
                    InfoRow("Cường độ (RSSI)", t.rssiDbm?.let { "$it dBm (${t.signalLabel})" } ?: "—", mono = true)
                    InfoRow("Tốc độ liên kết", t.linkSpeedMbps?.let { "$it Mbps" } ?: "—", mono = true)
                    InfoRow(
                        "Tần số / Băng tần",
                        t.frequencyMhz?.let { "$it MHz (${t.band.ifBlank { "—" }})" } ?: "—",
                        mono = true,
                    )
                }

                SmartCard(Modifier.fillMaxWidth().weight(0.85f), padding = 8.dp) {
                    Text("Điều khiển Router qua MQTT", style = SHType.CardTitle, color = SH.Text, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SH.Teal.tint(0.14f))
                                .border(Dim.BorderWidth, SH.Teal.tint(0.35f), RoundedCornerShape(8.dp))
                                .clickable(onClick = onScanClick)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Filled.Radar, null, tint = SH.Teal, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Quét lại ngay", style = SHType.Label, color = SH.Teal, maxLines = 1)
                        }

                        Row(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SH.Red.tint(0.12f))
                                .border(Dim.BorderWidth, SH.Red.tint(0.35f), RoundedCornerShape(8.dp))
                                .clickable(onClick = onRebootClick)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Filled.Refresh, null, tint = SH.Red, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Khởi động lại Router", style = SHType.Label, color = SH.Red, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, mono: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = SHType.Caption, color = SH.TextDim, modifier = Modifier.weight(0.45f), maxLines = 1)
        Text(
            value,
            style = SHType.Caption,
            color = SH.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif,
            modifier = Modifier.weight(0.55f),
        )
    }
}

// =====================================================================
//  COMPOSABLE PHU TRO
// =====================================================================

@Composable
private fun WifiTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Int? = null,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) SH.Blue else SH.Card)
            .border(Dim.BorderWidth, if (selected) SH.Blue else SH.Border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) Color.White else SH.TextDim, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(7.dp))
        Text(
            label, style = SHType.Body,
            color = if (selected) Color.White else SH.TextDim,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (badge != null && badge > 0) {
            Spacer(Modifier.width(4.dp))
            Text(
                badge.toString(),
                style = SHType.Caption,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(SH.Red)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun WifiToolButton(
    icon: ImageVector,
    label: String,
    color: Color,
    onClick: () -> Unit = {},
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(color.tint(0.15f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            style = SHType.Caption,
            color = SH.TextDim,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MiniStatCard(
    modifier: Modifier,
    label: String,
    value: String,
    icon: ImageVector,
    color: Color,
) {
    SmartCard(modifier.fillMaxHeight(), padding = 8.dp) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(label, style = SHType.Caption, color = SH.TextDim, maxLines = 1)
                Text(value, style = SHType.Value, color = if (color == SH.TextDim) SH.TextDim else SH.Text, maxLines = 1)
            }
            IconBadge(icon, color, size = 30.dp, iconSize = 16.dp)
        }
    }
}

@Composable
private fun KpiCard(
    modifier: Modifier,
    label: String,
    value: String,
    sub: String,
    icon: ImageVector,
    color: Color,
) {
    SmartCard(modifier.fillMaxHeight(), padding = 8.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = SHType.Caption, color = SH.TextDim, maxLines = 1, modifier = Modifier.weight(1f))
            IconBadge(icon, color, size = 22.dp, iconSize = 12.dp)
        }
        Spacer(Modifier.weight(1f))
        Text(value, style = SHType.Value, color = SH.Text, maxLines = 1)
        Text(sub, style = SHType.Caption, color = if (sub.startsWith("+")) SH.Green else SH.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MiniActionButton(
    label: String,
    color: Color,
    onClick: () -> Unit,
) {
    Text(
        label,
        style = SHType.Caption,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.tint(0.12f))
            .border(Dim.BorderWidth, color.tint(0.3f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}
