package vn.smarthome.data.wifi

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.ui.graphics.vector.ImageVector
import org.json.JSONArray
import org.json.JSONObject

/** Danh sach topic MQTT WiFi. */
object WifiTopic {
    const val GOC = "wifi/#"
    const val INFO = "wifi/info"
    const val DEVICES = "wifi/devices"
    const val SECURITY = "wifi/security"
    const val STATS = "wifi/stats"
    const val USAGE = "wifi/usage"
    const val TRANG_THAI = "wifi/trangthai"
    const val CAP_NHAT = "wifi/capnhat"
    const val CMD = "wifi/cmd"
    const val CMD_RESULT = "wifi/cmd/result"
}

/** Thong tin ket noi WiFi & Router THAT doc tu MQTT (mac dinh rong, KHONG bia so). */
data class WifiInfo(
    val ssid: String = "",
    val security: String = "",
    val signalDbm: Int? = null,
    val signalLabel: String = "",
    val downloadMbps: Float? = null,
    val uploadMbps: Float? = null,
    val speedMbps: Int? = null,
    val ipRouter: String = "",
    val dns: String = "",
    val dnsSecondary: String = "",
    val gateway: String = "",
    val wanIp: String = "",
    val wanType: String = "",
    val isConnected: Boolean = false,
    val uptimeDays: Int = 0,
    val uptimeHours: Int = 0,
    // Thong tin phan cung / WLAN / DHCP that tu router
    val model: String = "",
    val hardwareVersion: String = "",
    val firmwareVersion: String = "",
    val bssid: String = "",
    val band: String = "",
    val channel: Int? = null,
    val autoChannel: Boolean? = null,
    val bandwidth: String = "",
    val standard: String = "",
    val dhcpEnabled: Boolean? = null,
    val dhcpStart: String = "",
    val dhcpEnd: String = "",
    val dhcpLeaseMinutes: Int? = null,
    val subnetMask: String = "",
    val supportsTrafficStats: Boolean = false,
    val supportsPerDeviceTraffic: Boolean = false,
)

/** Mot thiet bi dang ket noi WiFi. */
data class WifiDevice(
    val id: String,
    val name: String,
    val icon: ImageVector,
    val ip: String,
    val isOnline: Boolean,
    val downloadMB: Float? = null,
    val uploadMB: Float? = null,
    val mac: String = "",
    val brand: String = "",
    val type: String = "",
    val band: String = "",
    val isNew: Boolean = false,
    val trusted: Boolean = false,
    val blocked: Boolean = false,
    val signal: String = "",
    val leaseRemainingSec: Int? = null,
    val firstSeen: String = "",
)

// ── Security tab models ──────────────────────────────────────────────

/** Thiet bi moi / chua duoc duyet tin cay. */
data class UnknownDevice(
    val id: String,
    val name: String,
    val ip: String,
    val mac: String,
    val time: String,
    val reason: String,
)

/** Mot dong nhat ky ket noi that ghi boi wifi_collector. */
data class ConnectionLog(
    val time: String,
    val date: String,
    val device: String,
    val action: String,
    val type: String,  // "success", "warning", "danger", "info"
)

/** Mot tuy chon giam sat bao mat that tren wifi_collector. */
data class SecuritySetting(
    val key: String,
    val title: String,
    val desc: String,
    val enabled: Boolean,
)

// ── Stats tab models ─────────────────────────────────────────────────

/** Du lieu thong ke luu luong WAN that cho mot khoang thoi gian (ngay / tuan / thang). */
data class StatsDataset(
    val title: String,
    val downLabel: String, val downVal: String, val downSub: String,
    val upLabel: String, val upVal: String, val upSub: String,
    val totalLabel: String, val totalVal: String, val totalSub: String,
    val peakVal: String, val peakSub: String,
    val labels: List<String>,
    val down: List<Float>,
    val up: List<Float>,
    val categories: List<Int>,
)

// ── Aggregate state ──────────────────────────────────────────────────

/**
 * Trang thai toan bo man WiFi — 100% DU LIEU THAT tu MQTT + RSSI may tinh bang.
 *
 * Mac dinh rong hoàn toan (isRealData = false), TUYET DOI khong nap so mau
 * tu DemoData.
 */
data class WifiState(
    val info: WifiInfo = WifiInfo(),
    val devices: List<WifiDevice> = emptyList(),
    val usageChart24h: List<Float> = emptyList(),
    val onlineHistory24h: List<Int> = emptyList(),
    val onlineHistory24hLabels: List<String> = emptyList(),
    val categoryCounts: List<Int> = emptyList(),
    val categoryPct: List<Int> = emptyList(),
    val hasTrafficStats: Boolean = false,
    val trangThai: String = "",
    val capNhat: String? = null,
    val isRealData: Boolean = false,
    // Security tab (doc tu wifi/security)
    val unknownDevices: List<UnknownDevice> = emptyList(),
    val connectionLogs: List<ConnectionLog> = emptyList(),
    val securitySettings: List<SecuritySetting> = emptyList(),
    // Stats tab (doc tu wifi/stats; null neu router khong cung cap bo dem luu luong)
    val statsDay: StatsDataset? = null,
    val statsWeek: StatsDataset? = null,
    val statsMonth: StatsDataset? = null,
    // Tin hieu WiFi do truc tiep tren chinh may tinh bang Android
    val tabletSignal: TabletWifiSignal = TabletWifiSignal(),
) {
    /** RSSI uu tien so do that tai may tinh bang, neu khong thi dung so tu MQTT (neu < 0). */
    val effectiveSignalDbm: Int?
        get() = tabletSignal.rssiDbm ?: info.signalDbm?.takeIf { it in -120..-1 }

    val effectiveSignalLabel: String
        get() = when {
            tabletSignal.rssiDbm != null -> tabletSignal.signalLabel
            info.signalDbm != null && info.signalDbm in -120..-1 ->
                info.signalLabel.ifBlank { TabletWifiSignal.xepHang(info.signalDbm) }
            else -> ""
        }

    val effectiveLinkSpeedMbps: Int?
        get() = tabletSignal.linkSpeedMbps ?: info.speedMbps?.takeIf { it > 0 }

    companion object {
        private fun optStr(obj: JSONObject, key: String, fallback: String = ""): String {
            if (!obj.has(key) || obj.isNull(key)) return fallback
            val s = obj.optString(key, fallback)
            return if (s == "null") fallback else s
        }

        private fun optIntOrNull(obj: JSONObject, key: String): Int? {
            if (!obj.has(key) || obj.isNull(key)) return null
            val v = obj.opt(key) ?: return null
            return when (v) {
                is Number -> v.toInt()
                is String -> v.trim().toIntOrNull()
                else -> null
            }
        }

        private fun optFloatOrNull(obj: JSONObject, key: String): Float? {
            if (!obj.has(key) || obj.isNull(key)) return null
            val v = obj.opt(key) ?: return null
            return when (v) {
                is Number -> v.toFloat().takeIf { !it.isNaN() && !it.isInfinite() }
                is String -> v.trim().toFloatOrNull()
                else -> null
            }
        }

        private fun optBoolOrNull(obj: JSONObject, key: String): Boolean? {
            if (!obj.has(key) || obj.isNull(key)) return null
            val v = obj.opt(key) ?: return null
            return when (v) {
                is Boolean -> v
                is Number -> v.toInt() != 0
                is String -> when (v.trim().lowercase()) {
                    "true", "1", "yes", "on" -> true
                    "false", "0", "no", "off" -> false
                    else -> null
                }
                else -> null
            }
        }

        private fun parseStatsDataset(obj: JSONObject?): StatsDataset? {
            if (obj == null) return null
            fun floatList(key: String): List<Float> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return List(arr.length()) { i -> arr.optDouble(i, 0.0).toFloat() }
            }
            fun strList(key: String): List<String> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return List(arr.length()) { i -> arr.optString(i, "") }
            }
            fun intList(key: String): List<Int> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                return List(arr.length()) { i -> arr.optInt(i, 0) }
            }
            return StatsDataset(
                title = optStr(obj, "title"),
                downLabel = optStr(obj, "down_label", "Tải xuống"),
                downVal = optStr(obj, "down_val", "—"),
                downSub = optStr(obj, "down_sub"),
                upLabel = optStr(obj, "up_label", "Tải lên"),
                upVal = optStr(obj, "up_val", "—"),
                upSub = optStr(obj, "up_sub"),
                totalLabel = optStr(obj, "total_label", "Tổng lưu lượng"),
                totalVal = optStr(obj, "total_val", "—"),
                totalSub = optStr(obj, "total_sub"),
                peakVal = optStr(obj, "peak_val", "—"),
                peakSub = optStr(obj, "peak_sub"),
                labels = strList("labels"),
                down = floatList("down"),
                up = floatList("up"),
                categories = intList("categories"),
            )
        }

        fun gop(cur: WifiState, topic: String, payload: String): WifiState {
            if (payload.isBlank()) return cur
            return try {
                when (topic) {
                    WifiTopic.INFO -> {
                        val obj = JSONObject(payload)
                        val supportsTraffic = optBoolOrNull(obj, "supports_traffic_stats")
                            ?: (optFloatOrNull(obj, "download_mbps")?.let { it > 0f } == true ||
                                optFloatOrNull(obj, "upload_mbps")?.let { it > 0f } == true)
                        val rawSig = optIntOrNull(obj, "signal_dbm")?.takeIf { it in -120..-1 }
                        val rawDown = if (supportsTraffic) optFloatOrNull(obj, "download_mbps") else null
                        val rawUp = if (supportsTraffic) optFloatOrNull(obj, "upload_mbps") else null
                        val rawSpeed = optIntOrNull(obj, "speed_mbps")?.takeIf { it > 0 }

                        val inf = WifiInfo(
                            ssid = optStr(obj, "ssid", cur.info.ssid),
                            security = optStr(obj, "security", cur.info.security),
                            signalDbm = rawSig,
                            signalLabel = if (rawSig != null) optStr(obj, "signal_label") else "",
                            downloadMbps = rawDown,
                            uploadMbps = rawUp,
                            speedMbps = rawSpeed,
                            ipRouter = optStr(obj, "router_ip", cur.info.ipRouter),
                            dns = optStr(obj, "dns", cur.info.dns),
                            dnsSecondary = optStr(obj, "dns_secondary", cur.info.dnsSecondary),
                            gateway = optStr(obj, "gateway", cur.info.gateway),
                            wanIp = optStr(obj, "wan_ip", cur.info.wanIp),
                            wanType = optStr(obj, "wan_type", cur.info.wanType),
                            isConnected = optBoolOrNull(obj, "is_connected") ?: cur.info.isConnected,
                            uptimeDays = optIntOrNull(obj, "uptime_days") ?: cur.info.uptimeDays,
                            uptimeHours = optIntOrNull(obj, "uptime_hours") ?: cur.info.uptimeHours,
                            model = optStr(obj, "model", cur.info.model),
                            hardwareVersion = optStr(obj, "hardware_version", cur.info.hardwareVersion),
                            firmwareVersion = optStr(obj, "firmware_version", cur.info.firmwareVersion),
                            bssid = optStr(obj, "bssid", cur.info.bssid),
                            band = optStr(obj, "band", cur.info.band),
                            channel = optIntOrNull(obj, "channel") ?: cur.info.channel,
                            autoChannel = optBoolOrNull(obj, "auto_channel") ?: cur.info.autoChannel,
                            bandwidth = optStr(obj, "bandwidth", cur.info.bandwidth),
                            standard = optStr(obj, "standard", cur.info.standard),
                            dhcpEnabled = optBoolOrNull(obj, "dhcp_enabled") ?: cur.info.dhcpEnabled,
                            dhcpStart = optStr(obj, "dhcp_start", cur.info.dhcpStart),
                            dhcpEnd = optStr(obj, "dhcp_end", cur.info.dhcpEnd),
                            dhcpLeaseMinutes = optIntOrNull(obj, "dhcp_lease_minutes") ?: cur.info.dhcpLeaseMinutes,
                            subnetMask = optStr(obj, "subnet_mask", cur.info.subnetMask),
                            supportsTrafficStats = supportsTraffic,
                            supportsPerDeviceTraffic = optBoolOrNull(obj, "supports_per_device_traffic") ?: false,
                        )
                        cur.copy(
                            info = inf,
                            hasTrafficStats = cur.hasTrafficStats || supportsTraffic,
                            isRealData = true,
                        )
                    }

                    WifiTopic.DEVICES -> {
                        val arr = JSONArray(payload)
                        val list = mutableListOf<WifiDevice>()
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val name = optStr(o, "name", "Thiết bị")
                            val dl = optFloatOrNull(o, "download_mb")
                            val ul = optFloatOrNull(o, "upload_mb")
                            list.add(
                                WifiDevice(
                                    id = optStr(o, "id", i.toString()),
                                    name = name,
                                    icon = doIcon(name, optStr(o, "type")),
                                    ip = optStr(o, "ip"),
                                    mac = optStr(o, "mac"),
                                    brand = optStr(o, "brand"),
                                    type = optStr(o, "type"),
                                    band = optStr(o, "band"),
                                    isOnline = optBoolOrNull(o, "online") ?: true,
                                    isNew = optBoolOrNull(o, "is_new") ?: false,
                                    trusted = optBoolOrNull(o, "trusted") ?: false,
                                    blocked = optBoolOrNull(o, "blocked") ?: false,
                                    signal = optStr(o, "signal"),
                                    downloadMB = dl,
                                    uploadMB = ul,
                                    leaseRemainingSec = optIntOrNull(o, "lease_remaining_sec"),
                                    firstSeen = optStr(o, "first_seen"),
                                )
                            )
                        }
                        cur.copy(devices = list, isRealData = true)
                    }

                    WifiTopic.SECURITY -> {
                        val obj = JSONObject(payload)
                        val unkArr = obj.optJSONArray("unknown_devices")
                        val unknowns = if (unkArr != null) {
                            List(unkArr.length()) { i ->
                                val o = unkArr.getJSONObject(i)
                                UnknownDevice(
                                    id = optStr(o, "id", i.toString()),
                                    name = optStr(o, "name", "Thiết bị mới"),
                                    ip = optStr(o, "ip", "—"),
                                    mac = optStr(o, "mac", "—"),
                                    time = optStr(o, "time"),
                                    reason = optStr(o, "reason"),
                                )
                            }
                        } else cur.unknownDevices

                        val logArr = obj.optJSONArray("connection_logs")
                        val logs = if (logArr != null) {
                            List(logArr.length()) { i ->
                                val o = logArr.getJSONObject(i)
                                ConnectionLog(
                                    time = optStr(o, "time"),
                                    date = optStr(o, "date"),
                                    device = optStr(o, "device"),
                                    action = optStr(o, "action"),
                                    type = optStr(o, "type", "info"),
                                )
                            }
                        } else cur.connectionLogs

                        val setArr = obj.optJSONArray("settings")
                        val settings = if (setArr != null) {
                            List(setArr.length()) { i ->
                                val o = setArr.getJSONObject(i)
                                SecuritySetting(
                                    key = optStr(o, "key"),
                                    title = optStr(o, "title"),
                                    desc = optStr(o, "desc"),
                                    enabled = optBoolOrNull(o, "enabled") ?: false,
                                )
                            }
                        } else cur.securitySettings

                        cur.copy(
                            unknownDevices = unknowns,
                            connectionLogs = logs,
                            securitySettings = settings,
                            isRealData = true,
                        )
                    }

                    WifiTopic.STATS -> {
                        val obj = JSONObject(payload)
                        val hasTraffic = optBoolOrNull(obj, "has_traffic_data") ?: false
                        val onlineArr = obj.optJSONArray("online_24h")
                        val online24h = if (onlineArr != null) {
                            List(onlineArr.length()) { i -> onlineArr.optInt(i, 0) }
                        } else cur.onlineHistory24h
                        val lblArr = obj.optJSONArray("online_24h_labels")
                        val onlineLabels = if (lblArr != null) {
                            List(lblArr.length()) { i -> lblArr.optString(i, "") }
                        } else cur.onlineHistory24hLabels
                        val cntArr = obj.optJSONArray("category_counts")
                        val catCounts = if (cntArr != null) {
                            List(cntArr.length()) { i -> cntArr.optInt(i, 0) }
                        } else cur.categoryCounts
                        val pctArr = obj.optJSONArray("category_pct")
                        val catPct = if (pctArr != null) {
                            List(pctArr.length()) { i -> pctArr.optInt(i, 0) }
                        } else cur.categoryPct

                        cur.copy(
                            hasTrafficStats = hasTraffic,
                            onlineHistory24h = online24h,
                            onlineHistory24hLabels = onlineLabels,
                            categoryCounts = catCounts,
                            categoryPct = catPct,
                            statsDay = parseStatsDataset(obj.optJSONObject("day")),
                            statsWeek = parseStatsDataset(obj.optJSONObject("week")),
                            statsMonth = parseStatsDataset(obj.optJSONObject("month")),
                            isRealData = true,
                        )
                    }

                    WifiTopic.USAGE -> {
                        val arr = JSONArray(payload)
                        val floats = List(arr.length()) { i -> arr.optDouble(i, 0.0).toFloat() }
                        cur.copy(usageChart24h = floats, isRealData = true)
                    }

                    WifiTopic.TRANG_THAI -> cur.copy(trangThai = payload.trim())
                    WifiTopic.CAP_NHAT -> cur.copy(capNhat = payload.trim(), isRealData = true)
                    else -> cur
                }
            } catch (_: Exception) {
                cur
            }
        }

        private fun doIcon(name: String, type: String = ""): ImageVector {
            val lower = "$name $type".lowercase()
            return when {
                "phone" in lower || "iphone" in lower || "điện thoại" in lower || "redmi" in lower || "oppo" in lower || "galaxy-s" in lower || "galaxy-a" in lower -> Icons.Filled.PhoneAndroid
                "tab" in lower || "ipad" in lower || "sm-t" in lower -> Icons.Filled.Tablet
                "laptop" in lower || "pc" in lower || "desktop" in lower || "macbook" in lower || "thinkpad" in lower || "máy tính" in lower || "server" in lower || "ubuntu" in lower -> Icons.Filled.Laptop
                "tv" in lower || "tivi" in lower -> Icons.Filled.Tv
                "cam" in lower || "camera" in lower -> Icons.Filled.Videocam
                "loa" in lower || "speaker" in lower || "echo" in lower || "nest" in lower -> Icons.Filled.Speaker
                "đèn" in lower || "den" in lower || "light" in lower || "iot" in lower || "esp" in lower || "tuya" in lower -> Icons.Filled.Lightbulb
                else -> Icons.Filled.Devices
            }
        }
    }
}
