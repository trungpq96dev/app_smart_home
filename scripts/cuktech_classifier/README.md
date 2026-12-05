# cuktech_classifier — Nhận diện thiết bị đang sạc trên CUKTECH 10 Ultra

Dịch vụ Node.js phân loại thiết bị theo chữ ký dòng/áp cả phiên sạc (**Stateful Session Profiling**) kết hợp nhớ theo cổng (`port_profiles.json`) và hỗ trợ đặt tên tùy chỉnh (**Custom Alias**) qua MQTT.

## Các tối ưu đã áp dụng

1. **Chống ghi đĩa liên tục:** Chỉ đánh dấu dirty khi `lastConfirmedDevice` hoặc `protocolFamily` thực sự đổi, dùng **debounce 1.5s** và **atomic write** (`.tmp` → `rename`), tự `flushProfilesSync()` khi nhận `SIGINT`/`SIGTERM`.
2. **Xử lý đầu vào an toàn & mở rộng giao thức:** An toàn với `protocol: null/undefined/idle`, số `NaN`/âm, hỗ trợ `Xiaomi/Mi/MIPPS`, `UFCS`, `PPS`, `QC`, `AFC`, `FCP/SCP`, `PD` (MacBook / iPad / iPhone Pro / iPhone thường), và `5V` (AirPods / Watch / USB 5V).
3. **Cập nhật ngay `state` khi nhận `set_profile`:** Khi app gửi `{"alias": "..."}` hoặc `{"clearAlias": true}` lên `cuktech/charger/<port>/set_profile`, dịch vụ ghi đĩa ngay và **publish ngay** `cuktech/charger/<port>/state` (retained) kể cả khi cổng đang sạc ổn định hoặc đang trống.
4. **Chạy được cả 2 chế độ:**
   - **Standalone sidecar** ngay cạnh `cuktech-ble-server` hiện có trên `serverubuntu` (tự subscribe `cuktech/charger/port/+` và `cuktech/charger/status`).
   - **Module nhúng** (`require('./cuktech_classifier')`) cho server BLE Node.js riêng.

## Cài đặt & chạy trên `serverubuntu`

```bash
scp -r scripts/cuktech_classifier serverubuntu@192.168.1.50:~/
ssh serverubuntu@192.168.1.50
cd ~/cuktech_classifier
npm install --omit=dev
cp cau_hinh.mau.env .env && nano .env && chmod 600 .env
node cuktech_classifier.js
```

## Chạy kiểm thử

```bash
node --test cuktech_classifier.test.js
```

## MQTT Topics

- **Publish trạng thái (retained):** `cuktech/charger/<c1|c2|c3|a>/state`
- **Subscribe đặt/xóa tên tùy chỉnh:** `cuktech/charger/<c1|c2|c3|a>/set_profile`
  - Đặt tên: `{"alias": "iPhone 16 Plus của tôi"}`
  - Xóa tên cố định (quay về tự nhận diện): `{"clearAlias": true}`
