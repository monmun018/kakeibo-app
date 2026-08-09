# API Import Giao Dịch

## Phạm vi

Tài liệu này mô tả hai luồng import độc lập:

- PDF Import: preview-first, rồi người dùng chọn dòng để commit Ledger.
- Mail Import: người dùng chủ động chạy một lần, review candidate rồi mới xác nhận từng giao dịch.

PDF Import và Mail Import không chia sẻ candidate, preview session, hay cơ chế dedup.

## PDF Import

- `POST /transactions/import/pdf/preview`: upload multipart, chỉ tạo preview session; không ghi Ledger transaction.
- `POST /transactions/import/pdf/commit`: gửi preview reference, account, dedupe strategy và các dòng được chọn; kiểm tra ownership, expiry và currency trước khi commit.

Xem workflow sản phẩm tại [transaction-import.md](../../10_product/workflows/transaction-import.md).

## Mail Import

Mọi endpoint bên dưới yêu cầu phiên đăng nhập của người dùng. Frontend gọi cùng contract qua `/api/bff/mail-import/*`; browser chỉ theo local redirect path khi mở verification link.

| Method | Route | Kết quả |
| --- | --- | --- |
| GET/POST | `/mail-import/connection` | Lấy hoặc tạo connection, trả `connectionId`, `forwardingAddress`, `status`. |
| POST | `/mail-import/connection/verification/check` | Kiểm tra thư verification, trả session/status/ready. |
| POST | `/mail-import/connection/setup-complete` | `204`; ghi nhận người dùng đã hoàn tất forwarding setup. |
| POST | `/mail-import/connection/rotate` | Rotate connection và trả connection mới. |
| POST | `/mail-import/runs` | `202`; body `{ "range": "2w|1m|2m|3m" }`, trả `{ runId, reused }`. |
| GET | `/mail-import/runs/{runId}` | Trạng thái một run thuộc user. |
| GET | `/mail-import/runs?page=0&size=20` | History, `size` từ 1 đến 100. |
| GET | `/mail-import/candidates` | Queue theo status/cursor. |
| GET | `/mail-import/candidates/{candidateId}` | Candidate thuộc user. |
| PATCH | `/mail-import/candidates/{candidateId}` | Lưu review fields và `expectedVersion`. |
| POST | `/mail-import/candidates/{candidateId}/confirm` | Xác nhận candidate với `expectedVersion`. |
| POST | `/mail-import/candidates/{candidateId}/defer` | Hoãn candidate với `expectedVersion`. |
| POST | `/mail-import/candidates/{candidateId}/discard` | Bỏ candidate với `expectedVersion`. |
| POST | `/mail-import/candidates/{candidateId}/reopen` | Mở lại candidate đã discarded với `expectedVersion`. |
| POST | `/mail-import/candidates/bulk-confirm` | Confirm tối đa 50 `{ candidateId, expectedVersion }`. |
| POST | `/mail-import/candidates/bulk-defer` | Defer tối đa 50 action. |
| POST | `/mail-import/candidates/bulk-discard` | Discard tối đa 50 action. |

`GET /mail-import/candidates` nhận `status` (`PENDING_REVIEW`, `DEFERRED`, `CONFIRMED`, `DISCARDED`), `sort` (`transactionDate,desc` mặc định hoặc `transactionDate,asc`), `limit` 1–50 và opaque `cursor`. Client không phân tích hoặc tự tạo cursor; dùng `nextCursor` nguyên vẹn. `total` là tổng theo status tại thời điểm query, không phải cam kết snapshot xuyên nhiều trang.

Mọi mutation candidate dùng optimistic version (`expectedVersion >= 0`). Bulk chỉ nhận lựa chọn rõ ràng trên trang hiện tại, tối đa 50; trả outcome theo từng item nên một stale item không rollback item hợp lệ.

## Stable errors

| HTTP | `errorCode` |
| --- | --- |
| 400 | `MAIL_IMPORT_LIMIT_EXCEEDED` |
| 404 | `MAIL_IMPORT_VERIFICATION_NOT_FOUND` |
| 409 | `MAIL_IMPORT_CONNECTION_NOT_READY`, `MAIL_IMPORT_CANDIDATE_VERSION_CONFLICT`, `MAIL_IMPORT_CANDIDATE_NOT_REVIEWABLE` |
| 410 | `MAIL_IMPORT_VERIFICATION_EXPIRED` |
| 422 | `MAIL_IMPORT_ACCOUNT_CURRENCY_MISMATCH`, `MAIL_IMPORT_INVALID_CANDIDATE_REVIEW` |
| 503 | `FEATURE_TEMP_DISABLED` when `MAIL_IMPORT_ENABLED=false` |

Validation, malformed UUID/cursor/sort/range và ownership-not-found trả contract lỗi chung của API; client không được branch theo message tiếng Anh.
