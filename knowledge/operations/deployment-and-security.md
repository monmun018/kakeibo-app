---
title: Deployment, Observability & Security Runbook
category: operations
status: canonical
verified_against:
  - docker-compose.prod.yml
  - docker-compose.yml
  - .env.prod.example
last_verified: 2026-11-19
migrated_from:
  - docs/30_operations/deployment-observability-and-security.md
---

# Deployment, Observability & Security Runbook

> Tài liệu vận hành chính thức cho môi trường production PoC: topology hạ tầng, CI/CD artifact-first, stack giám sát (Prometheus/Loki/Grafana) và quy trình xoay secret/TLS/bảo trì.

## 1. Topology Production PoC

| Máy chủ | Cấu hình tham chiếu | Dịch vụ chạy trên máy | Ghi chú |
| --- | --- | --- | --- |
| **Main App VM** | `e2-standard-4` (4 vCPU, 16 GB RAM, 80–100 GB SSD) | `/opt/kakeibo/docker-compose.prod.yml`: `nginx`, `frontend`, `backend`, `db` (PostgreSQL 18), `mongo` (MongoDB 7), `rabbitmq` (3.13), `redis` (7, AOF) + `/opt/kakeibo/observability` (Compose project tách biệt) | **Tuyệt đối không** chạy `docker compose down --volumes`. |
| **OCR VM** | `n4-standard-4` (4 vCPU, 16 GB RAM, 50–100 GB SSD) | `receipt-ocr` (`1.0.0-jp` pinned, `ocr.env`, `OCR_MAX_CONCURRENT_REQUESTS=1`) | Main VM kết nối qua SSH tunnel + `receipt-ocr-tunnel-relay` (`socat` relay `172.18.0.1:18001` → `127.0.0.1:18000`). |

## 2. Quy trình CI/CD Artifact-First

1. **Build & Publish Image (GitHub Actions → GHCR)**:
   - `.github/workflows/ghcr-publish-arm.yml`: build image ARM64 cho `backend`, `frontend` và self-host `ocr-service`.
   - `.github/workflows/ghcr-publish-amd.yml`: build image AMD64 cho OCR Lambda.
2. **Release Production (Jenkins)**:
   - Không bake secret vào image; nạp runtime secrets từ `.env.prod` + release env.
   - Deploy bằng Compose manifest đã commit và bắt buộc lưu bằng chứng **smoke checks**:
     - Đăng nhập & kiểm tra cookie `kakeibo_session` (`HttpOnly`, `Secure`, `SameSite=Lax`).
     - Reload route được bảo vệ.
     - Kịch bản backend downtime trả `503` mà **không** xóa session người dùng.
     - Phiên đã bị xóa/thu hồi trả `401`.
     - Refresh đồng thời (concurrent refresh) không gây lỗi reuse.
     - Mutation sai `Origin` bị chặn với `403`.

## 3. Observability Stack (`/opt/kakeibo/observability`)

- **Metrics (Prometheus)**:
  - Scrape `node_exporter` (`172.30.0.1:9100`) và Spring `/actuator/prometheus` (HTTP histograms, JVM/process, business metrics).
  - Lưu trữ `15d` hoặc tối đa `5GB`; Prometheus chỉ bind loopback.
- **Logs (Alloy → Loki)**:
  - Alloy thu thập Docker logs đẩy vào Loki (`336h` retention). Khi truy vấn log JSON của backend, luôn lọc `container="kakeibo-backend"` trước bước parse JSON.
- **Dashboards (Grafana)**:
  - Truy cập **chỉ qua SSH tunnel**; đã provision sẵn `Kakeibo VM / Node Exporter` và `Kakeibo Backend`.
- **Chưa nằm trong baseline**: `cAdvisor`, `Alertmanager`, cảnh báo ra kênh ngoài và distributed tracing.

## 4. Quy trình Bảo mật & Bảo trì (Runbooks)

### Xoay `BFF_SHARED_SECRET`
- Yêu cầu phát hành đồng bộ cả `backend` và `frontend` (có cửa sổ ngừng ngắn hoặc rollout phối hợp) vì BFF xác thực với `/internal/bff/auth/*` bằng constant-time comparison trên secret này.

### Xoay `AUTH_TOKEN_ENCRYPTION_KEY`
1. Dừng các writer đang gọi refresh (tạm chặn lưu lượng hoặc dừng BFF).
2. Chờ tối thiểu **`120s`** (bằng `AUTH_REFRESH_REPLAY_TTL_SECONDS`) để toàn bộ bản ghi replay mã hóa bằng khóa cũ hết hạn.
3. Thay `AUTH_TOKEN_ENCRYPTION_KEY` mới (32-byte base64) và tăng `AUTH_TOKEN_ENCRYPTION_KEY_VERSION`.
4. Khởi động lại backend và BFF, chạy smoke check refresh.

### Thu hồi khẩn cấp toàn bộ Trusted Sessions
- Backend cung cấp endpoint vận hành nội bộ `POST /internal/bff/auth/sessions/revoke-trusted` (bảo vệ bằng `X-BFF-Secret`) để thu hồi toàn bộ phiên thiết bị tin cậy trên toàn hệ thống khi cần rollback sự cố bảo mật.

### Gia hạn chứng chỉ TLS (Private CA / IP Cert)
1. Sao lưu `/opt/kakeibo/runtime/tls`.
2. Chạy `/opt/kakeibo/deploy/nginx/generate-ip-cert.sh "$PUBLIC_HOST" /opt/kakeibo/runtime/tls`.
3. Kiểm tra cấu hình bằng `nginx -t` và recreate container `kakeibo-nginx`.
*(HSTS hiện đang tắt trong giai đoạn dùng Private CA).*

### Bảo trì Migration nhạy cảm (ví dụ nâng cấp schema Auth/Refresh)
- Luôn thực hiện trong cửa sổ bảo trì: ngừng nhận traffic → dừng BFF → dừng backend cũ → backup PostgreSQL + Redis AOF → chạy Flyway migration → khởi động backend mới → khởi động BFF → chạy đầy đủ smoke checks. Không rollback về binary cũ sau khi migration đã đổi schema.

### Lưu ý Rate Limit & IP thật
- Auth/Reauth rate limiter đang chạy **in-memory theo từng backend instance** và dựa vào header `X-Real-IP: $remote_addr` do Nginx ghi đè. Nếu thiếu header này, lưu lượng rơi vào bucket dùng chung `unknown` (tối đa 20 đăng ký / 10 phút).

## Liên quan
- [Tổng quan hệ thống](../architecture/system-overview.md)
- [Auth & Sessions](../features/auth-and-sessions.md)
- [Chính sách bảo mật & dữ liệu mẫu](../../docs/40_standards/security/privacy-and-test-data-policy.md)
