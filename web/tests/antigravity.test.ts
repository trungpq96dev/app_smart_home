import { describe, expect, it } from 'vitest';
import {
  decryptVaultPayload,
  encryptVaultSlotForTest,
  type CloudVaultDocument,
} from '../server/antigravityProxy.js';
import {
  applyManualQuotaUpdate,
  computeDataFingerprint,
  computeEffectiveSummary,
  createManualAccount,
  detectSmartInputKind,
  formatCountdownVi,
  normalizePayloadToAccount,
  quotaStatusColor,
  resolveEffectiveBucket,
} from '../client/src/data/antigravity.js';
import { SH } from '../client/src/theme/colors.js';

describe('Antigravity Cloud Vault AES-256-GCM (Server)', () => {
  it('decrypts matching slot with normalized passphrase and ignores wrong keys', () => {
    const payload1 = {
      source: 'ubuntu-realtime',
      name: 'acc1',
      email: 'user1@gmail.com',
      plan: 'Google AI Pro',
      liveEndpoint: { url: 'https://demo.trycloudflare.com', token: 'secret-token', alias: 'acc1' },
    };
    const payload2 = {
      source: 'ubuntu-realtime',
      name: 'acc2',
      email: 'user2@gmail.com',
      plan: 'Google AI Ultra',
    };

    const vault: CloudVaultDocument = {
      version: 1,
      algorithm: 'PBKDF2-SHA256-AES-256-GCM',
      iterations: 10_000,
      vaults: [
        encryptVaultSlotForTest(payload1, 'user1@gmail.com', 10_000),
        encryptVaultSlotForTest(payload2, 'user2@gmail.com', 10_000),
      ],
      updatedAt: '2026-11-29T03:00:00.000Z',
    };

    const decoded = decryptVaultPayload(vault, '  USER2@GMAIL.COM  ');
    expect(decoded).not.toBeNull();
    expect(decoded?.name).toBe('acc2');
    expect(decoded?.plan).toBe('Google AI Ultra');

    const decoded1 = decryptVaultPayload(vault, 'user1@gmail.com');
    expect((decoded1?.liveEndpoint as { url?: string })?.url).toBe('https://demo.trycloudflare.com');

    expect(decryptVaultPayload(vault, 'wrong@gmail.com')).toBeNull();
    expect(decryptVaultPayload(vault, '   ')).toBeNull();
  });
});

describe('Antigravity Business Rules (Client)', () => {
  const now = Date.parse('2026-11-29T10:00:00.000Z');

  it('auto-resets expired bucket to 100% when resetAt <= now', () => {
    const expired = resolveEffectiveBucket(
      { pct: 35, resetAt: '2026-11-29T09:59:00.000Z' },
      { nowMs: now },
    );
    expect(expired.pct).toBe(100);
    expect(expired.autoResetApplied).toBe(true);
    expect(expired.disabled).toBe(false);
  });

  it('disables fiveHour bucket when weekly quota is 0%', () => {
    const summary = computeEffectiveSummary(
      {
        gemini: {
          weekly: { pct: 0, resetAt: '2026-12-01T10:00:00.000Z' },
          fiveHour: { pct: 80, resetAt: '2026-11-29T14:00:00.000Z' },
        },
        claudeGpt: {
          weekly: { pct: 60, resetAt: '2026-12-01T10:00:00.000Z' },
          fiveHour: { pct: 20, resetAt: '2026-11-29T12:00:00.000Z' },
        },
      },
      20,
      now,
    );

    expect(summary.geminiFiveHour.disabled).toBe(true);
    expect(summary.geminiFiveHour.pct).toBe(0);
    expect(summary.avg).toBe(20); // (0 + 0 + 60 + 20) / 4
    expect(summary.weeklyAvg).toBe(30); // (0 + 60) / 2
    expect(summary.weeklyMin).toBe(0);
    expect(summary.isLow).toBe(true);
    expect(summary.lowLabels).toContain('Gemini Tuần');
    expect(summary.lowLabels).toContain('Claude/GPT 5h');
    expect(summary.nearestFiveHourResetAt).toBe('2026-11-29T12:00:00.000Z');
  });

  it('computes status colors according to threshold rules', () => {
    expect(quotaStatusColor(85, true, 20)).toBe(SH.TextOff);
    expect(quotaStatusColor(15, false, 20)).toBe(SH.Red);
    expect(quotaStatusColor(20, false, 20)).toBe(SH.Red);
    expect(quotaStatusColor(45, false, 20)).toBe(SH.Amber);
    expect(quotaStatusColor(70, false, 20)).toBe(SH.Cyan);
    expect(quotaStatusColor(90, false, 20)).toBe(SH.Green);
  });

  it('detects input types and formats Vietnamese countdown', () => {
    expect(detectSmartInputKind('user@gmail.com')).toBe('antigravity');
    expect(detectSmartInputKind('https://api.example.com/quota')).toBe('custom_url');
    expect(detectSmartInputKind('sk-or-v1-abc')).toBe('openrouter');
    expect(detectSmartInputKind('AIzaSyA1234567890')).toBe('gemini_key');

    expect(formatCountdownVi(null, now)).toBe('Đầy 100%');
    expect(formatCountdownVi('2026-11-29T09:00:00.000Z', now)).toBe('Đã hồi 100%');
    expect(formatCountdownVi('2026-11-29T11:15:00.000Z', now)).toBe('1 giờ 15 phút');
    expect(formatCountdownVi('2026-12-01T14:00:00.000Z', now)).toBe('2 ngày 4 giờ');
  });

  it('normalizes payload and records history only when fingerprint changes', () => {
    const raw = {
      source: 'ubuntu-realtime',
      name: 'acc1',
      email: 'acc1@gmail.com',
      plan: 'Google AI Pro',
      quotaLimits: {
        gemini: {
          weekly: { pct: 90, resetAt: '2026-12-01T03:00:00.000Z' },
          fiveHour: { pct: 65, resetAt: '2026-11-29T15:00:00.000Z' },
        },
        claudeGpt: {
          weekly: { pct: 49, resetAt: '2026-11-30T17:00:00.000Z' },
          fiveHour: { pct: 100, resetAt: null },
        },
      },
      models: [{ name: 'Gemini 2.5 Pro', remainingPct: 65 }],
      syncedAt: '2026-11-29T10:00:00.000Z',
    };

    const first = normalizePayloadToAccount(raw);
    expect(first.history.length).toBe(1);

    const same = normalizePayloadToAccount({ ...raw, syncedAt: '2026-11-29T10:01:00.000Z' }, first);
    expect(computeDataFingerprint(same)).toBe(computeDataFingerprint(first));
    expect(same.history.length).toBe(1);

    const changed = normalizePayloadToAccount(
      {
        ...raw,
        quotaLimits: {
          ...raw.quotaLimits,
          gemini: { ...raw.quotaLimits.gemini, fiveHour: { pct: 60, resetAt: '2026-11-29T15:00:00.000Z' } },
        },
      },
      same,
    );
    expect(changed.history.length).toBe(2);

    const manual = createManualAccount({ name: 'Test' });
    const updatedManual = applyManualQuotaUpdate(manual, {
      geminiWeekly: 80,
      gemini5h: 60,
      claudeWeekly: 40,
      claude5h: 20,
    });
    expect(updatedManual.remaining).toBe(50);
  });
});
