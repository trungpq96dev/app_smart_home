# Hướng Dẫn Sao Lưu & Dựng Lại Bản Clone `serverubuntu`

Tài liệu lưu trữ cách tạo bản backup và phục hồi **y hệt** máy chủ `serverubuntu` (`192.168.1.50`) sang một máy Ubuntu mới khi máy cũ hỏng hoặc cần chuyển máy.

> **⚠️ LƯU Ý BẢO MẬT:** Gói backup `.tar` chứa toàn bộ mật khẩu `.env`, `go2rtc.yaml`, khóa SSH và cơ sở dữ liệu — **KHÔNG** lưu gói `.tar` trong repo Git này. Bản backup được lưu riêng tại `C:\Backups\serverubuntu\` trên máy Windows và bộ script cài sẵn tại `~/server-backup-kit/` trên `serverubuntu`.

---

## 1. Vị trí các tệp

- **Trên máy Windows:** `C:\Backups\serverubuntu\`
  - `serverubuntu-backup-YYYYMMDD-HHMMSS.tar` + `.tar.sha256`
  - `kit\backup.sh`, `kit\restore.sh`, `HUONG-DAN-BACKUP-RESTORE.md`
- **Trên `serverubuntu`:** `~/server-backup-kit/` (`backup.sh`, `restore.sh`, `README-RESTORE.md`)

---

## 2. Bên trong gói backup gồm những gì?

1. **Toàn bộ `/home/serverubuntu/`**:
   - Cụm SmartHome: `homeserver` (Mosquitto, Postgres, InfluxDB, Grafana, Node-RED, Caddy), `web` (SmartHome Web + Cloudflare Tunnels), `server_collector`, `wifi`, `congtac_bridge`, `dien_evn`, `go2rtc`, `beszel`, `camera_recorder` (code, `index.db`, `faces`, AI `models`, `thumbs`, `clips`, `tts_cache`, `.env`), `cuktech-ble-server`, `cuktech_rssi`, `cuktech_classifier`, `ble`.
   - Dịch vụ khác: `tools` (Gitea, Adminer), `act-runner`, `shopmini`, `GameClassOnline`, `hwstats`, `.ssh/`, `.config/service-logins.json`.
   - **Bỏ qua có chủ đích:** `camera_recorder/data/hot/*` (`10 GB` cache video đã đồng bộ lên Google Drive), `.cache`, `.npm`, `__pycache__`.
2. **4 bản dump DB chuẩn nhất quán (`databases/`)**:
   - `postgres-all.sql.gz` (từ `pg_dumpall`)
   - `camera_index.db`, `beszel_data.db`, `beszel_auxiliary.db` (sao lưu nóng bằng SQLite Online Backup API, xử lý an toàn file WAL).
3. **Toàn bộ 18 Docker named volumes (`docker-volumes/*.tar.gz`)**:
   - `homeserver_postgres_data`, `homeserver_grafana_data`, `homeserver_influxdb_*`, `homeserver_mosquitto_*`, `homeserver_nodered_data`, `homeserver_caddy_*`, `tools_gitea-data`, `portainer_data`, `server-collector_server-collector-state`, `shopmini_*`, `act-toolcache`.
4. **Cấu hình 3 container chạy ngoài Compose (`standalone-containers/`)**:
   - `go2rtc`, `portainer`, `act_runner`.
5. **Tệp hệ thống trên host (`system/host-system.tar.zst`)**:
   - 7 systemd unit: `cuktech-ble-server`, `hwstats.service`, `hwstats.timer`, `ag-tracker`, `ag-tunnel`, `lop-toan`, `console-blank`.
   - `/opt/GameClassOnline`, `/opt/ag-tracker`, `/srv/lop-hoc-game`, `/srv/lop-hoc-game-web`, `/usr/local/bin/*`, `/var/lib/hwstats`, `/etc/cockpit`.
   - Crontab `@reboot` của user `serverubuntu` (`cuktech_rssi`), danh sách gói `apt`/`snap`/`pip freeze` và mẫu cấu hình IP tĩnh `192.168.1.50`.

---

## 3. Tạo bản backup 100.0% đầy đủ (có `sudo`) & tải về Windows

Khi chạy `backup.sh` **không có `sudo`**, Linux chặn đọc 6 nhóm tệp khóa quyền `600` của `root` / uid `10002`:
- `/home/serverubuntu/camera_recorder/rclone.conf` (token Google Drive 5TB của đầu ghi camera)
- `/home/serverubuntu/beszel/beszel_data/id_ed25519` (khóa SSH giữa Beszel Hub & Agent)
- `/home/serverubuntu/web/data/web_session_secret.key` & `last_notified_tunnel_url.txt`
- `/opt/ag-tracker/config.json` & `/opt/ag-tracker/profiles/*`
- `/etc/cockpit/ws-certs.d/0-self-signed.key`
- `/etc/netplan/00-installer-config.yaml` & `01-static.yaml` *(đã có file mẫu IP tĩnh kèm sẵn)*

### Bước A — Chạy backup 100% trên `serverubuntu`
```bash
ssh serverubuntu@192.168.1.50
sudo ~/server-backup-kit/backup.sh
```
*(Tùy chọn: thêm `INCLUDE_CAMERA_HOT=1` để ôm cả 10 GB `data/hot`, hoặc `INCLUDE_CAMERA_CLIPS=0` để bỏ 459 MB `clips`).*

### Bước B — Tải bản backup mới về `C:\Backups\serverubuntu\` (PowerShell trên Windows)
```powershell
cmd /c 'echo get backups/serverubuntu-backup-*.tar* C:/Backups/serverubuntu/ | sftp -B 262144 -R 64 serverubuntu@192.168.1.50'
```

### Bước C — Kiểm tra toàn vẹn SHA256 trên Windows (PowerShell)
```powershell
$tar = (Get-ChildItem "C:\Backups\serverubuntu\serverubuntu-backup-*.tar" | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
$expected = ((Get-Content "$tar.sha256" -Raw).Trim() -split '\s+')[0].ToLower()
$actual = (Get-FileHash -Path $tar -Algorithm SHA256).Hash.ToLower()
"Match: $($expected -eq $actual)"
```

---

## 4. Cách dựng lại bản clone y hệt lên máy Ubuntu mới

1. **Cài Ubuntu Server LTS** (khuyên dùng 24.04 / 26.04), tạo user `serverubuntu` và bật **OpenSSH Server**.
2. **Copy gói backup và `restore.sh` sang máy mới** (PowerShell trên Windows):
   ```powershell
   cmd /c 'echo put C:/Backups/serverubuntu/serverubuntu-backup-*.tar* . | sftp -B 262144 -R 64 serverubuntu@<IP_MAY_MOI>'
   cmd /c 'echo put C:/Backups/serverubuntu/kit/restore.sh . | sftp serverubuntu@<IP_MAY_MOI>'
   ```
3. **Kiểm tra thử trước (Dry-run):**
   ```bash
   chmod +x ~/restore.sh
   bash ~/restore.sh --dry-run ~/serverubuntu-backup-*.tar
   ```
4. **Chạy phục hồi tự động toàn bộ server:**
   ```bash
   sudo bash ~/restore.sh ~/serverubuntu-backup-*.tar
   ```
5. **Hoàn tất 3 bước cuối trên máy mới:**
   - **Đặt IP tĩnh `192.168.1.50`:** kiểm tra tên card mạng (`ip -brief link`), chỉnh file mẫu tại `~/restored-netplan-reference/netplan-01-static.template.yaml`, copy vào `/etc/netplan/01-static.yaml` (`chmod 600`) rồi chạy `sudo netplan apply`.
   - **Đăng nhập lại Tailscale:** `sudo tailscale up`.
   - **Kiểm tra:** chạy `docker ps` và `systemctl status cuktech-ble-server hwstats.timer lop-toan ag-tracker`.
