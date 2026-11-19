---
title: Tổng quan hệ thống
category: architecture
status: canonical
verified_against:
  - docker-compose.yml
  - docker-compose.prod.yml
  - backend/src/main/java/kakeibo
  - frontend/src/app/api
  - ocr-service/app
last_verified: 2026-11-19
migrated_from:
  - docs/20_engineering/architecture/system-overview.md
---

# Tổng quan hệ thống

> Mô tả kiến trúc runtime thực tế, topology hạ tầng và mô hình giao tiếp giữa các thành phần của **kakeibo-app**.

## Kiến trúc tổng thể

Kakeibo chạy theo mô hình **Modular Monolith Backend + Next.js BFF + dịch vụ OCR tách biệt**:

```mermaid
flowchart LR
    U["Trình duyệt (Next.js UI)"]
    NGX["Nginx (TLS / Reverse Proxy, Prod)"]
    BFF["Next.js App Router + BFF"]
    RED[("Redis 7\nSession / Lock / Reauth Grant")]
    BE["Spring Boot 4 / Java 25\nModular Monolith"]
    PG[("PostgreSQL 18\nPrimary Authoritative DB")]
    MG[("MongoDB 7\nMUFG Source Staging")]
    RMQ[["RabbitMQ 3.13\nDomain Events & OCR Jobs"]]
    OCR["ocr-service (FastAPI)\nPaddleOCR + CatBoost JP KIE"]
    OBS["Prometheus / Loki / Grafana"]

    U -->|HTTPS + Cookie kakeibo_session| NGX
    NGX --> BFF
    BFF <--> RED
    BFF -->|REST / SSE + Bearer JWT + X-BFF-Secret| BE
    BE <--> PG
    BE <--> MG
    BE <--> RMQ
    BE -->|HTTP /process| OCR
    BE --> OBS
```

## Các thành phần runtime

| Thành phần | Công nghệ | Vai trò chính | Ghi chú triển khai |
| --- | --- | --- | --- |
| **Nginx** (`kakeibo-nginx`) | `nginx:1.27-alpine` | TLS termination, chuyển hướng HTTP→HTTPS, gán `X-Real-IP: $remote_addr`, tắt cache cho HTML/BFF/API | Chỉ dùng trên prod (`80`, `443`); proxy sang `frontend:3000`. |
| **Frontend & Public BFF** (`kakeibo-frontend`) | Next.js App Router, TypeScript, Tailwind CSS | Render UI, giữ session cookie opaque (`kakeibo_session`), proxy `/api/bff/*`, `/api/auth/*`, SSE `/api/bff/events` | Dev port `3000`; prod chỉ expose nội bộ `3000`. |
| **Redis 7** (`kakeibo-redis`) | `redis:7-alpine` | Lưu web session BFF, distributed refresh lock và reauth grant dùng 1 lần | **Chỉ Next.js BFF kết nối Redis**; Spring Boot không dùng Redis. Prod bật `--appendonly yes`. |
| **Backend** (`kakeibo-backend`) | Spring Boot 4 / Java 25 | Modular monolith chứa toàn bộ business logic qua 7 bounded contexts, REST API và SSE hub | Dev `${BACKEND_PORT:-8088}:8080`; prod chỉ trong mạng private (`http://backend:8080`). Graceful shutdown `30s`. |
| **PostgreSQL 18** (`kakeibo-db`) | `postgres:18-alpine` | Nguồn dữ liệu chính (ledger, identity, reporting snapshots, outbox, notifications, imports, receipts) | Flyway migration (`ddl-auto: none`, `open-in-view: false`), dùng `uuidv7()` native. |
| **MongoDB 7** (`kakeibo-mongo`) | `mongo:7.0` | Lưu trữ tài liệu gốc và lease reservation cho luồng MUFG bank import (`bank_source_documents`) | Prod bind `127.0.0.1:27017` có root auth. |
| **RabbitMQ 3.13** (`kakeibo-rabbitmq`) | `rabbitmq:3.13-management-alpine` | Topic exchange `kakeibo.domain-events` (notifications, budget threshold), OCR job queue và SSE multi-replica fanout | Publisher confirms (`5000ms`) + Transactional Outbox (`outbox-poll-ms=2000`, tối đa 25 retries) + DLX/DLQ. |
| **OCR Service** (`kakeibo-receipt-ocr`) | Python FastAPI, PaddleOCR, CatBoost | Xử lý OCR + KIE hóa đơn tiếng Nhật (`jp-receipt-v1`) không cần cloud VLM | Concurrency mặc định 1 (`OCR_MAX_CONCURRENT_REQUESTS=1`). Prod PoC chạy trên VM OCR riêng qua SSH tunnel + `socat` relay. |

## Mô hình giao tiếp

1. **Browser ↔ Next.js BFF**:
   - Mọi tương tác dữ liệu đi qua same-origin `/api/auth/*`, `/api/bff/*` và SSE `/api/bff/events`.
   - Trình duyệt **không bao giờ** nhận Access JWT, Refresh Token hay Reauth Proof gốc.
2. **Next.js BFF ↔ Spring Boot**:
   - REST đồng bộ kèm `Authorization: Bearer <accessToken>` (hoặc `X-BFF-Secret` cho `/internal/bff/auth/*`).
   - SSE stream qua `GET /events` theo mẫu **Thin Signal + REST Read**.
3. **Đồng bộ vs Bất đồng bộ trong Backend**:
   - **Commands**: ghi trạng thái + outbox trong cùng một transaction PostgreSQL.
   - **Queries**: đọc trực tiếp từ PostgreSQL (read-your-writes).
   - **Async side effects**: Transactional Outbox đẩy sang RabbitMQ cho notification projection, budget threshold evaluation, receipt OCR job và fanout tín hiệu SSE.

## Quyết định kiến trúc cốt lõi

- **Monolith-first theo bounded context**: ưu tiên vận hành gọn trên 1 service backend chính, chỉ tách `ocr-service` vì stack Python/ML và tài nguyên CPU/RAM khác biệt.
- **PostgreSQL là nguồn sự thật tài chính**: mọi tính toán số dư, kiểm tra phiên (`fid` family) và snapshot báo cáo bám theo PostgreSQL.
- **Bảo mật theo tầng**: CSRF Origin check + allowlist + body limit ở BFF; JWT + DB family validation + Step-up Reauth ở Backend.

## Liên quan
- [Kiến trúc Backend](backend-architecture.md)
- [Frontend & BFF](frontend-and-bff.md)
- [Auth & Sessions](../features/auth-and-sessions.md)
- [Deployment & Security](../operations/deployment-and-security.md)
