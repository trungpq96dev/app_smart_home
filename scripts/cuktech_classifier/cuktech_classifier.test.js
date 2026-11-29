'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { EventEmitter } = require('node:events');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');

const CuktechMqttTracker = require('./cuktech_classifier');

class FakeMqttClient extends EventEmitter {
    constructor() {
        super();
        this.subscriptions = [];
        this.published = [];
        this.ended = false;
    }

    subscribe(topics) {
        this.subscriptions.push(...(Array.isArray(topics) ? topics : [topics]));
    }

    publish(topic, payload, opts) {
        this.published.push({
            topic,
            payload: JSON.parse(payload),
            opts,
        });
    }

    end() {
        this.ended = true;
    }

    lastOn(topic) {
        for (let i = this.published.length - 1; i >= 0; i--) {
            if (this.published[i].topic === topic) return this.published[i];
        }
        return null;
    }
}

function makeHarness(extraOpts = {}) {
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'cuktech-cls-'));
    const profileFile = path.join(tmpDir, 'port_profiles.json');
    const client = new FakeMqttClient();
    let clock = 1_700_000_000_000;

    const tracker = new CuktechMqttTracker({
        client,
        profileFile,
        saveDebounceMs: 50,
        heartbeatIntervalMs: 60_000,
        now: () => clock,
        ...extraOpts,
    });
    client.emit('connect');

    return {
        tracker,
        client,
        profileFile,
        advance(ms) {
            clock += ms;
        },
        cleanup() {
            tracker.close();
            fs.rmSync(tmpDir, { recursive: true, force: true });
        },
    };
}

test('nhận diện các giao thức Android (Xiaomi, UFCS, PPS, QC) và an toàn với protocol null', () => {
    const h = makeHarness();
    try {
        // protocol: null không được crash
        h.tracker.processPortData('C1', { voltage: 5.0, current: 0.4, power: 2.0, protocol: null });
        h.advance(12_000);
        h.tracker.processPortData('C1', { voltage: 5.0, current: 0.4, power: 2.0, protocol: null });
        assert.equal(h.client.lastOn('cuktech/charger/c1/state').payload.device, 'AirPods / Apple Watch');

        // UFCS
        h.tracker.processPortData('C2', { voltage: 10.0, current: 4.4, power: 44.0, protocol: 'UFCS' });
        assert.equal(h.client.lastOn('cuktech/charger/c2/state').payload.device, 'Android UFCS (44W)');
        assert.equal(h.client.lastOn('cuktech/charger/c2/state').payload.confidence, 'protocol_exact');

        // QC3.0
        h.tracker.processPortData('A', { voltage: 9.0, current: 2.0, power: 18.0, protocol: 'QC3.0' });
        assert.equal(h.client.lastOn('cuktech/charger/a/state').payload.device, 'Android Quick Charge (18W)');

        // PPS >= 38W -> Samsung Ultra / Android 45W
        h.tracker.processPortData('C3', { voltage: 9.2, current: 4.5, power: 41.4, protocol: 'PPS' });
        assert.equal(h.client.lastOn('cuktech/charger/c3/state').payload.device, 'Samsung Ultra / Android 45W');

        // Xiaomi Turbo
        h.tracker.processPortData('C3', { voltage: 0, current: 0, power: 0, protocol: 'idle' });
        h.tracker.processPortData('C3', { voltage: 18.0, current: 5.0, power: 90.0, protocol: 'Xiaomi Turbo' });
        assert.equal(h.client.lastOn('cuktech/charger/c3/state').payload.device, 'Xiaomi Turbo (90W)');
    } finally {
        h.cleanup();
    }
});

test('Apple PD: giữ nhãn đỉnh phiên sạc (peak-hold) khi dòng giảm ở giai đoạn >80% pin', () => {
    const h = makeHarness();
    try {
        // C1: 15V rồi hạ về 9V -> iPhone 16/17 Pro / Pro Max
        h.tracker.processPortData('C1', { voltage: 15.0, current: 2.2, power: 33.0, protocol: 'PD' });
        assert.equal(
            h.client.lastOn('cuktech/charger/c1/state').payload.device,
            'iPad Pro/Air (hoặc iPhone 16 Pro)'
        );

        h.advance(30_000);
        h.tracker.processPortData('C1', { voltage: 9.0, current: 2.8, power: 25.2, protocol: 'PD' });
        assert.equal(
            h.client.lastOn('cuktech/charger/c1/state').payload.device,
            'iPhone 16/17 Pro / Pro Max'
        );

        // Pin > 80%: công suất giảm xuống 8W -> vẫn khóa nhãn iPhone 16/17 Pro / Pro Max và đổi stage
        h.advance(60_000);
        h.tracker.processPortData('C1', { voltage: 9.0, current: 0.9, power: 8.1, protocol: 'PD' });
        const st = h.client.lastOn('cuktech/charger/c1/state').payload;
        assert.equal(st.device, 'iPhone 16/17 Pro / Pro Max');
        assert.equal(st.stage, 'Sạc duy trì (>80%)');
        assert.equal(st.peakPower, 33);
    } finally {
        h.cleanup();
    }
});

test('set_profile cập nhật ngay topic state kể cả khi công suất không đổi hoặc cổng đang trống', () => {
    const h = makeHarness();
    try {
        // 1. Khi cổng C1 đang trống -> đặt alias vẫn publish ngay state kèm customAlias
        h.client.emit(
            'message',
            'cuktech/charger/c1/set_profile',
            Buffer.from(JSON.stringify({ alias: 'iPhone 16 Plus của tôi' }))
        );
        const idleAfterAlias = h.client.lastOn('cuktech/charger/c1/state');
        assert.ok(idleAfterAlias);
        assert.equal(idleAfterAlias.payload.connected, false);
        assert.equal(idleAfterAlias.payload.customAlias, 'iPhone 16 Plus của tôi');
        assert.equal(idleAfterAlias.opts.retain, true);

        // 2. Cắm sạc -> ưu tiên hiển thị customAlias nhưng vẫn giữ autoDetected
        h.tracker.processPortData('C1', { voltage: 9.02, current: 2.93, power: 26.45, protocol: 'PD' });
        const charging = h.client.lastOn('cuktech/charger/c1/state').payload;
        assert.equal(charging.device, 'iPhone 16 Plus của tôi');
        assert.equal(charging.autoDetected, 'iPhone Plus / Pro / Pro Max');
        assert.equal(charging.confidence, 'custom_alias');
        assert.equal(charging.customAlias, 'iPhone 16 Plus của tôi');

        // 3. Xóa alias khi đang sạc -> lập tức publish lại tên autoDetected mà không đợi gói BLE mới
        const countBeforeClear = h.client.published.length;
        h.client.emit(
            'message',
            'cuktech/charger/c1/set_profile',
            Buffer.from(JSON.stringify({ clearAlias: true }))
        );
        assert.equal(h.client.published.length, countBeforeClear + 1);
        const afterClear = h.client.lastOn('cuktech/charger/c1/state').payload;
        assert.equal(afterClear.device, 'iPhone Plus / Pro / Pro Max');
        assert.equal(afterClear.confidence, 'high');
        assert.equal(afterClear.customAlias, null);
    } finally {
        h.cleanup();
    }
});

test('tránh ghi đè disk liên tục trên mỗi gói BLE khi thiết bị không thay đổi', async () => {
    const h = makeHarness({ saveDebounceMs: 25 });
    let writeCount = 0;
    const origWrite = h.tracker._writeProfilesAtomicSync.bind(h.tracker);
    h.tracker._writeProfilesAtomicSync = () => {
        writeCount += 1;
        origWrite();
    };

    try {
        // Gửi 10 gói liên tiếp cùng MacBook Pro
        for (let i = 0; i < 10; i++) {
            h.advance(2_000);
            h.tracker.processPortData('C1', {
                voltage: 20.1,
                current: 4.0 + i * 0.01,
                power: 80.4 + i * 0.2,
                protocol: 'PD',
            });
        }

        await new Promise((r) => setTimeout(r, 60));
        assert.equal(writeCount, 1, 'Chỉ nên ghi đĩa đúng 1 lần khi nhãn thiết bị không đổi');

        // Gửi thêm gói nữa với công suất giảm nhẹ -> không ghi thêm lần nào
        h.tracker.processPortData('C1', { voltage: 20.0, current: 3.5, power: 70.0, protocol: 'PD' });
        await new Promise((r) => setTimeout(r, 60));
        assert.equal(writeCount, 1);

        // Kiểm tra dữ liệu đã lưu xuống file JSON hợp lệ
        const saved = JSON.parse(fs.readFileSync(h.profileFile, 'utf8'));
        assert.equal(saved.C1.lastConfirmedDevice, 'MacBook Pro');
        assert.equal(saved.C1.protocolFamily, 'PD');
    } finally {
        h.cleanup();
    }
});

test('chế độ standalone subscribe cuktech/charger/port/+ từ cuktech-ble-server và giữ phiên khi active=true dù power < 0.3W', () => {
    const h = makeHarness({ subscribeBleTopics: true });
    try {
        assert.ok(h.client.subscriptions.includes('cuktech/charger/port/+'));
        assert.ok(h.client.subscriptions.includes('cuktech/charger/status'));
        assert.ok(h.client.subscriptions.includes('cuktech/charger/+/set_profile'));

        // Gói thật từ cuktech-ble-server: C1 đang sạc 46.2W PD 20.1V
        h.client.emit(
            'message',
            'cuktech/charger/port/c1',
            JSON.stringify({
                voltage: 20.1,
                current: 2.3,
                power: 46.2,
                active: true,
                protocol: 'PD',
                enabled: true,
            })
        );
        let st = h.client.lastOn('cuktech/charger/c1/state').payload;
        assert.equal(st.connected, true);
        assert.equal(st.device, 'MacBook Air');

        // Gần đầy pin: power tụt xuống 0.2W nhưng active vẫn true -> giữ phiên, báo Sạc nhỏ giọt
        h.advance(30_000);
        h.client.emit(
            'message',
            'cuktech/charger/port/c1',
            JSON.stringify({
                voltage: 20.0,
                current: 0.01,
                power: 0.2,
                active: true,
                protocol: 'PD',
                enabled: true,
            })
        );
        st = h.client.lastOn('cuktech/charger/c1/state').payload;
        assert.equal(st.connected, true);
        assert.equal(st.device, 'MacBook Air');
        assert.equal(st.stage, 'Sạc nhỏ giọt (Đầy pin)');

        // Rút cáp thật: active=false, protocol="idle"
        h.client.emit(
            'message',
            'cuktech/charger/port/c1',
            JSON.stringify({
                voltage: 0,
                current: 0,
                power: 0,
                active: false,
                protocol: 'idle',
            })
        );
        st = h.client.lastOn('cuktech/charger/c1/state').payload;
        assert.equal(st.connected, false);
        assert.equal(st.device, 'Trống');
    } finally {
        h.cleanup();
    }
});
