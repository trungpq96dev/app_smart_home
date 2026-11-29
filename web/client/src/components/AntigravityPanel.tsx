import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  Bot,
  CheckCircle2,
  Clock,
  Cpu,
  Download,
  Edit3,
  History,
  KeyRound,
  Laptop,
  Plus,
  RefreshCw,
  Server,
  Settings2,
  Sliders,
  Sparkles,
  Trash2,
  X,
} from 'lucide-react';
import {
  AG_STORAGE_KEYS,
  applyManualQuotaUpdate,
  checkUbuntuHealth,
  computeDataFingerprint,
  computeEffectiveSummary,
  createManualAccount,
  detectSmartInputKind,
  formatCountdownVi,
  formatSyncedAgo,
  loadActiveAntigravityId,
  loadAntigravityAccounts,
  loadAntigravitySettings,
  normalizePayloadToAccount,
  probeLocalAntigravityBridge,
  quotaStatusColor,
  saveActiveAntigravityId,
  saveAntigravityAccounts,
  saveAntigravitySettings,
  syncAntigravityAccount,
  unlockAntigravityVault,
  type AntigravityAccount,
  type AntigravitySettings,
  type EffectiveBucket,
  type RefreshIntervalSec,
  type UbuntuHealthStatus,
} from '../data/antigravity.js';
import { useSmartHome } from '../store/SmartHomeContext.js';
import { SH, tint } from '../theme/colors.js';
import { ChoiceChip, Dot, FlatButton, SectionHeader, SmartCard, StatusPill } from './Common.js';

function ProgressRing({
  pct,
  color,
  disabled = false,
  size = 54,
}: {
  pct: number;
  color: string;
  disabled?: boolean;
  size?: number;
}) {
  const stroke = 5;
  const r = (size - stroke) / 2;
  const circ = 2 * Math.PI * r;
  const clamped = disabled ? 0 : Math.max(0, Math.min(100, pct));
  const offset = circ - (clamped / 100) * circ;

  return (
    <div className="relative inline-flex items-center justify-center shrink-0" style={{ width: size, height: size }}>
      <svg width={size} height={size} className="-rotate-90">
        <circle
          cx={size / 2}
          cy={size / 2}
          r={r}
          fill="none"
          stroke="#1C2946"
          strokeWidth={stroke}
        />
        <circle
          cx={size / 2}
          cy={size / 2}
          r={r}
          fill="none"
          stroke={color}
          strokeWidth={stroke}
          strokeLinecap="round"
          strokeDasharray={circ}
          strokeDashoffset={offset}
          className="transition-all duration-500"
        />
      </svg>
      <span
        className="absolute font-mono-num text-[11px] font-bold"
        style={{ color: disabled ? SH.TextOff : SH.Text }}
      >
        {disabled ? 'Khóa' : `${Math.round(clamped)}%`}
      </span>
    </div>
  );
}

function QuotaRow({
  title,
  subtitle,
  bucket,
  alertThreshold,
  nowMs,
}: {
  title: string;
  subtitle: string;
  bucket: EffectiveBucket;
  alertThreshold: number;
  nowMs: number;
}) {
  const color = quotaStatusColor(bucket.pct, bucket.disabled, alertThreshold);
  const usedPct = bucket.disabled ? 100 : Math.max(0, Math.round((100 - bucket.pct) * 100) / 100);
  const countdown = bucket.disabled
    ? 'Tạm khóa (hạn mức tuần 0%)'
    : formatCountdownVi(bucket.resetAt, nowMs);

  return (
    <div
      className="flex items-center gap-3 rounded-xl p-2.5 transition-colors"
      style={{
        backgroundColor: '#0E1627',
        border: `1px solid ${
          !bucket.disabled && bucket.pct <= alertThreshold ? tint(SH.Red, 0.45) : '#253459'
        }`,
      }}
    >
      <ProgressRing pct={bucket.pct} color={color} disabled={bucket.disabled} size={52} />

      <div className="min-w-0 flex-1 space-y-1.5">
        <div className="flex items-center justify-between gap-2">
          <div className="min-w-0">
            <div className="flex items-center gap-1.5">
              <span className="text-xs font-bold text-[#E6EDF7] truncate">{title}</span>
              {bucket.disabled && <StatusPill label="Tạm khóa" color={SH.TextOff} dot={false} />}
              {!bucket.disabled && bucket.pct <= alertThreshold && (
                <StatusPill label="Sắp hết" color={SH.Red} dot={false} />
              )}
            </div>
            <div className="text-[11px] text-[#8A9BB8] truncate">{subtitle}</div>
          </div>
          <div className="text-right shrink-0">
            <div className="font-mono-num text-sm font-bold" style={{ color }}>
              {bucket.disabled ? '0%' : `${bucket.pct}%`}
            </div>
            <div className="text-[10px] text-[#8A9BB8]">Đã dùng {usedPct}%</div>
          </div>
        </div>

        {/* 100% progress bar */}
        <div className="h-2 w-full overflow-hidden rounded-full bg-[#1C2946]">
          <div
            className="h-full rounded-full transition-all duration-500"
            style={{
              width: `${bucket.disabled ? 0 : Math.max(0, Math.min(100, bucket.pct))}%`,
              backgroundColor: color,
            }}
          />
        </div>

        <div className="flex items-center justify-between text-[11px] text-[#8A9BB8]">
          <span className="inline-flex items-center gap-1">
            <Clock size={11} />
            <span>Làm mới: {countdown}</span>
          </span>
          {bucket.autoResetApplied && (
            <span className="text-[#22C55E] font-semibold">Đã tự hồi 100%</span>
          )}
        </div>
      </div>
    </div>
  );
}

export interface AntigravitySummaryBadge {
  count: number;
  geminiWeekly: number | null;
  claudeWeekly: number | null;
  isLow: boolean;
}

export function AntigravityPanel({
  onSummaryChange,
}: {
  onSummaryChange?: (summary: AntigravitySummaryBadge) => void;
}) {
  const { showToast } = useSmartHome();

  const [accounts, setAccounts] = useState<AntigravityAccount[]>(() => loadAntigravityAccounts());
  const [activeId, setActiveId] = useState<string>(() => {
    const saved = loadActiveAntigravityId();
    const list = loadAntigravityAccounts();
    if (saved && list.some((a) => a.id === saved)) return saved;
    return list[0]?.id ?? '';
  });
  const [settings, setSettings] = useState<AntigravitySettings>(() => loadAntigravitySettings());
  const [nowMs, setNowMs] = useState<number>(() => Date.now());
  const [syncing, setSyncing] = useState(false);
  const [health, setHealth] = useState<UbuntuHealthStatus>({ state: 'unknown' });
  const [lastError, setLastError] = useState<string | null>(null);
  const [flashChanged, setFlashChanged] = useState(false);

  // Dialogs
  const [addOpen, setAddOpen] = useState(false);
  const [addInput, setAddInput] = useState('');
  const [addManualMode, setAddManualMode] = useState(false);
  const [addName, setAddName] = useState('');
  const [addBusy, setAddBusy] = useState(false);
  const [addError, setAddError] = useState<string | null>(null);

  const [manualOpen, setManualOpen] = useState(false);
  const [manualVals, setManualVals] = useState({
    geminiWeekly: '100',
    gemini5h: '100',
    claudeWeekly: '100',
    claude5h: '100',
  });

  const [settingsOpen, setSettingsOpen] = useState(false);
  const [historyOpen, setHistoryOpen] = useState(false);

  const syncingRef = useRef(false);
  const accountsRef = useRef(accounts);
  accountsRef.current = accounts;
  const activeIdRef = useRef(activeId);
  activeIdRef.current = activeId;
  const settingsRef = useRef(settings);
  settingsRef.current = settings;

  const activeAccount = useMemo(
    () => accounts.find((a) => a.id === activeId) ?? accounts[0] ?? null,
    [accounts, activeId],
  );

  const summary = useMemo(
    () =>
      activeAccount
        ? computeEffectiveSummary(activeAccount.quotaLimits, settings.alertThreshold, nowMs)
        : null,
    [activeAccount, settings.alertThreshold, nowMs],
  );

  // Report compact badge upward to TienIchScreen tab bar
  useEffect(() => {
    onSummaryChange?.({
      count: accounts.length,
      geminiWeekly: summary ? summary.geminiWeekly.pct : null,
      claudeWeekly: summary ? summary.claudeWeekly.pct : null,
      isLow: summary ? summary.isLow : false,
    });
  }, [accounts.length, summary, onSummaryChange]);

  // Persist accounts, activeId, settings
  useEffect(() => {
    saveAntigravityAccounts(accounts);
  }, [accounts]);

  useEffect(() => {
    saveActiveAntigravityId(activeId);
  }, [activeId]);

  useEffect(() => {
    saveAntigravitySettings(settings);
  }, [settings]);

  // Live countdown ticker (every 15s)
  useEffect(() => {
    const id = window.setInterval(() => setNowMs(Date.now()), 15_000);
    return () => window.clearInterval(id);
  }, []);

  // Cross-tab sync via storage event
  useEffect(() => {
    const onStorage = (e: StorageEvent) => {
      if (e.key === AG_STORAGE_KEYS.ACCOUNTS) {
        setAccounts(loadAntigravityAccounts());
      } else if (e.key === AG_STORAGE_KEYS.ACTIVE_ID) {
        setActiveId(loadActiveAntigravityId());
      } else if (
        e.key === AG_STORAGE_KEYS.ALERT_THRESHOLD ||
        e.key === AG_STORAGE_KEYS.AUTO_REFRESH ||
        e.key === AG_STORAGE_KEYS.REFRESH_INTERVAL_SEC
      ) {
        setSettings(loadAntigravitySettings());
      }
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, []);

  // Check Ubuntu collector health whenever active endpoint URL changes
  const activeTunnelUrl = activeAccount?.liveEndpoint?.url;
  useEffect(() => {
    if (!activeTunnelUrl) {
      setHealth({ state: 'unknown' });
      return;
    }
    let cancelled = false;
    void checkUbuntuHealth(activeTunnelUrl).then((res) => {
      if (!cancelled) setHealth(res);
    });
    return () => {
      cancelled = true;
    };
  }, [activeTunnelUrl]);

  const syncAccountById = useCallback(
    async (targetId: string, forceFresh: boolean, silent = false) => {
      if (syncingRef.current) return;
      const target = accountsRef.current.find((a) => a.id === targetId);
      if (!target || target.provider === 'manual') return;

      syncingRef.current = true;
      setSyncing(true);
      if (!silent) setLastError(null);

      try {
        const res = await syncAntigravityAccount(target, forceFresh);
        if (!res.ok || !res.data) {
          if (!silent) {
            const msg = res.error || 'Không thể đồng bộ dữ liệu Antigravity.';
            setLastError(msg);
            showToast(msg, 'warning');
          }
          return;
        }

        const prevFp = computeDataFingerprint(target);
        const prevSum = computeEffectiveSummary(target.quotaLimits, settingsRef.current.alertThreshold);
        const merged = normalizePayloadToAccount(res.data, target);
        const nextFp = computeDataFingerprint(merged);
        const nextSum = computeEffectiveSummary(merged.quotaLimits, settingsRef.current.alertThreshold);

        setAccounts((prev) => prev.map((a) => (a.id === target.id ? merged : a)));
        setNowMs(Date.now());
        setLastError(null);

        if (merged.liveEndpoint?.url) {
          void checkUbuntuHealth(merged.liveEndpoint.url).then(setHealth);
        }

        if (prevFp !== nextFp) {
          setFlashChanged(true);
          window.setTimeout(() => setFlashChanged(false), 1200);

          // Kiem tra phuc hoi 5h ve 100%
          const geminiRecovered = prevSum.geminiFiveHour.pct < 100 && nextSum.geminiFiveHour.pct >= 100;
          const claudeRecovered = prevSum.claudeFiveHour.pct < 100 && nextSum.claudeFiveHour.pct >= 100;
          if (geminiRecovered || claudeRecovered) {
            showToast(
              `Antigravity (${merged.name}): Hạn mức 5 giờ đã hồi đầy 100%!`,
              'success',
            );
          } else if (nextSum.isLow && !prevSum.isLow) {
            showToast(
              `Cảnh báo Antigravity (${merged.name}): ${nextSum.lowLabels.join(', ')} ≤ ${settingsRef.current.alertThreshold}%`,
              'warning',
            );
          } else if (!silent) {
            showToast(
              `Đã cập nhật ${merged.name}: Tuần G ${nextSum.geminiWeekly.pct}% · C ${nextSum.claudeWeekly.pct}%`,
              'success',
            );
          }
        } else if (!silent) {
          showToast(`Đã đồng bộ ${merged.name} (không có thay đổi mới).`, 'info');
        }
      } finally {
        syncingRef.current = false;
        setSyncing(false);
      }
    },
    [showToast],
  );

  // Smart Auto-Refresh: pause when tab hidden, check on visibilitychange/focus/online
  useEffect(() => {
    if (!settings.autoRefresh || !activeAccount || activeAccount.provider === 'manual') return;

    const triggerSilent = () => {
      if (document.hidden) return;
      const id = activeIdRef.current || accountsRef.current[0]?.id;
      if (id) void syncAccountById(id, false, true);
    };

    const intervalMs = settings.refreshIntervalSec * 1000;
    const timer = window.setInterval(triggerSilent, intervalMs);

    const onVisible = () => {
      if (!document.hidden) triggerSilent();
    };
    window.addEventListener('visibilitychange', onVisible);
    window.addEventListener('focus', triggerSilent);
    window.addEventListener('online', triggerSilent);

    return () => {
      window.clearInterval(timer);
      window.removeEventListener('visibilitychange', onVisible);
      window.removeEventListener('focus', triggerSilent);
      window.removeEventListener('online', triggerSilent);
    };
  }, [settings.autoRefresh, settings.refreshIntervalSec, activeAccount?.id, activeAccount?.provider, syncAccountById]);

  const handleConnectAccount = async (e: React.FormEvent) => {
    e.preventDefault();
    setAddError(null);

    if (addManualMode) {
      const created = createManualAccount({
        name: addName.trim() || 'Tài khoản thủ công',
        email: addInput.trim(),
      });
      setAccounts((prev) => [...prev, created]);
      setActiveId(created.id);
      setAddOpen(false);
      setAddInput('');
      setAddName('');
      setAddManualMode(false);
      showToast(`Đã thêm tài khoản thủ công "${created.name}".`, 'success');
      return;
    }

    const raw = addInput.trim();
    if (!raw) {
      setAddError('Nhập email/alias Antigravity hoặc URL Custom API.');
      return;
    }

    const kind = detectSmartInputKind(raw);
    if (kind === 'openrouter' || kind === 'gemini_key') {
      setAddError(
        kind === 'openrouter'
          ? 'API key OpenRouter cần Local PC Bridge (server.js) hoặc dùng email Antigravity để đồng bộ từ Ubuntu/Cloud Vault.'
          : 'API key Gemini chỉ hỗ trợ qua Local Bridge; để theo dõi hạn mức % Antigravity hãy nhập email hoặc alias Ubuntu.',
      );
      return;
    }

    setAddBusy(true);
    try {
      if (kind === 'custom_url') {
        const res = await fetch(raw, { cache: 'no-store' });
        if (!res.ok) {
          setAddError(`Endpoint trả HTTP ${res.status}.`);
          return;
        }
        const json = (await res.json()) as Record<string, unknown>;
        const acc = normalizePayloadToAccount({ ...json, source: 'custom-api' }, null, addName || raw);
        acc.provider = 'custom';
        acc.apiEndpoint = raw;
        if (addName.trim()) acc.name = addName.trim();
        setAccounts((prev) => [...prev, acc]);
        setActiveId(acc.id);
        setAddOpen(false);
        setAddInput('');
        setAddName('');
        showToast(`Đã kết nối Custom API "${acc.name}".`, 'success');
        return;
      }

      // Antigravity email / alias -> Unlock Cloud Vault -> Auto-upgrade to Realtime!
      const vault = await unlockAntigravityVault(raw, true);
      if (!vault.ok || !vault.data) {
        setAddError(vault.error || 'Không tìm thấy tài khoản khớp email/alias này.');
        return;
      }

      let finalPayload = vault.data;
      const endpoint = vault.data.liveEndpoint as { url?: string; token?: string; alias?: string } | undefined;
      if (endpoint?.url && endpoint?.token) {
        const liveRes = await syncAntigravityAccount(
          {
            email: typeof vault.data.email === 'string' ? vault.data.email : raw,
            name: typeof vault.data.name === 'string' ? vault.data.name : raw,
            liveEndpoint: { url: endpoint.url, token: endpoint.token, alias: endpoint.alias },
            provider: 'antigravity',
          },
          false,
        );
        if (liveRes.ok && liveRes.data) {
          finalPayload = liveRes.data;
        }
      }

      const existing = accounts.find(
        (a) =>
          (a.email && a.email.toLowerCase() === String(finalPayload.email || raw).toLowerCase()) ||
          a.name.toLowerCase() === String(finalPayload.name || raw).toLowerCase(),
      );
      const nextAcc = normalizePayloadToAccount(finalPayload, existing, raw);
      if (addName.trim()) nextAcc.name = addName.trim();

      setAccounts((prev) =>
        existing ? prev.map((a) => (a.id === existing.id ? nextAcc : a)) : [...prev, nextAcc],
      );
      setActiveId(nextAcc.id);
      setAddOpen(false);
      setAddInput('');
      setAddName('');
      showToast(
        existing ? `Đã làm mới tài khoản "${nextAcc.name}".` : `Đã kết nối tài khoản "${nextAcc.name}"!`,
        'success',
      );
    } catch (err) {
      setAddError(`Lỗi kết nối: ${err instanceof Error ? err.message : String(err)}`);
    } finally {
      setAddBusy(false);
    }
  };

  const handleProbeLocalBridge = async () => {
    setAddBusy(true);
    setAddError(null);
    try {
      const res = await probeLocalAntigravityBridge();
      if (!res.ok || !res.data) {
        setAddError(res.error || 'Không tìm thấy Local Bridge (localhost:3000).');
        return;
      }
      const nextAcc = normalizePayloadToAccount(res.data, null, 'Local IDE');
      setAccounts((prev) => [...prev, nextAcc]);
      setActiveId(nextAcc.id);
      setAddOpen(false);
      showToast(`Đã kết nối Antigravity Local Bridge (${nextAcc.name}).`, 'success');
    } finally {
      setAddBusy(false);
    }
  };

  const handleDeleteAccount = (id: string) => {
    const target = accounts.find((a) => a.id === id);
    const remaining = accounts.filter((a) => a.id !== id);
    setAccounts(remaining);
    if (activeId === id) {
      setActiveId(remaining[0]?.id ?? '');
    }
    if (target) {
      showToast(`Đã xóa tài khoản "${target.name}".`, 'info');
    }
  };

  const openManualDialog = () => {
    if (!activeAccount || !summary) return;
    setManualVals({
      geminiWeekly: String(summary.geminiWeekly.pct),
      gemini5h: String(summary.geminiFiveHour.pct),
      claudeWeekly: String(summary.claudeWeekly.pct),
      claude5h: String(summary.claudeFiveHour.pct),
    });
    setManualOpen(true);
  };

  const handleSaveManual = (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeAccount) return;
    const updated = applyManualQuotaUpdate(activeAccount, {
      geminiWeekly: Number(manualVals.geminiWeekly),
      gemini5h: Number(manualVals.gemini5h),
      claudeWeekly: Number(manualVals.claudeWeekly),
      claude5h: Number(manualVals.claude5h),
    });
    setAccounts((prev) => prev.map((a) => (a.id === activeAccount.id ? updated : a)));
    setManualOpen(false);
    showToast(`Đã cập nhật % thủ công cho "${updated.name}".`, 'success');
  };

  const handleExportJson = () => {
    const blob = new Blob(
      [
        JSON.stringify(
          {
            exportedAt: new Date().toISOString(),
            settings,
            activeId,
            accounts: accounts.map((a) => ({
              ...a,
              // Khong xuat token bi mat ra file JSON chia se
              liveEndpoint: a.liveEndpoint ? { url: a.liveEndpoint.url, alias: a.liveEndpoint.alias } : null,
            })),
          },
          null,
          2,
        ),
      ],
      { type: 'application/json' },
    );
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = `antigravity-quota-${new Date().toISOString().slice(0, 10)}.json`;
    link.click();
    URL.revokeObjectURL(url);
    showToast('Đã xuất báo cáo JSON (đã ẩn token bảo mật).', 'success');
  };

  const detectedKind = detectSmartInputKind(addInput);

  return (
    <div className="flex flex-col gap-2.5 lg:flex-1 lg:min-h-0 lg:overflow-y-auto pr-0.5">
      {/* Multi-Account Switcher + Quick Actions */}
      <SmartCard className="shrink-0 p-2.5">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex flex-wrap items-center gap-1.5 min-w-0">
            {accounts.map((acc) => {
              const s = computeEffectiveSummary(acc.quotaLimits, settings.alertThreshold, nowMs);
              const selected = activeAccount?.id === acc.id;
              const dotColor = s.isLow
                ? SH.Red
                : quotaStatusColor(s.weeklyMin, false, settings.alertThreshold);
              const gwColor = quotaStatusColor(s.geminiWeekly.pct, s.geminiWeekly.disabled, settings.alertThreshold);
              const cwColor = quotaStatusColor(s.claudeWeekly.pct, s.claudeWeekly.disabled, settings.alertThreshold);
              return (
                <button
                  key={acc.id}
                  type="button"
                  onClick={() => setActiveId(acc.id)}
                  className="inline-flex items-center gap-2 rounded-xl px-2.5 py-1.5 text-xs font-semibold transition-all cursor-pointer"
                  style={{
                    backgroundColor: selected ? tint(SH.Blue, 0.22) : '#0E1627',
                    border: `1px solid ${selected ? SH.Blue : '#253459'}`,
                    color: selected ? SH.Text : SH.TextSecondary,
                  }}
                >
                  <Dot color={dotColor} size={6} />
                  <span className="max-w-[130px] truncate">{acc.name}</span>
                  <span className="inline-flex items-center gap-1 font-mono-num text-[11px] font-bold">
                    <span style={{ color: gwColor }}>G {Math.round(s.geminiWeekly.pct)}%</span>
                    <span className="text-[#475569]">·</span>
                    <span style={{ color: cwColor }}>C {Math.round(s.claudeWeekly.pct)}%</span>
                  </span>
                </button>
              );
            })}
            <FlatButton color={SH.Blue} onClick={() => { setAddError(null); setAddOpen(true); }}>
              <Plus size={14} />
              <span>Thêm tài khoản</span>
            </FlatButton>
          </div>

          <div className="flex flex-wrap items-center gap-1.5 shrink-0">
            {activeAccount && activeAccount.provider !== 'manual' && (
              <FlatButton
                color={SH.Cyan}
                disabled={syncing}
                onClick={() => void syncAccountById(activeAccount.id, true, false)}
                title="Kích hoạt agy /usage tươi trực tiếp từ Ubuntu Server"
              >
                <RefreshCw size={13} className={syncing ? 'animate-spin' : ''} />
                <span>{syncing ? 'Đang đồng bộ…' : 'Làm mới ngay'}</span>
              </FlatButton>
            )}
            {activeAccount && (
              <FlatButton color={SH.Amber} onClick={openManualDialog} title="Cập nhật % thủ công">
                <Edit3 size={13} />
                <span className="hidden sm:inline">Cập nhật %</span>
              </FlatButton>
            )}
            {activeAccount && (
              <FlatButton
                color={SH.Purple}
                onClick={() => setHistoryOpen((v) => !v)}
                title="Xem lịch sử thay đổi"
              >
                <History size={13} />
              </FlatButton>
            )}
            <FlatButton
              color={SH.TextSecondary}
              onClick={() => setSettingsOpen((v) => !v)}
              title="Cài đặt cảnh báo & tự làm mới"
            >
              <Settings2 size={13} />
            </FlatButton>
            {accounts.length > 0 && (
              <FlatButton color={SH.Green} onClick={handleExportJson} title="Xuất dữ liệu JSON">
                <Download size={13} />
              </FlatButton>
            )}
          </div>
        </div>

        {/* Inline Settings Bar */}
        {settingsOpen && (
          <div className="mt-2.5 pt-2.5 border-t border-[#253459] flex flex-wrap items-center justify-between gap-3 text-xs">
            <div className="flex items-center gap-2">
              <Sliders size={14} className="text-[#FBBF24]" />
              <span className="text-[#94A3B8]">Cảnh báo thấp:</span>
              <input
                type="range"
                min={5}
                max={50}
                step={5}
                value={settings.alertThreshold}
                onChange={(e) =>
                  setSettings((prev) => ({ ...prev, alertThreshold: Number(e.target.value) }))
                }
                className="w-24 accent-[#FBBF24]"
              />
              <span className="font-mono-num font-bold text-[#FBBF24] w-9">
                ≤ {settings.alertThreshold}%
              </span>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              <ChoiceChip
                label={settings.autoRefresh ? 'Tự làm mới: Bật' : 'Tự làm mới: Tắt'}
                selected={settings.autoRefresh}
                color={SH.Green}
                onClick={() => setSettings((prev) => ({ ...prev, autoRefresh: !prev.autoRefresh }))}
              />
              {([15, 30, 60] as RefreshIntervalSec[]).map((sec) => (
                <ChoiceChip
                  key={sec}
                  label={`${sec}s`}
                  selected={settings.refreshIntervalSec === sec}
                  color={SH.Blue}
                  disabled={!settings.autoRefresh}
                  onClick={() => setSettings((prev) => ({ ...prev, refreshIntervalSec: sec }))}
                />
              ))}
            </div>
          </div>
        )}
      </SmartCard>

      {/* Empty State when no accounts yet */}
      {!activeAccount || !summary ? (
        <SmartCard className="p-6 flex flex-col items-center justify-center text-center gap-3">
          <div
            className="h-14 w-14 rounded-2xl flex items-center justify-center"
            style={{
              backgroundColor: tint(SH.Cyan, 0.14),
              border: `1px solid ${tint(SH.Cyan, 0.35)}`,
              color: SH.Cyan,
            }}
          >
            <Bot size={28} />
          </div>
          <div>
            <h3 className="text-base font-bold text-[#E6EDF7]">
              Antigravity Token Quota Dashboard
            </h3>
            <p className="text-xs text-[#94A3B8] mt-1 max-w-lg">
              Theo dõi phần trăm hạn mức token còn lại (Gemini & Claude/GPT — Tuần & 5 Giờ) theo
              thời gian thực từ Ubuntu Collector (Cloudflare Tunnel) và Cloud Vault AES-256-GCM.
            </p>
          </div>
          <div className="flex flex-wrap items-center justify-center gap-2 mt-1">
            <FlatButton
              color={SH.Blue}
              variant="solid"
              onClick={() => {
                setAddManualMode(false);
                setAddError(null);
                setAddOpen(true);
              }}
            >
              <KeyRound size={14} />
              <span>Kết nối bằng Email / Alias</span>
            </FlatButton>
            <FlatButton
              color={SH.Cyan}
              onClick={() => {
                setAddManualMode(true);
                setAddError(null);
                setAddOpen(true);
              }}
            >
              <Edit3 size={14} />
              <span>Nhập % thủ công</span>
            </FlatButton>
          </div>
        </SmartCard>
      ) : (
        <>
          {/* Error Banner if sync failed */}
          {lastError && (
            <div
              className="flex items-center justify-between gap-2 rounded-xl px-3 py-2 text-xs"
              style={{
                backgroundColor: tint(SH.Amber, 0.14),
                border: `1px solid ${tint(SH.Amber, 0.35)}`,
                color: SH.Amber,
              }}
            >
              <div className="flex items-center gap-2 min-w-0">
                <AlertTriangle size={14} className="shrink-0" />
                <span className="truncate">{lastError}</span>
              </div>
              <button
                type="button"
                onClick={() => setLastError(null)}
                className="text-[#FBBF24] hover:text-white cursor-pointer"
              >
                <X size={13} />
              </button>
            </div>
          )}

          {/* Hero Card: Overall Average + 0-100% Scale + Status Pills */}
          <SmartCard
            className="p-3.5 transition-all"
            glowColor={flashChanged ? SH.Cyan : summary.isLow ? SH.Red : undefined}
          >
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div className="min-w-0 space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <h2 className="text-base font-bold text-[#E6EDF7]">{activeAccount.name}</h2>
                  <StatusPill label={activeAccount.plan} color={SH.Purple} dot={false} />
                  <StatusPill
                    label={
                      activeAccount.source === 'ubuntu-realtime'
                        ? activeAccount.cached
                          ? 'Realtime (cache)'
                          : 'Ubuntu Realtime'
                        : activeAccount.source === 'cloud-vault'
                          ? 'Cloud Vault'
                          : activeAccount.source === 'local-bridge'
                            ? 'Local Bridge'
                            : 'Thủ công'
                    }
                    color={activeAccount.source === 'ubuntu-realtime' ? SH.Green : SH.Cyan}
                    pulse={activeAccount.source === 'ubuntu-realtime'}
                  />
                  {health.state !== 'unknown' && (
                    <StatusPill
                      label={health.state === 'online' ? 'Ubuntu Online' : 'Ubuntu Offline'}
                      color={health.state === 'online' ? SH.Green : SH.Red}
                    />
                  )}
                  {summary.isLow && (
                    <StatusPill label="Sắp hết hạn mức" color={SH.Red} pulse />
                  )}
                </div>
                <div className="flex flex-wrap items-center gap-x-3 gap-y-0.5 text-[11px] text-[#8A9BB8]">
                  {activeAccount.email && <span>{activeAccount.email}</span>}
                  <span>Đồng bộ: {formatSyncedAgo(activeAccount.syncedAt, nowMs)}</span>
                  <span>
                    Reset 5h gần nhất:{' '}
                    <strong className="text-[#E6EDF7]">
                      {formatCountdownVi(summary.nearestFiveHourResetAt, nowMs)}
                    </strong>
                  </span>
                </div>
              </div>

              <div className="flex items-center gap-2.5 shrink-0">
                <div className="flex items-center gap-2 rounded-xl border border-[#253459] bg-[#0E1627] px-3 py-1.5">
                  <div className="text-right">
                    <div className="text-[10px] font-semibold text-[#22D3EE]">Gemini Tuần</div>
                    <div
                      className="font-mono-num text-xl font-extrabold leading-tight"
                      style={{
                        color: quotaStatusColor(
                          summary.geminiWeekly.pct,
                          summary.geminiWeekly.disabled,
                          settings.alertThreshold,
                        ),
                      }}
                    >
                      {summary.geminiWeekly.pct}%
                    </div>
                  </div>
                  <div className="h-7 w-px bg-[#253459]" />
                  <div className="text-right">
                    <div className="text-[10px] font-semibold text-[#A78BFA]">Claude/GPT Tuần</div>
                    <div
                      className="font-mono-num text-xl font-extrabold leading-tight"
                      style={{
                        color: quotaStatusColor(
                          summary.claudeWeekly.pct,
                          summary.claudeWeekly.disabled,
                          settings.alertThreshold,
                        ),
                      }}
                    >
                      {summary.claudeWeekly.pct}%
                    </div>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={() => handleDeleteAccount(activeAccount.id)}
                  title="Xóa tài khoản này"
                  className="inline-flex h-8 w-8 items-center justify-center rounded-xl border border-[#253459] bg-[#0E1627] text-[#94A3B8] hover:border-[#EF4444]/60 hover:text-[#EF4444] cursor-pointer"
                >
                  <Trash2 size={14} />
                </button>
              </div>
            </div>

            {/* Dual Weekly 0% - 100% Scale Bars with 25/50/75 ticks */}
            <div className="mt-3 grid grid-cols-1 sm:grid-cols-2 gap-2.5">
              {[
                {
                  label: 'Gemini Tuần',
                  accent: SH.Cyan,
                  bucket: summary.geminiWeekly,
                  fiveHour: summary.geminiFiveHour,
                },
                {
                  label: 'Claude & GPT Tuần',
                  accent: SH.Purple,
                  bucket: summary.claudeWeekly,
                  fiveHour: summary.claudeFiveHour,
                },
              ].map((row) => {
                const c = quotaStatusColor(row.bucket.pct, row.bucket.disabled, settings.alertThreshold);
                const c5 = quotaStatusColor(row.fiveHour.pct, row.fiveHour.disabled, settings.alertThreshold);
                return (
                  <div
                    key={row.label}
                    className="rounded-xl border border-[#253459] bg-[#0E1627] p-2.5 space-y-1.5"
                  >
                    <div className="flex items-center justify-between gap-2 text-xs">
                      <span className="font-semibold text-[#E6EDF7]">{row.label}</span>
                      <span className="inline-flex items-center gap-2 font-mono-num">
                        <span className="text-[11px] text-[#8A9BB8]">
                          5h:{' '}
                          <strong style={{ color: c5 }}>
                            {row.fiveHour.disabled ? 'Khóa' : `${row.fiveHour.pct}%`}
                          </strong>
                        </span>
                        <span className="font-bold" style={{ color: c }}>
                          {row.bucket.pct}%
                        </span>
                      </span>
                    </div>
                    <div className="relative h-2.5 w-full overflow-hidden rounded-full bg-[#16213A] border border-[#253459]">
                      <div
                        className="h-full rounded-full transition-all duration-500"
                        style={{
                          width: `${Math.max(0, Math.min(100, row.bucket.pct))}%`,
                          backgroundColor: c,
                        }}
                      />
                      {[25, 50, 75].map((tick) => (
                        <div
                          key={tick}
                          className="pointer-events-none absolute top-0 bottom-0 w-px bg-[#253459]/90"
                          style={{ left: `${tick}%` }}
                        />
                      ))}
                    </div>
                    <div className="flex justify-between font-mono-num text-[10px] text-[#64748B]">
                      <span>0%</span>
                      <span>25%</span>
                      <span>50%</span>
                      <span>75%</span>
                      <span>100%</span>
                    </div>
                  </div>
                );
              })}
            </div>
          </SmartCard>

          {/* 2 Model Groups: Gemini & Claude/GPT */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-2.5">
            <SmartCard className="p-3 space-y-2.5">
              <SectionHeader
                title="Nhóm Gemini Models"
                subtitle="Hạn mức Tuần & Chu kỳ 5 giờ"
                badge={<Sparkles size={14} className="text-[#22D3EE]" />}
              />
              <QuotaRow
                title="Hạn mức Tuần (Weekly)"
                subtitle="Chu kỳ 7 ngày"
                bucket={summary.geminiWeekly}
                alertThreshold={settings.alertThreshold}
                nowMs={nowMs}
              />
              <QuotaRow
                title="Hạn mức 5 Giờ (Five-Hour)"
                subtitle="Hồi tự động theo khung 5 giờ"
                bucket={summary.geminiFiveHour}
                alertThreshold={settings.alertThreshold}
                nowMs={nowMs}
              />
            </SmartCard>

            <SmartCard className="p-3 space-y-2.5">
              <SectionHeader
                title="Nhóm Claude & GPT Models"
                subtitle="Hạn mức Tuần & Chu kỳ 5 giờ"
                badge={<Cpu size={14} className="text-[#8B5CF6]" />}
              />
              <QuotaRow
                title="Hạn mức Tuần (Weekly)"
                subtitle="Chu kỳ 7 ngày"
                bucket={summary.claudeWeekly}
                alertThreshold={settings.alertThreshold}
                nowMs={nowMs}
              />
              <QuotaRow
                title="Hạn mức 5 Giờ (Five-Hour)"
                subtitle="Hồi tự động theo khung 5 giờ"
                bucket={summary.claudeFiveHour}
                alertThreshold={settings.alertThreshold}
                nowMs={nowMs}
              />
            </SmartCard>
          </div>

          {/* Individual Models Grid */}
          {activeAccount.models.length > 0 && (
            <SmartCard className="p-3 space-y-2">
              <SectionHeader
                title={`Chi tiết từng mô hình (${activeAccount.models.length})`}
                subtitle="Phần trăm hạn mức còn lại theo từng model"
              />
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2">
                {activeAccount.models.map((m) => {
                  const color = quotaStatusColor(m.remainingPct, false, settings.alertThreshold);
                  return (
                    <div
                      key={m.name}
                      className="rounded-xl border border-[#253459] bg-[#0E1627] p-2.5 space-y-1.5"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-xs font-semibold text-[#E6EDF7] truncate">
                          {m.name}
                        </span>
                        <span className="font-mono-num text-xs font-bold" style={{ color }}>
                          {m.remainingPct}%
                        </span>
                      </div>
                      <div className="h-1.5 w-full overflow-hidden rounded-full bg-[#1C2946]">
                        <div
                          className="h-full rounded-full transition-all duration-500"
                          style={{
                            width: `${Math.max(0, Math.min(100, m.remainingPct))}%`,
                            backgroundColor: color,
                          }}
                        />
                      </div>
                    </div>
                  );
                })}
              </div>
            </SmartCard>
          )}

          {/* Optional History Panel */}
          {historyOpen && activeAccount.history.length > 0 && (
            <SmartCard className="p-3 space-y-2">
              <SectionHeader
                title="Lịch sử biến động gần đây"
                subtitle="Chỉ ghi nhận khi dữ liệu thay đổi thực sự (Data Fingerprint)"
                action={
                  <button
                    type="button"
                    onClick={() => setHistoryOpen(false)}
                    className="text-xs text-[#8A9BB8] hover:text-white cursor-pointer"
                  >
                    Đóng
                  </button>
                }
              />
              <div className="max-h-44 overflow-y-auto space-y-1.5">
                {activeAccount.history.slice(0, 12).map((h, i) => (
                  <div
                    key={`${h.at}-${i}`}
                    className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#253459] bg-[#0E1627] px-2.5 py-1.5 text-[11px]"
                  >
                    <span className="text-[#94A3B8] font-mono-num">
                      {new Date(h.at).toLocaleString('vi-VN')}
                    </span>
                    <div className="flex items-center gap-2.5 font-mono-num">
                      <span className="text-[#22D3EE]">Tuần G: {h.geminiWeekly}%</span>
                      <span className="text-[#A78BFA]">C: {h.claudeWeekly}%</span>
                      <span className="text-[#94A3B8]">5h: {h.gemini5h}%/{h.claude5h}%</span>
                    </div>
                  </div>
                ))}
              </div>
            </SmartCard>
          )}
        </>
      )}

      {/* Modal: Add Account (Smart Input + Local Bridge + Manual) */}
      {addOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
          <div className="w-full max-w-md rounded-2xl border border-[#253459] bg-[#16213A] p-4 shadow-2xl space-y-3">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Server size={17} className="text-[#3B82F6]" />
                <h3 className="text-sm font-bold text-[#E6EDF7]">Thêm tài khoản Antigravity</h3>
              </div>
              <button
                type="button"
                onClick={() => setAddOpen(false)}
                className="text-[#8A9BB8] hover:text-white cursor-pointer"
              >
                <X size={16} />
              </button>
            </div>

            <div className="flex gap-1.5">
              <ChoiceChip
                label="Ubuntu / Cloud Vault"
                selected={!addManualMode}
                color={SH.Blue}
                onClick={() => { setAddManualMode(false); setAddError(null); }}
              />
              <ChoiceChip
                label="Nhập % thủ công"
                selected={addManualMode}
                color={SH.Amber}
                onClick={() => { setAddManualMode(true); setAddError(null); }}
              />
            </div>

            <form onSubmit={(e) => void handleConnectAccount(e)} className="space-y-3">
              {!addManualMode ? (
                <>
                  <div className="space-y-1">
                    <label className="text-xs font-semibold text-[#94A3B8]">
                      Email Google / Alias Ubuntu (hoặc URL Custom API)
                    </label>
                    <input
                      type="text"
                      value={addInput}
                      onChange={(e) => setAddInput(e.target.value)}
                      placeholder="vd: user@gmail.com hoặc acc1"
                      autoFocus
                      className="w-full rounded-xl border border-[#253459] bg-[#0E1627] px-3 py-2 text-xs text-[#E6EDF7] outline-none focus:border-[#3B82F6]"
                    />
                    <div className="text-[11px] text-[#8A9BB8]">
                      Nhận diện:{' '}
                      <span className="text-[#22D3EE] font-semibold">
                        {detectedKind === 'custom_url'
                          ? 'Custom JSON Endpoint'
                          : detectedKind === 'openrouter'
                            ? 'OpenRouter API Key'
                            : detectedKind === 'gemini_key'
                              ? 'Google Gemini API Key'
                              : 'Antigravity Cloud Vault → Realtime Tunnel'}
                      </span>
                    </div>
                  </div>

                  <div className="space-y-1">
                    <label className="text-xs font-semibold text-[#94A3B8]">
                      Tên hiển thị (tùy chọn)
                    </label>
                    <input
                      type="text"
                      value={addName}
                      onChange={(e) => setAddName(e.target.value)}
                      placeholder="Để trống để tự lấy từ tài khoản"
                      className="w-full rounded-xl border border-[#253459] bg-[#0E1627] px-3 py-2 text-xs text-[#E6EDF7] outline-none focus:border-[#3B82F6]"
                    />
                  </div>
                </>
              ) : (
                <>
                  <div className="space-y-1">
                    <label className="text-xs font-semibold text-[#94A3B8]">Tên tài khoản</label>
                    <input
                      type="text"
                      value={addName}
                      onChange={(e) => setAddName(e.target.value)}
                      placeholder="vd: Tài khoản chính"
                      autoFocus
                      className="w-full rounded-xl border border-[#253459] bg-[#0E1627] px-3 py-2 text-xs text-[#E6EDF7] outline-none focus:border-[#3B82F6]"
                    />
                  </div>
                  <div className="space-y-1">
                    <label className="text-xs font-semibold text-[#94A3B8]">Email (tùy chọn)</label>
                    <input
                      type="text"
                      value={addInput}
                      onChange={(e) => setAddInput(e.target.value)}
                      placeholder="user@gmail.com"
                      className="w-full rounded-xl border border-[#253459] bg-[#0E1627] px-3 py-2 text-xs text-[#E6EDF7] outline-none focus:border-[#3B82F6]"
                    />
                  </div>
                </>
              )}

              {addError && (
                <div className="rounded-xl border border-[#EF4444]/40 bg-[#EF4444]/10 px-3 py-2 text-xs text-[#FCA5A5]">
                  {addError}
                </div>
              )}

              <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
                {!addManualMode && (
                  <FlatButton
                    color={SH.TextSecondary}
                    disabled={addBusy}
                    onClick={() => void handleProbeLocalBridge()}
                  >
                    <Laptop size={13} />
                    <span>Quét Local IDE</span>
                  </FlatButton>
                )}
                <div className="flex items-center gap-2 ml-auto">
                  <FlatButton color={SH.TextSecondary} onClick={() => setAddOpen(false)}>
                    Hủy
                  </FlatButton>
                  <FlatButton type="submit" color={SH.Blue} variant="solid" disabled={addBusy}>
                    <CheckCircle2 size={14} />
                    <span>{addBusy ? 'Đang mở khóa…' : addManualMode ? 'Tạo mới' : 'Kết nối'}</span>
                  </FlatButton>
                </div>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* Modal: Manual Quota Update */}
      {manualOpen && activeAccount && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
          <div className="w-full max-w-sm rounded-2xl border border-[#253459] bg-[#16213A] p-4 shadow-2xl space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-bold text-[#E6EDF7]">
                Cập nhật % thủ công — {activeAccount.name}
              </h3>
              <button
                type="button"
                onClick={() => setManualOpen(false)}
                className="text-[#8A9BB8] hover:text-white cursor-pointer"
              >
                <X size={16} />
              </button>
            </div>
            <form onSubmit={handleSaveManual} className="space-y-2.5">
              {(
                [
                  ['geminiWeekly', 'Gemini — Tuần (%)'],
                  ['gemini5h', 'Gemini — 5 Giờ (%)'],
                  ['claudeWeekly', 'Claude & GPT — Tuần (%)'],
                  ['claude5h', 'Claude & GPT — 5 Giờ (%)'],
                ] as const
              ).map(([key, label]) => (
                <div key={key} className="flex items-center justify-between gap-3">
                  <label className="text-xs text-[#94A3B8]">{label}</label>
                  <input
                    type="number"
                    min={0}
                    max={100}
                    step="0.5"
                    value={manualVals[key]}
                    onChange={(e) => setManualVals((prev) => ({ ...prev, [key]: e.target.value }))}
                    className="w-24 rounded-xl border border-[#253459] bg-[#0E1627] px-2.5 py-1.5 text-right font-mono-num text-xs text-[#E6EDF7] outline-none focus:border-[#3B82F6]"
                  />
                </div>
              ))}
              <div className="flex justify-end gap-2 pt-2">
                <FlatButton color={SH.TextSecondary} onClick={() => setManualOpen(false)}>
                  Hủy
                </FlatButton>
                <FlatButton type="submit" color={SH.Blue} variant="solid">
                  Lưu hạn mức
                </FlatButton>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
