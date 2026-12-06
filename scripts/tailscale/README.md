# Tailscale 4G — Xem SmartHome & Camera HD qua 4G như cùng mạng LAN

Giải pháp tối ưu nhất để điện thoại dùng **4G** truy cập `serverubuntu` (`192.168.1.50`) với tốc độ mở camera nhanh nhất, giữ nguyên độ nét gốc (WebRTC P2P qua WireGuard UDP) và **không mở bất kỳ cổng nào trên router TP-Link ra Internet**.

## 1. Cài đặt trên `serverubuntu` (chạy 1 lần duy nhất)

Từ máy Windows cùng mạng LAN:

```bash
scp -r scripts/tailscale serverubuntu@192.168.1.50:~/
ssh serverubuntu@192.168.1.50
cd ~/tailscale
sed -i 's/\r$//' setup_tailscale_server.sh
chmod +x setup_tailscale_server.sh
sudo ./setup_tailscale_server.sh
```

Script sẽ tự động:
1. Bật `net.ipv4.ip_forward = 1` và `net.ipv6.conf.all.forwarding = 1` (bắt buộc cho Subnet Router).
2. Bật tối ưu `ethtool rx-udp-gro-forwarding on` giúp luồng video WebRTC qua 4G mượt và ít trễ nhất.
3. Cài đặt & bật `tailscaled`, quảng bá dải mạng `192.168.1.0/24`.
4. Nếu UFW đang bật, tự cho phép lưu lượng qua `tailscale0`.

## 2. Duyệt tuyến trên Tailscale Admin Console (chạy 1 lần duy nhất)

Mở <https://login.tailscale.com/admin/machines>:
1. Ở dòng máy **`serverubuntu`** → bấm menu `...` → **Edit route settings** → tích bật **`192.168.1.0/24`**.
2. Ở menu `...` → chọn **Disable key expiry** để server không bao giờ bị ngắt phiên sau 180 ngày.

> **Mẹo kiểm tra camera WebRTC nhanh tối đa trên 4G:**
> Đảm bảo container `go2rtc` trên `serverubuntu` đang chạy `network_mode: host` (mặc định sẽ tự mở cổng UDP WebRTC trên cả `192.168.1.50` lẫn `tailscale0`). Nếu `go2rtc` chạy mạng bridge riêng, hãy thêm IP Tailscale (`100.x.y.z:8555`) vào mục `webrtc: candidates:` trong `go2rtc.yaml`.

## 3. Cài trên điện thoại (Android / iPhone)

1. Tải app **Tailscale** chính chủ từ CH Play / App Store và đăng nhập cùng tài khoản.
2. Gạt nút **Active / Bật** (chạy nền rất nhẹ, không cần thao tác lại).
3. Mở app **SmartHome** bằng 4G:
   - Giữ nguyên toàn bộ địa chỉ `192.168.1.50` (MQTT `1883`, Camera `1984`, Đầu ghi `1985`). Ra ngoài dùng 4G hay về nhà bắt WiFi đều không phải đổi cài đặt.
   - Trên màn **Camera → Trực tiếp**, bấm nút **HD / SD** để chọn **HD** (xem nét hết cỡ trên điện thoại) hoặc **SD** (nhẹ băng thông khi sóng 4G yếu / chạy trên Tab A7 Lite).
