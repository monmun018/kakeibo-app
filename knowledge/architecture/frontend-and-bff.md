---
title: Frontend & BFF
category: architecture
status: canonical
verified_against:
  - frontend/src/app/api
  - frontend/src/backend/api-client.ts
  - frontend/src/lib
  - frontend/src/features
  - frontend/src/app/globals.css
last_verified: 2026-11-19
migrated_from:
  - docs/20_engineering/frontend/frontend-and-navigation.md
  - docs/20_engineering/frontend/source-organization.md
  - docs/20_engineering/frontend/color-system.md
  - docs/20_engineering/api/orval-generation.md
  - docs/10_product/workflows/navigation-and-core-ux.md
---

# Frontend & BFF

> Frontend xây dựng trên **Next.js App Router + TypeScript + Tailwind CSS**, tách rõ tầng giao diện theo feature và tầng **BFF (Backend-for-Frontend)** server-only để bảo vệ token và chuẩn hóa transport.

## Tổ chức mã nguồn (`frontend/src/`)

| Thư mục | Vai trò & Ranh giới |
| --- | --- |
| `app/` | Route App Router mỏng (`page.tsx`, `layout.tsx`), metadata và BFF route handlers (`app/api/**`). |
| `features/<feature>/` | Sở hữu toàn bộ màn hình (`*Screen.tsx`), API client, DTO (private mặc định), mapper, model, hooks và domain UI. **Chỉ export công khai qua `features/<feature>/index.ts`** (cấm deep import). |
| `components/ui/` | Primitive UI thuần trình bày (`Button`, `TextField`, `SelectField`, `EmptyState`, `TransactionRow`, ...), không import `features/` hay logic BFF. |
| `components/` | App shell, `NotificationProvider`, theme/i18n providers, navigation toàn cục. |
| `auth/` | Hạ tầng session server-only (cookie `kakeibo_session`, Redis store, single-flight refresh coordinator) và client `SessionActivity`. |
| `backend/` | Client server-only gọi Spring Boot (`api-client.ts` với `backendFetch` và `backendSseFetch`). |
| `lib/` | Tiện ích kỹ thuật thuần (`bff-request.ts`, `bff-fetch.ts`, `orval-fetch.ts`, `api-error.ts`). |
| `generated/api/` | DTO và TanStack Query hooks sinh tự động từ OpenAPI qua Orval. |

> `LEGACY_TRANSPORT_CONSUMERS` hiện đã rỗng (`Set([])`): 100% production code đi qua luồng chuẩn `page → screen → controller → feature API → bffRequest → bffFetch → /api/bff/[...path] → backendFetch → Spring`.

## Kiến trúc BFF Proxy & Bảo mật

```mermaid
flowchart LR
    UI["Client Feature API\n(bffRequest / orvalFetch)"]
    BFF["/api/bff/[...path]\nOrigin + Content-Type + Body Limit + Allowlist"]
    RED[("Redis 7\nSession & Reauth Grant")]
    API["Spring Boot\n(Bearer JWT)"]

    UI -->|Same-origin Cookie| BFF
    BFF <--> RED
    BFF -->|backendFetch / backendSseFetch| API
```

### Các lớp phòng thủ tại BFF (`frontend/src/app/api/`)
- **Path & Method Allowlist (`bff/proxy-policy.ts`)**: chỉ cho phép method và đường dẫn khớp regex segment `/^[A-Za-z0-9_-]+$/` (chặn `%`, `\`, `//`, `.`, `..`). Path lạ trả về `404`.
- **CSRF / Same-Origin Guard (`security.ts`)**: mọi mutation (non-GET/HEAD) bắt buộc `Origin === APP_ORIGIN` (sai → `403 forbidden`) và `Content-Type` hợp lệ (`application/json` hoặc `multipart/form-data; boundary=...`, sai → `415 unsupported_media_type`).
- **Giới hạn kích thước body (`bff/body-limits.ts`)**: JSON tối đa **1 MiB**, Multipart tối đa **12 MiB** (kiểm tra cả `Content-Length` lẫn byte stream thực tế; vượt mức → `413 payload_too_large`).
- **Chống prefetch tải file export**: chặn header `purpose`, `sec-purpose`, `x-purpose`, `x-moz` trên `/export/jobs/{id}/download` với `403 PREFETCH_NOT_ALLOWED`.
- **Lọc header**: chỉ chuyển tiếp `accept-language`, `content-type`, `x-correlation-id` (cộng `idempotency-key` / `x-idempotency-key` / `x-expected-version` trên `/drafts/{id}/confirm` và `/receipts/*`). Response luôn ép `Cache-Control: private, no-store`.
- **Retry & Bảo toàn session (`backend/api-client.ts`)**:
  - Khi nhận `401` từ Spring: BFF chạy 1 lần forced single-flight refresh rồi retry; nếu vẫn `401` mới xóa Redis session.
  - Khi gặp `502`/`503`/timeout/lỗi mạng/lỗi Redis: trả `503` kèm `Retry-After: 1` và **giữ nguyên session** (không đăng xuất oan người dùng).
- **SSE Proxy (`app/api/bff/events/route.ts`)**: dùng `backendSseFetch` (không timeout), chuyển tiếp `Last-Event-ID` / `cursor`, đặt `Content-Type: text/event-stream`, `Cache-Control: no-cache, no-transform`, `X-Accel-Buffering: no`.

## OpenAPI & Orval Codegen

- Springdoc xuất OpenAPI tại `http://localhost:8080/v3/api-docs` (loại trừ `/auth/**`, `/internal/**`, `/health/**`, `/actuator/**`, `/v3/api-docs/**`; tắt trong profile `prod`).
- Sinh lại client: `cd frontend && npm run api:generate` (CI xác minh bằng `npm run api:generate:check`).
- Code sinh ra chạy qua `frontend/src/lib/orval-fetch.ts` → `/api/bff/*`. Không gọi trực tiếp từ Server Component.

## Điều hướng (IA), UX & Hệ thống màu

### Cấu trúc điều hướng theo nhóm
- **Overview**: Dashboard (`/dashboard`)
- **Ledger** (không gian làm việc chính): Transactions (`/transactions`, `/transactions/new`), Accounts (`/accounts`), Categories (`/categories`), Budgets (`/budgets`), Calendar (`/calendar`)
- **Tools**: Statement/PDF Import (`/tools/import-pdf`), CSV Import (`/tools/csv`), MUFG Bank (`/banks/mufg`), Mail Import (`/tools/mail-import`), Receipt OCR (`/tools/receipt-ocr`), Export (`/tools/export`), Backup (`/tools/backup`)
- **System**: Settings (`/settings`), Profile (`/profile`)

### Quy ước UX & Xử lý lỗi
- **Rapid Capture**: màn hình `/transactions/new` ưu tiên luồng nhập nhanh (`số tiền → danh mục/chuyển khoản → ví → lưu & nhập tiếp`), chế độ batch là phương án phụ.
- **Lỗi & Thông báo**: `bffRequest` ném `BffRequestError` mang mã lỗi không phụ thuộc ngôn ngữ (`NETWORK_ERROR`, `INVALID_RESPONSE`, hoặc error code backend); tầng controller/UI dịch sang 3 ngôn ngữ (`en`/`ja`/`vi`) qua `presentApiError(error, t)`. Thông báo dùng toast-first qua `useNotification()`.

### Hệ thống màu chính thức (`globals.css` + `tailwind.config.ts`)
- **Primary**: `#1D8C70` (`--color-primary-700`), Strong `#12614F` (`--color-primary-900`), Soft `#DAF4EB` (`--color-primary-100`).
- **Neutral**: Canvas `#F6F7F5`, Surface `#FFFFFF`, Surface Soft `#F1F4F2`, Border `#D7DBD8`, Text Strong `#171A18`, Text Muted `#66706A`.
- **Semantic & Accent**: Accent Warm `#DDBF42`, `success-100=#DDF6E2`, `error-100=#FCE9E9`, `info-100=#EBF4FE`.

## Liên quan
- [Auth & Sessions](../features/auth-and-sessions.md)
- [Notifications & Realtime](../features/notifications-and-realtime.md)
- [Chính sách kiến trúc & kiểm thử Frontend](../../docs/40_standards/frontend/architecture-and-verification-policy.md)
- [Chính sách UI dùng chung & i18n](../../docs/40_standards/frontend/shared-ui-and-i18n-policy.md)
