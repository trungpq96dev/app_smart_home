'use strict';

const fs = require('fs');
const path = require('path');

const DEFAULT_PROFILE_FILE = path.join(__dirname, 'port_profiles.json');
const MAX_ALIAS_LENGTH = 64;
const VALID_PORTS = new Set(['C1', 'C2', 'C3', 'A']);

const PORT_MAP = {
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

const CONFIDENCE_RANK = {
    'N/A': 0,
    detecting: 1,
    profile_cache: 2,
    low: 3,
    medium: 4,
    high: 5,
    protocol_exact: 6,
    custom_alias: 7,
};

function normalizePortId(portId) {
    if (portId == null) return null;
    const key = String(portId).trim().toUpperCase();
    return PORT_MAP[key] || null;
}

function toFiniteNonNegative(val, fallback = 0) {
    if (val == null || val === '') return fallback;
    const n = Number(val);
    if (!Number.isFinite(n) || n < 0) return fallback;
    return n;
}

function normalizeProtocol(protocol) {
    if (protocol == null) return '';
    return String(protocol).trim();
}

function round2(n) {
    return Number(n.toFixed(2));
}

function isXiaomiProtocol(protoUpper) {
    return (
        protoUpper.includes('XIAOMI') ||
        protoUpper.includes('MIPPS') ||
        protoUpper.includes('HYPERCHARGE') ||
        /(^|[^A-Z0-9])MI([^A-Z0-9]|$)/.test(protoUpper)
    );
}

function isQcProtocol(protoUpper) {
    return /(^|[^A-Z])QC(\d|\+|$|[^A-Z])/.test(protoUpper) || protoUpper.includes('QUICK CHARGE');
}

function isPdProtocol(protoUpper) {
    return /(^|[^A-Z])PD($|[^A-Z])/.test(protoUpper) || protoUpper.includes('USB-PD');
}

class CuktechMqttTracker {
    /**
     * @param {object} mqttConfig
     * @param {string} [mqttConfig.url] - Ví dụ: 'mqtt://127.0.0.1:1883'
     * @param {string} [mqttConfig.username]
     * @param {string} [mqttConfig.password]
     * @param {string} [mqttConfig.baseTopic='cuktech/charger']
     * @param {string} [mqttConfig.profileFile] - Đường dẫn file JSON lưu profile theo cổng
     * @param {number} [mqttConfig.saveDebounceMs=1500] - Debounce ghi đĩa khi tự nhận diện
     * @param {number} [mqttConfig.heartbeatIntervalMs=60000] - Chu kỳ publish lại durationSec khi ổn định (0 = tắt)
     * @param {boolean} [mqttConfig.subscribeBleTopics=false] - Tự nghe `${baseTopic}/port/+` & `${baseTopic}/status` của cuktech-ble-server
     * @param {object} [mqttConfig.client] - Optional injected MQTT client (dùng cho unit test)
     * @param {function} [mqttConfig.now] - Optional clock function () => ms (dùng cho unit test)
     */
    constructor(mqttConfig = {}) {
        this.baseTopic = (mqttConfig.baseTopic || 'cuktech/charger').replace(/\/+$/, '');
        this.profileFile = mqttConfig.profileFile || DEFAULT_PROFILE_FILE;
        this.saveDebounceMs =
            typeof mqttConfig.saveDebounceMs === 'number' ? mqttConfig.saveDebounceMs : 1500;
        this.heartbeatIntervalMs =
            typeof mqttConfig.heartbeatIntervalMs === 'number'
                ? mqttConfig.heartbeatIntervalMs
                : 60000;
        this.subscribeBleTopics = Boolean(mqttConfig.subscribeBleTopics);
        this._now = typeof mqttConfig.now === 'function' ? mqttConfig.now : () => Date.now();

        this.sessions = {};
        this.lastMetrics = {};
        this.lastPublished = {};
        this.lastPublishedAt = {};
        this._saveTimer = null;
        this._profilesDirty = false;
        this.portProfiles = this._loadProfiles();

        if (mqttConfig.client) {
            this.client = mqttConfig.client;
        } else {
            const mqtt = require('mqtt');
            const opts = {
                clientId: `cuktech-classifier-${Math.random().toString(16).slice(2, 8)}`,
            };
            if (mqttConfig.username) opts.username = mqttConfig.username;
            if (mqttConfig.password) opts.password = mqttConfig.password;
            this.client = mqtt.connect(mqttConfig.url || 'mqtt://127.0.0.1:1883', opts);
        }

        this.client.on('connect', () => {
            console.log(`[MQTT] Connected to broker: ${mqttConfig.url || '(injected)'}`);
            const topics = [`${this.baseTopic}/+/set_profile`];
            if (this.subscribeBleTopics) {
                topics.push(`${this.baseTopic}/port/+`, `${this.baseTopic}/status`);
            }
            this.client.subscribe(topics);
        });

        this.client.on('message', (topic, message) => {
            const payloadStr = Buffer.isBuffer(message)
                ? message.toString('utf8')
                : String(message ?? '');
            this._handleMqttMessage(topic, payloadStr);
        });
    }

    _loadProfiles() {
        try {
            if (fs.existsSync(this.profileFile)) {
                const parsed = JSON.parse(fs.readFileSync(this.profileFile, 'utf8'));
                if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
                    return parsed;
                }
            }
        } catch (err) {
            console.error('[Profile] Error reading profile file:', err.message);
        }
        return {};
    }

    _writeProfilesAtomicSync() {
        try {
            const dir = path.dirname(this.profileFile);
            if (!fs.existsSync(dir)) {
                fs.mkdirSync(dir, { recursive: true });
            }
            const tmpFile = `${this.profileFile}.tmp`;
            fs.writeFileSync(tmpFile, JSON.stringify(this.portProfiles, null, 2), 'utf8');
            fs.renameSync(tmpFile, this.profileFile);
            this._profilesDirty = false;
        } catch (err) {
            console.error('[Profile] Error writing profile file:', err.message);
        }
    }

    _scheduleSaveProfiles(immediate = false) {
        this._profilesDirty = true;
        if (this._saveTimer) {
            clearTimeout(this._saveTimer);
            this._saveTimer = null;
        }
        if (immediate || this.saveDebounceMs <= 0) {
            this._writeProfilesAtomicSync();
            return;
        }
        this._saveTimer = setTimeout(() => {
            this._saveTimer = null;
            if (this._profilesDirty) {
                this._writeProfilesAtomicSync();
            }
        }, this.saveDebounceMs);
        if (typeof this._saveTimer.unref === 'function') {
            this._saveTimer.unref();
        }
    }

    /** Đẩy ngay dữ liệu profile còn chờ xuống đĩa (gọi khi shutdown). */
    flushProfilesSync() {
        if (this._saveTimer) {
            clearTimeout(this._saveTimer);
            this._saveTimer = null;
        }
        if (this._profilesDirty) {
            this._writeProfilesAtomicSync();
        }
    }

    /** Đóng sạch timer, lưu profile xuống đĩa và ngắt MQTT client. */
    close() {
        this.flushProfilesSync();
        if (this.client && typeof this.client.end === 'function') {
            this.client.end();
        }
    }

    _saveAutoDetectedProfile(portId, deviceName, protocolFamily) {
        const existing = this.portProfiles[portId] || {};
        // Tránh ghi đè disk liên tục nếu thiết bị và họ giao thức không hề đổi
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
            updatedAt: new Date(this._now()).toISOString(),
        };
        this._scheduleSaveProfiles(false);
    }

    _handleMqttMessage(topic, payloadStr) {
        const setProfileSuffix = '/set_profile';
        if (topic.startsWith(`${this.baseTopic}/`) && topic.endsWith(setProfileSuffix)) {
            this._handleMqttCommand(topic, payloadStr);
            return;
        }

        if (!this.subscribeBleTopics) return;

        const portPrefix = `${this.baseTopic}/port/`;
        if (topic.startsWith(portPrefix)) {
            const portPart = topic.slice(portPrefix.length);
            if (!portPart || portPart.includes('/')) return;
            try {
                const raw = JSON.parse(payloadStr);
                if (raw && typeof raw === 'object') {
                    this.processPortData(portPart, raw);
                }
            } catch (err) {
                console.error(`[MQTT] Invalid port payload on ${topic}:`, err.message);
            }
            return;
        }

        if (topic === `${this.baseTopic}/status`) {
            try {
                const status = JSON.parse(payloadStr);
                if (status && status.ports && typeof status.ports === 'object') {
                    for (const [portKey, metrics] of Object.entries(status.ports)) {
                        if (metrics && typeof metrics === 'object') {
                            this.processPortData(portKey, metrics);
                        }
                    }
                }
            } catch (err) {
                console.error(`[MQTT] Invalid status payload on ${topic}:`, err.message);
            }
        }
    }

    _handleMqttCommand(topic, payloadStr) {
        try {
            const parts = topic.split('/');
            const normPort = normalizePortId(parts[parts.length - 2]);
            if (!normPort || !VALID_PORTS.has(normPort)) {
                console.warn(`[Profile] Ignoring set_profile for unknown port in topic: ${topic}`);
                return;
            }

            const cmd = JSON.parse(payloadStr);
            if (!cmd || typeof cmd !== 'object') return;

            if (!this.portProfiles[normPort]) this.portProfiles[normPort] = {};

            if (cmd.clearAlias === true || cmd.alias === null || (typeof cmd.alias === 'string' && cmd.alias.trim() === '')) {
                delete this.portProfiles[normPort].customAlias;
            } else if (typeof cmd.alias === 'string') {
                const cleaned = cmd.alias.trim().slice(0, MAX_ALIAS_LENGTH);
                if (cleaned) {
                    this.portProfiles[normPort].customAlias = cleaned;
                }
            } else {
                return;
            }

            this.portProfiles[normPort].updatedAt = new Date(this._now()).toISOString();
            // Lệnh người dùng đặt tên: ghi ngay xuống đĩa
            this._scheduleSaveProfiles(true);
            console.log(`[Profile] Updated port ${normPort}:`, this.portProfiles[normPort]);

            // Cập nhật ngay lập tức topic state (retained) để app thấy tên mới mà không phải chờ gói BLE kế tiếp
            this._publishCurrentPortState(normPort, true);
        } catch (err) {
            console.error('[MQTT] Invalid set_profile command:', err.message);
        }
    }

    _buildIdlePayload(portId) {
        const savedProfile = this.portProfiles[portId];
        const customAlias = (savedProfile && savedProfile.customAlias) || null;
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

    _buildActivePayload(portId, s, metrics) {
        const savedProfile = this.portProfiles[portId];
        const customAlias = (savedProfile && savedProfile.customAlias) || null;
        const { voltage, current, power, protocol } = metrics;

        let stage = 'Sạc nhanh';
        if (power < 3.0) {
            stage = 'Sạc nhỏ giọt (Đầy pin)';
        } else if (power < 12.0 && s.peakPower >= 18.0) {
            stage = 'Sạc duy trì (>80%)';
        }

        const finalDisplayName = customAlias || s.detectedName;
        const durationSec = Math.max(0, Math.round((this._now() - s.startTime) / 1000));

        return {
            port: portId,
            connected: true,
            device: finalDisplayName,
            autoDetected: s.detectedName,
            customAlias,
            stage,
            power: round2(power),
            peakPower: round2(s.peakPower),
            voltage: round2(voltage),
            current: round2(current),
            protocol: protocol || 'None',
            confidence: customAlias ? 'custom_alias' : s.confidence,
            durationSec,
        };
    }

    _publishCurrentPortState(portId, force = false) {
        const s = this.sessions[portId];
        const metrics = this.lastMetrics[portId];
        if (s && metrics) {
            this._publishState(portId, this._buildActivePayload(portId, s, metrics), force);
        } else {
            this._publishState(portId, this._buildIdlePayload(portId), force);
        }
    }

    _setDetection(s, name, confidence) {
        const newRank = CONFIDENCE_RANK[confidence] || 0;
        const curRank = CONFIDENCE_RANK[s.confidence] || 0;
        if (newRank >= curRank) {
            s.detectedName = name;
            s.confidence = confidence;
            return true;
        }
        return false;
    }

    /**
     * Gọi hàm này mỗi khi nhận được dữ liệu BLE mới của một cổng.
     * @param {string} portId - Ví dụ: 'C1', 'C2', 'C3', 'A' (hoặc '1'..'4', 'USB-A')
     * @param {object} rawData - { voltage, current, power, protocol, active? }
     */
    processPortData(portId, rawData) {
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

        // 1. Xử lý khi rút cáp:
        // - Nếu có cờ `active` từ cuktech-ble-server: `active === false` hoặc protocol === 'IDLE' là rút cáp;
        //   còn `active === true` thì kể cả power < 0.3W vẫn là sạc nhỏ giọt (đầy pin), không xóa phiên.
        // - Nếu không có cờ `active` (interface 4 trường gốc): rút cáp khi power < 0.3W hoặc protocol === 'IDLE'.
        const isDisconnected =
            protoUpper === 'IDLE' ||
            (hasActiveFlag ? rawData.active === false : power < 0.3);

        if (isDisconnected) {
            const hadSession = Boolean(this.sessions[normPort]);
            delete this.sessions[normPort];
            delete this.lastMetrics[normPort];
            if (hadSession || !this.lastPublished[normPort]) {
                this._publishState(normPort, this._buildIdlePayload(normPort), true);
            }
            return;
        }

        const nowMs = this._now();

        // 2. Khởi tạo phiên sạc mới
        if (!this.sessions[normPort]) {
            const saved = this.portProfiles[normPort];
            this.sessions[normPort] = {
                startTime: nowMs,
                peakPower: 0,
                peakCurrentAt9V: 0,
                seen15V: false,
                seen20V: false,
                droppedTo9VAfter15V: false,
                detectedName:
                    saved && saved.lastConfirmedDevice
                        ? `${saved.lastConfirmedDevice} (Dự đoán)`
                        : 'Đang nhận diện...',
                confidence: saved && saved.lastConfirmedDevice ? 'profile_cache' : 'detecting',
            };
        }

        const s = this.sessions[normPort];
        if (power > s.peakPower) s.peakPower = power;
        const elapsedMs = nowMs - s.startTime;
        const roundedPeak = Math.max(1, Math.round(s.peakPower));

        // 3. Phân tích chữ ký dòng / áp & giao thức
        if (isXiaomiProtocol(protoUpper)) {
            const name = `Xiaomi Turbo (${roundedPeak}W)`;
            if (this._setDetection(s, name, 'protocol_exact')) {
                this._saveAutoDetectedProfile(normPort, name, 'Xiaomi');
            }
        } else if (protoUpper.includes('UFCS')) {
            const name = `Android UFCS (${roundedPeak}W)`;
            if (this._setDetection(s, name, 'protocol_exact')) {
                this._saveAutoDetectedProfile(normPort, name, 'UFCS');
            }
        } else if (protoUpper.includes('PPS')) {
            const name =
                s.peakPower >= 38 ? 'Samsung Ultra / Android 45W' : 'Android PPS (25W-30W)';
            if (this._setDetection(s, name, 'protocol_exact')) {
                this._saveAutoDetectedProfile(normPort, name, 'PPS');
            }
        } else if (isQcProtocol(protoUpper)) {
            const name = `Android Quick Charge (${roundedPeak}W)`;
            if (this._setDetection(s, name, 'protocol_exact')) {
                this._saveAutoDetectedProfile(normPort, name, 'QC');
            }
        } else if (protoUpper.includes('AFC')) {
            const name = `Samsung AFC (${roundedPeak}W)`;
            if (this._setDetection(s, name, 'protocol_exact')) {
                this._saveAutoDetectedProfile(normPort, name, 'AFC');
            }
        } else if (protoUpper.includes('SCP') || protoUpper.includes('FCP')) {
            const name = `Huawei SuperCharge (${roundedPeak}W)`;
            if (this._setDetection(s, name, 'protocol_exact')) {
                this._saveAutoDetectedProfile(normPort, name, 'Huawei');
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
                if (this._setDetection(s, name, 'high')) {
                    this._saveAutoDetectedProfile(normPort, name, 'PD');
                }
            } else if (s.seen15V) {
                const name = s.droppedTo9VAfter15V
                    ? 'iPhone 16/17 Pro / Pro Max'
                    : 'iPad Pro/Air (hoặc iPhone 16 Pro)';
                if (this._setDetection(s, name, 'high')) {
                    this._saveAutoDetectedProfile(normPort, name, 'PD');
                }
            } else if (s.peakCurrentAt9V >= 2.55) {
                const name = 'iPhone Plus / Pro / Pro Max';
                if (this._setDetection(s, name, 'high')) {
                    this._saveAutoDetectedProfile(normPort, name, 'PD');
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
                    if (this._setDetection(s, name, 'medium')) {
                        this._saveAutoDetectedProfile(normPort, name, 'PD');
                    }
                }
            } else if (voltage < 6.0 && s.peakPower < 5.0 && elapsedMs > 10000) {
                this._setDetection(s, 'AirPods / Apple Watch', 'medium');
            }
        } else {
            // Giao thức 5V / DCP / Apple 2.4A / null / không rõ
            if (voltage < 6.0 && s.peakPower < 5.0 && elapsedMs > 10000) {
                this._setDetection(s, 'AirPods / Apple Watch', 'medium');
            } else if (voltage < 6.0 && s.peakPower >= 5.0 && elapsedMs > 10000) {
                this._setDetection(s, `Thiết bị USB 5V (${roundedPeak}W)`, 'low');
            }
        }

        // 4. Lưu thông số gần nhất và xuất state
        const metrics = {
            voltage,
            current,
            power,
            protocol: protocol || 'None',
        };
        this.lastMetrics[normPort] = metrics;

        const payload = this._buildActivePayload(normPort, s, metrics);
        this._publishState(normPort, payload, false);
    }

    _publishState(portId, payload, force = false) {
        const prev = this.lastPublished[portId];
        const nowMs = this._now();
        const prevAt = this.lastPublishedAt[portId] || 0;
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
            this.client.publish(topic, JSON.stringify(payload), { qos: 1, retain: true });
            this.lastPublished[portId] = payload;
            this.lastPublishedAt[portId] = nowMs;
        }
    }
}

module.exports = CuktechMqttTracker;

// Chế độ chạy độc lập (sidecar) cạnh `cuktech-ble-server` trên serverubuntu
if (require.main === module) {
    // Tải file .env đơn giản nếu tồn tại (không cần thêm dependency dotenv)
    const envPath = path.join(__dirname, '.env');
    if (fs.existsSync(envPath)) {
        const lines = fs.readFileSync(envPath, 'utf8').split(/\r?\n/);
        for (const rawLine of lines) {
            const line = rawLine.trim();
            if (!line || line.startsWith('#')) continue;
            const eq = line.indexOf('=');
            if (eq <= 0) continue;
            const k = line.slice(0, eq).trim();
            let v = line.slice(eq + 1).trim();
            if ((v.startsWith('"') && v.endsWith('"')) || (v.startsWith("'") && v.endsWith("'"))) {
                v = v.slice(1, -1);
            }
            if (!(k in process.env)) process.env[k] = v;
        }
    }

    const tracker = new CuktechMqttTracker({
        url: process.env.MQTT_URL || 'mqtt://127.0.0.1:1883',
        username: process.env.MQTT_USER || undefined,
        password: process.env.MQTT_PASS || undefined,
        baseTopic: process.env.BASE_TOPIC || 'cuktech/charger',
        profileFile: process.env.PROFILE_FILE || DEFAULT_PROFILE_FILE,
        subscribeBleTopics: true,
    });

    const shutdown = (sig) => {
        console.log(`[Classifier] Received ${sig}, flushing profiles and exiting...`);
        tracker.close();
        process.exit(0);
    };
    process.on('SIGINT', () => shutdown('SIGINT'));
    process.on('SIGTERM', () => shutdown('SIGTERM'));
}
