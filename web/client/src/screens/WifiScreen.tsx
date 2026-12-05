import React, { useMemo, useState } from 'react';
import {
  Check,
  Copy,
  Download,
  Info,
  Power,
  RefreshCw,
  Router,
  Search,
  Shield,
  ShieldAlert,
  ShieldCheck,
  Trash2,
} from 'lucide-react';
import { DualLineAreaChart, ThinBar } from '../components/Charts.js';
import {
  ChoiceChip,
  Dot,
  FlatButton,
  IconBadge,
  SectionHeader,
  SmartCard,
  StatusPill,
  WifiDevIcon,
} from '../components/Common.js';
import { DeviceSwitchRow } from '../components/Tiles.js';
import { useSmartHome } from '../store/SmartHomeContext.js';
import { SH, tint } from '../theme/colors.js';

type WifiTab = 'overview' | 'devices' | 'stats' | 'security' | 'settings';
type StatsPeriod = 'day' | 'week' | 'month';
type DevFilter = 'all' | 'online' | 'offline' | 'new' | 'trusted';

const CATEGORY_META = [
  { label: 'Máy tính / Server', color: SH.Blue },
  { label: 'Điện thoại & Tablet', color: SH.Green },
  { label: 'Smart TV', color: SH.Purple },
  { label: 'Thiết bị IoT / Khác', color: SH.Amber },
];

export function WifiScreen() {
  const {
    wifi,
    guiLenhWifi,
    khoiDongLaiWifi,
    toggleWifiSecurity,
    toggleWifiTrusted,
    requireAdminPin,
    showToast,
  } = useSmartHome();

  const [tab, setTab] = useState<WifiTab>('overview');
  const [search, setSearch] = useState('');
  const [devFilter, setDevFilter] = useState<DevFilter>('all');
  const [statsPeriod, setStatsPeriod] = useState<StatsPeriod>('day');
  const [confirmReboot, setConfirmReboot] = useState(false);

  const onlineUnblockedCount = useMemo(
    () => wifi.devices.filter((d) => d.isOnline && !d.blocked).length,
    [wifi.devices],
  );
  const offlineCount = useMemo(
    () => wifi.devices.filter((d) => !d.isOnline).length,
    [wifi.devices],
  );
  const newCount = useMemo(
    () => wifi.devices.filter((d) => d.isNew).length,
    [wifi.devices],
  );
  const trustedDevices = useMemo(
    () => wifi.devices.filter((d) => d.trusted),
    [wifi.devices],
  );

  const filteredDevices = useMemo(() => {
    const q = search.trim().toLowerCase();
    return wifi.devices.filter((d) => {
      if (devFilter === 'online' && (!d.isOnline || d.blocked)) return false;
      if (devFilter === 'offline' && d.isOnline) return false;
      if (devFilter === 'new' && !d.isNew) return false;
      if (devFilter === 'trusted' && !d.trusted) return false;
      if (!q) return true;
      return (
        d.name.toLowerCase().includes(q) ||
        d.ip.toLowerCase().includes(q) ||
        d.mac.toLowerCase().includes(q) ||
        d.brand.toLowerCase().includes(q) ||
        d.type.toLowerCase().includes(q)
      );
    });
  }, [wifi.devices, devFilter, search]);

  const categoryCounts = useMemo(() => {
    if (wifi.categoryCounts.length === 4) return wifi.categoryCounts;
    const counts = [0, 0, 0, 0];
    for (const d of wifi.devices) {
      if (d.type === 'Máy tính' || d.type === 'Laptop' || d.type === 'Server') counts[0] += 1;
      else if (d.type === 'Điện thoại' || d.type === 'Tablet') counts[1] += 1;
      else if (d.type === 'Smart TV') counts[2] += 1;
      else counts[3] += 1;
    }
    return counts;
  }, [wifi.categoryCounts, wifi.devices]);

  const totalCatDevices = categoryCounts.reduce((a, b) => a + b, 0);

  const categoryPct = useMemo(() => {
    if (wifi.categoryPct.length === 4 && totalCatDevices > 0) return wifi.categoryPct;
    if (totalCatDevices === 0) return [0, 0, 0, 0];
    return categoryCounts.map((c) => Math.round((c * 100) / totalCatDevices));
  }, [wifi.categoryPct, categoryCounts, totalCatDevices]);

  const brandBreakdown = useMemo(() => {
    const map = new Map<string, number>();
    for (const d of wifi.devices) {
      const key = d.brand || 'Chưa xác định';
      map.set(key, (map.get(key) ?? 0) + 1);
    }
    return [...map.entries()].sort((a, b) => b[1] - a[1]).slice(0, 6);
  }, [wifi.devices]);

  const activeStats =
    statsPeriod === 'day' ? wifi.statsDay : statsPeriod === 'week' ? wifi.statsWeek : wifi.statsMonth;

  const hasTrafficChart24h = wifi.hasTrafficStats && wifi.usageChart24h.length > 0;
  const hasOnlineHistory24h = wifi.onlineHistory24h.some((v) => v > 0);

  const copyText = (label: string, val: string) => {
    if (!val || val === '—') return;
    if (navigator.clipboard?.writeText) {
      void navigator.clipboard.writeText(val);
      showToast(`Đã sao chép ${label}: ${val}`, 'success');
    }
  };

  const downloadBackupJson = () => {
    const payload = {
      exportedAt: new Date().toISOString(),
      router: {
        model: wifi.info.model,
        hardwareVersion: wifi.info.hardwareVersion,
        firmwareVersion: wifi.info.firmwareVersion,
        ssid: wifi.info.ssid,
        bssid: wifi.info.bssid,
        security: wifi.info.security,
        band: wifi.info.band,
        channel: wifi.info.channel,
        bandwidth: wifi.info.bandwidth,
        routerIp: wifi.info.ipRouter,
        wanIp: wifi.info.wanIp,
        gateway: wifi.info.gateway,
        dns: wifi.info.dns,
      },
      securitySettings: wifi.securitySettings,
      trustedDevices: trustedDevices.map((d) => ({ name: d.name, mac: d.mac, ip: d.ip, brand: d.brand })),
    };
    const blob = new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `wifi-router-snapshot-${new Date().toISOString().slice(0, 10)}.json`;
    a.click();
    URL.revokeObjectURL(url);
    showToast('Đã xuất bản chụp thông số Router thật (.json).', 'success');
  };

  const triggerRouterReboot = () => {
    requireAdminPin('Khởi động lại Router WiFi', () => {
      setConfirmReboot(false);
      khoiDongLaiWifi();
    });
  };

  const channelLabel =
    wifi.info.channel !== null
      ? wifi.info.autoChannel
        ? `Kênh ${wifi.info.channel} (Tự động)`
        : `Kênh ${wifi.info.channel}`
      : '—';

  const leaseLabel =
    wifi.info.dhcpLeaseMinutes !== null
      ? wifi.info.dhcpLeaseMinutes >= 60
        ? `${Math.round(wifi.info.dhcpLeaseMinutes / 60)} giờ (${wifi.info.dhcpLeaseMinutes} phút)`
        : `${wifi.info.dhcpLeaseMinutes} phút`
      : '—';

  return (
    <div className="flex flex-col gap-2.5 lg:h-full lg:overflow-hidden">
      {/* Router Header */}
      <SmartCard className="shrink-0 flex flex-col lg:flex-row lg:items-center justify-between gap-2 p-2.5">
        <div className="flex items-center gap-2.5">
          <IconBadge
            color={!wifi.isRealData ? SH.TextDim : wifi.info.isConnected ? SH.Teal : SH.Red}
            size={36}
          >
            <Router size={18} />
          </IconBadge>
          <div>
            <div className="flex items-center gap-2 flex-wrap">
              <h2 className="text-sm font-bold text-[#E6EDF7]">
                {wifi.isRealData ? wifi.info.ssid || 'WiFi gia đình' : 'WiFi gia đình'}
              </h2>
              {!wifi.isRealData ? (
                <StatusPill
                  label={wifi.trangThai === 'loi' ? 'Lỗi đọc Router' : 'Chưa có dữ liệu'}
                  color={wifi.trangThai === 'loi' ? SH.Red : SH.Amber}
                />
              ) : (
                <>
                  <StatusPill label={wifi.info.model || 'Router thật'} color={SH.Green} />
                  <StatusPill
                    label={wifi.info.isConnected ? 'Internet trực tuyến' : 'Mất Internet WAN'}
                    color={wifi.info.isConnected ? SH.Green : SH.Red}
                  />
                  {wifi.info.security && (
                    <StatusPill label={wifi.info.security} color={SH.Blue} dot={false} />
                  )}
                </>
              )}
            </div>
            <p className="text-[11px] text-[#8A9BB8] font-mono-num">
              {wifi.isRealData
                ? `Router ${wifi.info.ipRouter || '—'} · WAN ${wifi.info.wanIp || '—'} · DNS ${wifi.info.dns || '—'}${wifi.capNhat ? ` · Cập nhật ${wifi.capNhat}` : ''}`
                : 'Đang chờ wifi_collector trên serverubuntu gửi gói MQTT wifi/#'}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2 flex-wrap">
          {wifi.isRealData && (
            <StatusPill label={`${onlineUnblockedCount}/${wifi.devices.length} online`} color={SH.Green} />
          )}
          <FlatButton
            color={SH.Teal}
            onClick={() => guiLenhWifi({ action: 'scan' }, 'Đã gửi lệnh quét lại Router WiFi.')}
          >
            <RefreshCw size={13} />
            <span>Quét Router ngay</span>
          </FlatButton>
        </div>
      </SmartCard>

      {/* 5 Tabs */}
      <div className="shrink-0 flex flex-wrap gap-2">
        <ChoiceChip label="Tổng quan" selected={tab === 'overview'} color={SH.Teal} onClick={() => setTab('overview')} />
        <ChoiceChip
          label={wifi.isRealData ? `Thiết bị (${wifi.devices.length})` : 'Thiết bị'}
          selected={tab === 'devices'}
          color={SH.Teal}
          onClick={() => setTab('devices')}
        />
        <ChoiceChip label="Thống kê" selected={tab === 'stats'} color={SH.Teal} onClick={() => setTab('stats')} />
        <ChoiceChip
          label={
            wifi.unknownDevices.length > 0
              ? `Bảo mật (${wifi.unknownDevices.length} mới)`
              : 'Bảo mật'
          }
          selected={tab === 'security'}
          color={wifi.unknownDevices.length > 0 ? SH.Red : SH.Teal}
          onClick={() => setTab('security')}
        />
        <ChoiceChip label="Thông số Router" selected={tab === 'settings'} color={SH.Teal} onClick={() => setTab('settings')} />
      </div>

      {/* Tab 0: Overview */}
      {tab === 'overview' && (
        <div className="flex-1 min-h-0 flex flex-col gap-2.5 lg:overflow-y-auto pr-0.5">
          {wifi.unknownDevices.length > 0 && (
            <div className="shrink-0 flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-[#F59E0B]/45 bg-[#F59E0B]/10 px-3.5 py-2 text-xs text-[#FDE68A]">
              <div className="flex items-center gap-2">
                <ShieldAlert size={16} className="text-[#F59E0B] shrink-0" />
                <span>
                  Phát hiện <b>{wifi.unknownDevices.length} thiết bị mới</b> chưa được duyệt tin cậy.
                </span>
              </div>
              <FlatButton color={SH.Amber} onClick={() => setTab('security')}>
                Kiểm duyệt ngay
              </FlatButton>
            </div>
          )}

          <div className="shrink-0 grid grid-cols-2 lg:grid-cols-4 gap-2.5">
            <SmartCard className="p-2.5">
              <div className="text-xs text-[#8A9BB8]">Thiết bị Online</div>
              <div className="font-mono-num text-lg font-bold text-[#22C55E] mt-0.5">
                {wifi.isRealData ? `${onlineUnblockedCount} / ${wifi.devices.length}` : '—'}
              </div>
              <div className="text-[11px] text-[#8A9BB8]">
                {wifi.isRealData ? `${trustedDevices.length} thiết bị tin cậy` : 'Chờ wifi/devices'}
              </div>
            </SmartCard>

            <SmartCard className="p-2.5">
              <div className="text-xs text-[#8A9BB8]">
                {wifi.info.downloadMbps !== null ? 'Tải xuống WAN' : 'Sóng phát & Kênh'}
              </div>
              <div className="font-mono-num text-lg font-bold text-[#4F8BFF] mt-0.5">
                {wifi.info.downloadMbps !== null
                  ? `${wifi.info.downloadMbps.toFixed(1)} Mbps`
                  : wifi.isRealData
                    ? wifi.info.band || '—'
                    : '—'}
              </div>
              <div className="text-[11px] text-[#8A9BB8]">
                {wifi.info.downloadMbps !== null
                  ? `Tải lên: ${wifi.info.uploadMbps !== null ? `${wifi.info.uploadMbps.toFixed(1)} Mbps` : '—'}`
                  : wifi.isRealData
                    ? `${channelLabel} · ${wifi.info.standard || '—'}`
                    : 'Chờ wifi/info'}
              </div>
            </SmartCard>

            <SmartCard className="p-2.5">
              <div className="text-xs text-[#8A9BB8]">Cường độ tín hiệu</div>
              <div className="font-mono-num text-lg font-bold text-[#E6EDF7] mt-0.5">
                {wifi.info.signalDbm !== null ? `${wifi.info.signalDbm} dBm` : '—'}
              </div>
              <div className="text-[11px] text-[#8A9BB8]">
                {wifi.info.signalDbm !== null
                  ? wifi.info.signalLabel
                  : 'Chỉ đo trực tiếp trên tablet Android'}
              </div>
            </SmartCard>

            <SmartCard className="p-2.5">
              <div className="text-xs text-[#8A9BB8]">Thời gian chạy Router</div>
              <div className="font-mono-num text-lg font-bold text-[#14B8A6] mt-0.5">
                {wifi.isRealData ? `${wifi.info.uptimeDays}d ${wifi.info.uptimeHours}h` : '—'}
              </div>
              <div className="text-[11px] text-[#8A9BB8]">
                {wifi.isRealData
                  ? wifi.info.isConnected
                    ? `WAN ${wifi.info.wanType || 'Connected'}`
                    : 'WAN Gián đoạn'
                  : 'Chưa nhận dữ liệu'}
              </div>
            </SmartCard>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-2.5">
            <SmartCard className="lg:col-span-7 flex flex-col justify-between gap-2 p-3">
              <SectionHeader
                title={
                  hasTrafficChart24h
                    ? 'Lưu lượng WAN 24 giờ gần đây (MB/giờ)'
                    : 'Số thiết bị online 24 giờ gần đây'
                }
              />
              <div className="flex-1 min-h-[140px] flex items-center justify-center">
                {hasTrafficChart24h ? (
                  <DualLineAreaChart
                    primary={wifi.usageChart24h}
                    labels={wifi.usageChart24h.map((_, i) => (i % 4 === 0 ? `${String(i).padStart(2, '0')}h` : ''))}
                    primaryColor={SH.Blue}
                  />
                ) : hasOnlineHistory24h ? (
                  <DualLineAreaChart
                    primary={wifi.onlineHistory24h}
                    labels={
                      wifi.onlineHistory24hLabels.length === wifi.onlineHistory24h.length
                        ? wifi.onlineHistory24hLabels
                        : wifi.onlineHistory24h.map((_, i) => (i % 4 === 0 ? `${String(i).padStart(2, '0')}h` : ''))
                    }
                    primaryColor={SH.Teal}
                  />
                ) : (
                  <div className="text-center text-xs text-[#8A9BB8] py-8">
                    {!wifi.isRealData
                      ? 'Chưa có dữ liệu từ wifi_collector (topic wifi/#).'
                      : 'Đang tích lũy lịch sử 24 giờ từ Router trên serverubuntu…'}
                  </div>
                )}
              </div>
            </SmartCard>

            <SmartCard className="lg:col-span-5 flex flex-col justify-between gap-2.5 p-3">
              <SectionHeader title="Thông tin mạng & Công cụ nhanh" />
              <div className="grid grid-cols-2 gap-1.5 text-[11px]">
                {[
                  ['SSID', wifi.info.ssid || '—'],
                  ['Bảo mật', wifi.info.security || '—'],
                  ['IP Router', wifi.info.ipRouter || '—'],
                  ['WAN IP', wifi.info.wanIp || '—'],
                  ['Gateway', wifi.info.gateway || '—'],
                  ['DNS', wifi.info.dns || '—'],
                ].map(([lbl, val]) => (
                  <button
                    key={lbl}
                    type="button"
                    onClick={() => copyText(lbl, val)}
                    className="flex items-center justify-between gap-1.5 rounded-xl border border-[#253459] bg-[#0E1627] px-2.5 py-1.5 text-left hover:border-[#14B8A6]/50 cursor-pointer"
                    title="Bấm để sao chép"
                  >
                    <div className="min-w-0">
                      <div className="text-[10px] text-[#8A9BB8]">{lbl}</div>
                      <div className="font-mono-num font-semibold text-[#E6EDF7] truncate">{val}</div>
                    </div>
                    {val !== '—' && <Copy size={11} className="text-[#64748B] shrink-0" />}
                  </button>
                ))}
              </div>

              <div className="flex flex-wrap gap-2 pt-1">
                <FlatButton
                  color={SH.Teal}
                  onClick={() => guiLenhWifi({ action: 'scan' }, 'Đã gửi lệnh quét lại Router WiFi.')}
                >
                  <RefreshCw size={13} />
                  <span>Quét ngay</span>
                </FlatButton>
                <FlatButton color={SH.Blue} onClick={() => setTab('security')}>
                  <ShieldCheck size={13} />
                  <span>Mở tab Bảo mật</span>
                </FlatButton>
                <FlatButton color={SH.Red} onClick={triggerRouterReboot}>
                  <Power size={13} />
                  <span>Reboot Router</span>
                </FlatButton>
              </div>
            </SmartCard>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-2.5">
            <SmartCard className="lg:col-span-7 p-3 space-y-2">
              <SectionHeader
                title="Thiết bị đang trong bảng DHCP"
                action={
                  <button
                    type="button"
                    onClick={() => setTab('devices')}
                    className="text-xs font-semibold text-[#14B8A6] hover:underline cursor-pointer"
                  >
                    Xem tất cả ({wifi.devices.length}) →
                  </button>
                }
              />
              {!wifi.isRealData || wifi.devices.length === 0 ? (
                <div className="text-xs text-[#8A9BB8] py-4 text-center">
                  {!wifi.isRealData ? 'Chưa nhận được danh sách thiết bị từ router.' : 'Không có thiết bị nào trong bảng DHCP.'}
                </div>
              ) : (
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                  {[...wifi.devices]
                    .sort((a, b) => Number(b.isOnline) - Number(a.isOnline))
                    .slice(0, 6)
                    .map((d) => (
                      <div
                        key={d.id}
                        className="flex items-center justify-between gap-2 rounded-xl border border-[#253459] bg-[#0E1627] px-2.5 py-1.5 text-xs"
                      >
                        <div className="flex items-center gap-2 min-w-0">
                          <IconBadge color={d.isOnline ? SH.Teal : SH.TextDim} active={d.isOnline} size={28}>
                            <WifiDevIcon icon={d.icon} size={14} />
                          </IconBadge>
                          <div className="min-w-0">
                            <div className="font-semibold text-[#E6EDF7] truncate">{d.name}</div>
                            <div className="font-mono-num text-[10px] text-[#8A9BB8] truncate">
                              {d.ip} {d.band ? `· ${d.band}` : ''} {d.brand ? `· ${d.brand}` : ''}
                            </div>
                          </div>
                        </div>
                        <Dot color={d.isOnline && !d.blocked ? SH.Green : SH.TextDim} />
                      </div>
                    ))}
                </div>
              )}
            </SmartCard>

            <SmartCard className="lg:col-span-5 p-3 space-y-2">
              <SectionHeader title="Phân bố nhóm thiết bị thật" />
              <div className="space-y-2">
                {CATEGORY_META.map((cat, idx) => {
                  const cnt = categoryCounts[idx] ?? 0;
                  const pct = categoryPct[idx] ?? 0;
                  return (
                    <ThinBar
                      key={cat.label}
                      label={cat.label}
                      valueText={`${cnt} thiết bị (${pct}%)`}
                      fraction={pct / 100}
                      color={cat.color}
                    />
                  );
                })}
              </div>
            </SmartCard>
          </div>
        </div>
      )}

      {/* Tab 1: Devices */}
      {tab === 'devices' && (
        <div className="flex-1 min-h-0 flex flex-col gap-2.5">
          <div className="shrink-0 grid grid-cols-2 sm:grid-cols-4 gap-2.5">
            <SmartCard className="p-2.5">
              <div className="text-xs text-[#8A9BB8]">Tổng thiết bị</div>
              <div className="font-mono-num text-lg font-bold text-[#E6EDF7]">
                {wifi.isRealData ? wifi.devices.length : '—'}
              </div>
            </SmartCard>
            <SmartCard className="p-2.5">
              <div className="text-xs text-[#8A9BB8]">Đang Online</div>
              <div className="font-mono-num text-lg font-bold text-[#22C55E]">
                {wifi.isRealData ? onlineUnblockedCount : '—'}
              </div>
            </SmartCard>
            <SmartCard className="p-2.5">
              <div className="text-xs text-[#8A9BB8]">Offline</div>
              <div className="font-mono-num text-lg font-bold text-[#8A9BB8]">
                {wifi.isRealData ? offlineCount : '—'}
              </div>
            </SmartCard>
            <SmartCard className="p-2.5">
              <div className="text-xs text-[#8A9BB8]">Thiết bị mới</div>
              <div className="font-mono-num text-lg font-bold text-[#F59E0B]">
                {wifi.isRealData ? newCount : '—'}
              </div>
            </SmartCard>
          </div>

          <div className="shrink-0 flex flex-col sm:flex-row sm:items-center justify-between gap-2">
            <div className="relative flex-1 max-w-sm">
              <Search size={15} className="absolute left-3 top-1/2 -translate-y-1/2 text-[#8A9BB8]" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Tìm tên thiết bị, hãng, IP, MAC…"
                className="w-full rounded-xl border border-[#253459] bg-[#0E1627] pl-9 pr-3 py-1.5 text-xs text-[#E6EDF7] outline-none focus:border-[#14B8A6]"
              />
            </div>
            <div className="flex flex-wrap gap-1.5">
              <ChoiceChip label="Tất cả" selected={devFilter === 'all'} color={SH.Teal} onClick={() => setDevFilter('all')} />
              <ChoiceChip label="Online" selected={devFilter === 'online'} color={SH.Green} onClick={() => setDevFilter('online')} />
              <ChoiceChip label="Offline" selected={devFilter === 'offline'} color={SH.TextSecondary} onClick={() => setDevFilter('offline')} />
              <ChoiceChip label="Mới" selected={devFilter === 'new'} color={SH.Amber} onClick={() => setDevFilter('new')} />
              <ChoiceChip label="Tin cậy" selected={devFilter === 'trusted'} color={SH.Blue} onClick={() => setDevFilter('trusted')} />
            </div>
          </div>

          {!wifi.isRealData ? (
            <SmartCard className="flex-1 flex items-center justify-center p-6 text-xs text-[#8A9BB8]">
              Chưa nhận được danh sách thiết bị từ topic MQTT wifi/devices.
            </SmartCard>
          ) : filteredDevices.length === 0 ? (
            <SmartCard className="flex-1 flex items-center justify-center p-6 text-xs text-[#8A9BB8]">
              Không có thiết bị nào khớp với bộ lọc.
            </SmartCard>
          ) : (
            <div className="flex-1 min-h-0 overflow-y-auto grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-2.5 pr-1 content-start">
              {filteredDevices.map((d) => (
                <SmartCard key={d.id} className="space-y-2 p-2.5">
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-2.5 min-w-0">
                      <IconBadge color={d.isOnline ? SH.Teal : SH.TextDim} active={d.isOnline} size={36}>
                        <WifiDevIcon icon={d.icon} size={17} />
                      </IconBadge>
                      <div className="min-w-0">
                        <div className="flex items-center gap-1.5">
                          <span className="text-xs font-bold text-[#E6EDF7] truncate">{d.name}</span>
                          {d.isNew && <StatusPill label="Mới" color={SH.Amber} dot={false} />}
                        </div>
                        <div className="text-[11px] text-[#94A3B8] truncate">
                          {[d.brand || 'Hãng: —', d.type || 'Loại: —'].join(' · ')}
                        </div>
                        <div className="text-[11px] text-[#8A9BB8] font-mono-num truncate">
                          {d.ip} · {d.mac} {d.band ? `· ${d.band}` : ''}
                        </div>
                      </div>
                    </div>
                    <StatusPill
                      label={d.isOnline ? 'Online' : 'Offline'}
                      color={d.isOnline ? SH.Green : SH.TextDim}
                    />
                  </div>

                  <div className="flex items-center justify-between pt-2 border-t border-[#253459] text-[11px]">
                    <span className="text-[#8A9BB8] font-mono-num">
                      {d.firstSeen ? `Thấy lần đầu: ${d.firstSeen}` : d.leaseRemainingSec ? `Lease: ${Math.round(d.leaseRemainingSec / 60)}p` : 'DHCP Router'}
                    </span>
                    <FlatButton
                      color={d.trusted ? SH.Green : SH.Blue}
                      onClick={() => toggleWifiTrusted(d.mac || d.id)}
                    >
                      <Check size={12} />
                      <span>{d.trusted ? 'Tin cậy' : 'Đánh dấu tin cậy'}</span>
                    </FlatButton>
                  </div>
                </SmartCard>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Tab 2: Stats */}
      {tab === 'stats' && (
        <div className="flex-1 min-h-0 flex flex-col gap-2.5 lg:overflow-y-auto pr-0.5">
          {!wifi.isRealData ? (
            <SmartCard className="flex-1 flex flex-col items-center justify-center p-8 text-center gap-2">
              <Info size={24} className="text-[#8A9BB8]" />
              <div className="text-sm font-bold text-[#E6EDF7]">Chưa có số liệu thống kê WiFi</div>
              <div className="text-xs text-[#8A9BB8]">
                Đang chờ wifi_collector trên serverubuntu publish topic wifi/stats.
              </div>
            </SmartCard>
          ) : wifi.hasTrafficStats && activeStats ? (
            <>
              <div className="shrink-0 flex gap-2">
                <ChoiceChip label="24 giờ" selected={statsPeriod === 'day'} color={SH.Blue} onClick={() => setStatsPeriod('day')} />
                <ChoiceChip label="7 ngày" selected={statsPeriod === 'week'} color={SH.Blue} onClick={() => setStatsPeriod('week')} />
                <ChoiceChip label="28 ngày" selected={statsPeriod === 'month'} color={SH.Blue} onClick={() => setStatsPeriod('month')} />
              </div>

              <div className="shrink-0 grid grid-cols-2 lg:grid-cols-4 gap-2.5">
                <SmartCard className="p-2.5">
                  <div className="text-xs text-[#8A9BB8]">{activeStats.downLabel}</div>
                  <div className="font-mono-num text-lg font-bold text-[#4F8BFF] mt-0.5">{activeStats.downVal}</div>
                  <div className="text-[11px] text-[#8A9BB8]">{activeStats.downSub}</div>
                </SmartCard>
                <SmartCard className="p-2.5">
                  <div className="text-xs text-[#8A9BB8]">{activeStats.upLabel}</div>
                  <div className="font-mono-num text-lg font-bold text-[#14B8A6] mt-0.5">{activeStats.upVal}</div>
                  <div className="text-[11px] text-[#8A9BB8]">{activeStats.upSub}</div>
                </SmartCard>
                <SmartCard className="p-2.5">
                  <div className="text-xs text-[#8A9BB8]">{activeStats.totalLabel}</div>
                  <div className="font-mono-num text-lg font-bold text-[#E6EDF7] mt-0.5">{activeStats.totalVal}</div>
                  <div className="text-[11px] text-[#8A9BB8]">{activeStats.totalSub}</div>
                </SmartCard>
                <SmartCard className="p-2.5">
                  <div className="text-xs text-[#8A9BB8]">Tốc độ đỉnh</div>
                  <div className="font-mono-num text-lg font-bold text-[#A78BFA] mt-0.5">{activeStats.peakVal}</div>
                  <div className="text-[11px] text-[#8A9BB8]">{activeStats.peakSub}</div>
                </SmartCard>
              </div>

              <SmartCard className="flex flex-col justify-between gap-2 p-3">
                <SectionHeader title={activeStats.title} subtitle="Xanh dương: Tải xuống (MB) · Ngọc: Tải lên (MB)" />
                <div className="min-h-[160px] flex items-center">
                  <DualLineAreaChart
                    labels={activeStats.labels}
                    primary={activeStats.down}
                    secondary={activeStats.up}
                  />
                </div>
              </SmartCard>
            </>
          ) : (
            <>
              <div className="shrink-0 flex items-center gap-2.5 rounded-2xl border border-[#F59E0B]/40 bg-[#F59E0B]/10 px-3.5 py-2.5 text-xs text-[#FDE68A]">
                <Info size={16} className="text-[#F59E0B] shrink-0" />
                <span>
                  Router <b>{wifi.info.model || 'TP-Link'}</b> không cung cấp bộ đếm lưu lượng WAN (MB/GB). Biểu đồ băng thông giả đã được gỡ bỏ — bên dưới là lịch sử thiết bị online và phân bố thiết bị thật.
                </span>
              </div>

              <SmartCard className="flex flex-col justify-between gap-2 p-3">
                <SectionHeader
                  title="Số thiết bị online theo giờ (24 giờ qua)"
                  subtitle={`Cao nhất: ${Math.max(0, ...wifi.onlineHistory24h)} thiết bị`}
                />
                <div className="min-h-[150px] flex items-center justify-center">
                  {hasOnlineHistory24h ? (
                    <DualLineAreaChart
                      labels={
                        wifi.onlineHistory24hLabels.length === wifi.onlineHistory24h.length
                          ? wifi.onlineHistory24hLabels
                          : wifi.onlineHistory24h.map((_, i) => (i % 4 === 0 ? `${String(i).padStart(2, '0')}h` : ''))
                      }
                      primary={wifi.onlineHistory24h}
                      primaryColor={SH.Teal}
                    />
                  ) : (
                    <div className="text-xs text-[#8A9BB8] py-8">
                      Đang tích lũy lịch sử thiết bị online từ wifi_collector…
                    </div>
                  )}
                </div>
              </SmartCard>
            </>
          )}

          {wifi.isRealData && (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-2.5">
              <SmartCard className="p-3 space-y-2">
                <SectionHeader title={`Phân bố theo nhóm thiết bị (${totalCatDevices})`} />
                <div className="space-y-2">
                  {CATEGORY_META.map((cat, idx) => {
                    const cnt = categoryCounts[idx] ?? 0;
                    const pct = categoryPct[idx] ?? 0;
                    return (
                      <ThinBar
                        key={cat.label}
                        label={cat.label}
                        valueText={`${cnt} thiết bị (${pct}%)`}
                        fraction={pct / 100}
                        color={cat.color}
                      />
                    );
                  })}
                </div>
              </SmartCard>

              <SmartCard className="p-3 space-y-2">
                <SectionHeader title="Thiết bị theo hãng sản xuất (OUI MAC)" />
                {brandBreakdown.length === 0 ? (
                  <div className="text-xs text-[#8A9BB8] py-4">Chưa có thiết bị nào.</div>
                ) : (
                  <div className="space-y-2">
                    {brandBreakdown.map(([brand, count], idx) => {
                      const maxCnt = brandBreakdown[0]?.[1] || 1;
                      const colors = [SH.Blue, SH.Green, SH.Purple, SH.Amber, SH.Teal, SH.Cyan];
                      return (
                        <ThinBar
                          key={brand}
                          label={brand}
                          valueText={`${count} thiết bị`}
                          fraction={count / maxCnt}
                          color={colors[idx % colors.length]}
                        />
                      );
                    })}
                  </div>
                )}
              </SmartCard>
            </div>
          )}
        </div>
      )}

      {/* Tab 3: Security */}
      {tab === 'security' && (
        <div className="flex-1 min-h-0 flex flex-col gap-2.5 lg:overflow-hidden">
          <SmartCard
            className="shrink-0 flex flex-wrap items-center justify-between gap-2 p-2.5"
            style={{
              borderColor:
                !wifi.isRealData || wifi.unknownDevices.length > 0
                  ? tint(SH.Amber, 0.5)
                  : tint(SH.Green, 0.4),
            }}
          >
            <div className="flex items-center gap-2.5">
              <IconBadge
                color={!wifi.isRealData || wifi.unknownDevices.length > 0 ? SH.Amber : SH.Green}
                size={32}
              >
                {wifi.unknownDevices.length > 0 ? <ShieldAlert size={16} /> : <ShieldCheck size={16} />}
              </IconBadge>
              <div>
                <div className="text-xs font-bold text-[#E6EDF7]">
                  {!wifi.isRealData
                    ? 'Chưa nhận được dữ liệu bảo mật từ wifi_collector'
                    : wifi.unknownDevices.length > 0
                      ? `Phát hiện ${wifi.unknownDevices.length} thiết bị mới chưa duyệt tin cậy`
                      : 'Không có thiết bị lạ chờ duyệt'}
                </div>
                <div className="text-[11px] text-[#8A9BB8]">
                  {wifi.isRealData
                    ? `${trustedDevices.length} thiết bị tin cậy · Bảo mật WiFi: ${wifi.info.security || '—'}`
                    : 'Kiểm tra wifi_collector đang chạy trên serverubuntu'}
                </div>
              </div>
            </div>
            <FlatButton
              color={SH.Teal}
              onClick={() => guiLenhWifi({ action: 'scan' }, 'Đã gửi lệnh quét lại Router WiFi.')}
            >
              <RefreshCw size={13} />
              <span>Quét Router ngay</span>
            </FlatButton>
          </SmartCard>

          <div className="flex-1 min-h-0 grid grid-cols-1 lg:grid-cols-2 gap-2.5">
            <div className="flex flex-col min-h-0 gap-2.5">
              <SmartCard className="flex-1 min-h-0 flex flex-col gap-2 p-3">
                <SectionHeader title="Cấu hình giám sát (wifi_collector)" />
                <div className="flex-1 min-h-0 overflow-y-auto space-y-2 pr-1">
                  {wifi.securitySettings.length === 0 ? (
                    <div className="text-xs text-[#8A9BB8] py-3">
                      Chưa nhận được cấu hình từ topic wifi/security.
                    </div>
                  ) : (
                    wifi.securitySettings.map((s) => (
                      <DeviceSwitchRow
                        key={s.key}
                        icon={<Shield size={16} />}
                        label={s.title}
                        subtitle={s.desc}
                        color={SH.Teal}
                        checked={s.enabled}
                        onToggle={() => toggleWifiSecurity(s.key)}
                      />
                    ))
                  )}
                </div>
              </SmartCard>

              <SmartCard className="shrink-0 max-h-[210px] flex flex-col gap-2 p-3">
                <SectionHeader title={`Thiết bị tin cậy (${trustedDevices.length})`} />
                <div className="flex-1 min-h-0 overflow-y-auto space-y-1.5 pr-1">
                  {trustedDevices.length === 0 ? (
                    <div className="text-xs text-[#8A9BB8] py-2">
                      Chưa đánh dấu thiết bị tin cậy nào (bấm ở tab Thiết bị để thêm).
                    </div>
                  ) : (
                    trustedDevices.map((d) => (
                      <div
                        key={d.id}
                        className="flex items-center justify-between gap-2 rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-1.5 text-xs"
                      >
                        <div className="min-w-0">
                          <div className="font-semibold text-[#E6EDF7] truncate">{d.name}</div>
                          <div className="font-mono-num text-[10px] text-[#8A9BB8]">{d.mac}</div>
                        </div>
                        <button
                          type="button"
                          onClick={() => toggleWifiTrusted(d.mac || d.id)}
                          className="text-[11px] font-semibold text-[#FCA5A5] hover:underline shrink-0 cursor-pointer"
                        >
                          Gỡ tin cậy
                        </button>
                      </div>
                    ))
                  )}
                </div>
              </SmartCard>
            </div>

            <div className="flex flex-col min-h-0 gap-2.5">
              {wifi.unknownDevices.length > 0 && (
                <SmartCard className="shrink-0 space-y-2 p-3">
                  <SectionHeader title="Thiết bị mới chờ duyệt" />
                  {wifi.unknownDevices.map((u) => (
                    <div
                      key={u.id}
                      className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 rounded-xl border border-[#F59E0B]/40 bg-[#F59E0B]/10 p-2.5 text-xs"
                    >
                      <div>
                        <div className="font-bold text-[#E6EDF7]">{u.name}</div>
                        <div className="text-[11px] text-[#8A9BB8] font-mono-num">
                          {u.ip} · {u.mac} {u.time ? `· ${u.time}` : ''}
                        </div>
                        <div className="text-[11px] text-[#FCD34D]">{u.reason}</div>
                      </div>
                      <div className="flex gap-2 shrink-0">
                        <FlatButton
                          color={SH.Green}
                          onClick={() => guiLenhWifi({ action: 'allow_mac', mac: u.mac }, `Đã duyệt tin cậy ${u.mac}`)}
                        >
                          Cho phép
                        </FlatButton>
                        <FlatButton
                          color={SH.TextSecondary}
                          onClick={() => guiLenhWifi({ action: 'dismiss_unknown', mac: u.mac }, `Đã bỏ qua cảnh báo ${u.mac}`)}
                        >
                          Bỏ qua
                        </FlatButton>
                      </div>
                    </div>
                  ))}
                </SmartCard>
              )}

              <SmartCard className="flex-1 min-h-0 flex flex-col gap-2 p-3">
                <SectionHeader
                  title="Nhật ký kết nối thật"
                  action={
                    wifi.connectionLogs.length > 0 ? (
                      <button
                        type="button"
                        onClick={() => guiLenhWifi({ action: 'clear_logs' }, 'Đã xóa nhật ký kết nối WiFi.')}
                        className="flex items-center gap-1 text-[11px] font-semibold text-[#FCA5A5] hover:underline cursor-pointer"
                      >
                        <Trash2 size={12} />
                        <span>Xóa nhật ký</span>
                      </button>
                    ) : undefined
                  }
                />
                <div className="flex-1 min-h-0 overflow-y-auto space-y-1.5 pr-1">
                  {wifi.connectionLogs.length === 0 ? (
                    <div className="text-xs text-[#8A9BB8] py-6 text-center">
                      Chưa có sự kiện kết nối nào được ghi nhận.
                    </div>
                  ) : (
                    wifi.connectionLogs.map((log, i) => {
                      const logColor =
                        log.type === 'success'
                          ? SH.Green
                          : log.type === 'warning'
                            ? SH.Amber
                            : log.type === 'danger'
                              ? SH.Red
                              : SH.Blue;
                      return (
                        <div
                          key={`${log.time}-${log.device}-${i}`}
                          className="flex items-start justify-between gap-2 rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-1.5 text-xs"
                        >
                          <div className="flex items-start gap-2 min-w-0">
                            <span className="mt-1 shrink-0">
                              <Dot color={logColor} size={6} />
                            </span>
                            <div className="min-w-0">
                              <div className="font-semibold text-[#E6EDF7] truncate">{log.device}</div>
                              <div className="text-[11px]" style={{ color: logColor }}>
                                {log.action}
                              </div>
                            </div>
                          </div>
                          <span className="font-mono-num text-[11px] text-[#8A9BB8] shrink-0">
                            {log.time} · {log.date}
                          </span>
                        </div>
                      );
                    })
                  )}
                </div>
              </SmartCard>
            </div>
          </div>
        </div>
      )}

      {/* Tab 4: Router Info & System Tools (100% real data) */}
      {tab === 'settings' && (
        <div className="flex-1 min-h-0 grid grid-cols-1 lg:grid-cols-12 gap-2.5 items-start lg:overflow-y-auto pr-0.5">
          {/* Col 1: Router Hardware + LAN/DHCP */}
          <div className="lg:col-span-6 space-y-2.5">
            <SmartCard className="space-y-2.5 p-3">
              <SectionHeader title="Thông tin phần cứng Router (đọc trực tiếp)" />
              <div className="grid grid-cols-2 gap-2 text-xs">
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">Model</div>
                  <div className="font-semibold text-[#E6EDF7] truncate">{wifi.info.model || '—'}</div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">Phần cứng</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7] truncate">
                    {wifi.info.hardwareVersion || '—'}
                  </div>
                </div>
                <div className="col-span-2 rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">Firmware</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7] truncate">
                    {wifi.info.firmwareVersion || '—'}
                  </div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">BSSID</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7] truncate">{wifi.info.bssid || '—'}</div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">Uptime hệ thống</div>
                  <div className="font-mono-num font-semibold text-[#22C55E]">
                    {wifi.isRealData ? `${wifi.info.uptimeDays} ngày ${wifi.info.uptimeHours} giờ` : '—'}
                  </div>
                </div>
              </div>
            </SmartCard>

            <SmartCard className="space-y-2.5 p-3">
              <SectionHeader
                title="Cấu hình LAN / DHCP (chỉ đọc)"
                action={
                  <StatusPill
                    label={
                      wifi.info.dhcpEnabled === true
                        ? 'DHCP: Bật'
                        : wifi.info.dhcpEnabled === false
                          ? 'DHCP: Tắt'
                          : 'DHCP: —'
                    }
                    color={wifi.info.dhcpEnabled === true ? SH.Green : SH.TextDim}
                  />
                }
              />
              <div className="grid grid-cols-2 gap-2 text-xs">
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">IP Router (LAN)</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7]">{wifi.info.ipRouter || '—'}</div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">Subnet Mask</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7]">{wifi.info.subnetMask || '—'}</div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">Dải IP DHCP</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7] truncate">
                    {wifi.info.dhcpStart && wifi.info.dhcpEnd
                      ? `${wifi.info.dhcpStart} – ${wifi.info.dhcpEnd}`
                      : '—'}
                  </div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">Lease Time</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7]">{leaseLabel}</div>
                </div>
              </div>
            </SmartCard>
          </div>

          {/* Col 2: WAN & WLAN + System Tools */}
          <div className="lg:col-span-6 space-y-2.5">
            <SmartCard className="space-y-2.5 p-3">
              <SectionHeader title="WAN & Sóng phát WiFi (đọc từ Router)" />
              <div className="grid grid-cols-2 gap-2 text-xs">
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">Kiểu kết nối WAN</div>
                  <div className="font-semibold text-[#E6EDF7]">{wifi.info.wanType || '—'}</div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">WAN IP</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7]">{wifi.info.wanIp || '—'}</div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">WAN Gateway</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7]">{wifi.info.gateway || '—'}</div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">DNS</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7] truncate">
                    {[wifi.info.dns, wifi.info.dnsSecondary].filter((x) => x && x !== '—').join(', ') || '—'}
                  </div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">Băng tần & Chuẩn</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7]">
                    {[wifi.info.band, wifi.info.standard].filter((x) => x && x !== '—').join(' · ') || '—'}
                  </div>
                </div>
                <div className="rounded-xl bg-[#0E1627] border border-[#253459] px-2.5 py-2">
                  <div className="text-[10px] text-[#8A9BB8]">Kênh / Độ rộng</div>
                  <div className="font-mono-num font-semibold text-[#E6EDF7] truncate">
                    {channelLabel} · {wifi.info.bandwidth || '—'}
                  </div>
                </div>
              </div>
              <div className="text-[11px] text-[#8A9BB8]">
                Để đổi mật khẩu WiFi / DNS / DHCP an toàn, truy cập trang quản trị Router trực tiếp tại{' '}
                <span className="font-mono-num text-[#E6EDF7]">http://{wifi.info.ipRouter || '192.168.1.1'}</span>.
              </div>
            </SmartCard>

            <SmartCard className="space-y-3 p-3">
              <SectionHeader title="Công cụ điều khiển Router thật" />
              <div className="flex flex-wrap gap-2">
                <FlatButton
                  color={SH.Teal}
                  onClick={() => guiLenhWifi({ action: 'scan' }, 'Đã gửi lệnh quét lại Router WiFi.')}
                >
                  <RefreshCw size={13} />
                  <span>Quét lại Router ngay</span>
                </FlatButton>
                <FlatButton color={SH.Blue} onClick={downloadBackupJson}>
                  <Download size={13} />
                  <span>Xuất thông số (.json)</span>
                </FlatButton>
              </div>

              <div className="border-t border-[#253459] pt-2.5 space-y-2">
                <div className="flex items-center gap-2 text-xs text-[#F59E0B]">
                  <ShieldAlert size={15} />
                  <span>Khởi động lại Router (gửi lệnh &quot;reboot&quot; tới wifi/cmd, mạng ngắt ~45s).</span>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  {!confirmReboot ? (
                    <FlatButton color={SH.Red} onClick={() => setConfirmReboot(true)}>
                      <Power size={13} />
                      <span>Khởi động lại Router</span>
                    </FlatButton>
                  ) : (
                    <>
                      <FlatButton color={SH.Red} variant="solid" onClick={triggerRouterReboot}>
                        Xác nhận Reboot ngay
                      </FlatButton>
                      <FlatButton color={SH.TextSecondary} onClick={() => setConfirmReboot(false)}>
                        Hủy
                      </FlatButton>
                    </>
                  )}
                </div>
              </div>
            </SmartCard>
          </div>
        </div>
      )}
    </div>
  );
}
