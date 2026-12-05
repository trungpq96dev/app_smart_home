package vn.smarthome.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import vn.smarthome.data.camera.CameraPlaybackApi
import vn.smarthome.data.camera.CauHinhCamera
import vn.smarthome.data.camera.LuuCameraRequest
import vn.smarthome.data.camera.ManagedCameraInfo
import vn.smarthome.data.camera.ScannedLanCamera
import vn.smarthome.ui.theme.Dim
import vn.smarthome.ui.theme.SH
import vn.smarthome.ui.theme.SHType
import vn.smarthome.ui.theme.tint

private fun duongDanMacDinhHang(brand: String): Pair<String, String> = when (brand.lowercase()) {
    "ezviz" -> "/h264/ch1/main/av_stream" to "/h264/ch1/sub/av_stream"
    else -> "/cam/realmonitor?channel=1&subtype=0" to "/cam/realmonitor?channel=1&subtype=1"
}

/**
 * Hop thoai them & quan ly camera LAN (Imou / Ezviz / RTSP) khong can IP tinh.
 *
 * Thiet ke 2 cot ngang toi uu cho man hinh 1006x601 dp cua Samsung Tab A7 Lite:
 * - Cot trai: Quet LAN (ONVIF / RTSP 554 -> tu lay MAC co dinh) + Danh sach camera dang quan ly.
 * - Cot phai: Bieu mau them/sua camera (mac dinh goi y Imou "Nhà 1").
 */
@Composable
fun HopThoaiQuanLyCamera(
    cauHinhCamera: CauHinhCamera,
    apiPort: Int?,
    onDong: () -> Unit,
    onDaThayDoi: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()

    var dsQuanLy by remember { mutableStateOf<List<ManagedCameraInfo>>(emptyList()) }
    var dangTaiDs by remember { mutableStateOf(false) }
    var loiDs by remember { mutableStateOf<String?>(null) }

    var dangQuet by remember { mutableStateOf(false) }
    var dsQuet by remember { mutableStateOf<List<ScannedLanCamera>>(emptyList()) }
    var tbQuet by remember { mutableStateOf<String?>(null) }

    var dangDoIp by remember { mutableStateOf(false) }
    var dangLuu by remember { mutableStateOf(false) }

    // Bieu mau mac dinh goi y san Imou "Nhà 1"
    var editingId by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("Nhà 1") }
    var brand by remember { mutableStateOf("imou") }
    var host by remember { mutableStateOf("") }
    var mac by remember { mutableStateOf("") }
    var onvifUuid by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("admin") }
    var password by remember { mutableStateOf("") }
    var daCoPass by remember { mutableStateOf(false) }
    var rtspMain by remember { mutableStateOf(duongDanMacDinhHang("imou").first) }
    var rtspSub by remember { mutableStateOf(duongDanMacDinhHang("imou").second) }
    var ptzEnabled by remember { mutableStateOf(true) }
    var indoor by remember { mutableStateOf(true) }
    var transcodeH264 by remember { mutableStateOf(false) }

    fun datLaiForm(tenGoiY: String = "Nhà 1") {
        editingId = null
        name = tenGoiY
        brand = "imou"
        host = ""
        mac = ""
        onvifUuid = ""
        user = "admin"
        password = ""
        daCoPass = false
        val (m, s) = duongDanMacDinhHang("imou")
        rtspMain = m
        rtspSub = s
        ptzEnabled = true
        indoor = true
        transcodeH264 = false
    }

    fun taiDanhSach() {
        scope.launch {
            dangTaiDs = true
            loiDs = null
            CameraPlaybackApi.taiDanhSachCameraQuanLy(cauHinhCamera, apiPort)
                .onSuccess { (cams, _) -> dsQuanLy = cams }
                .onFailure { e ->
                    loiDs = CameraPlaybackApi.dienGiaiLoi(e, apiPort ?: cauHinhCamera.congGhiHinh)
                }
            dangTaiDs = false
        }
    }

    LaunchedEffect(Unit) {
        taiDanhSach()
    }

    Dialog(
        onDismissRequest = onDong,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 550.dp),
            shape = RoundedCornerShape(Dim.CardRadius),
            color = SH.Card,
            border = BorderStroke(Dim.BorderWidth, SH.Border),
        ) {
            Column(Modifier.padding(14.dp)) {
                // ---- Header ----
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(Icons.Filled.Videocam, SH.Blue, size = 34.dp, iconSize = 18.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Thêm & Quản lý Camera (Imou / Ezviz / RTSP)",
                            style = SHType.CardTitle,
                            color = SH.Text,
                        )
                        Text(
                            "Khóa theo MAC / ONVIF cố định — mất điện đổi IP DHCP sẽ tự dò lại, không cần đặt IP tĩnh.",
                            style = SHType.Caption,
                            color = SH.TextDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onDong, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Đóng", tint = SH.TextDim)
                    }
                }

                Spacer(Modifier.height(10.dp))

                // ---- 2 cot noi dung ----
                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // ---------- COT TRAI: Quet LAN + Danh sach da luu ----------
                    Column(
                        Modifier
                            .weight(0.45f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // Khung quet LAN
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SH.Bg)
                                .border(Dim.BorderWidth, SH.Border, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("1. Quét camera LAN", style = SHType.Label, color = SH.Text)
                                NutNhoMau(
                                    label = if (dangQuet) "Đang quét..." else "Quét LAN",
                                    mau = SH.Cyan,
                                    enabled = !dangQuet,
                                    onClick = {
                                        scope.launch {
                                            dangQuet = true
                                            tbQuet = null
                                            CameraPlaybackApi.quetCameraLan(cauHinhCamera, apiPort)
                                                .onSuccess { (found, msg) ->
                                                    dsQuet = found
                                                    tbQuet = msg
                                                }
                                                .onFailure { e ->
                                                    val msg = CameraPlaybackApi.dienGiaiLoi(
                                                        e,
                                                        apiPort ?: cauHinhCamera.congGhiHinh,
                                                    )
                                                    tbQuet = msg
                                                    onNotice(msg)
                                                }
                                            dangQuet = false
                                        }
                                    },
                                )
                            }
                            Text(
                                "Tự tìm cam Imou mở ONVIF/RTSP (554) và lấy sẵn MAC cố định.",
                                style = SHType.Caption,
                                color = SH.TextDim,
                            )
                            if (dangQuet) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    CircularProgressIndicator(
                                        color = SH.Cyan,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text("Đang quét dải mạng 192.168.1.x...", style = SHType.Caption, color = SH.Cyan)
                                }
                            } else if (tbQuet != null) {
                                Text(tbQuet!!, style = SHType.Caption, color = SH.Text)
                            }

                            dsQuet.forEach { item ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SH.Card)
                                        .border(Dim.BorderWidth, SH.Border, RoundedCornerShape(8.dp))
                                        .clickable {
                                            host = item.ip
                                            if (item.mac.isNotBlank()) mac = item.mac
                                            if (item.onvifUuid.isNotBlank()) onvifUuid = item.onvifUuid
                                            if (item.brandGuess == "imou" || item.brandGuess == "ezviz") {
                                                brand = item.brandGuess
                                                val (m, s) = duongDanMacDinhHang(brand)
                                                rtspMain = m
                                                rtspSub = s
                                            }
                                            onNotice("Đã chọn ${item.ip}" + if (item.mac.isNotBlank()) " · MAC ${item.mac}" else "")
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            "${item.ip} (${item.brandGuess.uppercase()})",
                                            style = SHType.Caption,
                                            color = SH.Text,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            buildString {
                                                append(if (item.mac.isNotBlank()) "MAC: ${item.mac}" else "Chưa thấy MAC")
                                                if (item.model.isNotBlank()) append(" · ${item.model}")
                                                if (item.alreadyAddedId != null) append(" · Đã thêm")
                                            },
                                            style = SHType.Caption,
                                            color = SH.TextDim,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text("Chọn", style = SHType.Caption, color = SH.Blue, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // Danh sach camera dang quan ly
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SH.Bg)
                                .border(Dim.BorderWidth, SH.Border, RoundedCornerShape(12.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Camera đang quản lý (${dsQuanLy.size})", style = SHType.Label, color = SH.Text)
                                NutNhoMau(
                                    label = if (dangDoIp) "Đang dò..." else "Dò lại IP",
                                    mau = SH.Blue,
                                    enabled = !dangDoIp && dsQuanLy.isNotEmpty(),
                                    onClick = {
                                        scope.launch {
                                            dangDoIp = true
                                            CameraPlaybackApi.doLaiIpCamera(cauHinhCamera, apiPort)
                                                .onSuccess { msg ->
                                                    onNotice(msg)
                                                    taiDanhSach()
                                                    onDaThayDoi()
                                                }
                                                .onFailure { e ->
                                                    onNotice(
                                                        CameraPlaybackApi.dienGiaiLoi(
                                                            e,
                                                            apiPort ?: cauHinhCamera.congGhiHinh,
                                                        )
                                                    )
                                                }
                                            dangDoIp = false
                                        }
                                    },
                                )
                            }

                            if (loiDs != null) {
                                Text(loiDs!!, style = SHType.Caption, color = SH.Red)
                            } else if (dangTaiDs) {
                                Text("Đang tải danh sách...", style = SHType.Caption, color = SH.TextDim)
                            } else if (dsQuanLy.isEmpty()) {
                                Text(
                                    "Chưa có camera động nào. Nhập thông tin bên phải để thêm Imou \"Nhà 1\".",
                                    style = SHType.Caption,
                                    color = SH.TextDim,
                                )
                            } else {
                                dsQuanLy.forEach { cam ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(SH.Card)
                                            .border(Dim.BorderWidth, SH.Border, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(if (cam.online) SH.Green else SH.Amber)
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                "${cam.name} (${cam.id})",
                                                style = SHType.Caption,
                                                color = SH.Text,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                "IP: ${cam.host.ifBlank { "—" }} · " +
                                                    if (cam.mac.isNotBlank()) "MAC ${cam.mac}" else "Chưa khóa MAC",
                                                style = SHType.Caption,
                                                color = if (cam.mac.isNotBlank()) SH.Green else SH.Amber,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                editingId = cam.id
                                                name = cam.name
                                                brand = cam.brand
                                                host = cam.host
                                                mac = cam.mac
                                                onvifUuid = cam.onvifUuid
                                                user = cam.user.ifBlank { "admin" }
                                                password = ""
                                                daCoPass = cam.hasPassword
                                                rtspMain = cam.rtspMainPath
                                                rtspSub = cam.rtspSubPath
                                                ptzEnabled = cam.ptzEnabled
                                                indoor = cam.indoor
                                                transcodeH264 = cam.transcodeSdH264
                                            },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Sửa", tint = SH.Blue, modifier = Modifier.size(15.dp))
                                        }
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    CameraPlaybackApi.xoaCameraQuanLy(cauHinhCamera, cam.id, apiPort)
                                                        .onSuccess { msg ->
                                                            onNotice(msg)
                                                            if (editingId == cam.id) datLaiForm("Nhà 1")
                                                            taiDanhSach()
                                                            onDaThayDoi()
                                                        }
                                                        .onFailure { e -> onNotice(e.message ?: "Lỗi xóa camera") }
                                                }
                                            },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Xóa", tint = SH.Red, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ---------- COT PHAI: Bieu mau them / sua ----------
                    Column(
                        Modifier
                            .weight(0.55f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SH.Bg)
                            .border(Dim.BorderWidth, SH.Border, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                if (editingId != null) "2. Sửa camera ($editingId)" else "2. Thêm camera mới",
                                style = SHType.Label,
                                color = SH.Text,
                            )
                            if (editingId != null) {
                                NutNhoMau("Tạo mới", SH.Blue, true) { datLaiForm("Nhà 1") }
                            }
                        }

                        // Hang + Ten
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OThongSoCam(
                                label = "Tên hiển thị",
                                value = name,
                                onValueChange = { name = it },
                                placeholder = "Nhà 1",
                                modifier = Modifier.weight(1f),
                            )
                            Column(Modifier.weight(1f)) {
                                Text("Hãng camera", style = SHType.Caption, color = SH.TextDim)
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf("imou", "ezviz", "rtsp").forEach { b ->
                                        val active = brand == b
                                        Box(
                                            Modifier
                                                .weight(1f)
                                                .height(42.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (active) SH.Blue.tint(0.22f) else SH.Card)
                                                .border(
                                                    Dim.BorderWidth,
                                                    if (active) SH.Blue else SH.Border,
                                                    RoundedCornerShape(8.dp),
                                                )
                                                .clickable {
                                                    brand = b
                                                    val (m, s) = duongDanMacDinhHang(b)
                                                    rtspMain = m
                                                    rtspSub = s
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                b.uppercase(),
                                                style = SHType.Caption,
                                                color = if (active) SH.Text else SH.TextDim,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // IP + MAC
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OThongSoCam(
                                label = "IP hiện tại (không cần cố định)",
                                value = host,
                                onValueChange = { host = it },
                                placeholder = "192.168.1.xxx hoặc Quét LAN",
                                modifier = Modifier.weight(1f),
                            )
                            OThongSoCam(
                                label = "MAC cố định (tự lấy từ LAN)",
                                value = mac,
                                onValueChange = { mac = it },
                                placeholder = "Để trống tự lấy",
                                modifier = Modifier.weight(1f),
                            )
                        }

                        // User + Safety Code
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OThongSoCam(
                                label = "Tài khoản RTSP",
                                value = user,
                                onValueChange = { user = it },
                                placeholder = "admin",
                                modifier = Modifier.weight(0.75f),
                            )
                            OThongSoCam(
                                label = if (brand == "imou") "Safety Code (đáy cam Imou)" else "Mật khẩu / Verify Code",
                                value = password,
                                onValueChange = { password = it },
                                placeholder = if (daCoPass) "Đã lưu — để trống giữ nguyên" else "8 ký tự in đáy cam",
                                laMatKhau = true,
                                modifier = Modifier.weight(1.25f),
                            )
                        }

                        // Tuy chon
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ChonCheckNho("PTZ 360°", ptzEnabled) { ptzEnabled = it }
                            ChonCheckNho("Trong nhà", indoor) { indoor = it }
                            ChonCheckNho("Đổi H.264 (nếu đen hình)", transcodeH264) { transcodeH264 = it }
                        }

                        Spacer(Modifier.weight(1f))

                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "Mật khẩu lưu trên serverubuntu (0600).",
                                style = SHType.Caption,
                                color = SH.TextDim,
                            )
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (dangLuu) SH.Blue.tint(0.35f) else SH.Blue)
                                    .clickable(enabled = !dangLuu) {
                                        val cleanName = name.trim()
                                        if (cleanName.isEmpty()) {
                                            onNotice("Vui lòng nhập tên camera (vd: Nhà 1).")
                                            return@clickable
                                        }
                                        if (host.isBlank() && mac.isBlank() && onvifUuid.isBlank()) {
                                            onNotice("Hãy bấm Quét LAN hoặc nhập IP hiện tại của camera.")
                                            return@clickable
                                        }
                                        scope.launch {
                                            dangLuu = true
                                            CameraPlaybackApi.luuCameraQuanLy(
                                                cauHinhCamera,
                                                LuuCameraRequest(
                                                    id = editingId,
                                                    name = cleanName,
                                                    brand = brand,
                                                    host = host.trim(),
                                                    mac = mac.trim(),
                                                    onvifUuid = onvifUuid.trim(),
                                                    user = user.trim().ifEmpty { "admin" },
                                                    password = password.ifEmpty { null },
                                                    rtspMainPath = rtspMain,
                                                    rtspSubPath = rtspSub,
                                                    ptzEnabled = ptzEnabled,
                                                    indoor = indoor,
                                                    transcodeSdH264 = transcodeH264,
                                                ),
                                                apiPort,
                                            ).onSuccess { msg ->
                                                onNotice(msg)
                                                taiDanhSach()
                                                onDaThayDoi()
                                                if (editingId == null) datLaiForm("Nhà ${dsQuanLy.size + 2}")
                                            }.onFailure { e ->
                                                onNotice(
                                                    CameraPlaybackApi.dienGiaiLoi(
                                                        e,
                                                        apiPort ?: cauHinhCamera.congGhiHinh,
                                                    )
                                                )
                                            }
                                            dangLuu = false
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                    Text(
                                        if (dangLuu) "Đang lưu..." else if (editingId != null) "Cập nhật" else "Lưu & nối go2rtc",
                                        style = SHType.Caption,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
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

@Composable
private fun OThongSoCam(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    laMatKhau: Boolean = false,
) {
    Column(modifier) {
        Text(label, style = SHType.Caption, color = SH.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(3.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            placeholder = { Text(placeholder, style = SHType.Caption, color = SH.TextOff) },
            textStyle = SHType.Caption.copy(color = SH.Text),
            visualTransformation = if (laMatKhau) PasswordVisualTransformation() else VisualTransformation.None,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SH.Blue,
                unfocusedBorderColor = SH.Border,
                focusedContainerColor = SH.Card,
                unfocusedContainerColor = SH.Card,
                cursorColor = SH.Blue,
            ),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        )
    }
}

@Composable
private fun ChonCheckNho(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(checkedColor = SH.Blue, uncheckedColor = SH.TextDim),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = SHType.Caption, color = SH.Text)
    }
}

@Composable
private fun NutNhoMau(
    label: String,
    mau: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) mau.tint(0.18f) else SH.Card2)
            .border(Dim.BorderWidth, if (enabled) mau.tint(0.5f) else SH.Border, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            label,
            style = SHType.Caption,
            color = if (enabled) mau else SH.TextOff,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
