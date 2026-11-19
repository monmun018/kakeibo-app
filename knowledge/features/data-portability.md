---
title: Data Portability (Export & Backup/Restore)
category: feature
status: canonical
verified_against:
  - backend/src/main/java/kakeibo/contexts/dataportability
  - backend/src/main/java/kakeibo/api/controller/ExportController.java
  - backend/src/main/java/kakeibo/api/controller/RestoreController.java
  - frontend/src/features/export
  - frontend/src/features/backup
last_verified: 2026-11-19
migrated_from:
  - docs/10_product/roadmap/2026-09-05-account-deletion-archive-backup-design.md
---

# Data Portability (Export & Backup/Restore)

> Cho phép người dùng xuất dữ liệu giao dịch (`CSV` / `XLSX`) để đối soát và sao lưu/khôi phục toàn bộ sổ cái không mất mát dưới dạng **Full JSON ZIP Backup (`schema 2.0`)**, tất cả đều được bảo vệ bằng **Step-up Re-authentication**.

## Tóm tắt & Phạm vi

- **Trạng thái**: `canonical` (đã triển khai đầy đủ trên Backend + BFF + Frontend).
- **Phân tách vai trò**:
  - **CSV / XLSX Export**: dùng để đọc, đối soát bảng tính hoặc tái nhập qua preset `KAKEIBO_EXPORT`.
  - **Full JSON ZIP Backup & Restore**: định dạng lossless bảo toàn UUID, `archived_at`, `providerCode`, metadata nguồn và thông tin `origin_*` của converted deletion transfer; cũng là nguồn xác minh cho tính năng Safe Account Deletion.

## Nghiệp vụ & Quy tắc cốt lõi

### 1. Async Export & Artifact Lifecycle
- Yêu cầu tạo export trả về `202 Accepted` ngay lập tức và tạo job ở trạng thái `QUEUED`.
- `ExportJobWorker` poll mỗi `2s` bằng `SELECT ... FOR UPDATE SKIP LOCKED`, đọc giao dịch phân trang `500` dòng/trang, ghi tệp vào `ExportFileStorage` và phát `ExportJobCompletedV1` / `ExportJobFailedV1` sang Notification Inbox.
- **Thời hạn lưu trữ**: artifact hết hạn sau **24 giờ** và được `ExportFileCleanupTask` tự động dọn.
- **Chống prefetch tải file**: BFF và Backend chặn các header prefetch (`purpose`, `sec-purpose`, `x-purpose`, `x-moz`) với `403 PREFETCH_NOT_ALLOWED`; `HEAD` trả metadata mà không tiêu thụ reauth proof.

### 2. Full JSON ZIP Backup (`schema 2.0`)
- Chạy dưới mức cô lập `REPEATABLE_READ` để đảm bảo nhất quán toàn bộ snapshot.
- Gói ZIP gồm 5 tệp JSON + checksum SHA-256 trên payload:
  1. `manifest.json`
  2. `accounts.json`
  3. `categories.json`
  4. `transactions.json`
  5. `budgets.json`
- `JsonBackupReader` tương thích ngược `1.0` và `2.0`, từ chối phiên bản lạ; áp dụng kiểm tra chống **Zip Slip** và **ZIP Bomb** (tối đa `20` entries, `25 MB`/entry, `50 MB` tổng dung lượng giải nén) cùng `BackupArchiveReferenceValidator`.
- **Dữ liệu không nằm trong backup**: giao dịch đã soft-delete (`deleted_at != null`), ảnh hóa đơn nhị phân, tệp PDF/CSV gốc, lịch sử phiên import và hộp thư thông báo.

### 3. Restore Strategies
- Upload ZIP tạo phiên restore `VALIDATED` (TTL 24 giờ) kèm bản xem trước số lượng thực thể và SHA-256.
- 2 chiến lược commit (`RestoreStrategy`):
  - **`CLEAN_RESTORE`**: xóa sạch dữ liệu ledger hiện tại theo thứ tự khóa ngoại, khôi phục nguyên trạng UUID từ bản sao lưu, xóa & dựng lại toàn bộ monthly reporting snapshots (`purgeExistingSnapshots=true`). UI yêu cầu nhập chuỗi xác nhận tường minh.
  - **`MERGE`**: giữ dữ liệu hiện tại, khử trùng accounts/categories, bổ sung transactions/budgets mới và rebuild có chọn lọc các tháng bị ảnh hưởng.

### 4. Bảo vệ bằng Step-Up Re-authentication
Toàn bộ 4 hành động nhạy cảm đều bắt buộc proof dùng 1 lần (`X-Reauth-Grant` → `X-Reauth-Proof`):
- `POST /export/transactions` (`CREATE_TRANSACTION_EXPORT`)
- `POST /export/backup` (`CREATE_BACKUP_EXPORT`)
- `GET /export/jobs/{jobId}/download` (`DOWNLOAD_EXPORT_FILE`)
- `POST /restore/sessions/{sessionId}/commit` (`COMMIT_RESTORE`)

## Luồng Export & Download có Step-Up

```mermaid
sequenceDiagram
    participant U as Trình duyệt
    participant B as Next.js BFF
    participant S as Spring Boot
    participant W as ExportJobWorker

    U->>B: Xác thực lại (Password / Email OTP)
    B-->>U: grantId (lưu proofToken trong Redis)
    U->>B: POST /api/bff/export/backup + X-Reauth-Grant
    B->>S: POST /export/backup + X-Reauth-Proof (GETDEL)
    S-->>U: 202 Accepted (jobId)
    W->>W: Chạy REPEATABLE_READ → ghi JSON ZIP + phát Notification
    U->>B: Step-up mới → GET /api/bff/export/jobs/{id}/download + X-Reauth-Grant
    B->>S: Stream artifact (chặn prefetch headers)
    S-->>U: File JSON ZIP (TTL 24h)
```

## Kiến trúc & Điểm chạm mã nguồn

- **Backend Controllers**:
  - `ExportController` (`/export`): `POST /export/transactions`, `POST /export/backup`, `GET /export/jobs?limit=10`, `GET /export/jobs/{jobId}`, `GET|HEAD /export/jobs/{jobId}/download`.
  - `RestoreController` (`/restore`): `POST /restore/upload`, `POST /restore/sessions/{sessionId}/commit`, `GET /restore/sessions/{sessionId}`, `GET /restore/history?limit=10`.
- **Backend Context**: `backend/src/main/java/kakeibo/contexts/dataportability/{backup,csv,shared}/`.
- **Frontend**:
  - `frontend/src/features/export/` (`/tools/export`, dùng `useActionReauth()`)
  - `frontend/src/features/backup/` (`/tools/backup`, dùng `useActionReauth()`)

## Giới hạn đã biết

- Một phần chuỗi giao diện trong `ExportScreen.tsx` và `BackupScreen.tsx` vẫn đang hardcode tiếng Việt (cần đồng bộ i18n 3 ngôn ngữ `en`/`ja`/`vi`).
- Lớp Backup/Restore ở backend vẫn còn phụ thuộc trực tiếp vào một số JPA repository của `ledger` (nợ kỹ thuật ranh giới context).
- Chưa có SSE adapter riêng cho tiến độ export job (người dùng nhận thông báo hoàn tất/thất bại qua Notification Inbox).

## Liên quan
- [Auth & Sessions](auth-and-sessions.md)
- [Ledger & Transactions](ledger-and-transactions.md)
- [Statement Import](statement-import.md)
- [Notifications & Realtime](notifications-and-realtime.md)
