#!/usr/bin/env python3
"""Doc thong tin WiFi THAT tu router TP-Link TL-WR840N -> publish MQTT.

Giao thuc: cgi firmware v6 (POST /cgi?<flags> + cookie Basic).

Hop dong topic MQTT (QoS 1, retained tru cmd/result):
  - wifi/info       JSON thong tin mang + phan cung/firmware/WLAN/DHCP that
  - wifi/devices    JSON danh sach thiet bi DHCP (co OUI brand, type, trusted, is_new)
  - wifi/security   JSON thiet bi la that, nhat ky ket noi that, tuy chon giam sat
  - wifi/stats      JSON thong ke thiet bi online & luu luong WAN (neu router cap)
  - wifi/usage      JSON mang 24 so (luu luong MB/gio neu router cap, rong neu khong)
  - wifi/trangthai  "ok" | "loi"
  - wifi/capnhat    YYYY-MM-DD HH:MM:SS
  - wifi/cmd (sub)  "reboot" hoac JSON {"action": "scan"|"reboot"|"allow_mac"|
                    "dismiss_unknown"|"toggle_trusted"|"toggle_security"|"clear_logs", ...}
  - wifi/cmd/result ket qua lenh

NGUYEN TAC KHONG BIA SO:
  - Nhung gi router khong cung cap (RSSI cua chinh router, CPU/RAM router,
    bang tan 5GHz tren TL-WR840N, hoac byte counter neu firmware khong tra)
    deu publish null / rong, TUYET DOI khong dat so gia.
"""

from __future__ import annotations

import base64
import json
import logging
import os
import sys
import threading
import time
import urllib.error
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any

try:
    import paho.mqtt.client as mqtt
except ImportError:
    mqtt = None

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
    datefmt="%Y-%m-%d %H:%M:%S",
)
logger = logging.getLogger("wifi")

ROUTER_IP = os.getenv("ROUTER_IP", "192.168.0.1")
ROUTER_USER = os.getenv("ROUTER_USER", "admin")
ROUTER_PASS = os.getenv("ROUTER_PASS", "admin")

MQTT_BROKER = os.getenv("MQTT_BROKER", "127.0.0.1")
MQTT_PORT = int(os.getenv("MQTT_PORT", "1883"))
MQTT_USER = os.getenv("MQTT_USER", "")
MQTT_PASS = os.getenv("MQTT_PASS", "")
MQTT_CLIENT_ID = os.getenv("MQTT_CLIENT_ID", "smarthome-wifi-collector")

POLL_INTERVAL = max(5, int(os.getenv("POLL_INTERVAL", "15")))
STATE_FILE_ENV = os.getenv("WIFI_STATE_FILE", "/data/wifi_state.json")
GIO_VN = timezone(timedelta(hours=7))
CHO_HTTP = 8

# ------------------------------------------------------------ OUI & phan loai

# Bang OUI (3 byte dau MAC, viet hoa khong dau ':') cho cac hang pho bien.
# Khong co trong bang -> tra "" (khong doan bua).
OUI_BRANDS: dict[str, str] = {
    # Apple
    "001CB3": "Apple", "002312": "Apple", "0025BC": "Apple", "040CCE": "Apple",
    "18AF61": "Apple", "28CFE9": "Apple", "3C00F8": "Apple", "3C15C2": "Apple",
    "40331A": "Apple", "54E43A": "Apple", "60F81D": "Apple", "705681": "Apple",
    "843835": "Apple", "90840D": "Apple", "A45E60": "Apple", "ACBC32": "Apple",
    "B8E856": "Apple", "C82A14": "Apple", "D8BB2C": "Apple", "DC2B2A": "Apple",
    "F01898": "Apple", "F45C89": "Apple",
    # Samsung
    "001632": "Samsung", "002119": "Samsung", "08D42B": "Samsung", "14F42A": "Samsung",
    "244B81": "Samsung", "3423BA": "Samsung", "5001BB": "Samsung", "5C0A5B": "Samsung",
    "78471D": "Samsung", "8425DB": "Samsung", "88366C": "Samsung", "94350A": "Samsung",
    "A0821F": "Samsung", "B4EF39": "Samsung", "BC1485": "Samsung", "CC07AB": "Samsung",
    "D022BE": "Samsung", "E458E7": "Samsung", "F025B7": "Samsung", "FC1910": "Samsung",
    # Xiaomi
    "04CF8C": "Xiaomi", "14F65A": "Xiaomi", "286C07": "Xiaomi", "34CE00": "Xiaomi",
    "508F4C": "Xiaomi", "5448E6": "Xiaomi", "64B473": "Xiaomi", "742344": "Xiaomi",
    "7811DC": "Xiaomi", "8CBEBE": "Xiaomi", "98FAE3": "Xiaomi", "A4C138": "Tuya/Xiaomi",
    "B0E235": "Xiaomi", "C40BCB": "Xiaomi", "D4970B": "Xiaomi", "F0B429": "Xiaomi",
    "F8A45F": "Xiaomi",
    # Espressif (ESP8266 / ESP32)
    "18FE34": "Espressif", "240AC4": "Espressif", "2462AB": "Espressif",
    "30AEA4": "Espressif", "3C71BF": "Espressif", "40F520": "Espressif",
    "483FDA": "Espressif", "5CCF7F": "Espressif", "600194": "Espressif",
    "7C9EBD": "Espressif", "840D8E": "Espressif", "84CCA8": "Espressif",
    "A020A6": "Espressif", "A4CF12": "Espressif", "AC67B2": "Espressif",
    "B4E62D": "Espressif", "BCFF4D": "Espressif", "C82B96": "Espressif",
    "CC50E3": "Espressif", "DC4F22": "Espressif", "ECFAB4": "Espressif",
    "F4CFA2": "Espressif",
    # Tuya / Smart Life / CozyLife / IoT
    "10D561": "Tuya", "1869D8": "Tuya", "508A06": "Tuya", "68572D": "Tuya",
    "708976": "Tuya", "847AB6": "Tuya", "D81F12": "Tuya", "0050C2": "CozyLife/IoT",
    # TP-Link
    "14CC20": "TP-Link", "18D6C7": "TP-Link", "30B5C2": "TP-Link", "50C7BF": "TP-Link",
    "60E327": "TP-Link", "74DA38": "TP-Link", "98DAC4": "TP-Link", "B04E26": "TP-Link",
    "C025E9": "TP-Link", "D807B6": "TP-Link", "EC086B": "TP-Link", "F4F26D": "TP-Link",
    # Intel / Dell / Asus / Realtek / Lenovo / HP
    "001500": "Intel", "001B21": "Intel", "3C970E": "Intel", "4851B7": "Intel",
    "5C879C": "Intel", "7C7A91": "Intel", "8086F2": "Intel", "94659C": "Intel",
    "A434D9": "Intel", "B46BFC": "Intel", "D43B04": "Intel", "F48C50": "Intel",
    "001422": "Dell", "001A2B": "Dell", "18A99B": "Dell", "B82A72": "Dell",
    "F8B156": "Dell", "049226": "Asus", "2C56DC": "Asus", "50465D": "Asus",
    "00E04C": "Realtek", "525400": "QEMU/KVM", "B827EB": "Raspberry Pi",
    "DCA632": "Raspberry Pi", "E45F01": "Raspberry Pi", "28CDC1": "Raspberry Pi",
    # LG / Sony / Google / OPPO / Huawei
    "001C62": "LG", "10683F": "LG", "64BC0C": "LG", "A823FE": "LG",
    "0013A9": "Sony", "30F9ED": "Sony", "F0BF97": "Sony",
    "3C5AB4": "Google", "546009": "Google", "F4F5D8": "Google",
    "00259E": "Huawei", "4846FB": "Huawei", "80B686": "Huawei",
    "1C77F6": "OPPO", "A43BFA": "OPPO", "E8BBA8": "OPPO",
}


def norm_mac(mac: str) -> str:
    """Chuan hoa MAC ve dang AA:BB:CC:DD:EE:FF."""
    hex_only = "".join(c for c in mac.upper() if c in "0123456789ABCDEF")
    if len(hex_only) == 12:
        return ":".join(hex_only[i:i + 2] for i in range(0, 12, 2))
    return mac.strip().upper()


def tra_hang_mac(mac: str) -> str:
    """Tra ten hang tu OUI MAC. Neu la MAC ngau nhien (bit LAA=1) thi ghi ro."""
    hex_only = "".join(c for c in mac.upper() if c in "0123456789ABCDEF")
    if len(hex_only) < 6:
        return ""
    prefix = hex_only[:6]
    if prefix in OUI_BRANDS:
        return OUI_BRANDS[prefix]
    try:
        first_byte = int(hex_only[:2], 16)
        # Bit 1 (0x02) = Locally Administered Address (MAC ngau nhien tren iOS/Android)
        if (first_byte & 0x02) != 0:
            return "MAC ngẫu nhiên"
    except ValueError:
        pass
    return ""


def doan_loai_thiet_bi(name: str, brand: str) -> str:
    """Suy luan nhom thiet bi tu hostname va hang; khong doan bua neu khong ro."""
    n = (name or "").lower()
    b = (brand or "").lower()
    if any(k in n for k in ("iphone", "galaxy-s", "galaxy-a", "galaxy-m", "redmi", "poco", "oppo", "vivo", "realme", "pixel", "android", "phone")):
        return "Điện thoại"
    if any(k in n for k in ("ipad", "tab-", "galaxy-tab", "tablet", "sm-t")):
        return "Tablet"
    if any(k in n for k in ("desktop", "laptop", "macbook", "thinkpad", "xps", "pc-", "workstation", "windows")):
        return "Máy tính"
    if any(k in n for k in ("server", "ubuntu", "debian", "nas", "raspberry", "homelab")):
        return "Server"
    if any(k in n for k in ("tv", "tivi", "bravia", "webos", "chromecast", "mibox", "appletv")):
        return "Smart TV"
    if any(k in n for k in ("esp", "tuya", "cam", "camera", "plug", "switch", "light", "den", "quat", "bom", "aqua", "cuktech", "sonoff", "sensor", "iot")):
        return "IoT"
    if b in ("espressif", "tuya", "cozylife/iot", "tuya/xiaomi"):
        return "IoT"
    if b in ("raspberry pi",):
        return "Server"
    if b in ("dell", "intel", "asus"):
        return "Máy tính"
    return ""


def parse_int(val: Any) -> int | None:
    if val is None:
        return None
    s = str(val).strip()
    if not s:
        return None
    try:
        return int(float(s))
    except ValueError:
        return None


def parse_bool_router(val: Any) -> bool | None:
    if val is None:
        return None
    s = str(val).strip().lower()
    if s in ("1", "true", "yes", "enabled", "on"):
        return True
    if s in ("0", "false", "no", "disabled", "off"):
        return False
    return None


def format_bytes_label(mb: float) -> str:
    if mb >= 1024 * 1024:
        return f"{mb / (1024 * 1024):.2f} TB"
    if mb >= 1024:
        return f"{mb / 1024:.2f} GB"
    return f"{mb:.1f} MB"


# ------------------------------------------------------------ router CGI

class TPLinkCgi:
    """Client giao thuc cgi cua TL-WR840N firmware v6.

    Auth: cookie `Authorization=Basic base64(user:pass)` kem Referer.
    """

    # Giu nguyen STATUS_BODY da xac nhan chay that tren router TP-Link v6.
    STATUS_FLAGS = "1&1&1&5&5&5&5&5&5&5"
    STATUS_BODY = (
        "[SYS_MODE#0,0,0,0,0,0#0,0,0,0,0,0]0,1\r\nmode\r\n"
        "[IGD#0,0,0,0,0,0#0,0,0,0,0,0]1,1\r\nLANDeviceNumberOfEntries\r\n"
        "[IGD_DEV_INFO#0,0,0,0,0,0#0,0,0,0,0,0]2,3\r\n"
        "softwareVersion\r\nhardwareVersion\r\nupTime\r\n"
        "[WAN_COMMON_INTF_CFG#0,0,0,0,0,0#0,0,0,0,0,0]3,1\r\nWANAccessType\r\n"
        "[WAN_IP_CONN#0,0,0,0,0,0#0,0,0,0,0,0]4,0\r\n"
        "[WAN_PPP_CONN#0,0,0,0,0,0#0,0,0,0,0,0]5,0\r\n"
        "[WAN_L2TP_CONN#0,0,0,0,0,0#0,0,0,0,0,0]6,0\r\n"
        "[WAN_PPTP_CONN#0,0,0,0,0,0#0,0,0,0,0,0]7,0\r\n"
        "[L2_BRIDGING_ENTRY#0,0,0,0,0,0#0,0,0,0,0,0]8,1\r\nbridgeName\r\n"
        "[LAN_WLAN#0,0,0,0,0,0#0,0,0,0,0,0]9,12\r\n"
        "status\r\nSSID\r\nBSSID\r\nchannel\r\nautoChannelEnable\r\nstandard\r\n"
        "beaconType\r\nbasicEncryptionModes\r\nX_TP_Bandwidth\r\n"
        "possibleDataTransmitRates\r\nWPAAuthenticationMode\r\n"
        "IEEE11iAuthenticationMode\r\n"
    )

    DEVICES_FLAGS = "5"
    DEVICES_BODY = (
        "[LAN_HOST_ENTRY#0,0,0,0,0,0#0,0,0,0,0,0]0,4\r\n"
        "leaseTimeRemaining\r\nMACAddress\r\nhostName\r\nIPAddress\r\n"
    )

    # Best-effort doc cau hinh DHCP LAN (neu router khong ho tro thi bo qua).
    DHCP_FLAGS = "5"
    DHCP_BODY = (
        "[LAN_HOST_CFG#0,0,0,0,0,0#0,0,0,0,0,0]0,5\r\n"
        "DHCPServerEnable\r\nminAddress\r\nmaxAddress\r\nDHCPLeaseTime\r\nsubnetMask\r\n"
    )

    # Best-effort doc bo dem luu luong WAN (neu router ho tro).
    WAN_STATS_FLAGS = "5"
    WAN_STATS_BODY = (
        "[WAN_ETH_INTF_STATS#0,0,0,0,0,0#0,0,0,0,0,0]0,0\r\n"
    )

    REBOOT_FLAGS = "4"
    REBOOT_BODY = "[ACT_REBOOT#0,0,0,0,0,0#0,0,0,0,0,0]0,0\r\n"

    def __init__(self, ip: str, user: str, mat_khau: str):
        self.base = "http://" + ip
        tho = (user + ":" + mat_khau).encode("utf-8")
        self.cookie = "Authorization=Basic " + base64.b64encode(tho).decode("ascii")

    def _cgi(self, flags: str, body: str) -> str:
        url = self.base + "/cgi?" + flags
        req = urllib.request.Request(
            url,
            data=body.encode("utf-8"),
            method="POST",
            headers={
                "Cookie": self.cookie,
                "Referer": self.base + "/",
                "Content-Type": "text/plain",
            },
        )
        with urllib.request.urlopen(req, timeout=CHO_HTTP) as r:
            return r.read().decode("utf-8", "replace")

    @staticmethod
    def _parse(text: str) -> list[tuple[int, dict[str, str]]]:
        khoi: list[tuple[int, dict[str, str]]] = []
        hien: dict[str, str] | None = None
        for dong in text.splitlines():
            dong = dong.strip()
            if not dong:
                continue
            if dong.startswith("["):
                dong_dong = dong.rsplit("]", 1)
                if len(dong_dong) == 2 and dong_dong[1].isdigit():
                    g = int(dong_dong[1])
                    hien = {}
                    khoi.append((g, hien))
                else:
                    hien = None
            elif "=" in dong and hien is not None:
                k, v = dong.split("=", 1)
                hien[k] = v
        return khoi

    def trang_thai(self) -> dict[str, Any]:
        kq = self._parse(self._cgi(self.STATUS_FLAGS, self.STATUS_BODY))

        dev_info: dict[str, str] = {}
        wan: dict[str, str] = {}
        wan_type = ""
        wlan: dict[str, str] = {}
        wan_group_labels = {
            4: "Dynamic IP",
            5: "PPPoE",
            6: "L2TP",
            7: "PPTP",
        }
        for g, d in kq:
            if g == 2:
                dev_info = d
            elif g in wan_group_labels:
                if d.get("connectionStatus") == "Connected":
                    wan = d
                    ct = (d.get("addressingType") or "").strip()
                    if g == 4 and ct.lower() == "static":
                        wan_type = "Static IP"
                    else:
                        wan_type = wan_group_labels[g]
            elif g == 9:
                if not wlan or d.get("status") not in ("Disabled", "Down", ""):
                    if d.get("status") not in ("Disabled", "Down", "") or not wlan:
                        wlan = d

        # Best-effort DHCP
        dhcp: dict[str, str] = {}
        try:
            dq = self._parse(self._cgi(self.DHCP_FLAGS, self.DHCP_BODY))
            for _g, d in dq:
                if d:
                    dhcp = d
                    break
        except Exception:
            pass

        # Best-effort WAN byte counters (truoc het tim trong wan dict, sau do thu WAN_ETH_INTF_STATS)
        rx_bytes, tx_bytes = self._extract_bytes(wan)
        if rx_bytes is None or tx_bytes is None:
            try:
                sq = self._parse(self._cgi(self.WAN_STATS_FLAGS, self.WAN_STATS_BODY))
                for _g, d in sq:
                    r, t = self._extract_bytes(d)
                    if r is not None and t is not None:
                        rx_bytes, tx_bytes = r, t
                        break
            except Exception:
                pass

        return {
            "uptime": parse_int(dev_info.get("upTime")) or 0,
            "dev_info": dev_info,
            "wan": wan,
            "wan_type": wan_type,
            "wlan": wlan,
            "dhcp": dhcp,
            "wan_rx_bytes": rx_bytes,
            "wan_tx_bytes": tx_bytes,
        }

    @staticmethod
    def _extract_bytes(d: dict[str, str]) -> tuple[int | None, int | None]:
        rx_keys = ("bytesReceived", "totalBytesReceived", "X_TP_TotalBytesReceived", "statsBytesReceived")
        tx_keys = ("bytesSent", "totalBytesSent", "X_TP_TotalBytesSent", "statsBytesSent")
        rx = next((parse_int(d.get(k)) for k in rx_keys if k in d and parse_int(d.get(k)) is not None), None)
        tx = next((parse_int(d.get(k)) for k in tx_keys if k in d and parse_int(d.get(k)) is not None), None)
        return rx, tx

    def thiet_bi(self) -> list[dict[str, Any]]:
        kq = self._parse(self._cgi(self.DEVICES_FLAGS, self.DEVICES_BODY))
        ds: list[dict[str, Any]] = []
        for _g, d in kq:
            ip = d.get("IPAddress", "").strip()
            mac = norm_mac(d.get("MACAddress", ""))
            if not ip or not mac:
                continue
            ten = d.get("hostName", "").strip() or f"Thiết bị ({mac[-5:]})"
            con = parse_int(d.get("leaseTimeRemaining")) or 0
            ds.append({
                "id": mac,
                "name": ten,
                "ip": ip,
                "mac": mac,
                "online": con > 0,
                "lease_remaining_sec": con,
            })
        return ds

    def reboot(self) -> None:
        self._cgi(self.REBOOT_FLAGS, self.REBOOT_BODY)


# ------------------------------------------------------------ State store & Tracker

class WifiTracker:
    """Luu tru trang thai ben vung (trusted MAC, log ket noi, lich su 24h/7d/30d)."""

    MAX_LOGS = 50

    def __init__(self, state_path: str | Path | None = None):
        self.path = self._resolve_path(state_path or STATE_FILE_ENV)
        self.lock = threading.Lock()
        self.trusted_macs: set[str] = set()
        self.known_macs: dict[str, dict[str, Any]] = {}
        self.connection_logs: list[dict[str, str]] = []
        self.settings: dict[str, bool] = {
            "new_device_alert": True,
            "log_disconnects": True,
        }
        # "YYYY-MM-DD HH" -> {"max_online": int, "down_mb": float, "up_mb": float, "peak_mbps": float, "peak_time": str}
        self.hourly: dict[str, dict[str, Any]] = {}
        self.has_traffic_data: bool = False
        self.initialized: bool = False

        # Runtime (khong luu disk)
        self._prev_online: set[str] = set()
        self._prev_rx: int | None = None
        self._prev_tx: int | None = None
        self._prev_poll_ts: float | None = None
        self._last_download_mbps: float | None = None
        self._last_upload_mbps: float | None = None

        self._load()

    @staticmethod
    def _resolve_path(raw: str | Path) -> Path:
        p = Path(raw)
        try:
            p.parent.mkdir(parents=True, exist_ok=True)
            test_file = p.parent / ".write_test"
            test_file.write_text("ok", encoding="utf-8")
            test_file.unlink(missing_ok=True)
            return p
        except OSError:
            fallback = Path("/tmp/wifi_collector_state.json")
            logger.warning("Khong ghi duoc vao %s, dung tam %s", p, fallback)
            return fallback

    def _load(self) -> None:
        if not self.path.exists():
            return
        try:
            data = json.loads(self.path.read_text(encoding="utf-8"))
            self.trusted_macs = {norm_mac(m) for m in data.get("trusted_macs", []) if m}
            self.known_macs = {
                norm_mac(k): v for k, v in (data.get("known_macs") or {}).items()
                if isinstance(v, dict)
            }
            self.connection_logs = list(data.get("connection_logs") or [])[:self.MAX_LOGS]
            saved_settings = data.get("settings") or {}
            for k in self.settings:
                if isinstance(saved_settings.get(k), bool):
                    self.settings[k] = saved_settings[k]
            self.hourly = dict(data.get("hourly") or {})
            self.has_traffic_data = bool(data.get("has_traffic_data", False))
            self.initialized = bool(self.known_macs)
        except Exception as e:
            logger.warning("Khong doc duoc state file %s: %s", self.path, e)

    def _save(self) -> None:
        payload = {
            "trusted_macs": sorted(self.trusted_macs),
            "known_macs": self.known_macs,
            "connection_logs": self.connection_logs[:self.MAX_LOGS],
            "settings": self.settings,
            "hourly": self.hourly,
            "has_traffic_data": self.has_traffic_data,
        }
        try:
            tmp = self.path.with_suffix(".tmp")
            tmp.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
            tmp.replace(self.path)
        except OSError as e:
            logger.warning("Khong luu duoc state file %s: %s", self.path, e)

    def add_log(self, device: str, action: str, log_type: str, now: datetime) -> None:
        entry = {
            "time": now.strftime("%H:%M"),
            "date": now.strftime("%d/%m"),
            "device": device,
            "action": action,
            "type": log_type,
        }
        self.connection_logs.insert(0, entry)
        if len(self.connection_logs) > self.MAX_LOGS:
            self.connection_logs = self.connection_logs[:self.MAX_LOGS]

    def _prune_hourly(self, now: datetime) -> None:
        cutoff = (now - timedelta(days=31)).strftime("%Y-%m-%d %H")
        for k in list(self.hourly.keys()):
            if k < cutoff:
                del self.hourly[k]

    def process_poll(
        self,
        tt: dict[str, Any],
        raw_devices: list[dict[str, Any]],
        now: datetime,
        now_monotonic: float,
    ) -> tuple[dict[str, Any], list[dict[str, Any]], dict[str, Any], dict[str, Any], list[float]]:
        """Xu ly 1 vong poll router -> tra ve (info, devices, security, stats, usage24h)."""
        with self.lock:
            changed_state = False
            hour_key = now.strftime("%Y-%m-%d %H")
            iso_now = now.strftime("%Y-%m-%d %H:%M:%S")
            short_time = now.strftime("%H:%M %d/%m")

            # 1. Tinh bang tan router that (TL-WR840N la 2.4GHz)
            wlan = tt.get("wlan") or {}
            ch = parse_int(wlan.get("channel"))
            router_band = "5GHz" if (ch is not None and ch > 14) else "2.4GHz"

            # 2. Xu ly byte counter WAN neu router cung cap
            rx = tt.get("wan_rx_bytes")
            tx = tt.get("wan_tx_bytes")
            down_mbps: float | None = None
            up_mbps: float | None = None
            delta_down_mb = 0.0
            delta_up_mb = 0.0

            if rx is not None and tx is not None:
                self.has_traffic_data = True
                if self._prev_rx is not None and self._prev_tx is not None and self._prev_poll_ts is not None:
                    dt = now_monotonic - self._prev_poll_ts
                    if dt > 0.5 and rx >= self._prev_rx and tx >= self._prev_tx:
                        d_rx = rx - self._prev_rx
                        d_tx = tx - self._prev_tx
                        down_mbps = round((d_rx * 8.0) / (dt * 1_000_000.0), 2)
                        up_mbps = round((d_tx * 8.0) / (dt * 1_000_000.0), 2)
                        delta_down_mb = d_rx / (1024.0 * 1024.0)
                        delta_up_mb = d_tx / (1024.0 * 1024.0)
                self._prev_rx = rx
                self._prev_tx = tx
                self._prev_poll_ts = now_monotonic
                if down_mbps is not None:
                    self._last_download_mbps = down_mbps
                if up_mbps is not None:
                    self._last_upload_mbps = up_mbps
            else:
                down_mbps = None
                up_mbps = None

            # 3. Xu ly danh sach thiet bi + phat hien thiet bi moi / online / offline
            current_online: set[str] = set()
            enriched_devices: list[dict[str, Any]] = []
            first_boot = not self.initialized

            for raw in raw_devices:
                mac = norm_mac(raw["mac"])
                name = raw["name"]
                ip = raw["ip"]
                online = bool(raw.get("online", True))
                brand = tra_hang_mac(mac)
                dev_type = doan_loai_thiet_bi(name, brand)

                if online:
                    current_online.add(mac)

                known = self.known_macs.get(mac)
                if known is None:
                    # Lan dau thay MAC nay
                    is_unknown_new = not first_boot
                    self.known_macs[mac] = {
                        "name": name,
                        "ip": ip,
                        "brand": brand,
                        "type": dev_type,
                        "first_seen": iso_now,
                        "first_seen_short": short_time,
                        "last_seen": iso_now,
                        "pending_review": is_unknown_new,
                    }
                    changed_state = True
                    if is_unknown_new and self.settings.get("new_device_alert", True):
                        self.add_log(
                            f"{name} ({mac})",
                            "Phát hiện thiết bị mới kết nối vào mạng",
                            "warning",
                            now,
                        )
                else:
                    if known.get("name") != name or known.get("ip") != ip:
                        known["name"] = name
                        known["ip"] = ip
                        changed_state = True
                    known["brand"] = brand
                    known["type"] = dev_type
                    known["last_seen"] = iso_now
                    if not first_boot and online and mac not in self._prev_online and self._prev_online:
                        self.add_log(name, f"Đã kết nối WiFi ({ip})", "success", now)
                        changed_state = True

                trusted = mac in self.trusted_macs
                pending_review = bool(self.known_macs[mac].get("pending_review", False)) and not trusted
                enriched_devices.append({
                    "id": mac,
                    "name": name,
                    "ip": ip,
                    "mac": mac,
                    "brand": brand,
                    "type": dev_type,
                    "band": router_band,
                    "online": online,
                    "is_new": pending_review,
                    "trusted": trusted,
                    "blocked": False,
                    "signal": "",
                    "download_mb": None,
                    "upload_mb": None,
                    "lease_remaining_sec": raw.get("lease_remaining_sec"),
                    "first_seen": self.known_macs[mac].get("first_seen_short", ""),
                })

            # Phat hien thiet bi vua offline
            if not first_boot and self._prev_online and self.settings.get("log_disconnects", True):
                for gone_mac in self._prev_online - current_online:
                    info_gone = self.known_macs.get(gone_mac) or {}
                    self.add_log(info_gone.get("name", gone_mac), "Ngắt kết nối WiFi", "info", now)
                    changed_state = True

            if first_boot and raw_devices:
                self.initialized = True
                changed_state = True

            self._prev_online = current_online

            # 4. Cap nhat lich su theo gio
            bucket = self.hourly.setdefault(hour_key, {
                "max_online": 0,
                "down_mb": 0.0,
                "up_mb": 0.0,
                "peak_mbps": 0.0,
                "peak_time": "",
            })
            if len(current_online) > bucket["max_online"]:
                bucket["max_online"] = len(current_online)
                changed_state = True
            if delta_down_mb > 0 or delta_up_mb > 0:
                bucket["down_mb"] = round(bucket["down_mb"] + delta_down_mb, 3)
                bucket["up_mb"] = round(bucket["up_mb"] + delta_up_mb, 3)
                changed_state = True
            total_rate = (down_mbps or 0.0) + (up_mbps or 0.0)
            if total_rate > bucket["peak_mbps"]:
                bucket["peak_mbps"] = round(total_rate, 2)
                bucket["peak_time"] = now.strftime("%H:%M")
                changed_state = True

            self._prune_hourly(now)
            if changed_state:
                self._save()

            # 5. Dung cac goi JSON
            info_payload = dung_info(
                tt,
                download_mbps=down_mbps if down_mbps is not None else self._last_download_mbps,
                upload_mbps=up_mbps if up_mbps is not None else self._last_upload_mbps,
                supports_traffic_stats=self.has_traffic_data,
            )
            security_payload = self._build_security_payload()
            stats_payload, usage_24h = self._build_stats_payload(enriched_devices, now)
            return info_payload, enriched_devices, security_payload, stats_payload, usage_24h

    def _build_security_payload(self) -> dict[str, Any]:
        unknown: list[dict[str, str]] = []
        if self.settings.get("new_device_alert", True):
            for mac, meta in self.known_macs.items():
                if meta.get("pending_review") and mac not in self.trusted_macs:
                    unknown.append({
                        "id": mac,
                        "name": meta.get("name") or f"Thiết bị ({mac[-5:]})",
                        "ip": meta.get("ip") or "—",
                        "mac": mac,
                        "time": meta.get("first_seen_short") or "",
                        "reason": "Thiết bị mới xuất hiện chưa được duyệt tin cậy",
                    })
        settings_list = [
            {
                "key": "new_device_alert",
                "title": "Cảnh báo thiết bị mới",
                "desc": "Ghi nhận và cảnh báo khi có địa chỉ MAC mới xuất hiện trong mạng",
                "enabled": bool(self.settings.get("new_device_alert", True)),
            },
            {
                "key": "log_disconnects",
                "title": "Ghi nhật ký ngắt kết nối",
                "desc": "Lưu sự kiện vào nhật ký khi thiết bị rời khỏi bảng DHCP của router",
                "enabled": bool(self.settings.get("log_disconnects", True)),
            },
        ]
        return {
            "unknown_devices": unknown,
            "connection_logs": self.connection_logs[:self.MAX_LOGS],
            "settings": settings_list,
        }

    def _build_stats_payload(
        self,
        devices: list[dict[str, Any]],
        now: datetime,
    ) -> tuple[dict[str, Any], list[float]]:
        # Phan bo nhom thiet bi THAT theo so luong thiet bi
        cat_counts = [0, 0, 0, 0]  # [May tinh, Dien thoai & Tablet, Smart TV, IoT / Khac]
        for d in devices:
            t = d.get("type", "")
            if t in ("Máy tính", "Laptop", "Server"):
                cat_counts[0] += 1
            elif t in ("Điện thoại", "Tablet"):
                cat_counts[1] += 1
            elif t == "Smart TV":
                cat_counts[2] += 1
            else:
                cat_counts[3] += 1
        total_dev = sum(cat_counts)
        if total_dev > 0:
            cat_pct = [round(c * 100 / total_dev) for c in cat_counts]
            # Chinh sai so lam tron de tong = 100
            diff = 100 - sum(cat_pct)
            max_idx = max(range(4), key=lambda i: cat_counts[i])
            cat_pct[max_idx] = max(0, cat_pct[max_idx] + diff)
        else:
            cat_pct = [0, 0, 0, 0]

        # 24 gio gan nhat (00..23 theo thu tu thoi gian)
        hours_24 = [now - timedelta(hours=23 - i) for i in range(24)]
        online_24h = [
            int((self.hourly.get(h.strftime("%Y-%m-%d %H")) or {}).get("max_online", 0))
            for h in hours_24
        ]
        labels_24h = [h.strftime("%Hh") if i % 4 == 0 else "" for i, h in enumerate(hours_24)]

        if not self.has_traffic_data:
            return {
                "has_traffic_data": False,
                "supports_per_device_traffic": False,
                "online_24h": online_24h,
                "online_24h_labels": labels_24h,
                "category_counts": cat_counts,
                "category_pct": cat_pct,
                "day": None,
                "week": None,
                "month": None,
            }, []

        # Co byte counter WAN that -> tinh day / week / month
        usage_24h = [
            round(
                float((self.hourly.get(h.strftime("%Y-%m-%d %H")) or {}).get("down_mb", 0.0))
                + float((self.hourly.get(h.strftime("%Y-%m-%d %H")) or {}).get("up_mb", 0.0)),
                2,
            )
            for h in hours_24
        ]

        # Day: gom theo 12 moc 2 gio
        day_labels: list[str] = []
        day_down: list[float] = []
        day_up: list[float] = []
        day_peak = 0.0
        day_peak_time = ""
        for idx in range(0, 24, 2):
            h1, h2 = hours_24[idx], hours_24[idx + 1]
            b1 = self.hourly.get(h1.strftime("%Y-%m-%d %H")) or {}
            b2 = self.hourly.get(h2.strftime("%Y-%m-%d %H")) or {}
            day_labels.append(h1.strftime("%Hh"))
            day_down.append(round(float(b1.get("down_mb", 0.0)) + float(b2.get("down_mb", 0.0)), 2))
            day_up.append(round(float(b1.get("up_mb", 0.0)) + float(b2.get("up_mb", 0.0)), 2))
            for b in (b1, b2):
                if float(b.get("peak_mbps", 0.0)) > day_peak:
                    day_peak = float(b.get("peak_mbps", 0.0))
                    day_peak_time = str(b.get("peak_time") or "")

        day_down_sum = sum(day_down)
        day_up_sum = sum(day_up)
        day_ds = {
            "title": "Biểu đồ lưu lượng WAN (24 giờ qua)",
            "down_label": "Tải xuống 24h",
            "down_val": format_bytes_label(day_down_sum),
            "down_sub": "Đo trực tiếp từ WAN Router",
            "up_label": "Tải lên 24h",
            "up_val": format_bytes_label(day_up_sum),
            "up_sub": "Đo trực tiếp từ WAN Router",
            "total_label": "Tổng 24 giờ",
            "total_val": format_bytes_label(day_down_sum + day_up_sum),
            "total_sub": f"{len(devices)} thiết bị ghi nhận",
            "peak_val": f"{day_peak:.1f} Mb/s" if day_peak > 0 else "—",
            "peak_sub": f"Lúc {day_peak_time}" if day_peak_time else "Chưa ghi nhận đỉnh",
            "labels": day_labels,
            "down": day_down,
            "up": day_up,
            "categories": cat_pct,
        }

        # Week: 7 ngay gan nhat
        wd_names = ["T2", "T3", "T4", "T5", "T6", "T7", "CN"]
        week_labels: list[str] = []
        week_down: list[float] = []
        week_up: list[float] = []
        week_peak = 0.0
        week_peak_sub = ""
        for offset in range(6, -1, -1):
            d = now - timedelta(days=offset)
            prefix = d.strftime("%Y-%m-%d ")
            d_down = 0.0
            d_up = 0.0
            for k, b in self.hourly.items():
                if k.startswith(prefix):
                    d_down += float(b.get("down_mb", 0.0))
                    d_up += float(b.get("up_mb", 0.0))
                    if float(b.get("peak_mbps", 0.0)) > week_peak:
                        week_peak = float(b.get("peak_mbps", 0.0))
                        week_peak_sub = f"{wd_names[d.weekday()]}, {b.get('peak_time') or ''}".strip(", ")
            week_labels.append(wd_names[d.weekday()])
            week_down.append(round(d_down, 2))
            week_up.append(round(d_up, 2))

        w_down_sum = sum(week_down)
        w_up_sum = sum(week_up)
        week_ds = {
            "title": "Biểu đồ lưu lượng WAN (7 ngày qua)",
            "down_label": "Tải xuống 7 ngày",
            "down_val": format_bytes_label(w_down_sum),
            "down_sub": "Tích lũy trên serverubuntu",
            "up_label": "Tải lên 7 ngày",
            "up_val": format_bytes_label(w_up_sum),
            "up_sub": "Tích lũy trên serverubuntu",
            "total_label": "Tổng 7 ngày",
            "total_val": format_bytes_label(w_down_sum + w_up_sum),
            "total_sub": f"TB {format_bytes_label((w_down_sum + w_up_sum) / 7.0)}/ngày",
            "peak_val": f"{week_peak:.1f} Mb/s" if week_peak > 0 else "—",
            "peak_sub": week_peak_sub or "Chưa ghi nhận đỉnh",
            "labels": week_labels,
            "down": week_down,
            "up": week_up,
            "categories": cat_pct,
        }

        # Month: 4 tuan (28 ngay gan nhat)
        month_labels = ["Tuần -3", "Tuần -2", "Tuần -1", "Tuần này"]
        month_down = [0.0, 0.0, 0.0, 0.0]
        month_up = [0.0, 0.0, 0.0, 0.0]
        month_peak = 0.0
        month_peak_sub = ""
        for offset in range(27, -1, -1):
            d = now - timedelta(days=offset)
            w_idx = 3 - (offset // 7)
            prefix = d.strftime("%Y-%m-%d ")
            for k, b in self.hourly.items():
                if k.startswith(prefix):
                    month_down[w_idx] += float(b.get("down_mb", 0.0))
                    month_up[w_idx] += float(b.get("up_mb", 0.0))
                    if float(b.get("peak_mbps", 0.0)) > month_peak:
                        month_peak = float(b.get("peak_mbps", 0.0))
                        month_peak_sub = f"Ngày {d.strftime('%d/%m')}"
        month_down = [round(v, 2) for v in month_down]
        month_up = [round(v, 2) for v in month_up]
        m_down_sum = sum(month_down)
        m_up_sum = sum(month_up)
        month_ds = {
            "title": "Biểu đồ lưu lượng WAN (28 ngày qua)",
            "down_label": "Tải xuống tháng",
            "down_val": format_bytes_label(m_down_sum),
            "down_sub": "Tích lũy trên serverubuntu",
            "up_label": "Tải lên tháng",
            "up_val": format_bytes_label(m_up_sum),
            "up_sub": "Tích lũy trên serverubuntu",
            "total_label": "Tổng 28 ngày",
            "total_val": format_bytes_label(m_down_sum + m_up_sum),
            "total_sub": f"TB {format_bytes_label((m_down_sum + m_up_sum) / 28.0)}/ngày",
            "peak_val": f"{month_peak:.1f} Mb/s" if month_peak > 0 else "—",
            "peak_sub": month_peak_sub or "Chưa ghi nhận đỉnh",
            "labels": month_labels,
            "down": month_down,
            "up": month_up,
            "categories": cat_pct,
        }

        return {
            "has_traffic_data": True,
            "supports_per_device_traffic": False,
            "online_24h": online_24h,
            "online_24h_labels": labels_24h,
            "category_counts": cat_counts,
            "category_pct": cat_pct,
            "day": day_ds,
            "week": week_ds,
            "month": month_ds,
        }, usage_24h

    # ---- Command handlers ----

    def handle_toggle_trusted(self, mac_raw: str, now: datetime) -> str:
        mac = norm_mac(mac_raw)
        if not mac:
            return "mac rong"
        with self.lock:
            meta = self.known_macs.get(mac) or {}
            label = meta.get("name") or mac
            if mac in self.trusted_macs:
                self.trusted_macs.remove(mac)
                self.add_log(label, "Đã gỡ khỏi danh sách thiết bị tin cậy", "info", now)
                res = f"da go tin cay {mac}"
            else:
                self.trusted_macs.add(mac)
                if mac in self.known_macs:
                    self.known_macs[mac]["pending_review"] = False
                self.add_log(label, "Đã đánh dấu thiết bị tin cậy", "success", now)
                res = f"da tin cay {mac}"
            self._save()
            return res

    def handle_allow_mac(self, mac_raw: str, now: datetime) -> str:
        mac = norm_mac(mac_raw)
        if not mac:
            return "mac rong"
        with self.lock:
            self.trusted_macs.add(mac)
            if mac in self.known_macs:
                self.known_macs[mac]["pending_review"] = False
            label = (self.known_macs.get(mac) or {}).get("name") or mac
            self.add_log(label, "Đã duyệt cho phép & tin cậy", "success", now)
            self._save()
            return f"da cho phep {mac}"

    def handle_dismiss_unknown(self, mac_raw: str, now: datetime) -> str:
        mac = norm_mac(mac_raw)
        if not mac:
            return "mac rong"
        with self.lock:
            if mac in self.known_macs:
                self.known_macs[mac]["pending_review"] = False
            label = (self.known_macs.get(mac) or {}).get("name") or mac
            self.add_log(label, "Đã xác nhận bỏ qua cảnh báo thiết bị mới", "info", now)
            self._save()
            return f"da bo qua {mac}"

    def handle_toggle_security(self, key: str, now: datetime) -> str:
        with self.lock:
            if key not in self.settings:
                return f"khong ho tro tuy chon {key}"
            self.settings[key] = not self.settings[key]
            state_txt = "bật" if self.settings[key] else "tắt"
            self.add_log("Cấu hình giám sát", f"Đã {state_txt} {key}", "info", now)
            self._save()
            return f"da {state_txt} {key}"

    def handle_clear_logs(self) -> str:
        with self.lock:
            self.connection_logs = []
            self._save()
            return "da xoa nhat ky"


# ------------------------------------------------------- map sang JSON

def _bao_mat(wlan: dict[str, str]) -> str:
    bt = (wlan.get("beaconType") or "").strip()
    return {
        "None": "Mở (không mật khẩu)",
        "Basic": "WEP",
        "WPA": "WPA",
        "11i": "WPA2",
        "WPAand11i": "WPA/WPA2",
    }.get(bt, bt or "—")


def dung_info(
    tt: dict[str, Any],
    download_mbps: float | None = None,
    upload_mbps: float | None = None,
    supports_traffic_stats: bool = False,
) -> dict[str, Any]:
    wan = tt.get("wan") or {}
    wlan = tt.get("wlan") or {}
    dev_info = tt.get("dev_info") or {}
    dhcp = tt.get("dhcp") or {}
    uptime = int(tt.get("uptime") or 0)

    dns_list = [d.strip() for d in (wan.get("DNSServers") or "").split(",") if d.strip()]
    dns_primary = dns_list[0] if dns_list else "—"
    dns_secondary = dns_list[1] if len(dns_list) > 1 else ""

    ch = parse_int(wlan.get("channel"))
    band = "5GHz" if (ch is not None and ch > 14) else "2.4GHz"
    hw_ver = (dev_info.get("hardwareVersion") or "").strip()
    sw_ver = (dev_info.get("softwareVersion") or "").strip()
    model = hw_ver.split()[0] if hw_ver else "TP-Link Router"
    if hw_ver.startswith("TL-"):
        model = "TP-Link " + hw_ver.split()[0]

    lease_sec = parse_int(dhcp.get("DHCPLeaseTime"))
    lease_min = (lease_sec // 60) if lease_sec is not None and lease_sec > 0 else None

    return {
        "ssid": wlan.get("SSID", "").strip() or "—",
        "security": _bao_mat(wlan),
        "signal_dbm": None,             # router khong bao RSSI cua chinh no (tablet Android tu do)
        "signal_label": "",
        "download_mbps": download_mbps,  # null neu router khong cap byte counter
        "upload_mbps": upload_mbps,
        "speed_mbps": None,              # khong bia toc do goi cuoc
        "router_ip": ROUTER_IP,
        "dns": dns_primary,
        "dns_secondary": dns_secondary,
        "gateway": (wan.get("defaultGateway") or "").strip() or "—",
        "wan_ip": (wan.get("externalIPAddress") or "").strip() or "—",
        "wan_type": tt.get("wan_type") or "—",
        "is_connected": wan.get("connectionStatus") == "Connected",
        "uptime_days": uptime // 86400,
        "uptime_hours": (uptime % 86400) // 3600,
        # Thong tin that tu router TP-Link CGI
        "model": model,
        "hardware_version": hw_ver or "—",
        "firmware_version": sw_ver or "—",
        "bssid": (wlan.get("BSSID") or "").strip() or "—",
        "band": band,
        "channel": ch,
        "auto_channel": parse_bool_router(wlan.get("autoChannelEnable")),
        "bandwidth": (wlan.get("X_TP_Bandwidth") or "").strip() or "—",
        "standard": (wlan.get("standard") or "").strip() or "—",
        "dhcp_enabled": parse_bool_router(dhcp.get("DHCPServerEnable")),
        "dhcp_start": (dhcp.get("minAddress") or "").strip() or "—",
        "dhcp_end": (dhcp.get("maxAddress") or "").strip() or "—",
        "dhcp_lease_minutes": lease_min,
        "subnet_mask": (dhcp.get("subnetMask") or "").strip() or "—",
        "supports_traffic_stats": supports_traffic_stats,
        "supports_per_device_traffic": False,
    }


# ------------------------------------------------------------- MQTT

_router: TPLinkCgi | None = None
_tracker: WifiTracker | None = None
_poll_now = threading.Event()


def _publish_all(cl, info: dict[str, Any], devices: list[dict[str, Any]],
                 security: dict[str, Any], stats: dict[str, Any],
                 usage_24h: list[float], now_str: str) -> None:
    cl.publish("wifi/info", json.dumps(info, ensure_ascii=False), retain=True, qos=1)
    cl.publish("wifi/devices", json.dumps(devices, ensure_ascii=False), retain=True, qos=1)
    cl.publish("wifi/security", json.dumps(security, ensure_ascii=False), retain=True, qos=1)
    cl.publish("wifi/stats", json.dumps(stats, ensure_ascii=False), retain=True, qos=1)
    cl.publish("wifi/usage", json.dumps(usage_24h, ensure_ascii=False), retain=True, qos=1)
    cl.publish("wifi/capnhat", now_str, retain=True, qos=1)
    cl.publish("wifi/trangthai", "ok", retain=True, qos=1)


def on_connect(client, userdata, flags, rc, props=None):
    if rc == 0:
        logger.info("Da ket noi Mosquitto tai %s:%s", MQTT_BROKER, MQTT_PORT)
        client.subscribe("wifi/cmd", qos=1)
    else:
        logger.error("Khong ket noi duoc Mosquitto, ma %s", rc)


def on_message(client, userdata, msg):
    raw = msg.payload.decode("utf-8", "replace").strip()
    logger.info("Nhan lenh wifi/cmd: %s", raw)
    now = datetime.now(GIO_VN)

    action = ""
    data: dict[str, Any] = {}
    if raw.startswith("{"):
        try:
            parsed = json.loads(raw)
            if isinstance(parsed, dict):
                data = parsed
                action = str(parsed.get("action") or "").strip().lower()
        except json.JSONDecodeError:
            action = raw.lower()
    else:
        action = raw.lower()

    if action == "reboot" and _router is not None:
        try:
            _router.reboot()
            if _tracker is not None:
                with _tracker.lock:
                    _tracker.add_log("Router WiFi", "Đã gửi lệnh khởi động lại Router", "warning", now)
                    _tracker._save()
            logger.info("Da gui lenh reboot toi router")
            client.publish("wifi/cmd/result", "da gui reboot", qos=1)
        except Exception as e:
            logger.error("Reboot that bai: %s", e)
            client.publish("wifi/cmd/result", "reboot loi: " + str(e), qos=1)
        return

    if action == "scan":
        _poll_now.set()
        client.publish("wifi/cmd/result", "dang quet router", qos=1)
        return

    if _tracker is None:
        return

    if action == "toggle_trusted":
        res = _tracker.handle_toggle_trusted(str(data.get("id") or data.get("mac") or ""), now)
        client.publish("wifi/cmd/result", res, qos=1)
        _poll_now.set()
    elif action == "allow_mac":
        res = _tracker.handle_allow_mac(str(data.get("mac") or data.get("id") or ""), now)
        client.publish("wifi/cmd/result", res, qos=1)
        _poll_now.set()
    elif action == "dismiss_unknown":
        res = _tracker.handle_dismiss_unknown(str(data.get("mac") or data.get("id") or ""), now)
        client.publish("wifi/cmd/result", res, qos=1)
        _poll_now.set()
    elif action == "toggle_security":
        res = _tracker.handle_toggle_security(str(data.get("key") or ""), now)
        client.publish("wifi/cmd/result", res, qos=1)
        _poll_now.set()
    elif action == "clear_logs":
        res = _tracker.handle_clear_logs()
        client.publish("wifi/cmd/result", res, qos=1)
        _poll_now.set()
    else:
        client.publish("wifi/cmd/result", f"lenh khong ho tro: {action}", qos=1)


def main() -> int:
    global _router, _tracker
    if mqtt is None:
        logger.error("Thieu paho-mqtt. pip install paho-mqtt")
        return 1

    logger.info("Khoi dong WiFi Collector (firmware cgi + tracker)")
    logger.info("Router: %s user %s | Mosquitto: %s:%s",
                ROUTER_IP, ROUTER_USER, MQTT_BROKER, MQTT_PORT)
    _router = TPLinkCgi(ROUTER_IP, ROUTER_USER, ROUTER_PASS)
    _tracker = WifiTracker(STATE_FILE_ENV)

    try:
        cl = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2,
                         client_id=MQTT_CLIENT_ID, clean_session=True)
    except (AttributeError, TypeError):
        cl = mqtt.Client(client_id=MQTT_CLIENT_ID, clean_session=True)
    cl.on_connect = on_connect
    cl.on_message = on_message
    if MQTT_USER:
        cl.username_pw_set(MQTT_USER, MQTT_PASS)
    try:
        cl.connect(MQTT_BROKER, MQTT_PORT, keepalive=60)
    except Exception as e:
        logger.error("Khong noi duoc broker: %s", e)
        return 1
    cl.loop_start()

    while True:
        _poll_now.clear()
        now_dt = datetime.now(GIO_VN)
        now_str = now_dt.strftime("%Y-%m-%d %H:%M:%S")
        try:
            tt = _router.trang_thai()
            raw_devices = _router.thiet_bi()
            info, devices, security, stats, usage_24h = _tracker.process_poll(
                tt, raw_devices, now_dt, time.monotonic()
            )
            _publish_all(cl, info, devices, security, stats, usage_24h, now_str)
            logger.info(
                "OK: SSID=%s, WAN=%s, thiet bi=%d, la=%d, traffic=%s",
                info["ssid"], info["wan_ip"], len(devices),
                len(security["unknown_devices"]), info["supports_traffic_stats"],
            )
        except urllib.error.HTTPError as e:
            logger.error("Router tra loi HTTP %s - sai mat khau hoac sai endpoint firmware?", e.code)
            cl.publish("wifi/trangthai", "loi", retain=True, qos=1)
        except Exception as e:
            logger.error("Loi doc router: %s", e)
            cl.publish("wifi/trangthai", "loi", retain=True, qos=1)

        _poll_now.wait(timeout=POLL_INTERVAL)


if __name__ == "__main__":
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        print("dung", file=sys.stderr)
        sys.exit(0)
