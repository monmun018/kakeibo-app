# Kế Hoạch Triển Khai Ledger-First

## 1. Mục tiêu
- Chuyển mô hình số dư về `ledger-first`: `transactions` là nguồn sự thật duy nhất.
- Giữ `accounts.balance_snapshot` chỉ là cache để đọc nhanh.
- Loại bỏ thói quen "set số dư trực tiếp"; thay bằng giao dịch điều chỉnh có audit trail.
- Tránh double-count khi có opening balance.

## 2. Nguyên tắc thiết kế
1. Mọi thay đổi số dư phải đi qua ghi sổ (`transactions`).
2. Mỗi ví mới có thể có 1 giao dịch `OPENING_BALANCE` (chỉ tạo lúc create).
3. Chỉnh số dư thủ công thì tạo `ADJUSTMENT` transaction, không sửa cột số dư.
4. Transfer luôn là cặp `TRANSFER_OUT` + `TRANSFER_IN` cùng `transfer_group_id`.
5. `balance_snapshot` được cập nhật trong cùng DB transaction với write-path.

## 3. Phạm vi thay đổi
- Backend DB schema + migration.
- Backend service layer (`AccountService`, `TransactionService`, `TransactionImportService`, `ReceiptOcrService`).
- API contract cho transaction create/update (đảm bảo semantics rõ ràng).
- Reporting và filter theo transaction type.

Ngoài phạm vi v1:
- Monthly/yearly close-book.
- Full event sourcing.
- Realtime streaming sang data warehouse.

## 4. Data model đề xuất
### 4.1 Transactions
Thêm cột:
- `type` (enum string): `OPENING_BALANCE | INCOME | EXPENSE | TRANSFER_IN | TRANSFER_OUT | ADJUSTMENT | REVERSAL`
- `idempotency_key` (nullable, unique theo `user_id`)
- `reversal_of_transaction_id` (nullable FK -> `transactions.id`)
- `source`/`source_ref` (nullable, phục vụ import/ocr/external sync)

Ràng buộc:
- Check constraint cho `type` và dấu `amount`:
  - `INCOME`, `TRANSFER_IN`, `OPENING_BALANCE` => `amount >= 0`
  - `EXPENSE`, `TRANSFER_OUT` => `amount <= 0`
  - `ADJUSTMENT`, `REVERSAL` => cho phép +/-
- Index:
  - `(account_id, txn_date, created_at)`
  - `(user_id, idempotency_key)` unique khi `idempotency_key` not null
  - `(transfer_group_id)`

### 4.2 Accounts
- `balance_snapshot` giữ lại làm read cache.
- `initial_balance` deprecation:
  - release N: giữ cột, không dùng trong write-path mới.
  - release N+1: drop cột sau khi reconcile ổn định.

## 5. API contract đề xuất
### 5.1 Create transaction
- Request đề xuất:
  - `accountId`
  - `type` (`INCOME|EXPENSE|ADJUSTMENT`)
  - `amount` (positive decimal)
  - `currency`
  - `txnDate`
  - `categoryId?`
  - `note?`
  - `idempotencyKey?`
- Service sẽ map dấu tiền:
  - `INCOME` => `+amount`
  - `EXPENSE` => `-amount`
  - `ADJUSTMENT` => cần explicit `direction` hoặc amount signed.

### 5.2 Create account
- Nếu có init val != 0: tạo `OPENING_BALANCE` transaction tại thời điểm create account.
- Không cộng trực tiếp vào `initial_balance`.

### 5.3 Override current balance
- Thêm endpoint "adjust balance":
  - Input target balance hoặc delta.
  - Backend tạo 1 transaction `ADJUSTMENT` với note machine-generated.

## 6. Kế hoạch migration theo phase
### Phase 1 - Schema forward-compatible
- Tạo migration thêm cột/index/constraint mới trên `transactions`.
- Deploy schema trước, chưa bật strict logic ở API.

Deliverable:
- Flyway migrations + rollback plan.

### Phase 2 - Service write-path ledger-first
- Update service tạo transaction theo `type`.
- Account create tạo `OPENING_BALANCE`.
- Transfer tạo cặp IN/OUT type rõ ràng.
- Import/OCR map đúng `INCOME/EXPENSE` thay vì ép `abs()`.
- Recalculate snapshot từ ledger.

Deliverable:
- Service code + integration tests.

### Phase 3 - Backfill dữ liệu cũ
- Sinh `OPENING_BALANCE` cho account cũ dựa trên giá trị baseline đã chốt.
- Đưa `accounts.initial_balance` về 0.
- Recalculate `balance_snapshot` toàn bộ account.
- Verify invariant:
  - `balance_snapshot == sum(transactions.amount)` theo từng account.

Deliverable:
- Backfill script + report reconcile trước/sau.

### Phase 4 - API hardening + deprecations
- Bật validate chặt cho transaction type/sign.
- Deprecate payload cũ dựa vào amount signed từng nơi.
- Thêm idempotency support cho create/import.

Deliverable:
- API docs update + monitoring duplicate/write errors.

### Phase 5 - Cleanup
- Sau 1 release ổn định: xóa logic còn phụ thuộc `initial_balance`.
- Migration drop column `initial_balance`.

Deliverable:
- Schema cleanup migration.

## 7. Risk và giải pháp
| Risk | Tác động | Giải pháp |
|---|---|---|
| Double-count opening balance | Sai số dư account | Quy tắc 1 nguồn: opening balance chỉ tồn tại dưới dạng transaction |
| Race condition khi ghi đồng thời | Lệch snapshot | DB transaction + row lock account (`FOR UPDATE`) hoặc optimistic lock + retry |
| `SUM(transactions)` chậm khi dữ liệu lớn | Tăng latency | Dùng `balance_snapshot` cache và cập nhật atomically khi write |
| Import duplicate | Phát sinh giao dịch trùng | `idempotency_key` + unique constraint + dedupe policy rõ ràng |
| Semantics amount không nhất quán | Báo cáo sai thu/chi | Thống nhất `type` + sign rule, enforce bằng check constraint |
| Backdated/update giao dịch làm lệch báo cáo | Số liệu lịch sử không đúng | Rebuild aggregate theo kỳ, theo dõi audit event update/delete |
| Migration dữ liệu cũ sai | Mất nhất quán số dư | Chạy dry-run staging + reconcile report per account trước go-live |
| Đa tiền tệ | Tổng hợp sai currency | Giới hạn 1 account/1 currency; transfer khác currency cần explicit FX record |

## 8. Test strategy
1. Unit test:
- Sign mapping theo `type`.
- Opening balance transaction creation.
- Adjustment calculation (target balance -> delta).

2. Integration test:
- Create/update/delete transaction cập nhật snapshot đúng.
- Transfer tạo đúng cặp IN/OUT.
- Import/OCR không làm mất dấu âm/dương.
- Idempotency: cùng key thì không tạo duplicate.

3. Concurrency test:
- 2-10 request song song trên 1 account không lệch invariant.

4. Data migration test:
- Fixture account cũ + transactions cũ.
- Chạy backfill -> assert invariant trước/sau.

## 9. Rollout và quan sát
1. Deploy schema migration.
2. Deploy app với feature flag `ledger_first_write_path`.
3. Bật canary cho 5-10% user nội bộ.
4. Theo dõi metrics:
- `% accounts invariant mismatch`
- `transaction write latency`
- `duplicate/idempotency conflicts`
- `snapshot recalc failures`
5. Rollout 100% khi mismatch = 0 trong 7 ngày.

## 10. Definition of done
- Không còn luồng nào set số dư trực tiếp.
- Opening balance được model thành transaction.
- Invariant ledger đúng cho 100% account trên production.
- API contract và docs được cập nhật đầy đủ.
- Có script đối soát và kết quả đối soát lưu lại.

## 11. Thiết kế mục tiêu 100k user
### 11.1 Kiến trúc tổng thể
- Giữ mô hình modular monolith cho backend và tách tác vụ nặng sang worker async.
- API online chỉ xử lý tác vụ đồng bộ ngắn; OCR/import/report nặng đi qua queue.

### 11.2 Database và dữ liệu
- PostgreSQL: 1 primary + 1-2 read replica.
- `transactions` partition theo thời gian (tháng hoặc quý).
- `balance_snapshot` tiếp tục là cache, cập nhật atomically trong write transaction.
- Index bắt buộc:
  - `(account_id, txn_date, created_at)`
  - `(user_id, idempotency_key)` unique khi key không null
  - `(transfer_group_id)`

### 11.3 Nhất quán và chống ghi trùng
- Bắt buộc `idempotency_key` cho create/import/transfer.
- Khi ghi ledger: dùng DB transaction + lock theo account (`FOR UPDATE`) hoặc optimistic lock + retry.
- Không hard delete transaction đã posted; dùng `REVERSAL`/`ADJUSTMENT`.

### 11.4 Hiệu năng đọc và báo cáo
- Đọc số dư hiện tại từ `balance_snapshot`.
- Tạo bảng aggregate theo ngày/tháng để phục vụ báo cáo thay vì `SUM` trực tiếp trên dữ liệu lớn.
- Các báo cáo nặng chạy async và cache kết quả.

### 11.5 Vận hành và quan sát
- Chạy job reconcile định kỳ: so `balance_snapshot` với `sum(transactions.amount)` theo từng account.
- Theo dõi metrics chính:
  - DB latency/CPU/IO
  - Queue lag và số job retry
  - Tỷ lệ invariant mismatch
  - Tỷ lệ conflict idempotency

## 12. Ví dụ API (ledger-first)
### 12.1 Tạo giao dịch chi
Request:
```json
{
  "accountId": "11111111-1111-1111-1111-111111111111",
  "categoryId": "22222222-2222-2222-2222-222222222222",
  "amount": 150000,
  "type": "EXPENSE",
  "currency": "JPY",
  "txnDate": "2026-03-07",
  "note": "Đi siêu thị",
  "idempotencyKey": "txn-20260307-0001"
}
```

Response (rút gọn):
```json
{
  "id": "33333333-3333-3333-3333-333333333333",
  "accountId": "11111111-1111-1111-1111-111111111111",
  "amount": -150000,
  "type": "EXPENSE",
  "currency": "JPY"
}
```

### 12.2 Điều chỉnh số dư ví
Endpoint:
- `POST /accounts/{id}/adjust-balance`

Request:
```json
{
  "targetBalance": 500000,
  "note": "Điều chỉnh sau đối soát ngân hàng"
}
```

Kết quả:
- Backend tạo transaction `ADJUSTMENT` với `delta = targetBalance - currentBalance`.
- `balance_snapshot` được recalculate sau khi ghi ledger.

### 12.3 Transfer có idempotency
Request:
```json
{
  "fromAccountId": "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
  "toAccountId": "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb",
  "amount": 10000,
  "txnDate": "2026-03-07",
  "note": "Nạp ví",
  "idempotencyKey": "transfer-20260307-001"
}
```

Kết quả:
- Sinh cặp giao dịch:
  - `TRANSFER_OUT` amount âm.
  - `TRANSFER_IN` amount dương.
- Gắn `transfer_group_id` giống nhau để truy vết.
