#!/usr/bin/env bash
set -euo pipefail

# =============================================================================
# SmartHome — Cài đặt & tối ưu Tailscale Subnet Router trên serverubuntu
#
# Mục tiêu:
#   - Cho điện thoại dùng 4G truy cập đúng dải LAN 192.168.1.0/24 (192.168.1.50)
#     như đang bắt WiFi ở nhà, KHÔNG mở cổng router ra Internet.
#   - Tối ưu UDP GRO forwarding trên Linux để xem camera go2rtc (WebRTC) qua 4G
#     đạt độ trễ thấp nhất và độ nét HD ổn định.
#
# Cách chạy trên serverubuntu:
#   chmod +x setup_tailscale_server.sh
#   sudo ./setup_tailscale_server.sh
#
# Tuỳ chọn đổi dải mạng LAN nếu router không dùng 192.168.1.0/24:
#   sudo LAN_SUBNET="192.168.0.0/24" ./setup_tailscale_server.sh
# =============================================================================

LAN_SUBNET="${LAN_SUBNET:-192.168.1.0/24}"

if [[ "${EUID}" -ne 0 ]]; then
  echo "[LOI] Vui long chay bang sudo: sudo $0" >&2
  exit 1
fi

echo "==> [1/5] Bat IP forwarding (bat buoc cho Tailscale Subnet Router)..."
cat >/etc/sysctl.d/99-tailscale.conf <<'EOF'
net.ipv4.ip_forward = 1
net.ipv6.conf.all.forwarding = 1
EOF
sysctl -p /etc/sysctl.d/99-tailscale.conf

echo "==> [2/5] Toi uu UDP GRO forwarding cho WebRTC camera muot tren 4G..."
NETDEV="$(ip -o route get 8.8.8.8 2>/dev/null | cut -f 5 -d " " || true)"
if [[ -n "${NETDEV}" ]] && command -v ethtool >/dev/null 2>&1; then
  ethtool -K "${NETDEV}" rx-udp-gro-forwarding on rx-gro-list off 2>/dev/null || true
  if [[ -d /etc/networkd-dispatcher/routable.d ]]; then
    cat >/etc/networkd-dispatcher/routable.d/50-tailscale <<EOF
#!/bin/sh
ethtool -K ${NETDEV} rx-udp-gro-forwarding on rx-gro-list off || true
EOF
    chmod 755 /etc/networkd-dispatcher/routable.d/50-tailscale
    echo "    Da luu toi uu UDP GRO cho card mang: ${NETDEV}"
  fi
else
  echo "    Bo qua ethtool (chua cai ethtool hoac khong xac dinh duoc NIC). Co the cai them: sudo apt install -y ethtool"
fi

echo "==> [3/5] Cai dat Tailscale (neu chua co)..."
if ! command -v tailscale >/dev/null 2>&1; then
  curl -fsSL https://tailscale.com/install.sh | sh
else
  echo "    Tailscale da co san: $(tailscale version | head -n 1)"
fi
systemctl enable --now tailscaled

echo "==> [4/5] Kiem tra tuong lua UFW (neu dang bat)..."
if command -v ufw >/dev/null 2>&1 && ufw status 2>/dev/null | grep -qi "Status: active"; then
  echo "    UFW dang bat -> cho phep luu luong qua giao dien tailscale0..."
  ufw allow in on tailscale0 comment "SmartHome Tailscale VPN" || true
  ufw route allow in on tailscale0 out on "${NETDEV:-eth0}" comment "Tailscale Subnet Router" || true
else
  echo "    UFW dang tat hoac chua cai -> khong bi chan."
fi

echo "==> [5/5] Ket noi Tailscale & quang ba dai LAN ${LAN_SUBNET}..."
echo "    (Neu lan dau cai, hay mo link dang nhap hien ra ben duoi tren trinh duyet)"
tailscale up \
  --advertise-routes="${LAN_SUBNET}" \
  --accept-dns=false \
  --snat-subnet-routes=true

TS_IP="$(tailscale ip -4 2>/dev/null | head -n 1 || true)"

echo ""
echo "============================================================================="
echo " HOAN TAT CAI TAILSCALE TREN SERVERUBUNTU"
echo "============================================================================="
echo " IP Tailscale cua serverubuntu : ${TS_IP:-<chua lay duoc>}"
echo " Dai LAN da quang ba           : ${LAN_SUBNET}"
echo ""
echo " Kiem tra nhanh cac cong SmartHome dang mo tren server:"
for p in 1883 1984 1985 3080; do
  if ss -lnt 2>/dev/null | grep -q ":${p} "; then
    echo "   [OK]   Cong ${p} dang chay"
  else
    echo "   [CHUA] Cong ${p} chua thay mo"
  fi
done
echo ""
echo " 2 BUOC BAT BUOC TREN TRANG QUAN TRI TAILSCALE (https://login.tailscale.com/admin/machines):"
echo "   1. Bam vao may serverubuntu -> Edit route settings -> BAT '${LAN_SUBNET}'"
echo "   2. Bam dau 3 cham (...) -> 'Disable key expiry' (de khong bi het han sau 180 ngay)"
echo ""
echo " TREN DIEN THOAI (Android / iPhone):"
echo "   1. Cai app Tailscale (CH Play / App Store), dang nhap CUNG tai khoan."
echo "   2. Gat nut BAT Tailscale."
echo "   3. Mo app SmartHome -> giu nguyen IP 192.168.1.50 (hoac dung ${TS_IP:-100.x.y.z})."
echo "      Bam nut 'HD' tren man Camera de xem net toi da qua 4G!"
echo "============================================================================="
