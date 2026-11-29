package vn.smarthome.data.server

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.ui.graphics.vector.ImageVector
import org.json.JSONArray
import org.json.JSONObject

/** Danh sach topic MQTT cua may chu serverubuntu. */
object ServerTopic {
    const val GOC = "server/#"
    const val INFO = "server/info"
    const val METRICS = "server/metrics"
    const val DOCKER = "server/docker"
    const val NHIET_DO = "server/nhietdo"
    const val DIEN_NANG = "server/diennang"
    const val DIEN_NANG_NGAY = "server/diennang_ngay"
    const val CAP_NHAT = "server/capnhat"
}

/** Thong tin tinh cua may chu (khoi tao rong, KHONG bia so khi chua co MQTT). */
data class ServerInfo(
    val hostname: String = "",
    val os: String = "",
    val kernel: String = "",
    val cpuModel: String = "",
    val cpuCores: Int = 0,
    val ramTotalGb: Float = 0f,
    val diskTotalGb: Float = 0f,
    val uptimeDays: Int = 0,
    val uptimeHours: Int = 0,
)

/** So do tuc thoi (CPU/RAM/o dia/nhiet do/mang). Mac dinh rong/null, KHONG bia so. */
data class ServerMetric(
    val cpuPercent: Float = 0f,
    val ramUsedGb: Float = 0f,
    val ramPercent: Float = 0f,
    val diskUsedGb: Float = 0f,
    val diskPercent: Float = 0f,
    /** null = may khong co cam bien nhiet do; man hinh hien "—", khong bia so. */
    val cpuTempC: Float? = null,
    val load1: Float = 0f,
    val load5: Float = 0f,
    val load15: Float = 0f,
    val netRxMbps: Float = 0f,
    val netTxMbps: Float = 0f,
)

/** Mot container Docker dang co tren may chu. */
data class ServerContainer(
    val name: String,
    val image: String,
    /** "running" | "exited" | ... */
    val state: String,
    /** Vi du "Up 3 days". */
    val status: String,
    val icon: ImageVector,
    val cpuPercent: Float? = null,
    val memMb: Float? = null,
    val memLimitMb: Float? = null,
    val memPercent: Float? = null,
    val isProtected: Boolean = false,
    val controllable: Boolean = false,
)

/** Mot cam bien nhiet do. */
data class ServerTemp(
    val label: String,
    val tempC: Float,
)

/** Dien nang: pin + RAPL CPU. null = khong doc duoc (khong bia). */
data class ServerPower(
    val batVoltageV: Float? = null,
    val batCurrentA: Float? = null,
    val batPowerW: Float? = null,
    val batStatus: String? = null,
    val cpuPackageW: Float? = null,
    val cpuCoreW: Float? = null,
    val cpuUncoreW: Float? = null,
)

/** Dien nang CPU + khoang nhiet do trong mot ngay. */
data class ServerDay(
    val date: String,
    val wh: Float,
    val tempMin: Float?,
    val tempMax: Float?,
)

/**
 * Trang thai toan bo man Server — khoi tao RONG, chi doc du lieu that tu MQTT (`server/#`).
 *
 * Khong bao gio nap so gia tu DemoData: khi mat ket noi hoac tung topic chua ve,
 * man hinh hien "—" va bao ro ly do thay vi tron lan so mau voi so that.
 */
data class ServerState(
    val info: ServerInfo = ServerInfo(),
    val metric: ServerMetric = ServerMetric(),
    val containers: List<ServerContainer> = emptyList(),
    val temps: List<ServerTemp> = emptyList(),
    val tempMinToday: Float? = null,
    val tempMaxToday: Float? = null,
    val power: ServerPower = ServerPower(),
    val days: List<ServerDay> = emptyList(),
    val capNhat: String? = null,
    val isRealData: Boolean = false,
    val hasInfo: Boolean = false,
    val hasMetric: Boolean = false,
    val hasPower: Boolean = false,
) {
    companion object {
        fun gop(cur: ServerState, topic: String, payload: String): ServerState {
            if (payload.isBlank()) return cur
            return try {
                when (topic) {
                    ServerTopic.INFO -> {
                        val o = JSONObject(payload)
                        val inf = ServerInfo(
                            hostname = o.optString("hostname", cur.info.hostname),
                            os = o.optString("os", cur.info.os),
                            kernel = o.optString("kernel", cur.info.kernel),
                            cpuModel = o.optString("cpu_model", cur.info.cpuModel),
                            cpuCores = o.optInt("cpu_cores", cur.info.cpuCores),
                            ramTotalGb = o.optDouble("ram_total_gb", cur.info.ramTotalGb.toDouble()).toFloat(),
                            diskTotalGb = o.optDouble("disk_total_gb", cur.info.diskTotalGb.toDouble()).toFloat(),
                            uptimeDays = o.optInt("uptime_days", cur.info.uptimeDays),
                            uptimeHours = o.optInt("uptime_hours", cur.info.uptimeHours),
                        )
                        cur.copy(info = inf, isRealData = true, hasInfo = true)
                    }

                    ServerTopic.METRICS -> {
                        val o = JSONObject(payload)
                        // Nhiet do: chi nhan khi server gui ve; thieu/khong co -> null (khong bia).
                        val temp: Float? = if (o.has("cpu_temp_c") && !o.isNull("cpu_temp_c"))
                            o.optDouble("cpu_temp_c").toFloat() else null
                        val m = ServerMetric(
                            cpuPercent = o.optDouble("cpu_percent", cur.metric.cpuPercent.toDouble()).toFloat(),
                            ramUsedGb = o.optDouble("ram_used_gb", cur.metric.ramUsedGb.toDouble()).toFloat(),
                            ramPercent = o.optDouble("ram_percent", cur.metric.ramPercent.toDouble()).toFloat(),
                            diskUsedGb = o.optDouble("disk_used_gb", cur.metric.diskUsedGb.toDouble()).toFloat(),
                            diskPercent = o.optDouble("disk_percent", cur.metric.diskPercent.toDouble()).toFloat(),
                            cpuTempC = temp,
                            load1 = o.optDouble("load1", cur.metric.load1.toDouble()).toFloat(),
                            load5 = o.optDouble("load5", cur.metric.load5.toDouble()).toFloat(),
                            load15 = o.optDouble("load15", cur.metric.load15.toDouble()).toFloat(),
                            netRxMbps = o.optDouble("net_rx_mbps", cur.metric.netRxMbps.toDouble()).toFloat(),
                            netTxMbps = o.optDouble("net_tx_mbps", cur.metric.netTxMbps.toDouble()).toFloat(),
                        )
                        cur.copy(metric = m, isRealData = true, hasMetric = true)
                    }

                    ServerTopic.DOCKER -> {
                        val arr = JSONArray(payload)
                        cur.copy(containers = parseContainersJson(arr), isRealData = true)
                    }

                    ServerTopic.NHIET_DO -> {
                        val o = JSONObject(payload)
                        val arr = o.optJSONArray("sensors") ?: JSONArray()
                        val list = mutableListOf<ServerTemp>()
                        for (i in 0 until arr.length()) {
                            val s = arr.getJSONObject(i)
                            list.add(
                                ServerTemp(
                                    label = s.optString("label", "cảm biến"),
                                    tempC = s.optDouble("temp_c", 0.0).toFloat(),
                                )
                            )
                        }
                        cur.copy(
                            temps = list,
                            tempMinToday = optFloat(o, "today_min"),
                            tempMaxToday = optFloat(o, "today_max"),
                            isRealData = true,
                        )
                    }

                    ServerTopic.DIEN_NANG -> {
                        val o = JSONObject(payload)
                        cur.copy(
                            power = ServerPower(
                                batVoltageV = optFloat(o, "bat_voltage_v"),
                                batCurrentA = optFloat(o, "bat_current_a"),
                                batPowerW = optFloat(o, "bat_power_w"),
                                batStatus = if (o.has("bat_status") && !o.isNull("bat_status"))
                                    o.optString("bat_status") else null,
                                cpuPackageW = optFloat(o, "cpu_package_w"),
                                cpuCoreW = optFloat(o, "cpu_core_w"),
                                cpuUncoreW = optFloat(o, "cpu_uncore_w"),
                            ),
                            isRealData = true,
                            hasPower = true,
                        )
                    }

                    ServerTopic.DIEN_NANG_NGAY -> {
                        val arr = JSONArray(payload)
                        val list = mutableListOf<ServerDay>()
                        for (i in 0 until arr.length()) {
                            val d = arr.getJSONObject(i)
                            list.add(
                                ServerDay(
                                    date = d.optString("date", ""),
                                    wh = d.optDouble("wh", 0.0).toFloat(),
                                    tempMin = optFloat(d, "temp_min"),
                                    tempMax = optFloat(d, "temp_max"),
                                )
                            )
                        }
                        cur.copy(days = list, isRealData = true)
                    }

                    ServerTopic.CAP_NHAT -> cur.copy(capNhat = payload.trim(), isRealData = true)
                    else -> cur
                }
            } catch (_: Exception) {
                cur
            }
        }

        fun parseContainersJson(arr: JSONArray): List<ServerContainer> {
            val list = mutableListOf<ServerContainer>()
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                val name = c.optString("name", "container")
                val image = c.optString("image", "")
                val isCore = DockerControlClient.laContainerLoi(name)
                val isProtected = c.optBoolean("protected", false) || isCore
                list.add(
                    ServerContainer(
                        name = name,
                        image = image,
                        state = c.optString("state", "running"),
                        status = c.optString("status", ""),
                        icon = doIcon(name, image),
                        cpuPercent = optFloat(c, "cpu_percent") ?: optFloat(c, "cpuPercent"),
                        memMb = optFloat(c, "mem_mb") ?: optFloat(c, "memMb"),
                        memLimitMb = optFloat(c, "mem_limit_mb") ?: optFloat(c, "memLimitMb"),
                        memPercent = optFloat(c, "mem_percent") ?: optFloat(c, "memPercent"),
                        isProtected = isProtected,
                        controllable = !isProtected && c.optBoolean("controllable", false),
                    )
                )
            }
            return list
        }

        /** Doc so thuc; null khi thieu hoac JSON null (khong bia so 0). */
        private fun optFloat(o: JSONObject, key: String): Float? =
            if (o.has(key) && !o.isNull(key)) o.optDouble(key).toFloat() else null

        private fun doIcon(name: String, image: String): ImageVector {
            val s = (name + " " + image).lowercase()
            return when {
                "mosquitto" in s || "mqtt" in s -> Icons.Filled.Hub
                "dien" in s || "evn" in s -> Icons.Filled.ElectricBolt
                "wifi" in s || "router" in s -> Icons.Filled.Router
                "go2rtc" in s || "cam" in s || "rtsp" in s -> Icons.Filled.Videocam
                "cockpit" in s || "server" in s || "beszel" in s -> Icons.Filled.Dns
                "db" in s || "sql" in s || "postgres" in s || "mysql" in s || "redis" in s -> Icons.Filled.Storage
                else -> Icons.Filled.Widgets
            }
        }
    }
}
