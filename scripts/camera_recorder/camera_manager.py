"""Quản lý camera LAN (Imou / Ezviz / RTSP) không cần IP tĩnh.

Mục tiêu cốt lõi:
- Người dùng chỉ cần bấm **Quét LAN** hoặc nhập IP hiện tại 1 lần duy nhất từ app Android/Web.
- Dịch vụ tự ghi lại **MAC cố định** (và **ONVIF UUID** nếu có) của camera.
- Khi mất điện bật lại và router DHCP cấp sang IP khác, dịch vụ tự dò lại LAN
  (ONVIF WS-Discovery + bảng ARP + quét cổng RTSP 554), đối chiếu MAC/UUID cố định,
  cập nhật IP mới rồi tự đồng bộ lại vào `go2rtc` (`<id>` + `<id>_sd`) và ONVIF PTZ.
- Mật khẩu (Safety Code / Verify Code) chỉ lưu trong `/data/managed_cameras.json`
  với quyền `0600`, tuyệt đối không trả ra API công khai, MQTT hay log.
"""

from __future__ import annotations

import base64
import concurrent.futures
import ipaddress
import json
import logging
import os
import re
import socket
import threading
import time
import unicodedata
import urllib.error
import urllib.parse
import urllib.request
import uuid
import xml.etree.ElementTree as ET
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Callable

log = logging.getLogger("camera_recorder.manager")

# Tiền tố OUI phổ biến của Dahua / Imou / Lechange và Hikvision / Ezviz (phục vụ gợi ý hãng khi quét LAN)
_OUI_IMOU = {
    "14:A7:8B", "3C:EF:8C", "4C:11:BF", "74:C9:29", "90:02:A9",
    "9C:14:63", "A0:BD:1D", "B4:4C:3B", "C0:39:5A", "D4:43:0E",
    "E0:50:8B", "F8:CE:07", "FC:5F:49", "08:ED:ED", "64:DB:8B",
}
_OUI_EZVIZ = {
    "18:68:CB", "28:57:BE", "44:19:B6", "4C:BD:8F", "54:C4:15",
    "64:DB:8B", "8C:E7:48", "A4:14:37", "BC:AD:28", "C0:56:E3",
    "C4:2F:90", "D4:E8:53", "E4:D5:8B", "EC:A9:71",
}

BRAND_DEFAULTS: dict[str, dict[str, Any]] = {
    "imou": {
        "rtsp_port": 554,
        "onvif_port": 80,
        "user": "admin",
        "rtsp_main_path": "/cam/realmonitor?channel=1&subtype=0",
        "rtsp_sub_path": "/cam/realmonitor?channel=1&subtype=1",
        "ptz_path": "/onvif/ptz_service",
        "profile_token": "Profile_1",
    },
    "ezviz": {
        "rtsp_port": 554,
        "onvif_port": 80,
        "user": "admin",
        "rtsp_main_path": "/h264/ch1/main/av_stream",
        "rtsp_sub_path": "/h264/ch1/sub/av_stream",
        "ptz_path": "/onvif/ptz_service",
        "profile_token": "Profile_1",
    },
    "rtsp": {
        "rtsp_port": 554,
        "onvif_port": 80,
        "user": "admin",
        "rtsp_main_path": "/cam/realmonitor?channel=1&subtype=0",
        "rtsp_sub_path": "/cam/realmonitor?channel=1&subtype=1",
        "ptz_path": "/onvif/ptz_service",
        "profile_token": "Profile_1",
    },
}

_MAC_HEX_RE = re.compile(r"^[0-9A-F]{12}$")
_IPV4_RE = re.compile(r"^\d{1,3}(?:\.\d{1,3}){3}$")
_ID_RE = re.compile(r"^[a-z0-9][a-z0-9_]{0,47}$")


def chuan_hoa_id_cam(ten_hoac_id: str) -> str:
    """Chuyển tên hiển thị tiếng Việt (vd: 'Nhà 1') thành mã luồng an toàn (`nha_1`)."""
    s = ten_hoac_id.strip().replace("đ", "d").replace("Đ", "D")
    s = unicodedata.normalize("NFD", s)
    s = "".join(ch for ch in s if unicodedata.category(ch) != "Mn")
    s = s.lower()
    s = re.sub(r"[^a-z0-9]+", "_", s).strip("_")
    while s.endswith("_sd") and len(s) > 3:
        s = s[:-3].rstrip("_")
    if not s:
        return "cam_1"
    return s[:48].rstrip("_") or "cam_1"


def chuan_hoa_mac(raw: str | None) -> str:
    """Chuẩn hóa địa chỉ MAC về dạng `AA:BB:CC:DD:EE:FF`; trả rỗng nếu không hợp lệ."""
    if not raw:
        return ""
    hex_only = re.sub(r"[^0-9a-fA-F]", "", raw).upper()
    if not _MAC_HEX_RE.match(hex_only):
        return ""
    if hex_only in ("000000000000", "FFFFFFFFFFFF"):
        return ""
    return ":".join(hex_only[i : i + 2] for i in range(0, 12, 2))


def la_ipv4_hop_le(host: str) -> bool:
    h = host.strip()
    if not _IPV4_RE.match(h):
        return False
    try:
        ipaddress.IPv4Address(h)
        return True
    except ValueError:
        return False


def doan_hang_camera(mac: str = "", scopes_text: str = "") -> str:
    """Gợi ý hãng camera (`imou` | `ezviz` | `rtsp`) từ ONVIF scopes hoặc MAC OUI."""
    txt = scopes_text.lower()
    if any(k in txt for k in ("imou", "dahua", "lechange", "ipc-a", "ipc-c", "ipc-f", "ipc-g", "ipc-s", "ipc-t")):
        return "imou"
    if any(k in txt for k in ("ezviz", "hikvision", "cs-c", "cs-h", "cs-ty")):
        return "ezviz"
    m = chuan_hoa_mac(mac)
    if m:
        oui = m[:8]
        if oui in _OUI_IMOU:
            return "imou"
        if oui in _OUI_EZVIZ:
            return "ezviz"
    return "rtsp"


def chuan_hoa_duong_dan_rtsp(path: str, mac_dinh: str) -> str:
    p = path.strip()
    if not p:
        return mac_dinh
    if not p.startswith("/"):
        return "/" + p
    return p


@dataclass
class ManagedCamera:
    id: str
    name: str
    brand: str = "imou"
    host: str = ""
    mac: str = ""
    onvif_uuid: str = ""
    rtsp_port: int = 554
    onvif_port: int = 80
    user: str = "admin"
    password: str = ""
    rtsp_main_path: str = "/cam/realmonitor?channel=1&subtype=0"
    rtsp_sub_path: str = "/cam/realmonitor?channel=1&subtype=1"
    transcode_sd_h264: bool = False
    ptz_enabled: bool = True
    indoor: bool = True
    online: bool = False
    last_ip_sync_ts: int = 0

    def url_rtsp(self, sub: bool = False) -> str:
        """Tạo URL RTSP đầy đủ cho go2rtc (mật khẩu được mã hóa URL an toàn)."""
        if not self.host.strip():
            return ""
        defaults = BRAND_DEFAULTS.get(self.brand, BRAND_DEFAULTS["imou"])
        path = (
            chuan_hoa_duong_dan_rtsp(self.rtsp_sub_path, defaults["rtsp_sub_path"])
            if sub
            else chuan_hoa_duong_dan_rtsp(self.rtsp_main_path, defaults["rtsp_main_path"])
        )
        auth = ""
        if self.user:
            u = urllib.parse.quote(self.user, safe="")
            pw = urllib.parse.quote(self.password, safe="")
            auth = f"{u}:{pw}@" if self.password else f"{u}@"
        port = self.rtsp_port if 1 <= self.rtsp_port <= 65535 else 554
        return f"rtsp://{auth}{self.host.strip()}:{port}{path}"

    def go2rtc_sources(self) -> dict[str, str]:
        """Sinh cặp luồng `go2rtc`: luồng chính `<id>` (HD) và luồng phụ `<id>_sd` (nhẹ cho Tablet)."""
        main_url = self.url_rtsp(sub=False)
        if not main_url:
            return {}
        sub_url = self.url_rtsp(sub=True) or main_url
        sd_src = f"ffmpeg:{sub_url}#video=h264#audio=opus" if self.transcode_sd_h264 else sub_url
        return {
            self.id: main_url,
            f"{self.id}_sd": sd_src,
        }

    def to_storage_dict(self) -> dict[str, Any]:
        return {
            "id": self.id,
            "name": self.name,
            "brand": self.brand,
            "host": self.host,
            "mac": self.mac,
            "onvif_uuid": self.onvif_uuid,
            "rtsp_port": self.rtsp_port,
            "onvif_port": self.onvif_port,
            "user": self.user,
            "password": self.password,
            "rtsp_main_path": self.rtsp_main_path,
            "rtsp_sub_path": self.rtsp_sub_path,
            "transcode_sd_h264": self.transcode_sd_h264,
            "ptz_enabled": self.ptz_enabled,
            "indoor": self.indoor,
            "online": self.online,
            "last_ip_sync_ts": self.last_ip_sync_ts,
        }

    def to_public_dict(self) -> dict[str, Any]:
        """Bản rút gọn gửi lên app Android/Web — TUYỆT ĐỐI không chứa password."""
        return {
            "id": self.id,
            "name": self.name,
            "brand": self.brand,
            "host": self.host,
            "mac": self.mac,
            "onvif_uuid": self.onvif_uuid,
            "rtsp_port": self.rtsp_port,
            "onvif_port": self.onvif_port,
            "user": self.user,
            "has_password": bool(self.password),
            "rtsp_main_path": self.rtsp_main_path,
            "rtsp_sub_path": self.rtsp_sub_path,
            "transcode_sd_h264": self.transcode_sd_h264,
            "ptz_enabled": self.ptz_enabled,
            "indoor": self.indoor,
            "online": self.online,
            "last_ip_sync_ts": self.last_ip_sync_ts,
        }

    @classmethod
    def from_dict(cls, raw: dict[str, Any]) -> "ManagedCamera | None":
        if not isinstance(raw, dict):
            return None
        name = str(raw.get("name", "")).strip()
        cid = str(raw.get("id", "")).strip()
        if not cid and name:
            cid = chuan_hoa_id_cam(name)
        if not cid or not _ID_RE.match(cid):
            return None
        brand = str(raw.get("brand", "imou")).strip().lower()
        if brand not in BRAND_DEFAULTS:
            brand = "rtsp"
        defaults = BRAND_DEFAULTS[brand]
        try:
            rtsp_port = int(raw.get("rtsp_port", defaults["rtsp_port"]))
        except (TypeError, ValueError):
            rtsp_port = defaults["rtsp_port"]
        try:
            onvif_port = int(raw.get("onvif_port", defaults["onvif_port"]))
        except (TypeError, ValueError):
            onvif_port = defaults["onvif_port"]
        try:
            last_sync = int(raw.get("last_ip_sync_ts", 0))
        except (TypeError, ValueError):
            last_sync = 0
        return cls(
            id=cid,
            name=name or cid,
            brand=brand,
            host=str(raw.get("host", "")).strip(),
            mac=chuan_hoa_mac(str(raw.get("mac", ""))),
            onvif_uuid=str(raw.get("onvif_uuid", "")).strip(),
            rtsp_port=rtsp_port if 1 <= rtsp_port <= 65535 else 554,
            onvif_port=onvif_port if 1 <= onvif_port <= 65535 else 80,
            user=str(raw.get("user", defaults["user"])).strip() or "admin",
            password=str(raw.get("password", "")),
            rtsp_main_path=chuan_hoa_duong_dan_rtsp(
                str(raw.get("rtsp_main_path", "")), defaults["rtsp_main_path"]
            ),
            rtsp_sub_path=chuan_hoa_duong_dan_rtsp(
                str(raw.get("rtsp_sub_path", "")), defaults["rtsp_sub_path"]
            ),
            transcode_sd_h264=bool(raw.get("transcode_sd_h264", False)),
            ptz_enabled=bool(raw.get("ptz_enabled", True)),
            indoor=bool(raw.get("indoor", True)),
            online=bool(raw.get("online", False)),
            last_ip_sync_ts=last_sync,
        )


@dataclass
class DiscoveredCamera:
    ip: str
    mac: str = ""
    onvif_uuid: str = ""
    rtsp_port: int = 554
    onvif_port: int = 80
    brand_guess: str = "rtsp"
    model: str = ""
    source: str = "lan"

    def to_dict(self, already_added_id: str | None = None) -> dict[str, Any]:
        return {
            "ip": self.ip,
            "mac": self.mac,
            "onvif_uuid": self.onvif_uuid,
            "rtsp_port": self.rtsp_port,
            "onvif_port": self.onvif_port,
            "brand_guess": self.brand_guess,
            "model": self.model,
            "source": self.source,
            "already_added_id": already_added_id,
        }


# ---------------------------------------------------------------------------
# Dò LAN không cần thư viện ngoài: /proc/net/arp + ONVIF WS-Discovery + TCP 554
# ---------------------------------------------------------------------------


def doc_bang_arp(arp_path: Path = Path("/proc/net/arp")) -> dict[str, str]:
    """Đọc bảng ARP của Linux `/proc/net/arp` -> ánh xạ `{ip: MAC_CHUAN}`."""
    ket_qua: dict[str, str] = {}
    try:
        if not arp_path.exists():
            return ket_qua
        lines = arp_path.read_text(encoding="utf-8", errors="ignore").splitlines()
    except OSError:
        return ket_qua

    for line in lines[1:]:
        parts = line.split()
        if len(parts) < 4:
            continue
        ip = parts[0].strip()
        flags = parts[2].strip()
        mac = chuan_hoa_mac(parts[3])
        if flags == "0x0" or not mac or not la_ipv4_hop_le(ip):
            continue
        ket_qua[ip] = mac
    return ket_qua


def phan_tich_ws_discovery_xml(xml_bytes: bytes, source_ip: str = "") -> DiscoveredCamera | None:
    """Phân tích gói trả lời ONVIF WS-Discovery ProbeMatches -> lấy IP, cổng ONVIF, UUID, model."""
    try:
        root = ET.fromstring(xml_bytes)
    except ET.ParseError:
        return None

    xaddrs_text = ""
    scopes_text = ""
    uuid_text = ""
    for elem in root.iter():
        tag = elem.tag.split("}")[-1] if "}" in elem.tag else elem.tag
        text = (elem.text or "").strip()
        if not text:
            continue
        if tag == "XAddrs" and not xaddrs_text:
            xaddrs_text = text
        elif tag == "Scopes" and not scopes_text:
            scopes_text = text
        elif tag == "Address" and not uuid_text:
            uuid_text = text

    ip = source_ip.strip()
    onvif_port = 80
    for token in xaddrs_text.split():
        try:
            u = urllib.parse.urlparse(token)
            if u.hostname and la_ipv4_hop_le(u.hostname):
                ip = u.hostname
                if u.port:
                    onvif_port = int(u.port)
                break
        except Exception:
            continue

    if not ip or not la_ipv4_hop_le(ip):
        return None

    model = ""
    for sc in scopes_text.split():
        low = sc.lower()
        if "/hardware/" in low:
            model = urllib.parse.unquote(sc.split("/hardware/", 1)[1]).strip()
            break
        if "/name/" in low and not model:
            model = urllib.parse.unquote(sc.split("/name/", 1)[1]).strip()

    brand = doan_hang_camera(scopes_text=f"{scopes_text} {model}")
    return DiscoveredCamera(
        ip=ip,
        onvif_uuid=uuid_text,
        rtsp_port=554,
        onvif_port=onvif_port,
        brand_guess=brand,
        model=model,
        source="onvif",
    )


def quet_onvif_ws_discovery(timeout_sec: float = 2.0) -> list[DiscoveredCamera]:
    """Gửi gói UDP multicast ONVIF WS-Discovery (`239.255.255.250:3702`) tìm camera Imou/ONVIF trong LAN."""
    msg_id = f"uuid:{uuid.uuid4()}"
    probe = (
        '<?xml version="1.0" encoding="UTF-8"?>'
        '<e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope" '
        'xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing" '
        'xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery" '
        'xmlns:dn="http://www.onvif.org/ver10/network/wsdl">'
        "<e:Header>"
        f"<w:MessageID>{msg_id}</w:MessageID>"
        "<w:To>urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To>"
        "<w:Action>http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action>"
        "</e:Header>"
        "<e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body>"
        "</e:Envelope>"
    ).encode("utf-8")

    found: dict[str, DiscoveredCamera] = {}
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM, socket.IPPROTO_UDP)
    try:
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        sock.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_TTL, 2)
        sock.settimeout(0.4)
        sock.sendto(probe, ("239.255.255.250", 3702))
        deadline = time.monotonic() + max(0.5, timeout_sec)
        while time.monotonic() < deadline:
            try:
                data, addr = sock.recvfrom(65535)
            except socket.timeout:
                continue
            except OSError:
                break
            cam = phan_tich_ws_discovery_xml(data, source_ip=addr[0])
            if cam and cam.ip not in found:
                found[cam.ip] = cam
    except OSError as e:
        log.debug("WS-Discovery không chạy được trên môi trường này: %s", e)
    finally:
        sock.close()
    return list(found.values())


def kiem_tra_cong_tcp(host: str, port: int, timeout_sec: float = 0.4) -> bool:
    """Thử bắt tay TCP nhanh tới `host:port` (đồng thời kích hoạt Linux cập nhật bảng ARP)."""
    if not host:
        return False
    sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    try:
        sock.settimeout(timeout_sec)
        return sock.connect_ex((host, int(port))) == 0
    except OSError:
        return False
    finally:
        sock.close()


def suy_doan_subnet_lan(goi_y: str = "", extra_hosts: list[str] | None = None) -> str:
    """Xác định dải mạng `/24` cần quét (ưu tiên cấu hình LAN_SUBNET, sau đó tự lấy từ IP máy chủ)."""
    if goi_y.strip():
        try:
            net = ipaddress.IPv4Network(goi_y.strip(), strict=False)
            return str(net)
        except ValueError:
            pass

    for h in extra_hosts or []:
        if la_ipv4_hop_le(h) and not h.startswith("127."):
            parts = h.split(".")
            return f"{parts[0]}.{parts[1]}.{parts[2]}.0/24"

    # Hỏi IP xuất mạng cục bộ mà không gửi gói tin thật
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        sock.connect(("192.168.1.1", 80))
        local_ip = sock.getsockname()[0]
        if la_ipv4_hop_le(local_ip) and not local_ip.startswith("127."):
            parts = local_ip.split(".")
            return f"{parts[0]}.{parts[1]}.{parts[2]}.0/24"
    except OSError:
        pass
    finally:
        sock.close()

    return "192.168.1.0/24"


def quet_cong_rtsp_subnet(
    subnet_cidr: str,
    port: int = 554,
    timeout_sec: float = 0.35,
    max_workers: int = 48,
) -> list[str]:
    """Quét song song cổng RTSP (554) trên toàn dải /24 (~2 giây) — đồng thời làm tươi bảng ARP."""
    try:
        net = ipaddress.IPv4Network(subnet_cidr, strict=False)
    except ValueError:
        return []

    hosts = [str(ip) for ip in net.hosts()]
    if len(hosts) > 512:
        hosts = hosts[:254]

    mo: list[str] = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=max_workers) as pool:
        futs = {pool.submit(kiem_tra_cong_tcp, ip, port, timeout_sec): ip for ip in hosts}
        for fut in concurrent.futures.as_completed(futs):
            ip = futs[fut]
            try:
                if fut.result():
                    mo.append(ip)
            except Exception:
                continue
    return sorted(mo, key=lambda x: tuple(int(p) for p in x.split(".")))


# ---------------------------------------------------------------------------
# Bộ quản lý chính: Lưu trữ + Đồng bộ go2rtc + Tự dò IP theo MAC/ONVIF
# ---------------------------------------------------------------------------


class QuanLyCameraDong:
    """Quản lý các camera LAN (Imou/Ezviz/RTSP) không cần IP tĩnh."""

    def __init__(
        self,
        cfg: Any,
        storage_path: Path | None = None,
        go2rtc_http_fn: Callable[[str, str], tuple[int, str]] | None = None,
        arp_reader: Callable[[], dict[str, str]] | None = None,
        ws_discovery_fn: Callable[[], list[DiscoveredCamera]] | None = None,
        tcp_probe_fn: Callable[[str, int, float], bool] | None = None,
        subnet_scanner_fn: Callable[[str, int], list[str]] | None = None,
        on_ptz_update: Callable[[ManagedCamera], None] | None = None,
        on_ptz_delete: Callable[[str], None] | None = None,
    ) -> None:
        self.cfg = cfg
        self.storage_path = storage_path or (Path(cfg.data_dir) / "managed_cameras.json")
        self._go2rtc_http = go2rtc_http_fn or self._goi_go2rtc_that
        self._arp_reader = arp_reader or doc_bang_arp
        self._ws_discovery = ws_discovery_fn or (lambda: quet_onvif_ws_discovery(timeout_sec=2.0))
        self._tcp_probe = tcp_probe_fn or kiem_tra_cong_tcp
        self._subnet_scanner = subnet_scanner_fn or (
            lambda cidr, port: quet_cong_rtsp_subnet(cidr, port=port)
        )
        self._on_ptz_update = on_ptz_update
        self._on_ptz_delete = on_ptz_delete

        self._lock = threading.Lock()
        self.cameras: dict[str, ManagedCamera] = {}
        self._nap_tu_file()

    # ---- Lưu / Đọc file cấu hình (chmod 600) ----

    def _nap_tu_file(self) -> None:
        if not self.storage_path.exists():
            return
        try:
            raw = json.loads(self.storage_path.read_text(encoding="utf-8"))
        except Exception as e:
            log.warning("Không đọc được %s: %s", self.storage_path, e)
            return
        items = raw.get("cameras", raw) if isinstance(raw, dict) else raw
        if isinstance(items, dict):
            iterable = items.values()
        elif isinstance(items, list):
            iterable = items
        else:
            return
        loaded: dict[str, ManagedCamera] = {}
        for item in iterable:
            cam = ManagedCamera.from_dict(item)
            if cam:
                loaded[cam.id] = cam
        with self._lock:
            self.cameras = loaded
        if loaded:
            log.info("Đã nạp %d camera quản lý động từ %s", len(loaded), self.storage_path)

    def _luu_ra_file(self) -> None:
        with self._lock:
            payload = {
                "version": 1,
                "cameras": [c.to_storage_dict() for c in sorted(self.cameras.values(), key=lambda x: x.id)],
            }
        self.storage_path.parent.mkdir(parents=True, exist_ok=True)
        tmp = self.storage_path.with_suffix(".json.tmp")
        tmp.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
        try:
            os.chmod(tmp, 0o600)
        except OSError:
            pass
        os.replace(tmp, self.storage_path)
        try:
            os.chmod(self.storage_path, 0o600)
        except OSError:
            pass

    # ---- Truy vấn danh sách & nhãn hiển thị ----

    def danh_sach_cong_khai(self) -> list[dict[str, Any]]:
        with self._lock:
            return [c.to_public_dict() for c in sorted(self.cameras.values(), key=lambda x: x.id)]

    def bang_nhan_hien_thi(self) -> dict[str, str]:
        """Ánh xạ `{stream_id: 'Nhà 1'}` để gửi lên Android/Web qua MQTT & HTTP."""
        with self._lock:
            return {c.id: c.name for c in self.cameras.values() if c.name}

    def lay_cam(self, cam_id: str) -> ManagedCamera | None:
        with self._lock:
            return self.cameras.get(cam_id.strip())

    # ---- Quét LAN & tự đối chiếu MAC / ONVIF UUID ----

    def _subnet_hien_tai(self) -> str:
        lan_cfg = getattr(self.cfg, "lan_subnet", "") or ""
        with self._lock:
            hosts = [c.host for c in self.cameras.values() if c.host]
        return suy_doan_subnet_lan(lan_cfg, extra_hosts=hosts)

    def quet_lan_camera(self) -> list[dict[str, Any]]:
        """Quét LAN kết hợp ONVIF WS-Discovery + quét cổng RTSP 554 + bảng ARP lấy MAC cố định."""
        ket_qua: dict[str, DiscoveredCamera] = {}

        # 1. ONVIF WS-Discovery (Imou trả về nhanh kèm UUID & model)
        try:
            for item in self._ws_discovery():
                ket_qua[item.ip] = item
        except Exception as e:
            log.debug("Lỗi WS-Discovery: %s", e)

        # 2. Quét cổng RTSP 554 toàn mạng LAN /24 (vừa tìm cam tắt ONVIF, vừa làm tươi ARP)
        subnet = self._subnet_hien_tai()
        try:
            rtsp_ips = self._subnet_scanner(subnet, 554)
        except Exception as e:
            log.debug("Lỗi quét subnet %s: %s", subnet, e)
            rtsp_ips = []

        # 3. Đọc bảng ARP để gắn MAC cố định cho từng IP tìm được
        arp_map = self._arp_reader()
        for ip in rtsp_ips:
            mac = arp_map.get(ip, "")
            if ip in ket_qua:
                if mac and not ket_qua[ip].mac:
                    ket_qua[ip].mac = mac
                if ket_qua[ip].brand_guess == "rtsp":
                    ket_qua[ip].brand_guess = doan_hang_camera(mac=mac, scopes_text=ket_qua[ip].model)
            else:
                ket_qua[ip] = DiscoveredCamera(
                    ip=ip,
                    mac=mac,
                    rtsp_port=554,
                    onvif_port=80,
                    brand_guess=doan_hang_camera(mac=mac),
                    source="rtsp_554",
                )

        # Gắn MAC bổ sung cho cam tìm thấy qua ONVIF nhưng chưa có MAC
        for ip, cam in ket_qua.items():
            if not cam.mac and ip in arp_map:
                cam.mac = arp_map[ip]
                if cam.brand_guess == "rtsp":
                    cam.brand_guess = doan_hang_camera(mac=cam.mac, scopes_text=cam.model)

        with self._lock:
            existing = list(self.cameras.values())

        def tim_id_da_them(d: DiscoveredCamera) -> str | None:
            for c in existing:
                if d.mac and c.mac and d.mac == c.mac:
                    return c.id
                if d.onvif_uuid and c.onvif_uuid and d.onvif_uuid == c.onvif_uuid:
                    return c.id
                if d.ip and c.host == d.ip:
                    return c.id
            return None

        ds_sap = sorted(
            ket_qua.values(),
            key=lambda x: (
                0 if x.brand_guess == "imou" else 1 if x.brand_guess == "ezviz" else 2,
                tuple(int(p) for p in x.ip.split(".")) if la_ipv4_hop_le(x.ip) else (999,),
            ),
        )
        return [d.to_dict(already_added_id=tim_id_da_them(d)) for d in ds_sap]

    # ---- Thêm / Sửa / Xóa camera quản lý ----

    def luu_camera(self, data: dict[str, Any]) -> dict[str, Any]:
        """Thêm mới hoặc cập nhật camera Imou/Ezviz/RTSP, tự lấy MAC cố định và đồng bộ vào go2rtc."""
        name = str(data.get("name", "")).strip()
        if not name:
            return {"ok": False, "message": "Vui lòng nhập tên camera (ví dụ: Nhà 1)."}

        raw_id = str(data.get("id", "")).strip()
        cam_id = chuan_hoa_id_cam(raw_id) if raw_id else chuan_hoa_id_cam(name)
        brand = str(data.get("brand", "imou")).strip().lower()
        if brand not in BRAND_DEFAULTS:
            brand = "rtsp"
        defaults = BRAND_DEFAULTS[brand]

        with self._lock:
            cu = self.cameras.get(cam_id)

        host = str(data.get("host", "")).strip() or (cu.host if cu else "")
        mac = chuan_hoa_mac(str(data.get("mac", ""))) or (cu.mac if cu else "")
        onvif_uuid = str(data.get("onvif_uuid", "")).strip() or (cu.onvif_uuid if cu else "")

        if not host and not mac and not onvif_uuid:
            return {
                "ok": False,
                "message": "Cần nhập IP hiện tại của camera hoặc bấm Quét LAN để tự tìm theo MAC.",
            }

        # Giữ lại mật khẩu cũ nếu người dùng đang sửa thông tin khác và để trống mật khẩu
        raw_pass = data.get("password")
        if raw_pass is None or (isinstance(raw_pass, str) and raw_pass == "" and cu is not None):
            password = cu.password if cu else ""
        else:
            password = str(raw_pass)

        try:
            rtsp_port = int(data.get("rtsp_port", cu.rtsp_port if cu else defaults["rtsp_port"]))
        except (TypeError, ValueError):
            rtsp_port = defaults["rtsp_port"]
        try:
            onvif_port = int(data.get("onvif_port", cu.onvif_port if cu else defaults["onvif_port"]))
        except (TypeError, ValueError):
            onvif_port = defaults["onvif_port"]

        user = str(data.get("user", cu.user if cu else defaults["user"])).strip() or "admin"
        main_path = chuan_hoa_duong_dan_rtsp(
            str(data.get("rtsp_main_path", "")),
            cu.rtsp_main_path if (cu and cu.brand == brand) else defaults["rtsp_main_path"],
        )
        sub_path = chuan_hoa_duong_dan_rtsp(
            str(data.get("rtsp_sub_path", "")),
            cu.rtsp_sub_path if (cu and cu.brand == brand) else defaults["rtsp_sub_path"],
        )

        # Nếu chỉ có MAC/UUID mà chưa có IP -> dò LAN ngay để lấy IP hiện tại
        if not host and (mac or onvif_uuid):
            found = self.quet_lan_camera()
            for f in found:
                if (mac and f.get("mac") == mac) or (onvif_uuid and f.get("onvif_uuid") == onvif_uuid):
                    host = str(f["ip"])
                    if not mac and f.get("mac"):
                        mac = str(f["mac"])
                    if not onvif_uuid and f.get("onvif_uuid"):
                        onvif_uuid = str(f["onvif_uuid"])
                    break
            if not host:
                return {
                    "ok": False,
                    "message": f"Chưa tìm thấy camera có MAC {mac or onvif_uuid} trong mạng LAN. Kiểm tra nguồn điện/Wi-Fi camera.",
                }

        # Thử kết nối nhanh tới cổng RTSP để vừa kiểm tra vừa ép Linux ghi MAC vào bảng ARP
        online = self._tcp_probe(host, rtsp_port, 0.8) if la_ipv4_hop_le(host) else False
        if not mac and la_ipv4_hop_le(host):
            arp = self._arp_reader()
            if host in arp:
                mac = arp[host]

        cam = ManagedCamera(
            id=cam_id,
            name=name,
            brand=brand,
            host=host,
            mac=mac,
            onvif_uuid=onvif_uuid,
            rtsp_port=rtsp_port if 1 <= rtsp_port <= 65535 else 554,
            onvif_port=onvif_port if 1 <= onvif_port <= 65535 else 80,
            user=user,
            password=password,
            rtsp_main_path=main_path,
            rtsp_sub_path=sub_path,
            transcode_sd_h264=bool(data.get("transcode_sd_h264", cu.transcode_sd_h264 if cu else False)),
            ptz_enabled=bool(data.get("ptz_enabled", cu.ptz_enabled if cu else (brand in ("imou", "ezviz")))),
            indoor=bool(data.get("indoor", cu.indoor if cu else True)),
            online=online,
            last_ip_sync_ts=int(time.time()),
        )

        with self._lock:
            self.cameras[cam.id] = cam
        self._luu_ra_file()

        ok_g2, err_g2 = self._dong_bo_mot_cam_go2rtc(cam)
        if cam.ptz_enabled and self._on_ptz_update:
            self._on_ptz_update(cam)
        elif not cam.ptz_enabled and self._on_ptz_delete:
            self._on_ptz_delete(cam.id)

        mac_note = f" (đã khóa MAC {cam.mac} để tự dò lại IP khi mất điện)" if cam.mac else " (chưa đọc được MAC — hãy bấm Dò lại IP khi cam online)"
        if not ok_g2:
            return {
                "ok": False,
                "camera": cam.to_public_dict(),
                "message": f"Đã lưu '{cam.name}' nhưng chưa đẩy được sang go2rtc: {err_g2}",
            }
        return {
            "ok": True,
            "camera": cam.to_public_dict(),
            "message": f"Đã lưu camera '{cam.name}' ({cam.host}){mac_note}.",
        }

    def xoa_camera(self, cam_id: str) -> dict[str, Any]:
        cid = cam_id.strip()
        if not cid:
            return {"ok": False, "message": "Thiếu mã camera cần xóa."}
        with self._lock:
            cam = self.cameras.pop(cid, None)
        if cam is None:
            return {"ok": False, "message": f"Không tìm thấy camera '{cid}' trong danh sách quản lý."}
        self._luu_ra_file()
        self._xoa_cam_khoi_go2rtc(cid)
        if self._on_ptz_delete:
            self._on_ptz_delete(cid)
        return {"ok": True, "id": cid, "message": f"Đã xóa camera '{cam.name}' ({cid})."}

    # ---- Đồng bộ go2rtc & Tự động dò lại IP khi DHCP đổi IP ----

    def _goi_go2rtc_that(self, method: str, path_and_query: str) -> tuple[int, str]:
        url = f"{self.cfg.go2rtc_http_base()}{path_and_query}"
        req = urllib.request.Request(url, method=method)
        if self.cfg.go2rtc_user:
            tho = f"{self.cfg.go2rtc_user}:{self.cfg.go2rtc_pass}".encode("utf-8")
            req.add_header("Authorization", "Basic " + base64.b64encode(tho).decode("ascii"))
        try:
            with urllib.request.urlopen(req, timeout=6.0) as resp:
                return int(resp.status), resp.read().decode("utf-8", errors="ignore")
        except urllib.error.HTTPError as e:
            return int(e.code), e.read().decode("utf-8", errors="ignore")
        except Exception as e:
            return 0, str(e)

    def _dong_bo_mot_cam_go2rtc(self, cam: ManagedCamera) -> tuple[bool, str]:
        sources = cam.go2rtc_sources()
        if not sources:
            return False, "Thiếu địa chỉ IP/RTSP"
        for stream_name, src_url in sources.items():
            q = urllib.parse.urlencode({"name": stream_name, "src": src_url})
            status, body = self._go2rtc_http("PUT", f"/api/streams?{q}")
            if not (200 <= status < 300):
                return False, f"go2rtc trả mã {status}: {body[:120]}"
        return True, ""

    def _xoa_cam_khoi_go2rtc(self, cam_id: str) -> None:
        for stream_name in (cam_id, f"{cam_id}_sd"):
            q = urllib.parse.urlencode({"src": stream_name})
            self._go2rtc_http("DELETE", f"/api/streams?{q}")

    def dong_bo_tat_ca_vao_go2rtc(self, hien_co_go2rtc: set[str] | None = None) -> int:
        """Đảm bảo mọi camera quản lý đều đã đăng ký trong go2rtc & PTZ (phòng khi go2rtc vừa khởi động lại)."""
        with self._lock:
            ds = list(self.cameras.values())
        if not ds:
            return 0

        da_day = 0
        for cam in ds:
            if not cam.host:
                continue
            if cam.ptz_enabled and self._on_ptz_update:
                self._on_ptz_update(cam)
            can_day = hien_co_go2rtc is None or (cam.id not in hien_co_go2rtc) or (f"{cam.id}_sd" not in hien_co_go2rtc)
            if not can_day:
                continue
            ok, err = self._dong_bo_mot_cam_go2rtc(cam)
            if ok:
                da_day += 1
                log.info("Đã đồng bộ luồng động '%s' (%s) sang go2rtc", cam.id, cam.host)
            else:
                log.warning("Chưa đồng bộ được '%s' sang go2rtc: %s", cam.id, err)
        return da_day

    def kiem_tra_cam_dung_ip(self, cam: ManagedCamera, arp_map: dict[str, str] | None = None) -> bool:
        """Kiểm tra `cam.host` còn mở cổng RTSP VÀ đúng MAC cố định (tránh nhầm máy khác chiếm IP cũ)."""
        if not cam.host or not la_ipv4_hop_le(cam.host):
            return False
        if not self._tcp_probe(cam.host, cam.rtsp_port, 0.7):
            return False
        if cam.mac:
            arp = arp_map if arp_map is not None else self._arp_reader()
            mac_hien_tai = arp.get(cam.host, "")
            if mac_hien_tai and mac_hien_tai != cam.mac:
                log.warning(
                    "[%s] IP cũ %s hiện thuộc MAC %s (không khớp %s) -> cần dò IP mới!",
                    cam.id,
                    cam.host,
                    mac_hien_tai,
                    cam.mac,
                )
                return False
        return True

    def tu_dong_cap_nhat_ip(self, bat_buoc_quet: bool = False) -> dict[str, Any]:
        """Kiểm tra tất cả camera quản lý; nếu mất kết nối hoặc lệch MAC thì tự quét LAN cập nhật IP mới."""
        with self._lock:
            ds = list(self.cameras.values())
        if not ds:
            return {"ok": True, "checked": 0, "updated": [], "message": "Chưa có camera quản lý nào."}

        arp_truoc = self._arp_reader()
        can_do: list[ManagedCamera] = []
        thay_doi_luu = False

        for cam in ds:
            song = self.kiem_tra_cam_dung_ip(cam, arp_map=arp_truoc)
            if song:
                # Nếu trước đây chưa có MAC mà giờ đọc được từ ARP -> khóa lại luôn!
                if not cam.mac and cam.host in arp_truoc:
                    cam.mac = arp_truoc[cam.host]
                    thay_doi_luu = True
                if not cam.online:
                    cam.online = True
                    thay_doi_luu = True
            else:
                if cam.online:
                    cam.online = False
                    thay_doi_luu = True
                if cam.mac or cam.onvif_uuid:
                    can_do.append(cam)

        if bat_buoc_quet and not can_do:
            can_do = [c for c in ds if c.mac or c.onvif_uuid]

        updated: list[dict[str, str]] = []
        if can_do:
            # Quét nhanh LAN để tìm lại IP mới theo MAC hoặc ONVIF UUID
            found = self.quet_lan_camera()
            by_mac = {f["mac"]: f for f in found if f.get("mac")}
            by_uuid = {f["onvif_uuid"]: f for f in found if f.get("onvif_uuid")}

            for cam in can_do:
                match = None
                if cam.mac and cam.mac in by_mac:
                    match = by_mac[cam.mac]
                elif cam.onvif_uuid and cam.onvif_uuid in by_uuid:
                    match = by_uuid[cam.onvif_uuid]
                if not match:
                    continue

                new_ip = str(match["ip"])
                old_ip = cam.host
                cam.online = True
                cam.last_ip_sync_ts = int(time.time())
                if not cam.mac and match.get("mac"):
                    cam.mac = str(match["mac"])
                if not cam.onvif_uuid and match.get("onvif_uuid"):
                    cam.onvif_uuid = str(match["onvif_uuid"])

                if new_ip != old_ip:
                    log.info(
                        "[%s] Phát hiện đổi IP DHCP: %s -> %s (khớp MAC %s / UUID %s)",
                        cam.id,
                        old_ip,
                        new_ip,
                        cam.mac,
                        cam.onvif_uuid,
                    )
                    cam.host = new_ip
                    thay_doi_luu = True
                    self._dong_bo_mot_cam_go2rtc(cam)
                    if cam.ptz_enabled and self._on_ptz_update:
                        self._on_ptz_update(cam)
                    updated.append({"id": cam.id, "name": cam.name, "old_ip": old_ip, "new_ip": new_ip})
                else:
                    thay_doi_luu = True
                    self._dong_bo_mot_cam_go2rtc(cam)

        if thay_doi_luu:
            self._luu_ra_file()

        if updated:
            tom_tat = ", ".join(f"{u['name']} ({u['old_ip']} -> {u['new_ip']})" for u in updated)
            msg = f"Đã tự cập nhật IP mới cho: {tom_tat}."
        else:
            msg = f"Đã kiểm tra {len(ds)} camera — chưa phát hiện thay đổi IP."
        return {"ok": True, "checked": len(ds), "updated": updated, "message": msg}
