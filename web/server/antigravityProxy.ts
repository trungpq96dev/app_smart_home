import crypto from 'node:crypto';

export const ANTIGRAVITY_GITHUB_VAULT_API =
  'https://api.github.com/repos/trungpq96dev/token_antigravity/contents/cloud-vault.json?ref=quota-data';

export interface VaultSlot {
  salt: string;
  iv: string;
  data: string;
}

export interface CloudVaultDocument {
  version?: number;
  algorithm?: string;
  iterations?: number;
  vaults: VaultSlot[];
  updatedAt?: string;
}

export interface LiveEndpointInfo {
  url: string;
  token: string;
  alias?: string;
}

let cachedEtag = '';
let cachedVault: CloudVaultDocument | null = null;

function isValidHttpUrl(raw: string): boolean {
  try {
    const parsed = new URL(raw);
    return parsed.protocol === 'http:' || parsed.protocol === 'https:';
  } catch {
    return false;
  }
}

/**
 * Giai ma mot Cloud Vault bang PBKDF2-HMAC-SHA256 + AES-256-GCM.
 * Trong dinh dang Web Crypto, 16 byte cuoi cua `slot.data` la GCM authTag.
 */
export function decryptVaultPayload(
  vaultJson: CloudVaultDocument,
  passphrase: string,
): Record<string, unknown> | null {
  const cleanKey = String(passphrase || '').trim().toLowerCase();
  if (!cleanKey || !vaultJson || !Array.isArray(vaultJson.vaults)) return null;

  const iterations = Math.max(1000, Math.min(2_000_000, Number(vaultJson.iterations || 100000)));
  const passwordBuf = Buffer.from(cleanKey, 'utf8');

  for (const slot of vaultJson.vaults) {
    if (!slot?.salt || !slot?.iv || !slot?.data) continue;
    try {
      const salt = Buffer.from(slot.salt, 'base64');
      const iv = Buffer.from(slot.iv, 'base64');
      const combined = Buffer.from(slot.data, 'base64');
      if (combined.length <= 16) continue;

      const ciphertext = combined.subarray(0, combined.length - 16);
      const authTag = combined.subarray(combined.length - 16);

      const aesKey = crypto.pbkdf2Sync(passwordBuf, salt, iterations, 32, 'sha256');
      const decipher = crypto.createDecipheriv('aes-256-gcm', aesKey, iv);
      decipher.setAuthTag(authTag);
      const plain = Buffer.concat([decipher.update(ciphertext), decipher.final()]).toString('utf8');
      const parsed = JSON.parse(plain);
      if (parsed && typeof parsed === 'object') {
        return parsed as Record<string, unknown>;
      }
    } catch {
      // Thu slot tiep theo
    }
  }
  return null;
}

/**
 * Ma hoa thu nghiem (phuc vu unit test & mo phong dung dinh dang Cloud Vault).
 */
export function encryptVaultSlotForTest(
  payload: Record<string, unknown>,
  passphrase: string,
  iterations = 100000,
): VaultSlot {
  const cleanKey = String(passphrase || '').trim().toLowerCase();
  const salt = crypto.randomBytes(16);
  const iv = crypto.randomBytes(12);
  const aesKey = crypto.pbkdf2Sync(Buffer.from(cleanKey, 'utf8'), salt, iterations, 32, 'sha256');
  const cipher = crypto.createCipheriv('aes-256-gcm', aesKey, iv);
  const enc = Buffer.concat([cipher.update(JSON.stringify(payload), 'utf8'), cipher.final()]);
  const tag = cipher.getAuthTag();
  return {
    salt: salt.toString('base64'),
    iv: iv.toString('base64'),
    data: Buffer.concat([enc, tag]).toString('base64'),
  };
}

export function resetVaultCacheForTest(): void {
  cachedEtag = '';
  cachedVault = null;
}

export async function unlockCloudVaultServer(
  passphrase: string,
  forceRefresh = false,
): Promise<{
  ok: boolean;
  data?: Record<string, unknown>;
  vaultUpdatedAt?: string;
  notModified?: boolean;
  error?: string;
}> {
  const cleanKey = String(passphrase || '').trim().toLowerCase();
  if (!cleanKey) {
    return { ok: false, error: 'Thiếu email hoặc alias để mở khóa Cloud Vault.' };
  }

  try {
    const headers: Record<string, string> = {
      Accept: 'application/vnd.github+json',
      'User-Agent': 'SmartHome-Antigravity/1.0',
    };
    if (!forceRefresh && cachedEtag && cachedVault) {
      headers['If-None-Match'] = cachedEtag;
    }

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 10000);
    let res: Response;
    try {
      res = await fetch(ANTIGRAVITY_GITHUB_VAULT_API, {
        headers,
        cache: 'no-store',
        signal: controller.signal,
      });
    } finally {
      clearTimeout(timer);
    }

    let vaultJson = cachedVault;
    let notModified = false;

    if (res.status === 304 && cachedVault) {
      notModified = true;
    } else if (res.ok) {
      cachedEtag = res.headers.get('etag') || '';
      const meta = (await res.json()) as { content?: string };
      if (!meta?.content) {
        return { ok: false, error: 'Cloud Vault trên GitHub không có nội dung hợp lệ.' };
      }
      const rawText = Buffer.from(meta.content.replace(/\s+/g, ''), 'base64').toString('utf8');
      vaultJson = JSON.parse(rawText) as CloudVaultDocument;
      cachedVault = vaultJson;
    } else if (!cachedVault) {
      return { ok: false, error: `GitHub API trả về HTTP ${res.status}.` };
    }

    if (!vaultJson || !Array.isArray(vaultJson.vaults)) {
      return { ok: false, error: 'Cấu trúc Cloud Vault không hợp lệ.' };
    }

    const decoded = decryptVaultPayload(vaultJson, cleanKey);
    if (!decoded) {
      return { ok: false, error: 'Không tìm thấy tài khoản khớp email/alias này trong Cloud Vault.' };
    }

    return {
      ok: true,
      data: decoded,
      vaultUpdatedAt: vaultJson.updatedAt,
      notModified,
    };
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    return { ok: false, error: `Không thể tải Cloud Vault: ${msg}` };
  }
}

export async function fetchUbuntuRealtimeServer(params: {
  liveEndpoint?: LiveEndpointInfo | null;
  email?: string;
  alias?: string;
  fresh?: boolean;
}): Promise<{ ok: boolean; status?: number; data?: Record<string, unknown>; error?: string }> {
  const endpoint = params.liveEndpoint;
  if (!endpoint?.url || !endpoint?.token || !isValidHttpUrl(endpoint.url)) {
    return { ok: false, error: 'Thiếu liveEndpoint hợp lệ.' };
  }

  const targetUrl = `${endpoint.url.replace(/\/+$/, '')}/api/live-usage`;
  const controller = new AbortController();
  const timeoutMs = params.fresh ? 15000 : 6000;
  const timer = setTimeout(() => controller.abort(), timeoutMs);

  try {
    const res = await fetch(targetUrl, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${endpoint.token}`,
      },
      body: JSON.stringify({
        alias: endpoint.alias || params.alias || '',
        email: params.email || '',
        fresh: Boolean(params.fresh),
      }),
      cache: 'no-store',
      signal: controller.signal,
    });
    if (!res.ok) {
      return { ok: false, status: res.status, error: `Ubuntu Realtime trả HTTP ${res.status}.` };
    }
    const json = (await res.json()) as Record<string, unknown>;
    return { ok: true, status: res.status, data: json };
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    return { ok: false, error: `Lỗi kết nối Ubuntu Realtime: ${msg}` };
  } finally {
    clearTimeout(timer);
  }
}

export async function checkUbuntuHealthServer(url: string): Promise<{
  ok: boolean;
  mode?: string;
  tunnelActive?: boolean;
  error?: string;
}> {
  if (!url || !isValidHttpUrl(url)) {
    return { ok: false, error: 'URL Tunnel không hợp lệ.' };
  }

  const targetUrl = `${url.replace(/\/+$/, '')}/api/health`;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 5000);

  try {
    const res = await fetch(targetUrl, {
      method: 'GET',
      cache: 'no-store',
      signal: controller.signal,
    });
    if (!res.ok) {
      return { ok: false, error: `HTTP ${res.status}` };
    }
    const json = (await res.json()) as {
      ok?: boolean;
      mode?: string;
      tunnelActive?: boolean;
    };
    return {
      ok: Boolean(json?.ok),
      mode: json?.mode,
      tunnelActive: json?.tunnelActive,
    };
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    return { ok: false, error: msg };
  } finally {
    clearTimeout(timer);
  }
}

export async function syncAntigravityServer(params: {
  email?: string;
  alias?: string;
  liveEndpoint?: LiveEndpointInfo | null;
  forceFresh?: boolean;
}): Promise<{
  ok: boolean;
  via?: 'ubuntu-realtime' | 'cloud-vault';
  data?: Record<string, unknown>;
  error?: string;
}> {
  const { email, alias, liveEndpoint, forceFresh = false } = params;

  // Buoc 1: Uu tien goi truc tiep Ubuntu Realtime Tunnel (Phuong thuc B)
  if (liveEndpoint?.url && liveEndpoint?.token) {
    const live = await fetchUbuntuRealtimeServer({
      liveEndpoint,
      email,
      alias,
      fresh: forceFresh,
    });
    if (live.ok && live.data) {
      return { ok: true, via: 'ubuntu-realtime', data: live.data };
    }
  }

  // Buoc 2: Fallback & Kham pha Tunnel URL moi tu Cloud Vault (Phuong thuc A)
  const passphrase = (email || alias || '').trim();
  const vault = await unlockCloudVaultServer(passphrase, forceFresh);
  if (!vault.ok || !vault.data) {
    return { ok: false, error: vault.error || 'Không thể đồng bộ dữ liệu Antigravity.' };
  }

  const discovered = vault.data.liveEndpoint as LiveEndpointInfo | undefined;
  if (discovered?.url && discovered?.token && discovered.url !== liveEndpoint?.url) {
    const retry = await fetchUbuntuRealtimeServer({
      liveEndpoint: discovered,
      email,
      alias,
      fresh: forceFresh,
    });
    if (retry.ok && retry.data) {
      return { ok: true, via: 'ubuntu-realtime', data: retry.data };
    }
  }

  return { ok: true, via: 'cloud-vault', data: vault.data };
}
