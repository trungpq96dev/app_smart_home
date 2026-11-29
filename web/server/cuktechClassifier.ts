import fs from 'node:fs';
import path from 'node:path';

export type ClassifierPortId = 'C1' | 'C2' | 'C3' | 'A';

export interface RawPortMetrics {
  voltage?: unknown;
  current?: unknown;
  power?: unknown;
  protocol?: unknown;
  active?: unknown;
}

export interface PortProfileEntry {
  lastConfirmedDevice?: string;
  protocolFamily?: string;
  customAlias?: string;
  updatedAt?: string;
}

export interface PortStatePayload {
  port: ClassifierPortId;
  connected: boolean;
  device: string;
  autoDetected: string;
  customAlias: string | null;
  stage: string;
  power: number;
  peakPower: number;
  voltage: number;
  current: number;
  protocol: string;
  confidence: string;
  durationSec: number;
}

interface ActiveSession {
  startTime: number;
  peakPower: number;
  peakCurrentAt9V: number;
  seen15V: boolean;
  seen20V: boolean;
  droppedTo9VAfter15V: boolean;
  detectedName: string;
  confidence: string;
}

interface NormalizedMetrics {
  voltage: number;
  current: number;
  power: number;
  protocol: string;
}

export interface CuktechClassifierOptions {
  baseTopic?: string;
  profileFile?: string;
  saveDebounceMs?: number;
  heartbeatIntervalMs?: number;
  now?: () => number;
  publish: (topic: string, payload: string, opts: { qos: 0 | 1; retain: boolean }) => void;
}

const MAX_ALIAS_LENGTH = 64;

const PORT_MAP: Record<string, ClassifierPortId> = {
  C1: 'C1',
  '1': 'C1',
  C2: 'C2',
  '2': 'C2',
  C3: 'C3',
  '3': 'C3',
  A: 'A',
  '4': 'A',
  'USB-A': 'A',
  USB_A: 'A',
  USBA: 'A',
};

const CONFIDENCE_RANK: Record<string, number> = {
  'N/A': 0,
  detecting: 1,
  profile_cache: 2,
  low: 3,
  medium: 4,
  high: 5,
  protocol_exact: 6,
  custom_alias: 7,
};

function normalizePortId(portId: unknown): ClassifierPortId | null {
  if (portId == null) return null;
  const key = String(portId).trim().toUpperCase();
  return PORT_MAP[key] ?? null;
}

function toFiniteNonNegative(val: unknown, fallback = 0): number {
  if (val == null || val === '') return fallback;
  const n = Number(val);
  if (!Number.isFinite(n) || n < 0) return fallback;
  return n;
}

function normalizeProtocol(protocol: unknown): string {
  if (protocol == null) return '';
  return String(protocol).trim();
}

function round2(n: number): number {
  return Number(n.toFixed(2));
}

function isXiaomiProtocol(protoUpper: string): boolean {
  return (
    protoUpper.includes('XIAOMI') ||
    protoUpper.includes('MIPPS') ||
    protoUpper.includes('HYPERCHARGE') ||
    /(^|[^A-Z0-9])MI([^A-Z0-9]|$)/.test(protoUpper)
  );
}

function isQcProtocol(protoUpper: string): boolean {
  return /(^|[^A-Z])QC(\d|\+|$|[^A-Z])/.test(protoUpper) || protoUpper.includes('QUICK CHARGE');
}

function isPdProtocol(protoUpper: string): boolean {
  return /(^|[^A-Z])PD($|[^A-Z])/.test(protoUpper) || protoUpper.includes('USB-PD');
}

/**
 * Stateful Session Profiling + Port Profile Caching cho CUKTECH 10 Ultra (AD1204U).
 *
 * Nghe `cuktech/charger/port/+`, `cuktech/charger/status`, va `cuktech/charger/+/set_profile`
 * tu MqttBridge, sau do publish trang thai nhan dien (retained JSON) len
 * `cuktech/charger/<c1|c2|c3|a>/state`.
 */
export class CuktechClassifierService {
  private readonly baseTopic: string;
  private readonly profileFile: string;
  private readonly saveDebounceMs: number;
  private readonly heartbeatIntervalMs: number;
  private readonly now: () => number;
  private readonly publishFn: CuktechClassifierOptions['publish'];

  private readonly sessions: Partial<Record<ClassifierPortId, ActiveSession>> = {};
  private readonly lastMetrics: Partial<Record<ClassifierPortId, NormalizedMetrics>> = {};
  private readonly lastPublished: Partial<Record<ClassifierPortId, PortStatePayload>> = {};
  private readonly lastPublishedAt: Partial<Record<ClassifierPortId, number>> = {};

  private portProfiles: Partial<Record<ClassifierPortId, PortProfileEntry>>;
  private saveTimer: ReturnType<typeof setTimeout> | null = null;
  private profilesDirty = false;

  constructor(opts: CuktechClassifierOptions) {
    this.baseTopic = (opts.baseTopic || 'cuktech/charger').replace(/\/+$/, '');
    this.profileFile =
      opts.profileFile || path.resolve(process.cwd(), 'data', 'port_profiles.json');
    this.saveDebounceMs = typeof opts.saveDebounceMs === 'number' ? opts.saveDebounceMs : 1500;
    this.heartbeatIntervalMs =
      typeof opts.heartbeatIntervalMs === 'number' ? opts.heartbeatIntervalMs : 60000;
    this.now = opts.now ?? (() => Date.now());
    this.publishFn = opts.publish;
    this.portProfiles = this.loadProfiles();
  }

  observeMqttMessage(topic: string, payloadStr: string): void {
    const setProfileSuffix = '/set_profile';
    if (topic.startsWith(`${this.baseTopic}/`) && topic.endsWith(setProfileSuffix)) {
      const mid = topic.slice(this.baseTopic.length + 1, -setProfileSuffix.length);
      if (mid && !mid.includes('/')) {
        this.handleSetProfile(mid, payloadStr);
      }
      return;
    }

    const portPrefix = `${this.baseTopic}/port/`;
    if (topic.startsWith(portPrefix)) {
      const portPart = topic.slice(portPrefix.length);
      if (!portPart || portPart.includes('/')) return;
      try {
        const raw = JSON.parse(payloadStr) as RawPortMetrics;
        if (raw && typeof raw === 'object') {
          this.processPortData(portPart, raw);
        }
      } catch {
        // ignore invalid json
      }
      return;
    }

    if (topic === `${this.baseTopic}/status`) {
      try {
        const status = JSON.parse(payloadStr) as { ports?: Record<string, RawPortMetrics> };
        if (status && status.ports && typeof status.ports === 'object') {
          for (const [portKey, metrics] of Object.entries(status.ports)) {
            if (metrics && typeof metrics === 'object') {
              this.processPortData(portKey, metrics);
            }
          }
        }
      } catch {
        // ignore invalid json
      }
    }
  }

  handleSetProfile(portId: string, payloadStr: string): void {
    const normPort = normalizePortId(portId);
    if (!normPort) return;
    try {
      const cmd = JSON.parse(payloadStr) as { alias?: unknown; clearAlias?: unknown };
      if (!cmd || typeof cmd !== 'object') return;

      const cur: PortProfileEntry = this.portProfiles[normPort] ?? {};
      if (
        cmd.clearAlias === true ||
        cmd.alias === null ||
        (typeof cmd.alias === 'string' && cmd.alias.trim() === '')
      ) {
        delete cur.customAlias;
      } else if (typeof cmd.alias === 'string') {
        const cleaned = cmd.alias.trim().slice(0, MAX_ALIAS_LENGTH);
        if (cleaned) {
          cur.customAlias = cleaned;
        }
      } else {
        return;
      }

      cur.updatedAt = new Date(this.now()).toISOString();
      this.portProfiles[normPort] = cur;
      this.scheduleSaveProfiles(true);
      this.publishCurrentPortState(normPort, true);
    } catch {
      // ignore invalid command
    }
  }

  processPortData(portId: string, rawData: RawPortMetrics): void {
    const normPort = normalizePortId(portId);
    if (!normPort || !rawData || typeof rawData !== 'object') return;

    const voltage = toFiniteNonNegative(rawData.voltage, 0);
    const current = toFiniteNonNegative(rawData.current, 0);
    const hasExplicitPower =
      rawData.power != null && rawData.power !== '' && Number.isFinite(Number(rawData.power));
    const power = hasExplicitPower
      ? toFiniteNonNegative(rawData.power, 0)
      : voltage * current;

    const protocol = normalizeProtocol(rawData.protocol);
    const protoUpper = protocol.toUpperCase();
    const hasActiveFlag = typeof rawData.active === 'boolean';

    const isDisconnected =
      protoUpper === 'IDLE' || (hasActiveFlag ? rawData.active === false : power < 0.3);

    if (isDisconnected) {
      const hadSession = Boolean(this.sessions[normPort]);
      delete this.sessions[normPort];
      delete this.lastMetrics[normPort];
      if (hadSession || !this.lastPublished[normPort]) {
        this.publishState(normPort, this.buildIdlePayload(normPort), true);
      }
      return;
    }

    const nowMs = this.now();
    if (!this.sessions[normPort]) {
      const saved = this.portProfiles[normPort];
      this.sessions[normPort] = {
        startTime: nowMs,
        peakPower: 0,
        peakCurrentAt9V: 0,
        seen15V: false,
        seen20V: false,
        droppedTo9VAfter15V: false,
        detectedName: saved?.lastConfirmedDevice
          ? `${saved.lastConfirmedDevice} (Dự đoán)`
          : 'Đang nhận diện...',
        confidence: saved?.lastConfirmedDevice ? 'profile_cache' : 'detecting',
      };
    }

    const s = this.sessions[normPort]!;
    if (power > s.peakPower) s.peakPower = power;
    const elapsedMs = nowMs - s.startTime;
    const roundedPeak = Math.max(1, Math.round(s.peakPower));

    if (isXiaomiProtocol(protoUpper)) {
      const name = `Xiaomi Turbo (${roundedPeak}W)`;
      if (this.setDetection(s, name, 'protocol_exact')) {
        this.saveAutoDetectedProfile(normPort, name, 'Xiaomi');
      }
    } else if (protoUpper.includes('UFCS')) {
      const name = `Android UFCS (${roundedPeak}W)`;
      if (this.setDetection(s, name, 'protocol_exact')) {
        this.saveAutoDetectedProfile(normPort, name, 'UFCS');
      }
    } else if (protoUpper.includes('PPS')) {
      const name =
        s.peakPower >= 38 ? 'Samsung Ultra / Android 45W' : 'Android PPS (25W-30W)';
      if (this.setDetection(s, name, 'protocol_exact')) {
        this.saveAutoDetectedProfile(normPort, name, 'PPS');
      }
    } else if (isQcProtocol(protoUpper)) {
      const name = `Android Quick Charge (${roundedPeak}W)`;
      if (this.setDetection(s, name, 'protocol_exact')) {
        this.saveAutoDetectedProfile(normPort, name, 'QC');
      }
    } else if (protoUpper.includes('AFC')) {
      const name = `Samsung AFC (${roundedPeak}W)`;
      if (this.setDetection(s, name, 'protocol_exact')) {
        this.saveAutoDetectedProfile(normPort, name, 'AFC');
      }
    } else if (protoUpper.includes('SCP') || protoUpper.includes('FCP')) {
      const name = `Huawei SuperCharge (${roundedPeak}W)`;
      if (this.setDetection(s, name, 'protocol_exact')) {
        this.saveAutoDetectedProfile(normPort, name, 'Huawei');
      }
    } else if (isPdProtocol(protoUpper)) {
      if (voltage >= 19.0) s.seen20V = true;
      if (voltage >= 14.5 && voltage < 16.0) s.seen15V = true;
      if (s.seen15V && voltage >= 8.5 && voltage <= 9.5) s.droppedTo9VAfter15V = true;
      if (voltage >= 8.5 && voltage <= 9.5 && current > s.peakCurrentAt9V) {
        s.peakCurrentAt9V = current;
      }

      if (s.seen20V) {
        const name = s.peakPower >= 65 ? 'MacBook Pro' : 'MacBook Air';
        if (this.setDetection(s, name, 'high')) {
          this.saveAutoDetectedProfile(normPort, name, 'PD');
        }
      } else if (s.seen15V) {
        const name = s.droppedTo9VAfter15V
          ? 'iPhone 16/17 Pro / Pro Max'
          : 'iPad Pro/Air (hoặc iPhone 16 Pro)';
        if (this.setDetection(s, name, 'high')) {
          this.saveAutoDetectedProfile(normPort, name, 'PD');
        }
      } else if (s.peakCurrentAt9V >= 2.55) {
        const name = 'iPhone Plus / Pro / Pro Max';
        if (this.setDetection(s, name, 'high')) {
          this.saveAutoDetectedProfile(normPort, name, 'PD');
        }
      } else if (s.peakCurrentAt9V >= 1.8 && elapsedMs > 15000) {
        const saved = this.portProfiles[normPort];
        if (
          saved &&
          saved.protocolFamily === 'PD' &&
          saved.lastConfirmedDevice &&
          saved.lastConfirmedDevice.includes('Plus')
        ) {
          s.detectedName = saved.lastConfirmedDevice;
          s.confidence = 'profile_cache';
        } else {
          const name = 'iPhone 15 / 16 (Bản thường)';
          if (this.setDetection(s, name, 'medium')) {
            this.saveAutoDetectedProfile(normPort, name, 'PD');
          }
        }
      } else if (voltage < 6.0 && s.peakPower < 5.0 && elapsedMs > 10000) {
        this.setDetection(s, 'AirPods / Apple Watch', 'medium');
      }
    } else if (voltage < 6.0 && s.peakPower < 5.0 && elapsedMs > 10000) {
      this.setDetection(s, 'AirPods / Apple Watch', 'medium');
    } else if (voltage < 6.0 && s.peakPower >= 5.0 && elapsedMs > 10000) {
      this.setDetection(s, `Thiết bị USB 5V (${roundedPeak}W)`, 'low');
    }

    const metrics: NormalizedMetrics = {
      voltage,
      current,
      power,
      protocol: protocol || 'None',
    };
    this.lastMetrics[normPort] = metrics;

    this.publishState(normPort, this.buildActivePayload(normPort, s, metrics), false);
  }

  flushProfilesSync(): void {
    if (this.saveTimer) {
      clearTimeout(this.saveTimer);
      this.saveTimer = null;
    }
    if (this.profilesDirty) {
      this.writeProfilesAtomicSync();
    }
  }

  private setDetection(s: ActiveSession, name: string, confidence: string): boolean {
    const newRank = CONFIDENCE_RANK[confidence] ?? 0;
    const curRank = CONFIDENCE_RANK[s.confidence] ?? 0;
    if (newRank >= curRank) {
      s.detectedName = name;
      s.confidence = confidence;
      return true;
    }
    return false;
  }

  private loadProfiles(): Partial<Record<ClassifierPortId, PortProfileEntry>> {
    try {
      if (fs.existsSync(this.profileFile)) {
        const parsed = JSON.parse(fs.readFileSync(this.profileFile, 'utf8')) as unknown;
        if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
          return parsed as Partial<Record<ClassifierPortId, PortProfileEntry>>;
        }
      }
    } catch {
      // ignore corrupted file
    }
    return {};
  }

  private writeProfilesAtomicSync(): void {
    try {
      const dir = path.dirname(this.profileFile);
      if (!fs.existsSync(dir)) {
        fs.mkdirSync(dir, { recursive: true });
      }
      const tmp = `${this.profileFile}.tmp`;
      fs.writeFileSync(tmp, JSON.stringify(this.portProfiles, null, 2), 'utf8');
      fs.renameSync(tmp, this.profileFile);
      this.profilesDirty = false;
    } catch {
      // ignore disk write error
    }
  }

  private scheduleSaveProfiles(immediate: boolean): void {
    this.profilesDirty = true;
    if (this.saveTimer) {
      clearTimeout(this.saveTimer);
      this.saveTimer = null;
    }
    if (immediate || this.saveDebounceMs <= 0) {
      this.writeProfilesAtomicSync();
      return;
    }
    this.saveTimer = setTimeout(() => {
      this.saveTimer = null;
      if (this.profilesDirty) {
        this.writeProfilesAtomicSync();
      }
    }, this.saveDebounceMs);
    if (typeof this.saveTimer.unref === 'function') {
      this.saveTimer.unref();
    }
  }

  private saveAutoDetectedProfile(
    portId: ClassifierPortId,
    deviceName: string,
    protocolFamily: string,
  ): void {
    const existing = this.portProfiles[portId] ?? {};
    if (
      existing.lastConfirmedDevice === deviceName &&
      existing.protocolFamily === protocolFamily
    ) {
      return;
    }
    this.portProfiles[portId] = {
      ...existing,
      lastConfirmedDevice: deviceName,
      protocolFamily,
      updatedAt: new Date(this.now()).toISOString(),
    };
    this.scheduleSaveProfiles(false);
  }

  private buildIdlePayload(portId: ClassifierPortId): PortStatePayload {
    const customAlias = this.portProfiles[portId]?.customAlias ?? null;
    return {
      port: portId,
      connected: false,
      device: 'Trống',
      autoDetected: 'None',
      customAlias,
      stage: 'Idle',
      power: 0,
      peakPower: 0,
      voltage: 0,
      current: 0,
      protocol: 'None',
      confidence: 'N/A',
      durationSec: 0,
    };
  }

  private buildActivePayload(
    portId: ClassifierPortId,
    s: ActiveSession,
    metrics: NormalizedMetrics,
  ): PortStatePayload {
    const customAlias = this.portProfiles[portId]?.customAlias ?? null;
    const { voltage, current, power, protocol } = metrics;

    let stage = 'Sạc nhanh';
    if (power < 3.0) {
      stage = 'Sạc nhỏ giọt (Đầy pin)';
    } else if (power < 12.0 && s.peakPower >= 18.0) {
      stage = 'Sạc duy trì (>80%)';
    }

    return {
      port: portId,
      connected: true,
      device: customAlias || s.detectedName,
      autoDetected: s.detectedName,
      customAlias,
      stage,
      power: round2(power),
      peakPower: round2(s.peakPower),
      voltage: round2(voltage),
      current: round2(current),
      protocol: protocol || 'None',
      confidence: customAlias ? 'custom_alias' : s.confidence,
      durationSec: Math.max(0, Math.round((this.now() - s.startTime) / 1000)),
    };
  }

  private publishCurrentPortState(portId: ClassifierPortId, force: boolean): void {
    const s = this.sessions[portId];
    const metrics = this.lastMetrics[portId];
    if (s && metrics) {
      this.publishState(portId, this.buildActivePayload(portId, s, metrics), force);
    } else {
      this.publishState(portId, this.buildIdlePayload(portId), force);
    }
  }

  private publishState(portId: ClassifierPortId, payload: PortStatePayload, force: boolean): void {
    const prev = this.lastPublished[portId];
    const nowMs = this.now();
    const prevAt = this.lastPublishedAt[portId] ?? 0;
    const heartbeatDue =
      this.heartbeatIntervalMs > 0 &&
      payload.connected &&
      nowMs - prevAt >= this.heartbeatIntervalMs;

    const hasSignificantChange =
      !prev ||
      prev.connected !== payload.connected ||
      prev.device !== payload.device ||
      prev.autoDetected !== payload.autoDetected ||
      prev.customAlias !== payload.customAlias ||
      prev.stage !== payload.stage ||
      prev.confidence !== payload.confidence ||
      prev.protocol !== payload.protocol ||
      Math.abs(prev.power - payload.power) >= 0.5;

    if (force || hasSignificantChange || heartbeatDue) {
      const topic = `${this.baseTopic}/${portId.toLowerCase()}/state`;
      this.publishFn(topic, JSON.stringify(payload), { qos: 1, retain: true });
      this.lastPublished[portId] = payload;
      this.lastPublishedAt[portId] = nowMs;
    }
  }
}
