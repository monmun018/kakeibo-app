# Đặc Tả Chức Năng Transactions

## 1. Mục tiêu

Tài liệu này mô tả thiết kế hiện tại của chức năng `transactions` sau khi chuyển sang mô hình DDD + CQRS + event-driven projection.

Mục tiêu chính:

- Đảm bảo nghiệp vụ ghi sổ là nguồn sự thật duy nhất.
- Tách rõ write model và read model.
- Hỗ trợ `idempotency` cho lệnh ghi.
- Tránh hard delete và giữ được audit trail.
- Cho phép UI/report đọc dữ liệu đơn giản, nhất quán theo semantics "reversal = hủy nghiệp vụ gốc".

Không nằm trong phạm vi hiện tại:

- Payment authorization / hold / capture / release.
- FX conversion và bút toán đa tiền tệ phức tạp.
- Full event sourcing.
- Reporting realtime tuyệt đối đồng bộ với write path.

## 2. Bounded Context và mô hình domain

Bounded context hiện tại là `Ledger`.

Các thành phần chính:

- Shared domain:
  - `Currency`
  - `Money`
- Accounts domain:
  - `AccountType`
  - `WalletAccount`
  - `BalanceProjection`
- Transactions domain:
  - `LedgerTransaction`
  - `LedgerEntry`
  - `TransactionType`
  - `ReadTransactionType`
  - `EntryType`
- Domain policy:
  - `ReversalOnlyPolicy`

Ý nghĩa thiết kế:

- `Currency` là closed enum, chỉ cho phép `JPY | USD | VND`.
- `AccountType` là closed enum, chỉ cho phép `cash | bank | card | ewallet`.
- `WalletAccount` biểu diễn ví/tài khoản với invariant "một ví gắn một currency".
- `LedgerTransaction` biểu diễn một nghiệp vụ business có thể sinh ra một hoặc nhiều `LedgerEntry`.
- `LedgerEntry` là bản ghi bất biến của một nghiệp vụ tài chính.
- Sửa hoặc xóa nghiệp vụ không làm thay đổi bản ghi gốc; thay vào đó dùng `REVERSE` hoặc `AMEND`.
- `BalanceProjection` là read model, không phải nguồn sự thật.

### 2.1 Package layout hiện tại

```text
ledger/shared/domain
  Currency
  CategoryType

ledger/accounts/domain
  AccountType
  WalletAccount
  BalanceProjection

ledger/accounts/application
  WalletAccountApplicationService
  AccountProjectionCoordinator

ledger/accounts/infrastructure
  WalletAccountPersistenceAdapter
  WalletAccountMapper

ledger/transactions/domain
  LedgerTransaction
  LedgerEntry
  Money
  TransactionType
  ReadTransactionType
  EntryType
  ReversalOnlyPolicy

ledger/transactions/application
  RecordEntryCommandHandler
  RecordTransferCommandHandler
  UpdateEntryCommandHandler
  DeleteEntryCommandHandler
  ListTransactionsQueryHandler
  CalendarMonthQueryHandler
  CalendarDayQueryHandler

ledger/transactions/infrastructure
  repositories / outbox / RabbitMQ / projections

ledger/reporting/application
  LedgerReportingApplicationService
```

## 3. Nguyên tắc nghiệp vụ

1. Mọi thay đổi số dư phải đi qua ledger.
2. `ledger_entries` là nguồn sự thật cho transaction core.
3. Không hard delete giao dịch đã ghi sổ.
4. Reversal là nghiệp vụ bù trừ, không phải update inplace.
5. Transfer luôn là cặp bút toán đối ứng cùng `transfer_group_id`.
6. Read side có thể trễ ngắn hạn so với write side.

## 4. Kiến trúc mức cao

```text
Frontend / API client
        |
        v
TransactionController / AccountController / ReportingController
        |
        v
Application services in ledger.*
        |
        v
Write model (ledger_entries + ledger_commands + outbox_events)
        |
        v
RabbitMQ / domain events
        |
        +--> transaction_read_model projection
        |
        +--> account_balance_read_model projection
        |
        v
Read APIs / reporting / calendar / dashboard
```

Phân tách trách nhiệm:

- Trước MQ: xử lý lệnh người dùng, validate, ghi nguồn sự thật.
- Sau MQ: xử lý event phát sinh để cập nhật projection phục vụ đọc nhanh.

Compatibility note:

- `api/service/AccountService` hiện chỉ còn là facade mỏng để giữ ổn định controller và module Import/OCR bị khóa.
- Reporting đã được chuyển vào `ledger.reporting.application`.
- Persistence entity và read model vẫn lưu `String` để tránh migration; mapper/application chịu trách nhiệm convert sang enum.

## 5. Write model

### 5.1 `ledger_entries`

Lưu nghiệp vụ gốc, immutable.

Cột chính:

- `id`
- `user_id`
- `account_id`
- `category_id`
- `entry_type`
- `amount`
- `currency`
- `txn_date`
- `note`
- `transfer_group_id`
- `created_at`

Semantics:

- `INCOME`: dòng thu
- `EXPENSE`: dòng chi
- `ADJUSTMENT`: dòng điều chỉnh chủ động
- `TRANSFER_OUT`: tiền đi ra khỏi ví nguồn
- `TRANSFER_IN`: tiền đi vào ví đích

### 5.2 `ledger_commands`

Lưu idempotency theo `commandKey`.

Mục đích:

- Cùng một lệnh gửi lại nhiều lần không tạo thêm entry mới.
- Cho phép trả kết quả cũ nếu request bị retry từ UI/network.

### 5.3 `outbox_events`

Lưu event cần publish ra broker.

Mục đích:

- Không publish trực tiếp trong controller/service business.
- Đảm bảo event chỉ được phát khi DB transaction đã commit.
- Cho phép retry publish nếu broker tạm thời lỗi.

## 6. Read model

### 6.1 `transaction_read_model`

Read model chuẩn cho list/calendar.

Đặc điểm:

- Chỉ chứa transaction còn "visible".
- Chuẩn hóa type về `income | expense | transfer`.

### 6.2 `account_balance_read_model`

Read model số dư tài khoản.

Đặc điểm:

- Tối ưu để đọc nhanh số dư hiện tại.
- Được sync ngược vào `accounts.balance_snapshot` để UI/account list đọc đơn giản.

### 6.3 `projection_checkpoint`

Theo dõi event đã được consumer xử lý hay chưa.

Mục đích:

- Consumer idempotent.
- Tránh apply event trùng khi broker retry hoặc publisher resend.

## 7. API contract hiện tại

Write endpoints:

- `POST /transactions`
- `POST /transactions/transfers`
- `PATCH /transactions/{entryId}`
- `POST /transactions/{entryId}/delete`

Read endpoints:

- `GET /transactions`
- `GET /reports/calendar-month`
- `GET /reports/calendar-day`

Tạm khóa trong phase hiện tại:

- Import PDF
- Receipt OCR

Các endpoint này hiện trả `503 FEATURE_TEMP_DISABLED`.

### 7.1 Quy tắc write request

- `commandKey` là bắt buộc.
- `amount` được hiểu theo domain, không infer mơ hồ ở controller.
- `entryType` là một phần của contract ghi.

### 7.2 Quy tắc read response

UI không đọc trực tiếp `ledger_entries`.

Response đọc chuẩn hóa theo projection:

- `entryId`
- `type`
- `amount`
- `currency`
- `txnDate`
- `accountId`
- `categoryId`
- `note`
- `transferGroupId`

## 8. Luồng xử lý chi tiết

### 8.1 Ví dụ: ghi khoản chi `1000 JPY`

```text
1. Frontend gọi POST /transactions
   body: {
     commandKey,
     accountId,
     entryType: "EXPENSE",
     amount: 1000,
     currency: "JPY",
     txnDate,
     categoryId?,
     note?
   }

2. Controller map DTO -> RecordEntryCommand

3. Command handler:
   - validate account/category/currency
   - tạo LedgerEntry EXPENSE với amount = -1000
   - ghi ledger_entries
   - ghi ledger_commands
   - ghi outbox_events

4. API trả accepted response
   - entryIds
   - commandKey
   - ledgerEventIds
   - acceptedAt

5. Outbox publisher publish event lên RabbitMQ

6. Consumer cập nhật:
   - transaction_read_model: thêm transaction visible
   - account_balance_read_model: giảm số dư ví 1000

7. UI đọc lại qua GET /transactions hoặc account list/report
```

### 8.2 Tại sao không làm tất cả sau MQ

Vì core tài chính cần:

- xác nhận write thành công ngay tại thời điểm user bấm lưu
- giữ `idempotency`
- đảm bảo source of truth được commit ACID trong DB

MQ không phải nguồn sự thật của transaction core; MQ chỉ là cơ chế lan truyền event để dựng read model.

## 9. Update và delete trực tiếp

Thiết kế hiện tại đã bỏ public semantics kiểu kế toán `reverse/amend` cho transaction thông thường.

Thay vào đó:

- `PATCH /transactions/{entryId}`: sửa trực tiếp row hiện có
- `POST /transactions/{entryId}/delete`: xóa thật transaction

Semantics hiện tại:

- `delete` = hard delete
- `update` = update inplace
- projection và snapshot sẽ được rebuild ngay sau mutation để UI thấy trạng thái mới

Lưu ý:

- `ADJUSTMENT` vẫn tồn tại cho use case chỉnh số dư ví

## 10. Transfer

Transfer không phải một row đơn lẻ.

Thiết kế hiện tại:

- 1 `TRANSFER_OUT` cho account nguồn
- 1 `TRANSFER_IN` cho account đích
- cả hai dùng chung `transfer_group_id`

Lợi ích:

- rõ semantics theo từng account
- dễ rebuild balance
- không cần xử lý đặc biệt kiểu "một record chạm hai ví"

## 11. Tính nhất quán

### 11.1 Write side

Write side yêu cầu tính nhất quán mạnh:

- ghi ledger entry
- ghi command idempotency
- với create/transfer: có outbox event
- với update/delete: rebuild projection đồng bộ sau mutation

Tức là current model đang hybrid:

- create/transfer vẫn theo ledger-first + outbox
- update/delete cho app-note semantics được xử lý trực tiếp và rebuild projection ngay trong transaction

### 11.2 Read side

Read side là eventual consistency.

Hệ quả:

- ngay sau khi write xong, projection có thể chưa cập nhật tức thì
- list/calendar/balance đọc nhanh có thể trễ ngắn hạn
- sau khi consumer bắt kịp, read model sẽ hội tụ về trạng thái đúng

## 12. Invariants cần giữ

1. Không có write path nào bypass ledger.
2. Một `commandKey` không được tạo nhiều kết quả khác nhau.
3. Balance projection phải phản ánh đúng dữ liệu hiện còn tồn tại sau update/delete.
4. Transfer phải đủ cặp IN/OUT.
5. Currency của ví không được đổi nếu ví đã có ledger entries.

## 13. Reporting và budget

Hiện tại:

- list transaction đọc từ `transaction_read_model`
- calendar đọc từ `transaction_read_model`
- budget đọc từ `transaction_read_model`
- monthly summary ưu tiên snapshot tháng; nếu chưa có snapshot thì fallback sang `transaction_read_model`

Điều này giúp:

- tránh query business phức tạp trên write model
- giảm lặp logic tổng hợp ở nhiều nơi
- giữ một semantics đọc thống nhất

## 14. RabbitMQ và event processing

Exchange:

- `kakeibo.ledger.events`

Routing key chính:

- `ledger.entry.recorded`
- `ledger.transfer.recorded`

Thành phần runtime:

- Outbox publisher job poll `outbox_events`
- Transaction projection consumer
- Balance projection consumer

Vai trò:

- publisher: chuyển event từ DB ra broker
- consumer: biến event thành read model

## 15. Rủi ro và giới hạn hiện tại

### 15.1 Rủi ro chấp nhận được

- Projection trễ ngắn hạn nếu MQ/consumer chậm.
- Nếu RabbitMQ down, write vẫn commit nhưng UI đọc nhanh sẽ chậm cập nhật cho đến khi publish/consume phục hồi.

### 15.2 Giới hạn còn tồn tại

- Chưa có DLQ/runbook retry đầy đủ mức production-grade.
- Chưa có payment authorization core.
- Chưa có chiến lược concurrency khắc nghiệt cho use case debit real-time mật độ cao.
- Import/OCR đang bị khóa kỹ thuật trong phase này.

### 15.3 Legacy còn lại

Phần `transaction core` runtime hiện là hybrid.

Tuy nhiên:

- một số module Import/OCR cũ vẫn còn code legacy trong codebase
- các module này đang bị khóa bằng `503 FEATURE_TEMP_DISABLED`

Nói cách khác:

- create/transfer vẫn dùng ledger-first
- update/delete đã quay về app-note semantics
- legacy Import/OCR vẫn bị cô lập nhưng chưa bị xóa sạch khỏi repository

## 16. Quyết định thiết kế

Các quyết định quan trọng đã chốt:

- `Ledger-first`
- `Append-only write model`
- `Idempotency theo command`
- `Outbox trước broker`
- `Projection sau broker`
- `CQRS cho read-heavy use case`
- `Update/delete trực tiếp cho transaction app-note`
- `Big-bang replace API transactions`

## 17. Khi nào cần nâng cấp thêm

Thiết kế hiện tại phù hợp cho ứng dụng sổ chi tiêu cá nhân/gia đình và có thể tăng trưởng đáng kể nếu vận hành đúng.

Cần nâng cấp thêm khi:

- xuất hiện debit authorization theo thời gian thực
- cần chống race số dư ở mức rất cao
- yêu cầu compliance/audit nghiêm ngặt hơn
- cần analytics hoặc fraud pipeline chuyên biệt

Khi đó nên cân nhắc thêm:

- lock/serialization policy rõ hơn cho account hot
- DLQ và replay tooling
- observability cho outbox/consumer lag
- domain riêng cho authorization/payment lifecycle

## 18. Tài liệu liên quan

- [20-ledger-first-implementation-plan.md](../../../architecture/20-ledger-first-implementation-plan.md)
- [task_list.md](../../../architecture/task_list.md)
