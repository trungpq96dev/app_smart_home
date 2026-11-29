import { describe, expect, it } from 'vitest';
import { emptyWifiState, gopWifi, WifiTopic } from '../client/src/data/wifi.js';

describe('wifi real data model', () => {
  it('khoi tao rong hoan toan, khong nap so mau khi chua co MQTT', () => {
    const st = emptyWifiState();
    expect(st.isRealData).toBe(false);
    expect(st.info.ssid).toBe('');
    expect(st.info.signalDbm).toBeNull();
    expect(st.info.downloadMbps).toBeNull();
    expect(st.info.uploadMbps).toBeNull();
    expect(st.devices).toEqual([]);
    expect(st.usageChart24h).toEqual([]);
    expect(st.unknownDevices).toEqual([]);
    expect(st.connectionLogs).toEqual([]);
    expect(st.securitySettings).toEqual([]);
    expect(st.statsDay).toBeNull();
    expect(st.statsWeek).toBeNull();
    expect(st.statsMonth).toBeNull();
  });

  it('gop du cac topic wifi/info, wifi/devices, wifi/security, wifi/stats', () => {
    let st = emptyWifiState();
    st = gopWifi(
      st,
      WifiTopic.INFO,
      JSON.stringify({
        ssid: 'NhaTrung',
        security: 'WPA2',
        signal_dbm: null,
        download_mbps: null,
        upload_mbps: null,
        router_ip: '192.168.0.1',
        dns: '1.1.1.1',
        gateway: '192.168.1.1',
        wan_ip: '192.168.1.10',
        wan_type: 'Dynamic IP',
        is_connected: true,
        uptime_days: 3,
        uptime_hours: 7,
        model: 'TP-Link TL-WR840N',
        hardware_version: 'TL-WR840N v6',
        firmware_version: '0.9.1 Build 180906',
        band: '2.4GHz',
        channel: 11,
        auto_channel: false,
        dhcp_enabled: true,
        dhcp_start: '192.168.0.100',
        dhcp_end: '192.168.0.199',
        dhcp_lease_minutes: 120,
        subnet_mask: '255.255.255.0',
        supports_traffic_stats: false,
      }),
    );

    expect(st.isRealData).toBe(true);
    expect(st.info.ssid).toBe('NhaTrung');
    expect(st.info.model).toBe('TP-Link TL-WR840N');
    expect(st.info.band).toBe('2.4GHz');
    expect(st.info.channel).toBe(11);
    expect(st.info.signalDbm).toBeNull();
    expect(st.info.downloadMbps).toBeNull();
    expect(st.hasTrafficStats).toBe(false);

    st = gopWifi(
      st,
      WifiTopic.DEVICES,
      JSON.stringify([
        {
          id: 'B4:EF:39:11:22:08',
          name: 'Galaxy-Tab-A7-Lite',
          ip: '192.168.0.101',
          mac: 'B4:EF:39:11:22:08',
          brand: 'Samsung',
          type: 'Tablet',
          band: '2.4GHz',
          online: true,
          trusted: true,
          is_new: false,
        },
      ]),
    );
    expect(st.devices).toHaveLength(1);
    expect(st.devices[0].brand).toBe('Samsung');
    expect(st.devices[0].band).toBe('2.4GHz');
    expect(st.devices[0].trusted).toBe(true);

    st = gopWifi(
      st,
      WifiTopic.SECURITY,
      JSON.stringify({
        unknown_devices: [
          {
            id: 'AA:BB:CC:DD:EE:FF',
            name: 'Thiết bị mới',
            ip: '192.168.0.177',
            mac: 'AA:BB:CC:DD:EE:FF',
            time: '12:05 29/11',
            reason: 'Thiết bị mới xuất hiện',
          },
        ],
        connection_logs: [
          {
            time: '12:05',
            date: '29/11',
            device: 'AA:BB:CC:DD:EE:FF',
            action: 'Phát hiện thiết bị mới',
            type: 'warning',
          },
        ],
        settings: [
          {
            key: 'new_device_alert',
            title: 'Cảnh báo thiết bị mới',
            desc: 'Ghi nhận MAC mới',
            enabled: true,
          },
        ],
      }),
    );
    expect(st.unknownDevices).toHaveLength(1);
    expect(st.connectionLogs).toHaveLength(1);
    expect(st.securitySettings).toHaveLength(1);

    st = gopWifi(
      st,
      WifiTopic.STATS,
      JSON.stringify({
        has_traffic_data: false,
        online_24h: [3, 4, 5],
        online_24h_labels: ['00h', '', ''],
        category_counts: [1, 1, 0, 0],
        category_pct: [50, 50, 0, 0],
        day: null,
        week: null,
        month: null,
      }),
    );
    expect(st.onlineHistory24h).toEqual([3, 4, 5]);
    expect(st.categoryCounts).toEqual([1, 1, 0, 0]);
    expect(st.statsDay).toBeNull();
  });

  it('khong nhan signal_dbm=0 tu collector cu la so hop le', () => {
    const st = gopWifi(
      emptyWifiState(),
      WifiTopic.INFO,
      JSON.stringify({ ssid: 'Old', signal_dbm: 0, download_mbps: 0, upload_mbps: 0, speed_mbps: 0 }),
    );
    expect(st.info.signalDbm).toBeNull();
    expect(st.info.downloadMbps).toBeNull();
    expect(st.info.uploadMbps).toBeNull();
    expect(st.info.speedMbps).toBeNull();
  });
});
