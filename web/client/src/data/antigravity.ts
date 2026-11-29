import { SH } from '../theme/colors.js';

export const GITHUB_VAULT_API =
  'https://api.github.com/repos/trungpq96dev/token_antigravity/contents/cloud-vault.json?ref=quota-data';

export const AG_STORAGE_KEYS = {
  ACCOUNTS: 'ag_accounts_v2',
  ACTIVE_ID: 'ag_active_id_v2',
  ALERT_THRESHOLD: 'ag_alert_threshold',
  AUTO_REFRESH: 'ag_auto_refresh',
  REFRESH_INTERVAL_SEC: 'ag_refresh_interval_sec',
} as const;

export type RefreshIntervalSec = 15 | 30 | 60;

export interface QuotaBucket {
  pct: number;
  resetAt: string | null;
  disabled?: boolean;
}

export interface QuotaGroup {
  weekly: QuotaBucket;
  fiveHour: QuotaBucket;
}

export interface QuotaLimits {
  gemini: QuotaGroup;
  claudeGpt: QuotaGroup;
}

export interface ModelQuota {
  name: string;
  remainingPct: number;
}

export interface LiveEndpoint {
  url: string;
  token: string;
  alias?: string;
}

export interface AntigravityHistoryItem {
  at: string;
  avg: number;
  geminiWeekly: number;
  gemini5h: number;
  claudeWeekly: number;
  claude5h: number;
  source: string;
}

export type AntigravityProvider = 'antigravity' | 'custom' | 'manual';

export interface AntigravityAccount {
  id: string;
  name: string;
  email: string;
  plan: string;
  source: string;
  provider: AntigravityProvider;
  apiEndpoint?: string;
  max: number;
  remaining: number;
  used: number;
  resetDays: number;
  quotaLimits: QuotaLimits;
  models: ModelQuota[];
  liveEndpoint?: LiveEndpoint | null;
  history: AntigravityHistoryItem[];
  syncedAt: string | null;
  cached?: boolean;
}

export interface AntigravitySettings {
  alertThreshold: number; // 5..50, default 20
  autoRefresh: boolean;
  refreshIntervalSec: RefreshIntervalSec;
}

export interface EffectiveBucket {
  pct: number;
  disabled: boolean;
  resetAt: string | null;
  autoResetApplied: boolean;
}

export interface EffectiveQuotaSummary {
  geminiWeekly: EffectiveBucket;
  geminiFiveHour: EffectiveBucket;
  claudeWeekly: EffectiveBucket;
  claudeFiveHour: EffectiveBucket;
  avg: number;
  weeklyAvg: number;
  weeklyMin: number;
  nearestFiveHourResetAt: string | null;
  isLow: boolean;
  lowLabels: string[];
}

export interface UbuntuHealthStatus {
  state: 'unknown' | 'online' | 'offline';
  mode?: string;
  tunnelActive?: boolean;
  checkedAt?: string;
}

export type SmartInputKind = 'antigravity' | 'custom_url' | 'openrouter' | 'gemini_key';

// ---- Pure Business Logic Helpers ----

export function round2(n: number): number {
  return Math.round(n * 100) / 100;
}

export function clampPct(n: unknown): number {
  const num = Number(n);
  if (!Number.isFinite(num)) return 0;
  return Math.max(0, Math.min(100, round2(num)));
}

export function detectSmartInputKind(raw: string): SmartInputKind {
  const v = raw.trim();
  if (/^https?:\/\//i.test(v)) return 'custom_url';
  if (/^sk-or-/i.test(v)) return 'openrouter';
  if (/^AIza[0-9A-Za-z_-]{10,}/.test(v)) return 'gemini_key';
  return 'antigravity';
}

export function resolveEffectiveBucket(
  bucket: QuotaBucket | undefined,
  opts?: { weeklyPct?: number; nowMs?: number },
): EffectiveBucket {
  const nowMs = opts?.nowMs ?? Date.now();
  const rawPct = clampPct(bucket?.pct ?? 0);
  const resetAt = bucket?.resetAt ?? null;
  const weeklyZero = opts?.weeklyPct !== undefined && opts.weeklyPct <= 0;

  if (bucket?.disabled || weeklyZero) {
    return {
      pct: 0,
      disabled: true,
      resetAt,
      autoResetApplied: false,
    };
  }

  if (resetAt) {
    const targetMs = Date.parse(resetAt);
    if (Number.isFinite(targetMs) && targetMs <= nowMs) {
      return {
        pct: 100,
        disabled: false,
        resetAt: null,
        autoResetApplied: true,
      };
    }
  }

  return {
    pct: rawPct,
    disabled: false,
    resetAt,
    autoResetApplied: false,
  };
}

export function computeEffectiveSummary(
  limits: QuotaLimits,
  alertThreshold = 20,
  nowMs = Date.now(),
): EffectiveQuotaSummary {
  const geminiWeekly = resolveEffectiveBucket(limits.gemini?.weekly, { nowMs });
  const geminiFiveHour = resolveEffectiveBucket(limits.gemini?.fiveHour, {
    weeklyPct: geminiWeekly.pct,
    nowMs,
  });
  const claudeWeekly = resolveEffectiveBucket(limits.claudeGpt?.weekly, { nowMs });
  const claudeFiveHour = resolveEffectiveBucket(limits.claudeGpt?.fiveHour, {
    weeklyPct: claudeWeekly.pct,
    nowMs,
  });

  const avg = round2(
    (geminiWeekly.pct + geminiFiveHour.pct + claudeWeekly.pct + claudeFiveHour.pct) / 4,
  );
  const weeklyAvg = round2((geminiWeekly.pct + claudeWeekly.pct) / 2);
  const weeklyMin = round2(Math.min(geminiWeekly.pct, claudeWeekly.pct));

  // Nearest 5h resetAt
  const candidates: Array<{ iso: string; ms: number }> = [];
  for (const b of [geminiFiveHour, claudeFiveHour]) {
    if (!b.disabled && b.resetAt) {
      const ms = Date.parse(b.resetAt);
      if (Number.isFinite(ms) && ms > nowMs) {
        candidates.push({ iso: b.resetAt, ms });
      }
    }
  }
  candidates.sort((a, b) => a.ms - b.ms);
  const nearestFiveHourResetAt = candidates[0]?.iso ?? null;

  const lowLabels: string[] = [];
  if (!geminiWeekly.disabled && geminiWeekly.pct <= alertThreshold) lowLabels.push('Gemini Tuần');
  if (!geminiFiveHour.disabled && geminiFiveHour.pct <= alertThreshold) lowLabels.push('Gemini 5h');
  if (!claudeWeekly.disabled && claudeWeekly.pct <= alertThreshold) lowLabels.push('Claude/GPT Tuần');
  if (!claudeFiveHour.disabled && claudeFiveHour.pct <= alertThreshold) lowLabels.push('Claude/GPT 5h');

  return {
    geminiWeekly,
    geminiFiveHour,
    claudeWeekly,
    claudeFiveHour,
    avg,
    weeklyAvg,
    weeklyMin,
    nearestFiveHourResetAt,
    isLow: lowLabels.length > 0,
    lowLabels,
  };
}

export function quotaStatusColor(
  pct: number,
  disabled: boolean,
  alertThreshold = 20,
): string {
  if (disabled) return SH.TextOff;
  if (pct <= alertThreshold) return SH.Red;
  if (pct <= 55) return SH.Amber;
  return pct >= 80 ? SH.Green : SH.Cyan;
}

export function formatCountdownVi(resetAt: string | null | undefined, nowMs = Date.now()): string {
  if (!resetAt) return 'Đầy 100%';
  const targetMs = Date.parse(resetAt);
  if (!Number.isFinite(targetMs)) return '—';
  const diffMs = targetMs - nowMs;
  if (diffMs <= 0) return 'Đã hồi 100%';

  const totalMin = Math.floor(diffMs / 60_000);
  const days = Math.floor(totalMin / (60 * 24));
  const hours = Math.floor((totalMin % (60 * 24)) / 60);
  const mins = totalMin % 60;

  if (days > 0) {
    return hours > 0 ? `${days} ngày ${hours} giờ` : `${days} ngày`;
  }
  if (hours > 0) {
    return mins > 0 ? `${hours} giờ ${mins} phút` : `${hours} giờ`;
  }
  return mins > 0 ? `${mins} phút` : '< 1 phút';
}

export function formatSyncedAgo(syncedAt: string | null | undefined, nowMs = Date.now()): string {
  if (!syncedAt) return 'Chưa đồng bộ';
  const ms = Date.parse(syncedAt);
  if (!Number.isFinite(ms)) return '—';
  const diffSec = Math.max(0, Math.floor((nowMs - ms) / 1000));
  if (diffSec < 10) return 'Vừa xong';
  if (diffSec < 60) return `${diffSec}s trước`;
  const mins = Math.floor(diffSec / 60);
  if (mins < 60) return `${mins} phút trước`;
  const hrs = Math.floor(mins / 60);
  if (hrs < 24) return `${hrs} giờ trước`;
  return `${Math.floor(hrs / 24)} ngày trước`;
}

export function computeDataFingerprint(account: Pick<
  AntigravityAccount,
  'plan' | 'remaining' | 'max' | 'quotaLimits' | 'models'
>): string {
  const ql = account.quotaLimits;
  return JSON.stringify({
    plan: account.plan,
    remaining: round2(account.remaining),
    max: round2(account.max),
    gw: [clampPct(ql.gemini?.weekly?.pct), ql.gemini?.weekly?.resetAt ?? null, Boolean(ql.gemini?.weekly?.disabled)],
    g5: [clampPct(ql.gemini?.fiveHour?.pct), ql.gemini?.fiveHour?.resetAt ?? null, Boolean(ql.gemini?.fiveHour?.disabled)],
    cw: [clampPct(ql.claudeGpt?.weekly?.pct), ql.claudeGpt?.weekly?.resetAt ?? null, Boolean(ql.claudeGpt?.weekly?.disabled)],
    c5: [clampPct(ql.claudeGpt?.fiveHour?.pct), ql.claudeGpt?.fiveHour?.resetAt ?? null, Boolean(ql.claudeGpt?.fiveHour?.disabled)],
    models: (account.models || []).map((m) => [m.name, clampPct(m.remainingPct)]),
  });
}

export function createEmptyQuotaLimits(): QuotaLimits {
  return {
    gemini: {
      weekly: { pct: 100, resetAt: null, disabled: false },
      fiveHour: { pct: 100, resetAt: null, disabled: false },
    },
    claudeGpt: {
      weekly: { pct: 100, resetAt: null, disabled: false },
      fiveHour: { pct: 100, resetAt: null, disabled: false },
    },
  };
}

export function createManualAccount(params: {
  name: string;
  email?: string;
  plan?: string;
  geminiWeekly?: number;
  gemini5h?: number;
  claudeWeekly?: number;
  claude5h?: number;
}): AntigravityAccount {
  const gw = clampPct(params.geminiWeekly ?? 100);
  const g5 = clampPct(params.gemini5h ?? 100);
  const cw = clampPct(params.claudeWeekly ?? 100);
  const c5 = clampPct(params.claude5h ?? 100);
  const avg = round2((gw + g5 + cw + c5) / 4);
  const nowIso = new Date().toISOString();
  return {
    id: `ag_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
    name: params.name.trim() || 'Tài khoản thủ công',
    email: (params.email || '').trim().toLowerCase(),
    plan: params.plan?.trim() || 'Thủ công',
    source: 'manual',
    provider: 'manual',
    max: 100,
    remaining: avg,
    used: round2(100 - avg),
    resetDays: 7,
    quotaLimits: {
      gemini: {
        weekly: { pct: gw, resetAt: null, disabled: false },
        fiveHour: { pct: g5, resetAt: null, disabled: gw <= 0 },
      },
      claudeGpt: {
        weekly: { pct: cw, resetAt: null, disabled: false },
        fiveHour: { pct: c5, resetAt: null, disabled: cw <= 0 },
      },
    },
    models: [],
    liveEndpoint: null,
    history: [
      {
        at: nowIso,
        avg,
        geminiWeekly: gw,
        gemini5h: g5,
        claudeWeekly: cw,
        claude5h: c5,
        source: 'manual',
      },
    ],
    syncedAt: nowIso,
    cached: false,
  };
}

function parseBucket(raw: unknown): QuotaBucket {
  const o = (raw && typeof raw === 'object' ? raw : {}) as Record<string, unknown>;
  return {
    pct: clampPct(o.pct ?? 0),
    resetAt: typeof o.resetAt === 'string' && o.resetAt.trim() ? o.resetAt : null,
    disabled: Boolean(o.disabled),
  };
}

export function normalizePayloadToAccount(
  raw: Record<string, unknown>,
  existing?: AntigravityAccount | null,
  fallbackInput?: string,
): AntigravityAccount {
  const rawLimits = (raw.quotaLimits && typeof raw.quotaLimits === 'object'
    ? raw.quotaLimits
    : {}) as Record<string, unknown>;
  const rawGemini = (rawLimits.gemini && typeof rawLimits.gemini === 'object'
    ? rawLimits.gemini
    : {}) as Record<string, unknown>;
  const rawClaude = (rawLimits.claudeGpt && typeof rawLimits.claudeGpt === 'object'
    ? rawLimits.claudeGpt
    : {}) as Record<string, unknown>;

  const quotaLimits: QuotaLimits = {
    gemini: {
      weekly: parseBucket(rawGemini.weekly),
      fiveHour: parseBucket(rawGemini.fiveHour),
    },
    claudeGpt: {
      weekly: parseBucket(rawClaude.weekly),
      fiveHour: parseBucket(rawClaude.fiveHour),
    },
  };

  const models: ModelQuota[] = Array.isArray(raw.models)
    ? raw.models
        .filter((m): m is Record<string, unknown> => Boolean(m && typeof m === 'object'))
        .map((m) => ({
          name: String(m.name || 'Model'),
          remainingPct: clampPct(m.remainingPct ?? m.pct ?? 0),
        }))
    : existing?.models ?? [];

  const rawLive = raw.liveEndpoint && typeof raw.liveEndpoint === 'object'
    ? (raw.liveEndpoint as Record<string, unknown>)
    : null;
  const liveEndpoint: LiveEndpoint | null =
    rawLive && typeof rawLive.url === 'string' && typeof rawLive.token === 'string'
      ? {
          url: rawLive.url.trim(),
          token: rawLive.token.trim(),
          alias: typeof rawLive.alias === 'string' ? rawLive.alias.trim() : undefined,
        }
      : existing?.liveEndpoint ?? null;

  const summary = computeEffectiveSummary(quotaLimits);
  const max = Number.isFinite(Number(raw.max)) && Number(raw.max) > 0 ? Number(raw.max) : 100;
  const remaining = Number.isFinite(Number(raw.remaining)) ? round2(Number(raw.remaining)) : summary.avg;
  const used = Number.isFinite(Number(raw.used)) ? round2(Number(raw.used)) : round2(Math.max(0, max - remaining));

  const email =
    (typeof raw.email === 'string' && raw.email.trim()) ||
    existing?.email ||
    (fallbackInput && fallbackInput.includes('@') ? fallbackInput.trim().toLowerCase() : '');

  const name =
    (typeof raw.name === 'string' && raw.name.trim()) ||
    existing?.name ||
    liveEndpoint?.alias ||
    (email ? email.split('@')[0] : fallbackInput?.trim() || 'Antigravity');

  const source = typeof raw.source === 'string' && raw.source.trim() ? raw.source : existing?.source || 'cloud-vault';
  const syncedAt =
    typeof raw.syncedAt === 'string' && raw.syncedAt.trim() ? raw.syncedAt : new Date().toISOString();

  const candidate: AntigravityAccount = {
    id: existing?.id || `ag_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
    name,
    email,
    plan: typeof raw.plan === 'string' && raw.plan.trim() ? raw.plan : existing?.plan || 'Google AI',
    source,
    provider: existing?.provider || 'antigravity',
    apiEndpoint: existing?.apiEndpoint,
    max,
    remaining,
    used,
    resetDays: Number.isFinite(Number(raw.resetDays)) ? Number(raw.resetDays) : existing?.resetDays ?? 7,
    quotaLimits,
    models,
    liveEndpoint,
    history: existing?.history ? [...existing.history] : [],
    syncedAt,
    cached: Boolean(raw.cached),
  };

  const prevFp = existing ? computeDataFingerprint(existing) : '';
  const nextFp = computeDataFingerprint(candidate);
  if (!existing || prevFp !== nextFp) {
    candidate.history = [
      {
        at: syncedAt,
        avg: summary.avg,
        geminiWeekly: summary.geminiWeekly.pct,
        gemini5h: summary.geminiFiveHour.pct,
        claudeWeekly: summary.claudeWeekly.pct,
        claude5h: summary.claudeFiveHour.pct,
        source,
      },
      ...candidate.history,
    ].slice(0, 30);
  }

  return candidate;
}

export function applyManualQuotaUpdate(
  account: AntigravityAccount,
  values: { geminiWeekly: number; gemini5h: number; claudeWeekly: number; claude5h: number },
): AntigravityAccount {
  const gw = clampPct(values.geminiWeekly);
  const g5 = clampPct(values.gemini5h);
  const cw = clampPct(values.claudeWeekly);
  const c5 = clampPct(values.claude5h);
  const avg = round2((gw + g5 + cw + c5) / 4);
  const nowIso = new Date().toISOString();

  const updated: AntigravityAccount = {
    ...account,
    source: 'manual',
    remaining: avg,
    used: round2(100 - avg),
    quotaLimits: {
      gemini: {
        weekly: { ...account.quotaLimits.gemini.weekly, pct: gw, disabled: false },
        fiveHour: { ...account.quotaLimits.gemini.fiveHour, pct: g5, disabled: gw <= 0 },
      },
      claudeGpt: {
        weekly: { ...account.quotaLimits.claudeGpt.weekly, pct: cw, disabled: false },
        fiveHour: { ...account.quotaLimits.claudeGpt.fiveHour, pct: c5, disabled: cw <= 0 },
      },
    },
    syncedAt: nowIso,
    cached: false,
    history: [
      {
        at: nowIso,
        avg,
        geminiWeekly: gw,
        gemini5h: g5,
        claudeWeekly: cw,
        claude5h: c5,
        source: 'manual',
      },
      ...account.history,
    ].slice(0, 30),
  };
  return updated;
}

// ---- LocalStorage Persistence (Exact Keys from Spec 5.3) ----

export function loadAntigravityAccounts(): AntigravityAccount[] {
  try {
    const raw = localStorage.getItem(AG_STORAGE_KEYS.ACCOUNTS);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter((x): x is AntigravityAccount => Boolean(x && typeof x === 'object' && x.id));
  } catch {
    return [];
  }
}

export function saveAntigravityAccounts(accounts: AntigravityAccount[]): void {
  try {
    localStorage.setItem(AG_STORAGE_KEYS.ACCOUNTS, JSON.stringify(accounts));
  } catch {
    // ignore storage quota errors
  }
}

export function loadActiveAntigravityId(): string {
  try {
    return localStorage.getItem(AG_STORAGE_KEYS.ACTIVE_ID) || '';
  } catch {
    return '';
  }
}

export function saveActiveAntigravityId(id: string): void {
  try {
    localStorage.setItem(AG_STORAGE_KEYS.ACTIVE_ID, id);
  } catch {
    // ignore
  }
}

export function loadAntigravitySettings(): AntigravitySettings {
  try {
    const tRaw = Number(localStorage.getItem(AG_STORAGE_KEYS.ALERT_THRESHOLD));
    const alertThreshold = Number.isFinite(tRaw) && tRaw >= 5 && tRaw <= 50 ? Math.round(tRaw) : 20;
    const autoRaw = localStorage.getItem(AG_STORAGE_KEYS.AUTO_REFRESH);
    const autoRefresh = autoRaw === null ? true : autoRaw === '1';
    const intRaw = Number(localStorage.getItem(AG_STORAGE_KEYS.REFRESH_INTERVAL_SEC));
    const refreshIntervalSec: RefreshIntervalSec =
      intRaw === 15 || intRaw === 30 || intRaw === 60 ? intRaw : 30;
    return { alertThreshold, autoRefresh, refreshIntervalSec };
  } catch {
    return { alertThreshold: 20, autoRefresh: true, refreshIntervalSec: 30 };
  }
}

export function saveAntigravitySettings(s: AntigravitySettings): void {
  try {
    const clampedThreshold = Math.max(5, Math.min(50, Math.round(s.alertThreshold)));
    localStorage.setItem(AG_STORAGE_KEYS.ALERT_THRESHOLD, String(clampedThreshold));
    localStorage.setItem(AG_STORAGE_KEYS.AUTO_REFRESH, s.autoRefresh ? '1' : '0');
    localStorage.setItem(AG_STORAGE_KEYS.REFRESH_INTERVAL_SEC, String(s.refreshIntervalSec));
  } catch {
    // ignore
  }
}

// ---- Web Crypto Vault Decrypt + Hybrid Sync ----

let cachedEtag = '';
let cachedVault: {
  version?: number;
  iterations?: number;
  vaults: Array<{ salt: string; iv: string; data: string }>;
  updatedAt?: string;
} | null = null;

function base64ToBytes(b64: string): Uint8Array<ArrayBuffer> {
  const bin = atob(b64);
  const buf = new ArrayBuffer(bin.length);
  const bytes = new Uint8Array(buf);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes;
}

function hasWebCryptoSubtle(): boolean {
  return typeof globalThis.crypto !== 'undefined' && Boolean(globalThis.crypto?.subtle);
}

/** 1) Giai ma Cloud Vault phia Client (Web Crypto) hoac fallback qua SmartHome Server API */
export async function unlockAntigravityVault(
  passphrase: string,
  forceRefresh = false,
): Promise<{ ok: boolean; data?: Record<string, unknown>; error?: string }> {
  const cleanKey = String(passphrase || '').trim().toLowerCase();
  if (!cleanKey) return { ok: false, error: 'Vui lòng nhập email hoặc alias tài khoản.' };

  // Neu khong co Web Crypto (vi du truy cap Web SmartHome qua http://192.168.0.x LAN), goi server proxy
  if (!hasWebCryptoSubtle()) {
    try {
      const res = await fetch('/api/antigravity/unlock', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ passphrase: cleanKey, forceRefresh }),
        cache: 'no-store',
      });
      const json = (await res.json()) as { ok?: boolean; data?: Record<string, unknown>; error?: string };
      if (json?.ok && json.data) return { ok: true, data: json.data };
      return { ok: false, error: json?.error || 'Không mở khóa được Cloud Vault.' };
    } catch (err) {
      return {
        ok: false,
        error: `Lỗi kết nối gateway giải mã Vault: ${err instanceof Error ? err.message : String(err)}`,
      };
    }
  }

  try {
    const headers: Record<string, string> = {};
    if (!forceRefresh && cachedEtag && cachedVault) {
      headers['If-None-Match'] = cachedEtag;
    }

    const res = await fetch(GITHUB_VAULT_API, { headers, cache: 'no-store' });
    let vaultJson = cachedVault;

    if (res.status !== 304 && res.ok) {
      cachedEtag = res.headers.get('etag') || '';
      const meta = (await res.json()) as { content?: string };
      if (meta?.content) {
        const rawText = new TextDecoder().decode(base64ToBytes(meta.content.replace(/\s+/g, '')));
        vaultJson = JSON.parse(rawText);
        cachedVault = vaultJson;
      }
    } else if (res.status !== 304 && !vaultJson) {
      // Fallback sang SmartHome backend neu bi rate-limit / mang chan
      const proxyRes = await fetch('/api/antigravity/unlock', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ passphrase: cleanKey, forceRefresh }),
        cache: 'no-store',
      });
      if (proxyRes.ok) {
        const pj = (await proxyRes.json()) as { ok?: boolean; data?: Record<string, unknown>; error?: string };
        if (pj?.ok && pj.data) return { ok: true, data: pj.data };
      }
      return { ok: false, error: `GitHub API trả HTTP ${res.status}.` };
    }

    if (!vaultJson || !Array.isArray(vaultJson.vaults)) {
      return { ok: false, error: 'Cloud Vault không hợp lệ.' };
    }

    const baseKey = await globalThis.crypto.subtle.importKey(
      'raw',
      new TextEncoder().encode(cleanKey),
      'PBKDF2',
      false,
      ['deriveKey'],
    );

    for (const slot of vaultJson.vaults) {
      try {
        const aesKey = await globalThis.crypto.subtle.deriveKey(
          {
            name: 'PBKDF2',
            salt: base64ToBytes(slot.salt),
            iterations: Number(vaultJson.iterations || 100000),
            hash: 'SHA-256',
          },
          baseKey,
          { name: 'AES-GCM', length: 256 },
          false,
          ['decrypt'],
        );
        const plainBuf = await globalThis.crypto.subtle.decrypt(
          { name: 'AES-GCM', iv: base64ToBytes(slot.iv) },
          aesKey,
          base64ToBytes(slot.data),
        );
        const parsed = JSON.parse(new TextDecoder().decode(plainBuf)) as Record<string, unknown>;
        return { ok: true, data: parsed };
      } catch {
        // Thu slot tiep theo
      }
    }
    return { ok: false, error: 'Không tìm thấy tài khoản khớp email/alias trong Cloud Vault.' };
  } catch (err) {
    return {
      ok: false,
      error: `Không tải được Cloud Vault: ${err instanceof Error ? err.message : String(err)}`,
    };
  }
}

/** 2) Goi truc tiep Ubuntu Realtime Tunnel API (fallback qua server proxy neu bi loi mang) */
export async function fetchUbuntuRealtime(params: {
  liveEndpoint?: LiveEndpoint | null;
  email?: string;
  alias?: string;
  fresh?: boolean;
}): Promise<Record<string, unknown> | null> {
  const { liveEndpoint, email, alias, fresh = false } = params;
  if (!liveEndpoint?.url || !liveEndpoint?.token) return null;

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), fresh ? 15000 : 6000);
  try {
    const res = await fetch(`${liveEndpoint.url.replace(/\/+$/, '')}/api/live-usage`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${liveEndpoint.token}`,
      },
      body: JSON.stringify({
        alias: liveEndpoint.alias || alias || '',
        email: email || '',
        fresh: Boolean(fresh),
      }),
      cache: 'no-store',
      signal: controller.signal,
    });
    clearTimeout(timer);
    if (res.ok) {
      return (await res.json()) as Record<string, unknown>;
    }
  } catch {
    clearTimeout(timer);
  }

  // Fallback qua SmartHome Gateway server (huu ich neu Ubuntu o LAN / mixed-content)
  try {
    const proxyRes = await fetch('/api/antigravity/live', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ liveEndpoint, email, alias, fresh }),
      cache: 'no-store',
    });
    if (proxyRes.ok) {
      const pj = (await proxyRes.json()) as { ok?: boolean; data?: Record<string, unknown> };
      if (pj?.ok && pj.data) return pj.data;
    }
  } catch {
    // ignore
  }
  return null;
}

/** 3) Dong bo lai (Uu tien Realtime -> Tu kham pha Tunnel URL moi tu Cloud Vault) */
export async function syncAntigravityAccount(
  account: Pick<AntigravityAccount, 'email' | 'name' | 'liveEndpoint' | 'provider' | 'apiEndpoint'>,
  forceFresh = false,
): Promise<{ ok: boolean; data?: Record<string, unknown>; error?: string }> {
  if (account.provider === 'manual') {
    return { ok: false, error: 'Tài khoản thủ công — dùng nút "Cập nhật %" để điều chỉnh.' };
  }

  if (account.provider === 'custom' && account.apiEndpoint) {
    try {
      const res = await fetch(account.apiEndpoint, { cache: 'no-store' });
      if (!res.ok) return { ok: false, error: `Custom API trả HTTP ${res.status}.` };
      const json = (await res.json()) as Record<string, unknown>;
      return { ok: true, data: { ...json, source: 'custom-api' } };
    } catch (err) {
      return { ok: false, error: `Lỗi gọi Custom API: ${err instanceof Error ? err.message : String(err)}` };
    }
  }

  // Buoc 1: Realtime truc tiep
  if (account.liveEndpoint?.url && account.liveEndpoint?.token) {
    const live = await fetchUbuntuRealtime({
      liveEndpoint: account.liveEndpoint,
      email: account.email,
      alias: account.name,
      fresh: forceFresh,
    });
    if (live) return { ok: true, data: live };
  }

  // Buoc 2: Cloud Vault & Discovery Tunnel URL moi
  const vault = await unlockAntigravityVault(account.email || account.name, forceFresh);
  if (!vault.ok || !vault.data) {
    return { ok: false, error: vault.error || 'Không đồng bộ được dữ liệu Antigravity.' };
  }

  const nextEndpoint = vault.data.liveEndpoint as LiveEndpoint | undefined;
  if (nextEndpoint?.url && nextEndpoint?.token && nextEndpoint.url !== account.liveEndpoint?.url) {
    const retry = await fetchUbuntuRealtime({
      liveEndpoint: nextEndpoint,
      email: account.email,
      alias: account.name,
      fresh: forceFresh,
    });
    if (retry) return { ok: true, data: retry };
  }

  return { ok: true, data: vault.data };
}

/** 4) Kiem tra trang thai Ubuntu Collector (/api/health) */
export async function checkUbuntuHealth(url: string | undefined | null): Promise<UbuntuHealthStatus> {
  if (!url) return { state: 'unknown' };
  const checkedAt = new Date().toISOString();
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 5000);
  try {
    const res = await fetch(`${url.replace(/\/+$/, '')}/api/health`, {
      cache: 'no-store',
      signal: controller.signal,
    });
    clearTimeout(timer);
    if (res.ok) {
      const j = (await res.json()) as { ok?: boolean; mode?: string; tunnelActive?: boolean };
      return {
        state: j?.ok ? 'online' : 'offline',
        mode: j?.mode,
        tunnelActive: j?.tunnelActive,
        checkedAt,
      };
    }
  } catch {
    clearTimeout(timer);
  }

  try {
    const proxyRes = await fetch('/api/antigravity/health', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ url }),
      cache: 'no-store',
    });
    if (proxyRes.ok) {
      const pj = (await proxyRes.json()) as { ok?: boolean; mode?: string; tunnelActive?: boolean };
      return {
        state: pj?.ok ? 'online' : 'offline',
        mode: pj?.mode,
        tunnelActive: pj?.tunnelActive,
        checkedAt,
      };
    }
  } catch {
    // ignore
  }
  return { state: 'offline', checkedAt };
}

/** 5) Quet Local Antigravity PC Bridge (tuy chon, localhost:3000) */
export async function probeLocalAntigravityBridge(
  baseUrl = 'http://localhost:3000',
): Promise<{ ok: boolean; data?: Record<string, unknown>; error?: string }> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 3500);
  try {
    const res = await fetch(`${baseUrl.replace(/\/+$/, '')}/api/local-antigravity?max=2000000`, {
      cache: 'no-store',
      signal: controller.signal,
    });
    clearTimeout(timer);
    if (!res.ok) return { ok: false, error: `Local Bridge trả HTTP ${res.status}.` };
    const json = (await res.json()) as Record<string, unknown>;
    return { ok: true, data: { ...json, source: 'local-bridge' } };
  } catch {
    clearTimeout(timer);
    return { ok: false, error: 'Không tìm thấy Local Bridge (localhost:3000) trên máy này.' };
  }
}
