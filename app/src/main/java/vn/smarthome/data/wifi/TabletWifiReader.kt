package vn.smarthome.data.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build

/**
 * Chi so song WiFi do truc tiep tai chinh may tinh bang Android.
 *
 * Router TP-Link TL-WR840N khong bao RSSI cua chinh no, nen day la nguon
 * duy nhat co RSSI that (dBm) va toc do lien ket WiFi (Mbps) cua may tinh bang.
 * Khi may tinh bang mat WiFi hoac chay trong unit test -> cac truong deu null,
 * KHONG bia so.
 */
data class TabletWifiSignal(
    val rssiDbm: Int? = null,
    val signalLabel: String = "",
    val linkSpeedMbps: Int? = null,
    val frequencyMhz: Int? = null,
    val band: String = "",
) {
    val hasSignal: Boolean get() = rssiDbm != null

    companion object {
        fun xepHang(rssiDbm: Int): String = when {
            rssiDbm >= -55 -> "Rất tốt"
            rssiDbm >= -67 -> "Tốt"
            rssiDbm >= -79 -> "Khá"
            else -> "Yếu"
        }

        fun bandTuTanSo(freqMhz: Int?): String = when {
            freqMhz == null || freqMhz <= 0 -> ""
            freqMhz >= 5900 -> "6GHz"
            freqMhz >= 4900 -> "5GHz"
            freqMhz in 2400..2500 -> "2.4GHz"
            else -> ""
        }
    }
}

class TabletWifiReader(context: Context) {

    private val appContext = context.applicationContext

    @Suppress("DEPRECATION")
    fun doc(): TabletWifiSignal {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            var wifiInfo: android.net.wifi.WifiInfo? = null

            if (cm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val active = cm.activeNetwork
                val caps = if (active != null) cm.getNetworkCapabilities(active) else null
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    wifiInfo = caps.transportInfo as? android.net.wifi.WifiInfo
                }
            }

            if (wifiInfo == null) {
                val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val info = wm?.connectionInfo
                // Chi lay khi thuc su dang ket noi WiFi (networkId != -1 hoac rssi hop le)
                if (info != null && info.rssi in -120..-1) {
                    wifiInfo = info
                }
            }

            if (wifiInfo == null) return TabletWifiSignal()

            val rawRssi = wifiInfo.rssi
            val rssi = if (rawRssi in -120..-1) rawRssi else null
            val speed = wifiInfo.linkSpeed.takeIf { it > 0 }
            val freq = wifiInfo.frequency.takeIf { it > 0 }

            TabletWifiSignal(
                rssiDbm = rssi,
                signalLabel = rssi?.let { TabletWifiSignal.xepHang(it) } ?: "",
                linkSpeedMbps = speed,
                frequencyMhz = freq,
                band = TabletWifiSignal.bandTuTanSo(freq),
            )
        } catch (_: Throwable) {
            TabletWifiSignal()
        }
    }
}
