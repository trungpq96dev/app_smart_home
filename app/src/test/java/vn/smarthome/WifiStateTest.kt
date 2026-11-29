package vn.smarthome

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import vn.smarthome.data.wifi.TabletWifiSignal
import vn.smarthome.data.wifi.WifiState
import vn.smarthome.data.wifi.WifiTopic

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WifiStateTest {

    @Test
    fun trang_thai_mac_dinh_rong_khong_bia_so_mau() {
        val st = WifiState()
        assertFalse(st.isRealData)
        assertEquals("", st.info.ssid)
        assertNull(st.info.signalDbm)
        assertNull(st.info.downloadMbps)
        assertNull(st.info.uploadMbps)
        assertTrue(st.devices.isEmpty())
        assertTrue(st.usageChart24h.isEmpty())
        assertTrue(st.unknownDevices.isEmpty())
        assertTrue(st.connectionLogs.isEmpty())
        assertTrue(st.securitySettings.isEmpty())
        assertNull(st.statsDay)
        assertNull(st.statsWeek)
        assertNull(st.statsMonth)
        assertNull(st.effectiveSignalDbm)
    }

    @Test
    fun gop_mqtt_info_devices_security_stats_that() {
        var st = WifiState()
        st = WifiState.gop(
            st,
            WifiTopic.INFO,
            """
            {
              "ssid": "NhaTrung",
              "security": "WPA2",
              "signal_dbm": null,
              "download_mbps": null,
              "upload_mbps": null,
              "speed_mbps": null,
              "router_ip": "192.168.0.1",
              "dns": "1.1.1.1",
              "gateway": "192.168.1.1",
              "wan_ip": "192.168.1.10",
              "wan_type": "Dynamic IP",
              "is_connected": true,
              "uptime_days": 5,
              "uptime_hours": 12,
              "model": "TP-Link TL-WR840N",
              "hardware_version": "TL-WR840N v6 00000006",
              "firmware_version": "0.9.1 4.16 Build 180906",
              "band": "2.4GHz",
              "channel": 6,
              "auto_channel": true,
              "bandwidth": "Auto",
              "standard": "b/g/n",
              "dhcp_enabled": true,
              "dhcp_start": "192.168.0.100",
              "dhcp_end": "192.168.0.199",
              "dhcp_lease_minutes": 120,
              "subnet_mask": "255.255.255.0",
              "supports_traffic_stats": false
            }
            """.trimIndent(),
        )
        assertTrue(st.isRealData)
        assertEquals("NhaTrung", st.info.ssid)
        assertEquals("TP-Link TL-WR840N", st.info.model)
        assertEquals("2.4GHz", st.info.band)
        assertEquals(6, st.info.channel)
        assertEquals(true, st.info.dhcpEnabled)
        assertEquals(120, st.info.dhcpLeaseMinutes)
        assertNull(st.info.downloadMbps)
        assertNull(st.info.signalDbm)

        st = WifiState.gop(
            st,
            WifiTopic.DEVICES,
            """
            [
              {"id":"B4:EF:39:11:22:08","name":"Galaxy-Tab-A7-Lite","ip":"192.168.0.101","mac":"B4:EF:39:11:22:08","brand":"Samsung","type":"Tablet","band":"2.4GHz","online":true,"trusted":true,"is_new":false}
            ]
            """.trimIndent(),
        )
        assertEquals(1, st.devices.size)
        assertEquals("Samsung", st.devices[0].brand)
        assertEquals("2.4GHz", st.devices[0].band)
        assertTrue(st.devices[0].trusted)

        st = WifiState.gop(
            st,
            WifiTopic.SECURITY,
            """
            {
              "unknown_devices": [{"id":"AA:BB:CC:DD:EE:FF","name":"Thiết bị lạ","ip":"192.168.0.155","mac":"AA:BB:CC:DD:EE:FF","time":"12:00 29/11","reason":"Thiết bị mới"}],
              "connection_logs": [{"time":"12:00","date":"29/11","device":"AA:BB:CC:DD:EE:FF","action":"Phát hiện thiết bị mới","type":"warning"}],
              "settings": [{"key":"new_device_alert","title":"Cảnh báo thiết bị mới","desc":"Ghi nhận MAC mới","enabled":true}]
            }
            """.trimIndent(),
        )
        assertEquals(1, st.unknownDevices.size)
        assertEquals(1, st.connectionLogs.size)
        assertEquals(1, st.securitySettings.size)

        st = WifiState.gop(
            st,
            WifiTopic.STATS,
            """
            {
              "has_traffic_data": false,
              "online_24h": [2, 3, 4, 5],
              "online_24h_labels": ["00h", "", "", ""],
              "category_counts": [1, 2, 0, 1],
              "category_pct": [25, 50, 0, 25],
              "day": null,
              "week": null,
              "month": null
            }
            """.trimIndent(),
        )
        assertFalse(st.hasTrafficStats)
        assertEquals(listOf(2, 3, 4, 5), st.onlineHistory24h)
        assertEquals(listOf(1, 2, 0, 1), st.categoryCounts)
        assertNull(st.statsDay)
    }

    @Test
    fun rssi_may_tinh_bang_uu_tien_hien_thi_so_do_that() {
        val sig = TabletWifiSignal(
            rssiDbm = -53,
            signalLabel = TabletWifiSignal.xepHang(-53),
            linkSpeedMbps = 72,
            frequencyMhz = 2437,
            band = TabletWifiSignal.bandTuTanSo(2437),
        )
        val st = WifiState(tabletSignal = sig)
        assertEquals(-53, st.effectiveSignalDbm)
        assertEquals("Rất tốt", st.effectiveSignalLabel)
        assertEquals(72, st.effectiveLinkSpeedMbps)
        assertEquals("2.4GHz", st.tabletSignal.band)
    }
}
