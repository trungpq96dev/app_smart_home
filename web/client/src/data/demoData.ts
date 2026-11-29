import { SH } from '../theme/colors.js';
import {
  STAT_KINDS,
  STAT_RANGES,
  type CameraFeed,
  type QuickItem,
  type RoomUi,
  type StatKindId,
  type StatRangeId,
  type StatSeries,
} from './models.js';
import type {
  ServerContainer,
  ServerDay,
  ServerInfo,
  ServerMetric,
  ServerPower,
  ServerState,
  ServerTemp,
} from './server.js';

/**
 * TOAN BO SO LIEU MAU CUA APP NAM TRONG FILE NAY (port 1:1 tu DemoData.kt).
 */

function createSeededRng(seed: number) {
  let s = seed | 0;
  return {
    nextFloat(): number {
      s = (Math.imul(1664525, s) + 1013904223) | 0;
      return ((s >>> 0) % 1000000) / 1000000;
    },
    nextInt(bound: number): number {
      return Math.floor(this.nextFloat() * bound);
    },
  };
}

function fmt1(v: number): string {
  const r = Math.round(v * 10) / 10;
  return r === Math.floor(r) ? String(Math.trunc(r)) : String(r);
}

function vnd(v: number): string {
  const n = Math.round(Math.abs(v) / 1000) * 1000;
  const s = String(n).split('').reverse().join('').match(/.{1,3}/g)?.join('.').split('').reverse().join('') || '0';
  return `${s} đ`;
}

export const DemoData = {
  IS_DEMO: true,
  indoorTemp: '26.5',
  humidity: '68',
  powerNow: '1.25',
  safetyLabel: 'An toàn',
  systemStatus: 'Hệ thống hoạt động bình thường',

  rooms(): RoomUi[] {
    return [
      {
        id: 'living',
        name: 'Phòng khách',
        icon: 'weekend',
        accent: SH.Amber,
        lightOn: true,
        fanOn: false,
        acOn: true,
        acTemp: 25,
        mode: 'HOME',
        scheduleOn: true,
        scheduleLabel: 'Tắt đèn lúc',
        scheduleTime: '23:30',
        lightBrightness: 100,
        fanSpeed: 1,
        tvOn: false,
        curtainOpen: 100,
        hoodSpeed: 1,
        stoveOn: false,
        stoveLevel: 5,
        gasAlert: false,
        gasPpm: 18,
        hallView: 'DAU_HE',
        hallFrontLightOn: true,
        hallFrontBrightness: 100,
        hallSurroundingLightOn: true,
        hallSurroundingBrightness: 80,
        hallDoorLocked: true,
        hallCameraOn: true,
        hallIrMode: false,
        hallMotionAuto: true,
        hallMotionDetected: false,
      },
      {
        id: 'bed1',
        name: 'Phòng ngủ 1',
        icon: 'bed',
        accent: SH.Purple,
        lightOn: true,
        fanOn: false,
        acOn: true,
        acTemp: 25,
        mode: 'HOME',
        scheduleOn: true,
        scheduleLabel: 'Tắt đèn lúc',
        scheduleTime: '23:00',
        lightBrightness: 100,
        fanSpeed: 1,
        tvOn: false,
        curtainOpen: 100,
        hoodSpeed: 1,
        stoveOn: false,
        stoveLevel: 5,
        gasAlert: false,
        gasPpm: 18,
        hallView: 'DAU_HE',
        hallFrontLightOn: true,
        hallFrontBrightness: 100,
        hallSurroundingLightOn: true,
        hallSurroundingBrightness: 80,
        hallDoorLocked: true,
        hallCameraOn: true,
        hallIrMode: false,
        hallMotionAuto: true,
        hallMotionDetected: false,
      },
      {
        id: 'bed2',
        name: 'Phòng ngủ 2',
        icon: 'bed',
        accent: SH.Blue,
        lightOn: false,
        fanOn: true,
        acOn: false,
        acTemp: 27,
        mode: 'AWAY',
        scheduleOn: false,
        scheduleLabel: 'Tắt đèn lúc',
        scheduleTime: '22:30',
        lightBrightness: 100,
        fanSpeed: 1,
        tvOn: false,
        curtainOpen: 100,
        hoodSpeed: 1,
        stoveOn: false,
        stoveLevel: 5,
        gasAlert: false,
        gasPpm: 18,
        hallView: 'DAU_HE',
        hallFrontLightOn: true,
        hallFrontBrightness: 100,
        hallSurroundingLightOn: true,
        hallSurroundingBrightness: 80,
        hallDoorLocked: true,
        hallCameraOn: true,
        hallIrMode: false,
        hallMotionAuto: true,
        hallMotionDetected: false,
      },
      {
        id: 'bed3',
        name: 'Phòng ngủ 3',
        icon: 'bed',
        accent: SH.Teal,
        lightOn: false,
        fanOn: false,
        acOn: false,
        acTemp: 26,
        mode: 'AWAY',
        scheduleOn: false,
        scheduleLabel: 'Tắt đèn lúc',
        scheduleTime: '22:00',
        lightBrightness: 100,
        fanSpeed: 1,
        tvOn: false,
        curtainOpen: 100,
        hoodSpeed: 1,
        stoveOn: false,
        stoveLevel: 5,
        gasAlert: false,
        gasPpm: 18,
        hallView: 'DAU_HE',
        hallFrontLightOn: true,
        hallFrontBrightness: 100,
        hallSurroundingLightOn: true,
        hallSurroundingBrightness: 80,
        hallDoorLocked: true,
        hallCameraOn: true,
        hallIrMode: false,
        hallMotionAuto: true,
        hallMotionDetected: false,
      },
      {
        id: 'kitchen',
        name: 'Nhà bếp',
        icon: 'kitchen',
        accent: SH.Green,
        lightOn: true,
        fanOn: false,
        acOn: false,
        acTemp: 28,
        mode: 'SLEEP',
        scheduleOn: true,
        scheduleLabel: 'Tự tắt hút mùi sau 15 phút',
        scheduleTime: 'Hẹn giờ thông minh',
        lightBrightness: 100,
        fanSpeed: 1,
        tvOn: false,
        curtainOpen: 100,
        hoodSpeed: 1,
        stoveOn: false,
        stoveLevel: 5,
        gasAlert: false,
        gasPpm: 18,
        hallView: 'DAU_HE',
        hallFrontLightOn: true,
        hallFrontBrightness: 100,
        hallSurroundingLightOn: true,
        hallSurroundingBrightness: 80,
        hallDoorLocked: true,
        hallCameraOn: true,
        hallIrMode: false,
        hallMotionAuto: true,
        hallMotionDetected: false,
      },
      {
        id: 'hall',
        name: 'Hành lang',
        icon: 'stairs',
        accent: SH.Cyan,
        lightOn: true,
        fanOn: false,
        acOn: false,
        acTemp: 26,
        mode: 'HOME',
        scheduleOn: true,
        scheduleLabel: 'Tự bật đèn phía trước & xung quanh',
        scheduleTime: '18:00 - 05:30',
        lightBrightness: 100,
        fanSpeed: 1,
        tvOn: false,
        curtainOpen: 100,
        hoodSpeed: 1,
        stoveOn: false,
        stoveLevel: 5,
        gasAlert: false,
        gasPpm: 18,
        hallView: 'DAU_HE',
        hallFrontLightOn: true,
        hallFrontBrightness: 100,
        hallSurroundingLightOn: true,
        hallSurroundingBrightness: 80,
        hallDoorLocked: true,
        hallCameraOn: true,
        hallIrMode: false,
        hallMotionAuto: true,
        hallMotionDetected: false,
      },
    ];
  },

  quickItems(): QuickItem[] {
    return [
      { id: 'light', label: 'Đèn', icon: 'lightbulb', color: SH.Amber, on: true },
      { id: 'fan', label: 'Quạt', icon: 'air', color: SH.Blue, on: true },
      { id: 'ac', label: 'Điều hòa', icon: 'ac', color: SH.Purple, on: false },
      { id: 'curtain', label: 'Rèm', icon: 'blinds', color: SH.Teal, on: false },
    ];
  },

  cameras(): CameraFeed[] {
    return [
      { id: 'front', name: 'Cửa chính', icon: 'door', accent: SH.Blue, luong: null },
      { id: 'yard', name: 'Sân vườn', icon: 'grass', accent: SH.Green, luong: null },
      { id: 'kitchen', name: 'Nhà bếp', icon: 'kitchen', accent: SH.Amber, luong: null },
      { id: 'hall', name: 'Hành lang', icon: 'stairs', accent: SH.Purple, luong: null },
    ];
  },

  series(kindId: StatKindId, rangeId: StatRangeId): StatSeries {
    const kindIdx = STAT_KINDS.findIndex((k) => k.id === kindId);
    const rangeIdx = STAT_RANGES.findIndex((r) => r.id === rangeId);
    const kind = STAT_KINDS[Math.max(0, kindIdx)];
    const range = STAT_RANGES[Math.max(0, rangeIdx)];
    const n = range.days;
    const rnd = createSeededRng(kindIdx * 100 + rangeIdx + 17);

    let base = 6.2;
    let spread = 3.4;
    if (kindId === 'TEMP') { base = 27.5; spread = 3.0; }
    else if (kindId === 'HUMID') { base = 66; spread = 12; }
    else if (kindId === 'WATER') { base = 0.9; spread = 0.5; }
    else if (kindId === 'GAS') { base = 72; spread = 10; }

    const bars = Array.from({ length: n }, () => base + (rnd.nextFloat() - 0.45) * spread);
    const labels =
      n <= 7
        ? ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'].slice(0, n)
        : Array.from({ length: n }, (_, i) => (i % Math.trunc(n / 7) === 0 ? String(i + 1) : ''));

    const sum = bars.reduce((a, b) => a + b, 0);
    const avg = sum / n;
    const delta = rnd.nextInt(26) - 14;
    const minVal = Math.min(...bars);
    const maxVal = Math.max(...bars);
    const lastVal = bars[bars.length - 1];

    switch (kindId) {
      case 'POWER':
        return {
          kind,
          total: fmt1(sum),
          unit: kind.unit,
          deltaPercent: delta,
          bars,
          labels,
          gaugeLabel: 'Công suất hiện tại',
          gaugeValue: '1.25 kW',
          gaugeFraction: 0.42,
          costLabel: 'Chi phí ước tính',
          costValue: vnd(sum * 2600),
          statusLabel: 'Bình thường',
          statusOk: true,
        };
      case 'TEMP':
        return {
          kind,
          total: fmt1(avg),
          unit: kind.unit,
          deltaPercent: delta,
          bars,
          labels,
          gaugeLabel: 'Nhiệt độ hiện tại',
          gaugeValue: '26.5 °C',
          gaugeFraction: 0.55,
          costLabel: 'Cao nhất trong kỳ',
          costValue: `${fmt1(maxVal)} °C`,
          statusLabel: 'Trong ngưỡng',
          statusOk: true,
        };
      case 'HUMID':
        return {
          kind,
          total: fmt1(avg),
          unit: kind.unit,
          deltaPercent: delta,
          bars,
          labels,
          gaugeLabel: 'Độ ẩm hiện tại',
          gaugeValue: '68 %',
          gaugeFraction: 0.68,
          costLabel: 'Thấp nhất trong kỳ',
          costValue: `${fmt1(minVal)} %`,
          statusLabel: 'Trong ngưỡng',
          statusOk: true,
        };
      case 'WATER':
        return {
          kind,
          total: fmt1(sum),
          unit: kind.unit,
          deltaPercent: delta,
          bars,
          labels,
          gaugeLabel: 'Mức bồn trên',
          gaugeValue: '72 %',
          gaugeFraction: 0.72,
          costLabel: 'Chi phí ước tính',
          costValue: vnd(sum * 11000),
          statusLabel: 'Bơm nghỉ',
          statusOk: true,
        };
      case 'GAS':
        return {
          kind,
          total: fmt1(lastVal),
          unit: kind.unit,
          deltaPercent: delta,
          bars,
          labels,
          gaugeLabel: 'Bình gas còn lại',
          gaugeValue: `${fmt1(lastVal)} %`,
          gaugeFraction: lastVal / 100,
          costLabel: 'Dự kiến hết sau',
          costValue: '18 ngày',
          statusLabel: 'Không rò rỉ',
          statusOk: true,
        };
    }
  },

  serverInfo(): ServerInfo {
    return {
      hostname: 'serverubuntu',
      os: 'Ubuntu 24.04 LTS',
      kernel: '6.8.0-generic',
      cpuModel: 'Intel Core i5',
      cpuCores: 4,
      ramTotalGb: 16,
      diskTotalGb: 256,
      uptimeDays: 3,
      uptimeHours: 7,
    };
  },

  serverMetric(): ServerMetric {
    return {
      cpuPercent: 18,
      ramUsedGb: 5.4,
      ramPercent: 34,
      diskUsedGb: 96,
      diskPercent: 38,
      cpuTempC: 46,
      load1: 0.35,
      load5: 0.42,
      load15: 0.38,
      netRxMbps: 1.8,
      netTxMbps: 0.6,
    };
  },

  serverContainers(): ServerContainer[] {
    return [
      {
        name: 'mosquitto',
        image: 'eclipse-mosquitto:2',
        state: 'running',
        status: 'Up 3 days',
        icon: 'hub',
        cpuPercent: 0.4,
        memMb: 14.2,
        memLimitMb: null,
        memPercent: null,
        protected: true,
        controllable: false,
      },
      {
        name: 'server-collector',
        image: 'server-collector:1.1',
        state: 'running',
        status: 'Up 3 days',
        icon: 'dns',
        cpuPercent: 1.2,
        memMb: 36.5,
        memLimitMb: 128,
        memPercent: 28.5,
        protected: true,
        controllable: false,
      },
      {
        name: 'smarthome-web',
        image: 'smarthome-web:0.9.4',
        state: 'running',
        status: 'Up 3 days',
        icon: 'dns',
        cpuPercent: 1.8,
        memMb: 92.4,
        memLimitMb: null,
        memPercent: null,
        protected: true,
        controllable: false,
      },
      {
        name: 'camera-recorder',
        image: 'smarthome-camera-recorder:1.0',
        state: 'running',
        status: 'Up 2 days',
        icon: 'videocam',
        cpuPercent: 42.6,
        memMb: 418.0,
        memLimitMb: 1024,
        memPercent: 40.8,
        protected: false,
        controllable: true,
      },
      {
        name: 'go2rtc',
        image: 'alexxit/go2rtc',
        state: 'running',
        status: 'Up 3 days',
        icon: 'videocam',
        cpuPercent: 4.5,
        memMb: 68.3,
        memLimitMb: null,
        memPercent: null,
        protected: false,
        controllable: false,
      },
      {
        name: 'wifi-collector',
        image: 'wifi-collector:1.0',
        state: 'running',
        status: 'Up 2 days',
        icon: 'router',
        cpuPercent: 0.6,
        memMb: 28.4,
        memLimitMb: 96,
        memPercent: 29.6,
        protected: false,
        controllable: true,
      },
      {
        name: 'dien-evn',
        image: 'dien-evn:1.0',
        state: 'running',
        status: 'Up 3 days',
        icon: 'bolt',
        cpuPercent: 0.2,
        memMb: 22.1,
        memLimitMb: null,
        memPercent: null,
        protected: false,
        controllable: true,
      },
    ];
  },

  serverTemps(): ServerTemp[] {
    return [
      { label: 'acpitz temp1', tempC: 40 },
      { label: 'acpitz temp3', tempC: 36 },
      { label: 'acpitz temp4', tempC: 43 },
      { label: 'acpitz temp5', tempC: 24 },
      { label: 'Package id 0', tempC: 45 },
      { label: 'Core 0', tempC: 43 },
      { label: 'Core 1', tempC: 39 },
    ];
  },

  serverPower(): ServerPower {
    return {
      batVoltageV: 12.13,
      batCurrentA: 0,
      batPowerW: 0,
      batStatus: 'Full',
      cpuPackageW: 4.2,
      cpuCoreW: 2.1,
      cpuUncoreW: 0,
    };
  },

  serverDays(): ServerDay[] {
    return [
      { date: '2026-11-19', wh: 41.43, tempMin: 37, tempMax: 48 },
      { date: '2026-11-18', wh: 47.55, tempMin: 37, tempMax: 60 },
      { date: '2026-11-17', wh: 38.06, tempMin: 43, tempMax: 57 },
      { date: '2026-11-06', wh: 36.41, tempMin: 45, tempMax: 60 },
      { date: '2026-11-05', wh: 72.83, tempMin: 42, tempMax: 62 },
      { date: '2026-11-04', wh: 18.19, tempMin: 44, tempMax: 60 },
    ];
  },

  initialServerState(): ServerState {
    return {
      info: this.serverInfo(),
      metric: this.serverMetric(),
      containers: this.serverContainers(),
      temps: this.serverTemps(),
      tempMinToday: 37,
      tempMaxToday: 47,
      power: this.serverPower(),
      days: this.serverDays(),
      capNhat: null,
      isRealData: false,
    };
  },
};

