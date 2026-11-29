export const WifiTopic = {
  GOC: 'wifi/#',
  INFO: 'wifi/info',
  DEVICES: 'wifi/devices',
  SECURITY: 'wifi/security',
  STATS: 'wifi/stats',
  USAGE: 'wifi/usage',
  TRANG_THAI: 'wifi/trangthai',
  CAP_NHAT: 'wifi/capnhat',
  CMD: 'wifi/cmd',
  CMD_RESULT: 'wifi/cmd/result',
} as const;

export interface WifiInfo {
  ssid: string;
  security: string;
  signalDbm: number | null;
  signalLabel: string;
  downloadMbps: number | null;
  uploadMbps: number | null;
  speedMbps: number | null;
  ipRouter: string;
  dns: string;
  dnsSecondary: string;
  gateway: string;
  wanIp: string;
  wanType: string;
  isConnected: boolean;
  uptimeDays: number;
  uptimeHours: number;
  // Thong tin phan cung / WLAN / DHCP that tu router
  model: string;
  hardwareVersion: string;
  firmwareVersion: string;
  bssid: string;
  band: string;
  channel: number | null;
  autoChannel: boolean | null;
  bandwidth: string;
  standard: string;
  dhcpEnabled: boolean | null;
  dhcpStart: string;
  dhcpEnd: string;
  dhcpLeaseMinutes: number | null;
  subnetMask: string;
  supportsTrafficStats: boolean;
  supportsPerDeviceTraffic: boolean;
}

export type WifiDeviceIconKey =
  | 'phone'
  | 'laptop'
  | 'tv'
  | 'videocam'
  | 'speaker'
  | 'lightbulb'
  | 'tablet'
  | 'devices';

export interface WifiDevice {
  id: string;
  name: string;
  icon: WifiDeviceIconKey;
  ip: string;
  isOnline: boolean;
  downloadMB: number | null;
  uploadMB: number | null;
  mac: string;
  brand: string;
  type: string;
  band: string;
  isNew: boolean;
  trusted: boolean;
  blocked: boolean;
  signal: string;
  leaseRemainingSec: number | null;
  firstSeen: string;
}

export interface UnknownDevice {
  id: string;
  name: string;
  ip: string;
  mac: string;
  time: string;
  reason: string;
}

export interface ConnectionLog {
  time: string;
  date: string;
  device: string;
  action: string;
  type: 'success' | 'warning' | 'danger' | 'info';
}

export interface SecuritySetting {
  key: string;
  title: string;
  desc: string;
  enabled: boolean;
}

export interface StatsDataset {
  title: string;
  downLabel: string;
  downVal: string;
  downSub: string;
  upLabel: string;
  upVal: string;
  upSub: string;
  totalLabel: string;
  totalVal: string;
  totalSub: string;
  peakVal: string;
  peakSub: string;
  labels: string[];
  down: number[];
  up: number[];
  categories: number[];
}

export interface WifiState {
  info: WifiInfo;
  devices: WifiDevice[];
  usageChart24h: number[];
  onlineHistory24h: number[];
  onlineHistory24hLabels: string[];
  categoryCounts: number[];
  categoryPct: number[];
  hasTrafficStats: boolean;
  trangThai: string;
  capNhat: string | null;
  isRealData: boolean;
  unknownDevices: UnknownDevice[];
  connectionLogs: ConnectionLog[];
  securitySettings: SecuritySetting[];
  statsDay: StatsDataset | null;
  statsWeek: StatsDataset | null;
  statsMonth: StatsDataset | null;
}

/** Trang thai rong mac dinh — KHONG nap so mau khi chua co goi MQTT wifi/#. */
export function emptyWifiState(): WifiState {
  return {
    info: {
      ssid: '',
      security: '',
      signalDbm: null,
      signalLabel: '',
      downloadMbps: null,
      uploadMbps: null,
      speedMbps: null,
      ipRouter: '',
      dns: '',
      dnsSecondary: '',
      gateway: '',
      wanIp: '',
      wanType: '',
      isConnected: false,
      uptimeDays: 0,
      uptimeHours: 0,
      model: '',
      hardwareVersion: '',
      firmwareVersion: '',
      bssid: '',
      band: '',
      channel: null,
      autoChannel: null,
      bandwidth: '',
      standard: '',
      dhcpEnabled: null,
      dhcpStart: '',
      dhcpEnd: '',
      dhcpLeaseMinutes: null,
      subnetMask: '',
      supportsTrafficStats: false,
      supportsPerDeviceTraffic: false,
    },
    devices: [],
    usageChart24h: [],
    onlineHistory24h: [],
    onlineHistory24hLabels: [],
    categoryCounts: [],
    categoryPct: [],
    hasTrafficStats: false,
    trangThai: '',
    capNhat: null,
    isRealData: false,
    unknownDevices: [],
    connectionLogs: [],
    securitySettings: [],
    statsDay: null,
    statsWeek: null,
    statsMonth: null,
  };
}

function doWifiIcon(name: string, type = ''): WifiDeviceIconKey {
  const lower = `${name} ${type}`.toLowerCase();
  if (
    lower.includes('phone') ||
    lower.includes('iphone') ||
    lower.includes('điện thoại') ||
    lower.includes('redmi') ||
    lower.includes('oppo') ||
    lower.includes('galaxy-s') ||
    lower.includes('galaxy-a')
  ) {
    return 'phone';
  }
  if (lower.includes('tab') || lower.includes('ipad') || lower.includes('sm-t')) return 'tablet';
  if (
    lower.includes('laptop') ||
    lower.includes('pc') ||
    lower.includes('desktop') ||
    lower.includes('macbook') ||
    lower.includes('thinkpad') ||
    lower.includes('máy tính') ||
    lower.includes('server') ||
    lower.includes('ubuntu')
  ) {
    return 'laptop';
  }
  if (lower.includes('tv') || lower.includes('tivi')) return 'tv';
  if (lower.includes('cam') || lower.includes('camera')) return 'videocam';
  if (lower.includes('loa') || lower.includes('speaker') || lower.includes('echo') || lower.includes('nest')) {
    return 'speaker';
  }
  if (
    lower.includes('đèn') ||
    lower.includes('den') ||
    lower.includes('light') ||
    lower.includes('iot') ||
    lower.includes('esp') ||
    lower.includes('tuya')
  ) {
    return 'lightbulb';
  }
  return 'devices';
}

function strOr(o: Record<string, unknown>, key: string, fallback = ''): string {
  const v = o[key];
  return typeof v === 'string' ? v : fallback;
}

function numOrNull(o: Record<string, unknown>, key: string): number | null {
  if (!Object.prototype.hasOwnProperty.call(o, key) || o[key] == null) return null;
  const n = Number(o[key]);
  return Number.isFinite(n) ? n : null;
}

function boolOrNull(o: Record<string, unknown>, key: string): boolean | null {
  if (!Object.prototype.hasOwnProperty.call(o, key) || o[key] == null) return null;
  const v = o[key];
  if (typeof v === 'boolean') return v;
  if (typeof v === 'number') return v !== 0;
  if (typeof v === 'string') {
    const s = v.trim().toLowerCase();
    if (s === 'true' || s === '1' || s === 'yes' || s === 'on') return true;
    if (s === 'false' || s === '0' || s === 'no' || s === 'off') return false;
  }
  return null;
}

function parseStatsDataset(raw: unknown): StatsDataset | null {
  if (!raw || typeof raw !== 'object') return null;
  const o = raw as Record<string, unknown>;
  const numArr = (k: string): number[] =>
    Array.isArray(o[k]) ? (o[k] as unknown[]).map((v) => (Number.isFinite(Number(v)) ? Number(v) : 0)) : [];
  const strArr = (k: string): string[] =>
    Array.isArray(o[k]) ? (o[k] as unknown[]).map((v) => (typeof v === 'string' ? v : '')) : [];
  return {
    title: strOr(o, 'title'),
    downLabel: strOr(o, 'down_label', 'Tải xuống'),
    downVal: strOr(o, 'down_val', '—'),
    downSub: strOr(o, 'down_sub'),
    upLabel: strOr(o, 'up_label', 'Tải lên'),
    upVal: strOr(o, 'up_val', '—'),
    upSub: strOr(o, 'up_sub'),
    totalLabel: strOr(o, 'total_label', 'Tổng lưu lượng'),
    totalVal: strOr(o, 'total_val', '—'),
    totalSub: strOr(o, 'total_sub'),
    peakVal: strOr(o, 'peak_val', '—'),
    peakSub: strOr(o, 'peak_sub'),
    labels: strArr('labels'),
    down: numArr('down'),
    up: numArr('up'),
    categories: numArr('categories'),
  };
}

export function gopWifi(cur: WifiState, topic: string, payload: string): WifiState {
  if (!payload.trim()) return cur;
  try {
    switch (topic) {
      case WifiTopic.INFO: {
        const obj = JSON.parse(payload) as Record<string, unknown>;
        const rawDown = numOrNull(obj, 'download_mbps');
        const rawUp = numOrNull(obj, 'upload_mbps');
        const supportsTraffic =
          boolOrNull(obj, 'supports_traffic_stats') ?? ((rawDown ?? 0) > 0 || (rawUp ?? 0) > 0);
        const rawSig = numOrNull(obj, 'signal_dbm');
        const validSig = rawSig !== null && rawSig <= -1 && rawSig >= -120 ? Math.trunc(rawSig) : null;
        const rawSpeed = numOrNull(obj, 'speed_mbps');
        const validSpeed = rawSpeed !== null && rawSpeed > 0 ? Math.trunc(rawSpeed) : null;

        return {
          ...cur,
          info: {
            ssid: strOr(obj, 'ssid', cur.info.ssid),
            security: strOr(obj, 'security', cur.info.security),
            signalDbm: validSig,
            signalLabel: validSig !== null ? strOr(obj, 'signal_label') : '',
            downloadMbps: supportsTraffic ? rawDown : null,
            uploadMbps: supportsTraffic ? rawUp : null,
            speedMbps: validSpeed,
            ipRouter: strOr(obj, 'router_ip', cur.info.ipRouter),
            dns: strOr(obj, 'dns', cur.info.dns),
            dnsSecondary: strOr(obj, 'dns_secondary', cur.info.dnsSecondary),
            gateway: strOr(obj, 'gateway', cur.info.gateway),
            wanIp: strOr(obj, 'wan_ip', cur.info.wanIp),
            wanType: strOr(obj, 'wan_type', cur.info.wanType),
            isConnected: boolOrNull(obj, 'is_connected') ?? cur.info.isConnected,
            uptimeDays: Math.trunc(numOrNull(obj, 'uptime_days') ?? cur.info.uptimeDays),
            uptimeHours: Math.trunc(numOrNull(obj, 'uptime_hours') ?? cur.info.uptimeHours),
            model: strOr(obj, 'model', cur.info.model),
            hardwareVersion: strOr(obj, 'hardware_version', cur.info.hardwareVersion),
            firmwareVersion: strOr(obj, 'firmware_version', cur.info.firmwareVersion),
            bssid: strOr(obj, 'bssid', cur.info.bssid),
            band: strOr(obj, 'band', cur.info.band),
            channel: numOrNull(obj, 'channel') ?? cur.info.channel,
            autoChannel: boolOrNull(obj, 'auto_channel') ?? cur.info.autoChannel,
            bandwidth: strOr(obj, 'bandwidth', cur.info.bandwidth),
            standard: strOr(obj, 'standard', cur.info.standard),
            dhcpEnabled: boolOrNull(obj, 'dhcp_enabled') ?? cur.info.dhcpEnabled,
            dhcpStart: strOr(obj, 'dhcp_start', cur.info.dhcpStart),
            dhcpEnd: strOr(obj, 'dhcp_end', cur.info.dhcpEnd),
            dhcpLeaseMinutes: numOrNull(obj, 'dhcp_lease_minutes') ?? cur.info.dhcpLeaseMinutes,
            subnetMask: strOr(obj, 'subnet_mask', cur.info.subnetMask),
            supportsTrafficStats: supportsTraffic,
            supportsPerDeviceTraffic: boolOrNull(obj, 'supports_per_device_traffic') ?? false,
          },
          hasTrafficStats: cur.hasTrafficStats || supportsTraffic,
          isRealData: true,
        };
      }
      case WifiTopic.DEVICES: {
        const arr = JSON.parse(payload);
        if (!Array.isArray(arr)) return cur;
        const list: WifiDevice[] = arr
          .filter((o): o is Record<string, unknown> => Boolean(o && typeof o === 'object'))
          .map((o, i) => {
            const name = strOr(o, 'name', 'Thiết bị');
            const type = strOr(o, 'type');
            return {
              id: strOr(o, 'id', String(i)),
              name,
              icon: doWifiIcon(name, type),
              ip: strOr(o, 'ip'),
              mac: strOr(o, 'mac'),
              brand: strOr(o, 'brand'),
              type,
              band: strOr(o, 'band'),
              isOnline: boolOrNull(o, 'online') ?? true,
              isNew: o.is_new === true,
              trusted: o.trusted === true,
              blocked: o.blocked === true,
              signal: strOr(o, 'signal'),
              downloadMB: numOrNull(o, 'download_mb'),
              uploadMB: numOrNull(o, 'upload_mb'),
              leaseRemainingSec: numOrNull(o, 'lease_remaining_sec'),
              firstSeen: strOr(o, 'first_seen'),
            };
          });
        return { ...cur, devices: list, isRealData: true };
      }
      case WifiTopic.SECURITY: {
        const obj = JSON.parse(payload) as Record<string, unknown>;
        const unknownDevices: UnknownDevice[] = Array.isArray(obj.unknown_devices)
          ? obj.unknown_devices
              .filter((o): o is Record<string, unknown> => Boolean(o && typeof o === 'object'))
              .map((o, i) => ({
                id: strOr(o, 'id', String(i)),
                name: strOr(o, 'name', 'Thiết bị mới'),
                ip: strOr(o, 'ip', '—'),
                mac: strOr(o, 'mac', '—'),
                time: strOr(o, 'time'),
                reason: strOr(o, 'reason'),
              }))
          : cur.unknownDevices;

        const connectionLogs: ConnectionLog[] = Array.isArray(obj.connection_logs)
          ? obj.connection_logs
              .filter((o): o is Record<string, unknown> => Boolean(o && typeof o === 'object'))
              .map((o) => {
                const t = strOr(o, 'type', 'info');
                const validType =
                  t === 'success' || t === 'warning' || t === 'danger' || t === 'info' ? t : 'info';
                return {
                  time: strOr(o, 'time'),
                  date: strOr(o, 'date'),
                  device: strOr(o, 'device'),
                  action: strOr(o, 'action'),
                  type: validType,
                };
              })
          : cur.connectionLogs;

        const securitySettings: SecuritySetting[] = Array.isArray(obj.settings)
          ? obj.settings
              .filter((o): o is Record<string, unknown> => Boolean(o && typeof o === 'object'))
              .map((o) => ({
                key: strOr(o, 'key'),
                title: strOr(o, 'title'),
                desc: strOr(o, 'desc'),
                enabled: boolOrNull(o, 'enabled') ?? false,
              }))
          : cur.securitySettings;

        return {
          ...cur,
          unknownDevices,
          connectionLogs,
          securitySettings,
          isRealData: true,
        };
      }
      case WifiTopic.STATS: {
        const obj = JSON.parse(payload) as Record<string, unknown>;
        const hasTraffic = boolOrNull(obj, 'has_traffic_data') ?? false;
        const onlineHistory24h = Array.isArray(obj.online_24h)
          ? obj.online_24h.map((v) => (Number.isFinite(Number(v)) ? Math.trunc(Number(v)) : 0))
          : cur.onlineHistory24h;
        const onlineHistory24hLabels = Array.isArray(obj.online_24h_labels)
          ? obj.online_24h_labels.map((v) => (typeof v === 'string' ? v : ''))
          : cur.onlineHistory24hLabels;
        const categoryCounts = Array.isArray(obj.category_counts)
          ? obj.category_counts.map((v) => (Number.isFinite(Number(v)) ? Math.trunc(Number(v)) : 0))
          : cur.categoryCounts;
        const categoryPct = Array.isArray(obj.category_pct)
          ? obj.category_pct.map((v) => (Number.isFinite(Number(v)) ? Math.trunc(Number(v)) : 0))
          : cur.categoryPct;

        return {
          ...cur,
          hasTrafficStats: hasTraffic,
          onlineHistory24h,
          onlineHistory24hLabels,
          categoryCounts,
          categoryPct,
          statsDay: parseStatsDataset(obj.day),
          statsWeek: parseStatsDataset(obj.week),
          statsMonth: parseStatsDataset(obj.month),
          isRealData: true,
        };
      }
      case WifiTopic.USAGE: {
        const arr = JSON.parse(payload);
        if (!Array.isArray(arr)) return cur;
        const floats = arr.map((v) => (Number.isFinite(Number(v)) ? Number(v) : 0));
        return { ...cur, usageChart24h: floats, isRealData: true };
      }
      case WifiTopic.TRANG_THAI:
        return { ...cur, trangThai: payload.trim() };
      case WifiTopic.CAP_NHAT:
        return { ...cur, capNhat: payload.trim(), isRealData: true };
      default:
        return cur;
    }
  } catch {
    return cur;
  }
}
