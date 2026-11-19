---
title: Notifications & Realtime SSE
category: feature
status: canonical
verified_against:
  - backend/src/main/java/kakeibo/contexts/notifications
  - backend/src/main/java/kakeibo/platform/realtime
  - backend/src/main/java/kakeibo/api/controller/NotificationController.java
  - backend/src/main/java/kakeibo/api/controller/RealtimeEventStreamController.java
  - frontend/src/providers/RealtimeProvider.tsx
  - frontend/src/features/realtime
  - frontend/src/features/notifications
  - frontend/src/app/api/bff/events/route.ts
last_verified: 2026-11-19
migrated_from:
  - docs/20_engineering/realtime-sse-adapter-guide.md
---

# Notifications & Realtime SSE

> Bao gồm hai khối gắn kết chặt với nhau: **Durable Notification Inbox** (lưu bền vững 90 ngày trên PostgreSQL, project bất đồng bộ từ RabbitMQ) và nền tảng **Realtime SSE dùng chung** theo mẫu **Thin Signal + REST Read** (1 kết nối `EventSource` duy nhất mỗi tab trình duyệt).

## Tóm tắt & Phạm vi

- **Trạng thái**: `canonical`.
- **Triết lý thiết kế (Thin Signal + REST Read)**:
  - SSE chỉ gửi tín hiệu gọn (`RealtimeSignal`: `{ type, schemaVersion, occurredAt, resourceId?, eventId?, payload? }`) để báo có thay đổi; Frontend tự gọi REST / invalidate TanStack Query cache để lấy trạng thái chuẩn.
  - Mỗi tab trình duyệt chỉ mở **đúng 1 kết nối SSE** tới `/api/bff/events` (do `RealtimeProvider` quản lý).

## Luồng sự kiện bất đồng bộ → Inbox → SSE

```mermaid
flowchart LR
    CTX["Domain Contexts\n(Receipt / Mail / Export / Budget)"]
    OUTBOX["Transactional Outbox\n(PostgreSQL)"]
    RMQ[["RabbitMQ\nkakeibo.domain-events"]]
    PROJ["NotificationProjectionConsumer\n(PostgreSQL Inbox, 90d)"]
    HUB["RealtimeStreamHub\n(+ RabbitMQ Fanout)"]
    BFF["Next.js BFF\n/api/bff/events"]
    UI["RealtimeProvider\n(1 EventSource / tab)"]

    CTX --> OUTBOX --> RMQ --> PROJ
    PROJ -->|AFTER_COMMIT notification.changed| HUB
    HUB --> BFF --> UI
    UI -->|Invalidate / Refetch REST| BFF
```

## 1. Durable Notification Inbox (`contexts/notifications`)

- **Từ vựng đóng (Closed Enums)**:
  - `NotificationType`: `RECEIPT_READY_FOR_REVIEW`, `MAIL_IMPORT_READY_FOR_REVIEW`, `EXPORT_COMPLETED`, `EXPORT_FAILED`, `BUDGET_THRESHOLD_REACHED`.
  - `NotificationCategory`: `BUDGET`, `RECEIPT`, `MAIL_IMPORT`, `EXPORT`.
  - `NotificationPriority`: `HIGH`, `MEDIUM`, `LOW`.
  - `NotificationActionType`: `REVIEW_RECEIPT`, `REVIEW_MAIL_IMPORT`, `VIEW_EXPORT_JOB`, `VIEW_BUDGET`.
- **Ánh xạ sự kiện RabbitMQ (`NotificationProjectionConsumer` + `NotificationEventMapper`)**:
  - `receipt.review.ready.v1` → `RECEIPT_READY_FOR_REVIEW`
  - `mail.candidate.ready.v1` → `MAIL_IMPORT_READY_FOR_REVIEW`
  - `export.job.completed.v1` → `EXPORT_COMPLETED`
  - `export.job.failed.v1` → `EXPORT_FAILED`
  - `budget.threshold.reached.v1` (ngưỡng `80%` / `100%`) → `BUDGET_THRESHOLD_REACHED`
- **Lưu trữ & Dọn dẹp**: `NotificationRetentionJob` chạy lúc `03:15` mỗi ngày (`0 15 3 * * *`), xóa theo lô `500` bản ghi quá `90` ngày (`NOTIFICATION_RETENTION_DAYS=90`).
- **Action routing an toàn (`frontend/src/features/notifications/action-resolver.ts`)**: xác thực chặt định dạng UUID/`YYYY-MM`, chỉ cho phép điều hướng tới route nội bộ (`/tools/receipt-ocr/{id}`, `/tools/mail-import/candidates/{id}`, `/budgets?month={month}`, `/tools/backup`, `/tools/export`), từ chối URL lạ hoặc external.

## 2. Nền tảng Realtime SSE (`platform/realtime` + `features/realtime`)

- **Backend (`RealtimeStreamHub`)**:
  - Endpoint chuẩn: `GET /events` (`text/event-stream`, hỗ trợ `Last-Event-ID` hoặc query `lastEventId`). Endpoint legacy `GET /receipts/events` hiện vẫn trỏ vào cùng hub để tương thích tạm.
  - Delivery chạy trên virtual-thread executor với hàng đợi backpressure có giới hạn theo từng subscriber và heartbeat keepalive.
  - **Multi-replica fanout**: `RabbitRealtimeSignalBroadcaster` phát tín hiệu và sự kiện thu hồi phiên (`SessionRevokedEvent`) sang mọi instance backend.
  - **Bảo vệ phiên**: `SecurityRealtimeSessionGuard` kiểm tra family trên PostgreSQL và đóng stream ngay khi phiên bị thu hồi từ xa.
  - **Quy tắc cursor**: mặc định các stream là cursor-neutral (best-effort + REST recovery); chỉ adapter `receipt` gán SSE `id:` để replay tuần tự từ bảng `receipt_events`.
- **Frontend (`RealtimeProvider.tsx`)**:
  - Mount theo `key={session.userId}` trong `(protected)/layout.tsx`.
  - Backoff lũy thừa tối đa 5 lần thử (trần `30s`), cửa sổ chống trùng `200` sự kiện, tự phục hồi REST khi `connect` / `reconnect` / `visibilitychange` / `online` / `stream.reset`, gom invalidate single-flight qua `RealtimeQueryInvalidator`.
  - **2 Adapter đã đăng ký (`DEFAULT_ADAPTERS`)**:
    1. **`notificationsRealtimeAdapter`** (Pure Thin Signal): nhận `notification.changed` → invalidate `notificationKeys.unreadCount()` và `notificationKeys.lists()`.
    2. **`receiptsRealtimeAdapter`** (Thin Signal + UI/Cache Reaction): nhận `receipt.{processing,review-ready,posted,failed,cancelled}`, `draft.updated`, `stream.reset` → cập nhật list cache, invalidate detail và hiện toast (chỉ với sự kiện không phải `replayed`).

## Kiến trúc & Điểm chạm mã nguồn

- **Backend Endpoints**:
  - `NotificationController` (`/notifications`): `GET /notifications?filter=ALL|UNREAD|ALERTS&page=0&size=20`, `GET /notifications/unread-count`, `PATCH /notifications/{id}/read` (`204`), `POST /notifications/read-all` (`204`), `POST /notifications/{id}/dismiss` (`204`), `POST /notifications/dismiss-all` (`204`).
  - `RealtimeEventStreamController`: `GET /events`.
- **Next.js BFF SSE Routes**: `frontend/src/app/api/bff/events/route.ts` (và alias legacy `frontend/src/app/api/bff/receipt-events/route.ts`).
- **Frontend**: `frontend/src/providers/RealtimeProvider.tsx`, `frontend/src/features/realtime/`, `frontend/src/features/notifications/`.

## Giới hạn đã biết

- Hiện mới có 2 adapter SSE trên frontend (`notifications` và `receipts`); các luồng `export` và `mail-import` mới dừng ở việc phát thông báo bền vững qua Notification Inbox.
- Chưa hỗ trợ kênh đẩy ngoài ứng dụng (Push / Email / SMS) và tùy chọn tắt/bật từng loại thông báo (notification preferences).
- Alias legacy `/receipts/events` và `/api/bff/receipt-events` vẫn tồn tại chờ đợt dọn dẹp.

## Liên quan
- [Auth & Sessions](auth-and-sessions.md)
- [Receipt OCR](receipt-ocr.md)
- [Budgets & Reporting](budgets-and-reporting.md)
- [Chính sách thông báo Frontend](../../docs/40_standards/frontend/notification-policy.md)
