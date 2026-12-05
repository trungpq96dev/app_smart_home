import React, { useCallback, useEffect, useState } from 'react';
import {
  CheckCircle2,
  Cpu,
  Edit3,
  Plus,
  Radar,
  RefreshCw,
  ShieldCheck,
  Trash2,
  Video,
  X,
} from 'lucide-react';
import {
  CameraPlaybackClient,
  type ManagedCameraInfo,
  type ScannedLanCamera,
} from '../data/cameraRecorder.js';
import { SH } from '../theme/colors.js';
import { FlatButton } from './Common.js';

const inputCls =
  'w-full rounded-xl border border-[#253459] bg-[#0B1220] px-3 py-2 text-xs text-[#E6EDF7] placeholder-[#5F6F8C] focus:border-[#4F8BFF] focus:outline-none';

const BRAND_PRESET: Record<
  'imou' | 'ezviz' | 'rtsp',
  { label: string; main: string; sub: string; passHint: string }
> = {
  imou: {
    label: 'Imou (RTSP / ONVIF)',
    main: '/cam/realmonitor?channel=1&subtype=0',
    sub: '/cam/realmonitor?channel=1&subtype=1',
    passHint: 'Safety Code 8 ký tự in ở tem đáy camera Imou',
  },
  ezviz: {
    label: 'Ezviz (RTSP / ONVIF)',
    main: '/h264/ch1/main/av_stream',
    sub: '/h264/ch1/sub/av_stream',
    passHint: 'Verification Code 6 ký tự in ở tem đáy camera Ezviz',
  },
  rtsp: {
    label: 'RTSP tùy chỉnh',
    main: '/cam/realmonitor?channel=1&subtype=0',
    sub: '/cam/realmonitor?channel=1&subtype=1',
    passHint: 'Mật khẩu tài khoản RTSP của camera',
  },
};

export function HopThoaiQuanLyCamera({
  open,
  apiPort,
  onClose,
  onChanged,
  onNotice,
}: {
  open: boolean;
  apiPort: number | null;
  onClose: () => void;
  onChanged: () => void;
  onNotice: (msg: string, tone?: 'info' | 'success' | 'warning' | 'error') => void;
}) {
  const [managed, setManaged] = useState<ManagedCameraInfo[]>([]);
  const [loadingList, setLoadingList] = useState(false);
  const [listError, setListError] = useState<string | null>(null);

  const [scanning, setScanning] = useState(false);
  const [scanned, setScanned] = useState<ScannedLanCamera[]>([]);
  const [scanMsg, setScanMsg] = useState<string | null>(null);

  const [rediscovering, setRediscovering] = useState(false);
  const [saving, setSaving] = useState(false);

  // Form state (mặc định gợi ý sẵn Imou "Nhà 1")
  const [editingId, setEditingId] = useState<string | null>(null);
  const [name, setName] = useState('Nhà 1');
  const [brand, setBrand] = useState<'imou' | 'ezviz' | 'rtsp'>('imou');
  const [host, setHost] = useState('');
  const [mac, setMac] = useState('');
  const [onvifUuid, setOnvifUuid] = useState('');
  const [user, setUser] = useState('admin');
  const [password, setPassword] = useState('');
  const [hasSavedPass, setHasSavedPass] = useState(false);
  const [rtspPort, setRtspPort] = useState('554');
  const [onvifPort, setOnvifPort] = useState('80');
  const [rtspMainPath, setRtspMainPath] = useState(BRAND_PRESET.imou.main);
  const [rtspSubPath, setRtspSubPath] = useState(BRAND_PRESET.imou.sub);
  const [ptzEnabled, setPtzEnabled] = useState(true);
  const [indoor, setIndoor] = useState(true);
  const [transcodeH264, setTranscodeH264] = useState(false);
  const [showAdvanced, setShowAdvanced] = useState(false);

  const resetForm = useCallback((defaultName = 'Nhà 1') => {
    setEditingId(null);
    setName(defaultName);
    setBrand('imou');
    setHost('');
    setMac('');
    setOnvifUuid('');
    setUser('admin');
    setPassword('');
    setHasSavedPass(false);
    setRtspPort('554');
    setOnvifPort('80');
    setRtspMainPath(BRAND_PRESET.imou.main);
    setRtspSubPath(BRAND_PRESET.imou.sub);
    setPtzEnabled(true);
    setIndoor(true);
    setTranscodeH264(false);
  }, []);

  const taiDanhSach = useCallback(async () => {
    setLoadingList(true);
    setListError(null);
    const res = await CameraPlaybackClient.taiDanhSachCameraQuanLy(apiPort);
    setLoadingList(false);
    if (res.ok) {
      setManaged(res.cameras);
    } else {
      setListError(res.error || 'Chưa kết nối được dịch vụ camera_recorder (:1985).');
    }
  }, [apiPort]);

  useEffect(() => {
    if (open) {
      void taiDanhSach();
    }
  }, [open, taiDanhSach]);

  if (!open) return null;

  const chonHang = (b: 'imou' | 'ezviz' | 'rtsp') => {
    setBrand(b);
    setRtspMainPath(BRAND_PRESET[b].main);
    setRtspSubPath(BRAND_PRESET[b].sub);
  };

  const chonCamQuet = (item: ScannedLanCamera) => {
    setHost(item.ip);
    if (item.mac) setMac(item.mac);
    if (item.onvifUuid) setOnvifUuid(item.onvifUuid);
    setRtspPort(String(item.rtspPort || 554));
    setOnvifPort(String(item.onvifPort || 80));
    if (item.brandGuess === 'imou' || item.brandGuess === 'ezviz') {
      chonHang(item.brandGuess);
    }
    onNotice(`Đã điền IP ${item.ip}${item.mac ? ` · MAC ${item.mac}` : ''} vào biểu mẫu.`, 'info');
  };

  const chonSuaCam = (cam: ManagedCameraInfo) => {
    setEditingId(cam.id);
    setName(cam.name);
    setBrand(cam.brand);
    setHost(cam.host);
    setMac(cam.mac);
    setOnvifUuid(cam.onvifUuid);
    setUser(cam.user || 'admin');
    setPassword('');
    setHasSavedPass(cam.hasPassword);
    setRtspPort(String(cam.rtspPort || 554));
    setOnvifPort(String(cam.onvifPort || 80));
    setRtspMainPath(cam.rtspMainPath || BRAND_PRESET[cam.brand].main);
    setRtspSubPath(cam.rtspSubPath || BRAND_PRESET[cam.brand].sub);
    setPtzEnabled(cam.ptzEnabled);
    setIndoor(cam.indoor);
    setTranscodeH264(cam.transcodeSdH264);
  };

  const handleQuetLan = async () => {
    setScanning(true);
    setScanMsg(null);
    const res = await CameraPlaybackClient.quetCameraLan(apiPort);
    setScanning(false);
    setScanned(res.found);
    setScanMsg(res.message);
    if (!res.ok) {
      onNotice(res.message, 'warning');
    }
  };

  const handleDoLaiIp = async () => {
    setRediscovering(true);
    const res = await CameraPlaybackClient.doLaiIpCamera(apiPort);
    setRediscovering(false);
    onNotice(res.message, res.ok ? 'success' : 'warning');
    await taiDanhSach();
    onChanged();
  };

  const handleLuu = async () => {
    const cleanName = name.trim();
    if (!cleanName) {
      onNotice('Vui lòng nhập tên camera (ví dụ: Nhà 1).', 'warning');
      return;
    }
    if (!host.trim() && !mac.trim() && !onvifUuid.trim()) {
      onNotice('Hãy bấm "Quét LAN" hoặc nhập IP hiện tại của camera Imou.', 'warning');
      return;
    }
    setSaving(true);
    const res = await CameraPlaybackClient.luuCameraQuanLy(
      {
        id: editingId ?? undefined,
        name: cleanName,
        brand,
        host: host.trim(),
        mac: mac.trim() || undefined,
        onvif_uuid: onvifUuid.trim() || undefined,
        user: user.trim() || 'admin',
        password: password || undefined,
        rtsp_port: Number(rtspPort) || 554,
        onvif_port: Number(onvifPort) || 80,
        rtsp_main_path: rtspMainPath.trim(),
        rtsp_sub_path: rtspSubPath.trim(),
        ptz_enabled: ptzEnabled,
        indoor,
        transcode_sd_h264: transcodeH264,
      },
      apiPort,
    );
    setSaving(false);
    onNotice(res.message, res.ok ? 'success' : 'error');
    if (res.ok) {
      await taiDanhSach();
      onChanged();
      if (!editingId) {
        resetForm(`Nhà ${managed.length + 2}`);
      }
    }
  };

  const handleXoa = async (cam: ManagedCameraInfo) => {
    const res = await CameraPlaybackClient.xoaCameraQuanLy(cam.id, apiPort);
    onNotice(res.message, res.ok ? 'success' : 'error');
    if (res.ok) {
      if (editingId === cam.id) resetForm('Nhà 1');
      await taiDanhSach();
      onChanged();
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-3 backdrop-blur-xs"
      role="dialog"
      aria-modal="true"
      aria-label="Quản lý camera LAN không cần IP tĩnh"
    >
      <div className="flex max-h-[92vh] w-full max-w-4xl flex-col overflow-hidden rounded-2xl border border-[#253459] bg-[#131D33] shadow-2xl">
        {/* Header */}
        <div className="flex items-center justify-between gap-2 border-b border-[#253459] px-4 py-3">
          <div className="flex items-center gap-2.5">
            <div className="flex h-8 w-8 items-center justify-center rounded-xl bg-[#4F8BFF]/15 text-[#4F8BFF]">
              <Video size={17} />
            </div>
            <div>
              <div className="text-sm font-bold text-[#E6EDF7]">Thêm &amp; Quản lý Camera (Imou / Ezviz / RTSP)</div>
              <div className="text-[11px] text-[#8A9BB8]">
                Khóa theo MAC / ONVIF cố định — mất điện đổi IP DHCP sẽ tự dò lại, không cần đặt IP tĩnh
              </div>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="flex h-8 w-8 items-center justify-center rounded-xl border border-[#253459] bg-[#0B1220] text-[#8A9BB8] hover:text-[#E6EDF7] cursor-pointer"
          >
            <X size={16} />
          </button>
        </div>

        {/* Body 2 cột */}
        <div className="grid grid-cols-1 gap-4 overflow-y-auto p-4 lg:grid-cols-12">
          {/* Cột trái: Quét LAN + Danh sách đã quản lý */}
          <div className="flex flex-col gap-3 lg:col-span-5">
            {/* Quét LAN */}
            <div className="rounded-xl border border-[#253459] bg-[#0B1220] p-3">
              <div className="flex items-center justify-between gap-2">
                <div className="text-xs font-bold text-[#E6EDF7]">1. Quét camera trong mạng LAN</div>
                <FlatButton
                  onClick={() => void handleQuetLan()}
                  disabled={scanning}
                  color={SH.Cyan}
                  className="px-2.5 py-1 text-[11px]"
                >
                  <Radar size={13} className={scanning ? 'animate-spin' : ''} />
                  <span>{scanning ? 'Đang quét…' : 'Quét LAN'}</span>
                </FlatButton>
              </div>
              <p className="mt-1 text-[11px] text-[#8A9BB8]">
                Tự tìm cam Imou mở ONVIF / RTSP (554) và lấy sẵn địa chỉ MAC cố định.
              </p>

              {scanMsg && (
                <div className="mt-2 rounded-lg border border-[#1E2C4A] bg-[#131D33] px-2.5 py-1.5 text-[11px] text-[#B8C7E0]">
                  {scanMsg}
                </div>
              )}

              {scanned.length > 0 && (
                <div className="mt-2 flex flex-col gap-1.5 max-h-44 overflow-y-auto">
                  {scanned.map((item) => (
                    <button
                      key={`${item.ip}-${item.mac}`}
                      type="button"
                      onClick={() => chonCamQuet(item)}
                      className="flex items-center justify-between gap-2 rounded-lg border border-[#253459] bg-[#131D33] px-2.5 py-2 text-left hover:border-[#4F8BFF] cursor-pointer"
                    >
                      <div className="min-w-0">
                        <div className="flex items-center gap-1.5 text-xs font-bold text-[#E6EDF7]">
                          <span>{item.ip}</span>
                          <span className="rounded bg-[#4F8BFF]/20 px-1.5 py-0.5 text-[10px] uppercase text-[#93C5FD]">
                            {item.brandGuess}
                          </span>
                          {item.alreadyAddedId && (
                            <span className="rounded bg-[#22C55E]/20 px-1.5 py-0.5 text-[10px] text-[#86EFAC]">
                              Đã thêm ({item.alreadyAddedId})
                            </span>
                          )}
                        </div>
                        <div className="truncate text-[10px] text-[#8A9BB8]">
                          {item.mac ? `MAC: ${item.mac}` : 'Chưa thấy MAC'}
                          {item.model ? ` · ${item.model}` : ''}
                        </div>
                      </div>
                      <span className="shrink-0 text-[11px] font-semibold text-[#4F8BFF]">Chọn</span>
                    </button>
                  ))}
                </div>
              )}
            </div>

            {/* Danh sách camera quản lý động */}
            <div className="rounded-xl border border-[#253459] bg-[#0B1220] p-3">
              <div className="flex items-center justify-between gap-2 mb-2">
                <div className="text-xs font-bold text-[#E6EDF7]">
                  Camera đang quản lý ({managed.length})
                </div>
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    disabled={rediscovering || managed.length === 0}
                    onClick={() => void handleDoLaiIp()}
                    className="inline-flex items-center gap-1 rounded-lg border border-[#253459] bg-[#131D33] px-2 py-1 text-[11px] text-[#38BDF8] hover:border-[#38BDF8] disabled:opacity-40 cursor-pointer"
                  >
                    <RefreshCw size={11} className={rediscovering ? 'animate-spin' : ''} />
                    <span>Dò lại IP</span>
                  </button>
                </div>
              </div>

              {listError && (
                <div className="rounded-lg border border-[#EF4444]/40 bg-[#EF4444]/10 p-2 text-[11px] text-[#FCA5A5]">
                  {listError}
                </div>
              )}

              {loadingList ? (
                <div className="py-4 text-center text-xs text-[#8A9BB8]">Đang tải danh sách…</div>
              ) : managed.length === 0 ? (
                <div className="rounded-lg border border-dashed border-[#253459] p-3 text-center text-[11px] text-[#8A9BB8]">
                  Chưa có camera động nào. Điền form bên phải để thêm cam <b>Imou Nhà 1</b>.
                </div>
              ) : (
                <div className="flex flex-col gap-2 max-h-56 overflow-y-auto">
                  {managed.map((cam) => (
                    <div
                      key={cam.id}
                      className="rounded-xl border border-[#253459] bg-[#131D33] p-2.5"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <div className="flex items-center gap-1.5 min-w-0">
                          <span
                            className={`h-2 w-2 shrink-0 rounded-full ${
                              cam.online ? 'bg-[#22C55E]' : 'bg-[#F59E0B]'
                            }`}
                          />
                          <span className="truncate text-xs font-bold text-[#E6EDF7]">{cam.name}</span>
                          <span className="rounded bg-[#0B1220] px-1.5 py-0.5 text-[10px] text-[#8A9BB8]">
                            {cam.id}
                          </span>
                        </div>
                        <div className="flex items-center gap-1">
                          <button
                            type="button"
                            onClick={() => chonSuaCam(cam)}
                            title="Sửa camera"
                            className="rounded-lg border border-[#253459] p-1 text-[#8A9BB8] hover:text-[#4F8BFF] cursor-pointer"
                          >
                            <Edit3 size={12} />
                          </button>
                          <button
                            type="button"
                            onClick={() => void handleXoa(cam)}
                            title="Xóa camera"
                            className="rounded-lg border border-[#253459] p-1 text-[#8A9BB8] hover:text-[#EF4444] cursor-pointer"
                          >
                            <Trash2 size={12} />
                          </button>
                        </div>
                      </div>
                      <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-0.5 text-[10px] text-[#8A9BB8]">
                        <span>IP: {cam.host || '—'}</span>
                        <span>· {cam.brand.toUpperCase()}</span>
                        {cam.mac ? (
                          <span className="inline-flex items-center gap-0.5 text-[#34D399]">
                            <ShieldCheck size={11} />
                            {cam.mac}
                          </span>
                        ) : (
                          <span className="text-[#F59E0B]">Chưa khóa MAC</span>
                        )}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>

          {/* Cột phải: Biểu mẫu thêm / sửa camera */}
          <div className="flex flex-col gap-3 rounded-xl border border-[#253459] bg-[#0B1220] p-3.5 lg:col-span-7">
            <div className="flex items-center justify-between gap-2">
              <div className="text-xs font-bold text-[#E6EDF7]">
                {editingId ? `2. Sửa camera (${editingId})` : '2. Thêm camera mới'}
              </div>
              {editingId && (
                <button
                  type="button"
                  onClick={() => resetForm('Nhà 1')}
                  className="inline-flex items-center gap-1 text-[11px] text-[#4F8BFF] hover:underline cursor-pointer"
                >
                  <Plus size={12} />
                  <span>Tạo mới</span>
                </button>
              )}
            </div>

            <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2">
              <div>
                <label className="mb-1 block text-[11px] text-[#8A9BB8]">Tên hiển thị</label>
                <input
                  type="text"
                  value={name}
                  onChange={(e) => setName(e.target.value)}
                  placeholder="Nhà 1"
                  className={inputCls}
                />
              </div>

              <div>
                <label className="mb-1 block text-[11px] text-[#8A9BB8]">Hãng camera</label>
                <div className="grid grid-cols-3 gap-1">
                  {(['imou', 'ezviz', 'rtsp'] as const).map((b) => (
                    <button
                      key={b}
                      type="button"
                      onClick={() => chonHang(b)}
                      className={`rounded-xl border px-2 py-2 text-[11px] font-semibold uppercase transition-colors cursor-pointer ${
                        brand === b
                          ? 'border-[#4F8BFF] bg-[#4F8BFF]/20 text-[#E6EDF7]'
                          : 'border-[#253459] bg-[#131D33] text-[#8A9BB8] hover:text-[#E6EDF7]'
                      }`}
                    >
                      {b}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <label className="mb-1 block text-[11px] text-[#8A9BB8]">
                  IP hiện tại trong LAN <span className="text-[#5F6F8C]">(không cần cố định)</span>
                </label>
                <input
                  type="text"
                  value={host}
                  onChange={(e) => setHost(e.target.value)}
                  placeholder="vd: 192.168.1.105 (hoặc bấm Quét LAN)"
                  className={inputCls}
                />
              </div>

              <div>
                <label className="mb-1 block text-[11px] text-[#8A9BB8]">
                  MAC cố định <span className="text-[#34D399]">(tự điền khi quét/lưu)</span>
                </label>
                <input
                  type="text"
                  value={mac}
                  onChange={(e) => setMac(e.target.value)}
                  placeholder="Để trống -> server tự lấy từ LAN"
                  className={inputCls}
                />
              </div>

              <div>
                <label className="mb-1 block text-[11px] text-[#8A9BB8]">Tài khoản RTSP</label>
                <input
                  type="text"
                  value={user}
                  onChange={(e) => setUser(e.target.value)}
                  placeholder="admin"
                  className={inputCls}
                />
              </div>

              <div>
                <label className="mb-1 block text-[11px] text-[#8A9BB8]">
                  {brand === 'imou' ? 'Safety Code (mã đáy cam Imou)' : 'Mật khẩu / Verify Code'}
                </label>
                <input
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder={hasSavedPass ? 'Đã lưu — để trống để giữ nguyên' : BRAND_PRESET[brand].passHint}
                  className={inputCls}
                />
              </div>
            </div>

            {/* Tùy chọn thông minh */}
            <div className="flex flex-wrap gap-x-4 gap-y-2 rounded-xl border border-[#1E2C4A] bg-[#131D33] px-3 py-2 text-[11px] text-[#CBD5E1]">
              <label className="inline-flex items-center gap-1.5 cursor-pointer">
                <input
                  type="checkbox"
                  checked={ptzEnabled}
                  onChange={(e) => setPtzEnabled(e.target.checked)}
                />
                <span>Bật xoay PTZ 360° (ONVIF)</span>
              </label>
              <label className="inline-flex items-center gap-1.5 cursor-pointer">
                <input
                  type="checkbox"
                  checked={indoor}
                  onChange={(e) => setIndoor(e.target.checked)}
                />
                <span>Camera trong nhà (ẩn khi bật Riêng tư)</span>
              </label>
              <label className="inline-flex items-center gap-1.5 cursor-pointer">
                <input
                  type="checkbox"
                  checked={transcodeH264}
                  onChange={(e) => setTranscodeH264(e.target.checked)}
                />
                <span className="inline-flex items-center gap-1">
                  <Cpu size={11} className="text-[#F59E0B]" />
                  Chuyển mã H.264 cho Tablet (bật nếu đen hình)
                </span>
              </label>
            </div>

            {/* Nâng cao: Cổng & Đường dẫn RTSP */}
            <div>
              <button
                type="button"
                onClick={() => setShowAdvanced((v) => !v)}
                className="text-[11px] text-[#8A9BB8] hover:text-[#E6EDF7] underline cursor-pointer"
              >
                {showAdvanced ? 'Ẩn đường dẫn RTSP / cổng nâng cao' : 'Tùy chỉnh đường dẫn RTSP / cổng ONVIF'}
              </button>
              {showAdvanced && (
                <div className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2">
                  <div>
                    <label className="mb-1 block text-[10px] text-[#8A9BB8]">Cổng RTSP</label>
                    <input
                      type="number"
                      value={rtspPort}
                      onChange={(e) => setRtspPort(e.target.value)}
                      className={inputCls}
                    />
                  </div>
                  <div>
                    <label className="mb-1 block text-[10px] text-[#8A9BB8]">Cổng ONVIF PTZ</label>
                    <input
                      type="number"
                      value={onvifPort}
                      onChange={(e) => setOnvifPort(e.target.value)}
                      className={inputCls}
                    />
                  </div>
                  <div className="sm:col-span-2">
                    <label className="mb-1 block text-[10px] text-[#8A9BB8]">Đường dẫn luồng chính (HD — ghi 24/24)</label>
                    <input
                      type="text"
                      value={rtspMainPath}
                      onChange={(e) => setRtspMainPath(e.target.value)}
                      className={inputCls}
                    />
                  </div>
                  <div className="sm:col-span-2">
                    <label className="mb-1 block text-[10px] text-[#8A9BB8]">Đường dẫn luồng phụ (SD — xem mượt trên Tablet)</label>
                    <input
                      type="text"
                      value={rtspSubPath}
                      onChange={(e) => setRtspSubPath(e.target.value)}
                      className={inputCls}
                    />
                  </div>
                </div>
              )}
            </div>

            <div className="mt-auto flex items-center justify-between gap-2 pt-2 border-t border-[#1E2C4A]">
              <div className="text-[10px] text-[#8A9BB8]">
                Mật khẩu lưu bảo mật trên <code className="text-[#CBD5E1]">serverubuntu</code>, không lộ ra trình duyệt hay Git.
              </div>
              <FlatButton onClick={() => void handleLuu()} disabled={saving} color={SH.Blue}>
                <CheckCircle2 size={14} />
                <span>{saving ? 'Đang lưu…' : editingId ? 'Cập nhật camera' : 'Lưu & nối go2rtc'}</span>
              </FlatButton>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
