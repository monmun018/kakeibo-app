---
title: Mail Import (Gmail + Mercari / Merpay)
category: feature
status: canonical
verified_against:
  - backend/src/main/java/kakeibo/contexts/imports/mail
  - backend/src/main/java/kakeibo/api/controller/MailImportController.java
  - frontend/src/features/mail-import
last_verified: 2026-11-19
migrated_from:
  - docs/10_product/workflows/mail-import.md
  - docs/20_engineering/mail-import-mvp.md
  - docs/10_product/proposals/mail-import-ux-redesign.md
  - docs/30_operations/mail-import-external-contract-gates.md
---

# Mail Import (Gmail + Mercari / Merpay)

> Cho phép người dùng chuyển tiếp (forward) email biên lai thanh toán **Mercari / Merpay** tới một địa chỉ alias riêng (`<mailbox>+<alias>@<domain>`), kích hoạt quét thủ công theo khoảng thời gian, duyệt hàng đợi ứng viên và xác nhận ghi sổ nguyên tử vào Ledger.

## Tóm tắt & Phạm vi

- **Trạng thái**: `canonical` cho luồng MVP + UX Redesign Phase 1A/1B (atomic confirm, default account, lịch sử run, settings dialog, defer khi xóa giao dịch); Phase 2/3 (thống kê tổng hợp trên run, tìm kiếm server-side, auto-confirm) chưa triển khai.
- **Nguyên tắc quan trọng**:
  - **Chỉ chạy khi người dùng chủ động kích hoạt** (không background polling hộp thư).
  - Chỉ hỗ trợ giao dịch chi tiêu **`EXPENSE` tiền tệ `JPY`** (múi giờ `Asia/Tokyo`).
  - Bảo mật tối thiểu: sử dụng OAuth `gmail.readonly` cho hộp thư tiếp nhận; không bao giờ log nội dung email thô hoặc token; bằng chứng kiểm toán/chống trùng giữ 90 ngày.

## Luồng hoạt động end-to-end

```mermaid
sequenceDiagram
    participant U as Người dùng
    participant FE as Mail Import UI
    participant BE as MailImportController / Context
    participant GM as Gmail API (gmail.readonly)
    participant PG as PostgreSQL (Candidates & Ledger)

    U->>FE: Thiết lập kết nối & cấu hình Gmail filter
    FE->>BE: POST /mail-import/connection
    BE-->>FE: Alias <mailbox>+<alias>@<domain>
    FE->>BE: POST /mail-import/connection/verification/check
    BE->>GM: Tìm thư xác minh forwarding từ Google
    U->>FE: Bấm quét thư (range: 2w | 1m | 3m)
    FE->>BE: POST /mail-import/runs
    BE-->>FE: 202 Accepted ({ runId, reused })
    BE->>GM: Đọc thư theo alias + kiểm tra MercariAuthenticityPolicy
    BE->>PG: Parse MercariMessageParser → tạo MailCandidate (PENDING_REVIEW) + Outbox Notification
    U->>FE: Duyệt & Xác nhận (đơn lẻ hoặc bulk tối đa 50)
    FE->>BE: POST /mail-import/candidates/{id}/confirm (CandidateReviewRequest + expectedVersion)
    BE->>PG: Khóa lạc quan → ghi EXPENSE JPY vào Ledger → CONFIRMED
```

## Provider & 7 loại thanh toán Mercari / Merpay được hỗ trợ

`MercariProviderAdapter` + `MercariMessageParser` kiểm tra tính xác thực người gửi (`MercariAuthenticityPolicy`), fail-closed khi thiếu hoặc trùng trường, trích xuất nguồn tiền (`POINTS` / `BALANCE` / `CREDIT`) và hỗ trợ **7 loại thông báo**:

1. `ID_PAYMENT` (`iD決済でお支払いがありました`)
2. `MASTERCARD_PAYMENT` (`Mastercardでお支払いがありました` / `Mastercard (バーチャルカード)`)
3. `CODE_PAYMENT` (`コード決済でお支払いがありました`)
4. `ONLINE_PAYMENT` (`ネット決済でお支払いがありました`)
5. `MERCARD_AUTHORIZATION` (`メルカードのご利用がありました` — ghi nhận `posting_status = "pending"`, các loại khác là `"posted"`)
6. `APPLE_PAY_PAYMENT` (`Apple Payでお支払いがありました`)
7. `GOOGLE_PAY_PAYMENT` (tiêu đề `...お支払いがありました` + phương thức thân thư `Google Pay`)

### Đồng bộ khi xóa giao dịch đã xác nhận
- Listener sự kiện `ledger.transaction.deleted.v1` tự động chuyển candidate đã `CONFIRMED` về `DEFERRED` nếu giao dịch tương ứng trong Ledger bị xóa; khi xác nhận lại sẽ dùng generation mới.

## Kiến trúc & Điểm chạm mã nguồn

- **Backend Controller (`MailImportController`, `/mail-import`, proxy qua `/api/bff/mail-import/*`)**:
  - **Connection**: `GET|POST /mail-import/connection`, `PATCH /mail-import/connection/default-account`, `POST /mail-import/connection/verification/check`, `POST /mail-import/connection/setup-complete` (`204`), `POST /mail-import/connection/rotate`.
  - **Runs**: `POST /mail-import/runs` (`202`, `range: "2w" | "1m" | "3m"`), `GET /mail-import/runs/{runId}`, `GET /mail-import/runs?page=0&size=20`.
  - **Candidates** (optimistic locking `expectedVersion >= 0`, bulk tối đa `50` mục, bulk-confirm trả kết quả từng mục không rollback cả lô):
    - `GET /mail-import/candidates?status=PENDING_REVIEW|DEFERRED|CONFIRMED|DISCARDED&sort=...&limit=1..50&cursor=...`
    - `GET|PATCH /mail-import/candidates/{candidateId}`
    - `POST /mail-import/candidates/{candidateId}/{confirm,defer,discard,reopen}`
    - `POST /mail-import/candidates/{bulk-confirm,bulk-defer,bulk-discard}`
- **Backend Context**: `backend/src/main/java/kakeibo/contexts/imports/mail/` (`GmailInboxAdapter`, `MercariProviderAdapter`, `MailImportOutboxPublisherJob`).
- **Frontend**: `frontend/src/features/mail-import/` (`/tools/mail-import`, `/tools/mail-import/candidates/[candidateId]`, `/tools/mail-import/history`).
- **Cấu hình môi trường**: `MAIL_IMPORT_ENABLED`, `MAIL_IMPORT_MAILBOX_ADDRESS`, `MAIL_IMPORT_OAUTH_CLIENT_ID`, `MAIL_IMPORT_OAUTH_CLIENT_SECRET`, `MAIL_IMPORT_OAUTH_REFRESH_TOKEN`, `MAIL_IMPORT_VERIFICATION_ALLOWED_HOSTS`.

## Giới hạn đã biết & Lưu ý vận hành

- Chỉ mới hỗ trợ 1 nhà cung cấp (**Mercari / Merpay**) và 1 chiều **JPY EXPENSE**; chưa có lịch quét tự động.
- Chưa có tổng hợp số lượng trên từng run (`messageCount`/`candidateCount`/`totalsByCurrency`), bộ lọc server-side theo `runId`/merchant, điểm tin cậy hay quy tắc auto-confirm (thuộc UX Phase 2–3).
- **External Contract Gates (`./gradlew liveGmailTest`, 6 kịch bản Gmail thực tế)**: CI chuẩn chạy trên MIME fixtures cố định; bộ kiểm thử live Gmail vẫn cần chạy thủ công trước đợt rollout lớn vì chưa được kích hoạt định kỳ.

## Liên quan
- [Ledger & Transactions](ledger-and-transactions.md)
- [Notifications & Realtime](notifications-and-realtime.md)
- [Deployment & Security](../operations/deployment-and-security.md)
