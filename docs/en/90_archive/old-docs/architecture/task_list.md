# Task List - Ledger-First

Tài liệu tham chiếu: [20-ledger-first-implementation-plan.md](../../../architecture/20-ledger-first-implementation-plan.md)

## 0. Rule cập nhật task (bắt buộc)
- Khi chuyển task từ `[ ]` sang `[x]`, phải ghi thêm `Evidence` ngay dưới task đó.
- `Evidence` phải chỉ rõ nơi hiện thực:
  - Class/service/repository đã sửa.
  - File migration hoặc API DTO/controller liên quan.
  - Test đã thêm/chạy để xác nhận.
- Nếu task chưa có evidence thì xem như chưa done.

Mẫu ghi evidence:
- `Evidence: Implement tại class ...`
- `Evidence: Migration ...`
- `Evidence: Test ...`

Ví dụ:
- [x] Cập nhật `AccountService.create`: init value tạo `OPENING_BALANCE` transaction.
  - `Evidence: Implement tại class AccountService, file /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/AccountService.java`
  - `Evidence: Test ./gradlew test (backend) pass`

## 1. Phase 1 - Schema forward-compatible
- [x] Tạo migration thêm cột `transactions.type`.
  - `Evidence: Migration /Users/quymao/dev/kakeibo-app/backend/src/main/resources/db/migration/V13__ledger_first_transaction_schema.sql`
- [x] Tạo migration thêm cột `transactions.idempotency_key`.
  - `Evidence: Migration /Users/quymao/dev/kakeibo-app/backend/src/main/resources/db/migration/V13__ledger_first_transaction_schema.sql`
- [x] Tạo migration thêm cột `transactions.reversal_of_transaction_id` (FK -> `transactions.id`).
  - `Evidence: Migration /Users/quymao/dev/kakeibo-app/backend/src/main/resources/db/migration/V13__ledger_first_transaction_schema.sql`
- [x] Tạo index `(account_id, txn_date, created_at)` cho `transactions`.
  - `Evidence: Migration /Users/quymao/dev/kakeibo-app/backend/src/main/resources/db/migration/V13__ledger_first_transaction_schema.sql`
- [x] Tạo index `transfer_group_id` (nếu chưa đủ theo nhu cầu query hiện tại).
  - `Evidence: Đã có index từ migration /Users/quymao/dev/kakeibo-app/backend/src/main/resources/db/migration/V8__add_transfer_group_id.sql`
- [x] Tạo unique index `(user_id, idempotency_key)` với điều kiện `idempotency_key IS NOT NULL`.
  - `Evidence: Migration /Users/quymao/dev/kakeibo-app/backend/src/main/resources/db/migration/V13__ledger_first_transaction_schema.sql`
- [x] Thêm check constraint cho `type` và dấu `amount`.
  - `Evidence: Constraint ck_transactions_type_amount_sign tại migration /Users/quymao/dev/kakeibo-app/backend/src/main/resources/db/migration/V13__ledger_first_transaction_schema.sql`
- [x] Viết script rollback migration tương ứng.
  - `Evidence: Script /Users/quymao/dev/kakeibo-app/scripts/rollback_ledger_first_v13.sql`
- [ ] Chạy migration trên môi trường staging và lưu log kiểm chứng.

## 2. Phase 2 - Service write-path ledger-first
- [x] Cập nhật `AccountService.create`: init value tạo `OPENING_BALANCE` transaction.
  - `Evidence: Implement tại class /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/AccountService.java`
- [x] Chuẩn hóa `TransactionService.create/update` theo `type` + sign rule.
  - `Evidence: Implement tại class /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/TransactionService.java`
  - `Evidence: Enum type tại /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/persistence/transaction/TransactionType.java`
- [x] Cập nhật flow transfer: ghi cặp `TRANSFER_OUT` và `TRANSFER_IN` có liên kết `transfer_group_id`.
  - `Evidence: Implement tại class /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/TransactionService.java`
- [x] Cập nhật `TransactionImportService`: không ép `abs()`, map đúng thu/chi.
  - `Evidence: Implement tại class /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/TransactionImportService.java`
- [x] Cập nhật `ReceiptOcrService`: map `INCOME/EXPENSE` nhất quán theo loại.
  - `Evidence: Implement tại class /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/ReceiptOcrService.java`
- [x] Khóa hard delete với posted transaction; thay bằng luồng `REVERSAL` nếu cần hủy.
  - `Evidence: Xử lý delete bằng reversal tại /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/TransactionService.java`
- [x] Đảm bảo mọi write-path gọi cập nhật `balance_snapshot` trong cùng transaction.
  - `Evidence: Recalculate sau create/update/transfer/delete(reversal)/import/ocr trong các service tương ứng`
  - `Evidence: Test ./gradlew test (backend) pass`

## 3. Phase 3 - API contract và tương thích
- [x] Bổ sung `type` vào DTO/create API cho transaction.
  - `Evidence: DTO cập nhật tại /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/dto/TransactionDtos.java`
- [x] Thiết kế endpoint `adjust balance` tạo transaction `ADJUSTMENT`.
  - `Evidence: DTO /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/dto/AccountDtos.java`
  - `Evidence: Controller /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/controller/AccountController.java`
  - `Evidence: Service /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/AccountService.java`
- [x] Bổ sung `idempotencyKey` cho create/import/transfer.
  - `Evidence: DTO transactions/import cập nhật tại /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/dto/TransactionDtos.java và /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/dto/TransactionImportDtos.java`
  - `Evidence: Xử lý idempotency tại /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/TransactionService.java và /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/TransactionImportService.java`
- [x] Giữ backward compatibility 1 phiên bản cho payload cũ.
  - Evidence: `type` và `idempotencyKey` để optional, fallback infer từ category/amount tại `TransactionService`.
- [x] Cập nhật tài liệu API và ví dụ request/response.
  - `Evidence: Bổ sung section "Ví dụ API (ledger-first)" tại 20-ledger-first-implementation-plan.md`

## 4. Phase 4 - Backfill dữ liệu cũ
- [x] Chốt quy tắc baseline để sinh `OPENING_BALANCE` cho account cũ.
  - `Evidence: Baseline rule ghi trong /Users/quymao/dev/kakeibo-app/scripts/ledger_first_backfill.sql`
- [x] Viết script backfill tạo opening transaction cho account legacy.
  - `Evidence: Script /Users/quymao/dev/kakeibo-app/scripts/ledger_first_backfill.sql`
- [x] Set `accounts.initial_balance = 0` sau khi backfill.
  - `Evidence: SQL update trong /Users/quymao/dev/kakeibo-app/scripts/ledger_first_backfill.sql`
- [x] Recalculate `balance_snapshot` toàn bộ account.
  - `Evidence: SQL reconcile tổng số dư trong /Users/quymao/dev/kakeibo-app/scripts/ledger_first_backfill.sql`
- [ ] Chạy script reconcile trước/sau và xuất báo cáo lệch.
- [ ] Dry-run đầy đủ trên staging trước production.

## 5. Phase 5 - Test và chất lượng
- [x] Unit test: sign mapping theo `type`.
  - `Evidence: Test /Users/quymao/dev/kakeibo-app/backend/src/test/java/com/example/kakeibo/api/service/TransactionServiceTest.java`
- [x] Unit test: mở ví có/không có init value.
  - `Evidence: Test /Users/quymao/dev/kakeibo-app/backend/src/test/java/com/example/kakeibo/api/service/AccountServiceTest.java`
- [x] Test compile/chạy backend.
  - `Evidence: ./gradlew test pass tại /Users/quymao/dev/kakeibo-app/backend`
- [ ] Integration test: create/update/reversal/transfer cập nhật snapshot đúng.
- [ ] Integration test: import/OCR không đảo sai dấu tiền.
- [ ] Integration test: idempotency cùng key không tạo duplicate.
- [ ] Concurrency test: ghi song song cùng account không lệch invariant.
- [ ] Data migration test: fixture legacy -> backfill -> invariant đúng.

## 6. Phase 6 - Rollout 100k user
- [ ] Thêm feature flag `ledger_first_write_path`.
- [ ] Bật canary 5-10% user nội bộ.
- [ ] Theo dõi metrics: latency, queue lag, idempotency conflict, invariant mismatch.
- [ ] Chạy reconcile job định kỳ (tối thiểu theo giờ) và cảnh báo tự động.
- [ ] Mở rộng rollout lên 100% khi mismatch = 0 liên tục 7 ngày.

## 7. Phase 7 - Cleanup
- [ ] Gỡ logic sử dụng `accounts.initial_balance` trong service layer.
- [ ] Tạo migration drop cột `accounts.initial_balance`.
- [ ] Dọn endpoint/DTO deprecated.
- [ ] Chốt tài liệu vận hành và runbook sự cố ledger mismatch.

## 8. Risk checklist bắt buộc trước Go-Live
- [ ] Không còn đường ghi nào bypass ledger (`transactions`).
- [x] Không còn hard delete transaction đã posted.
  - `Evidence: delete chuyển sang reversal tại /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/TransactionService.java`
- [x] Reversal flow hoạt động và có liên kết `reversal_of_transaction_id`.
  - `Evidence: Entity + migration + service tại /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/persistence/transaction/TransactionEntity.java, /Users/quymao/dev/kakeibo-app/backend/src/main/resources/db/migration/V13__ledger_first_transaction_schema.sql, /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/TransactionService.java`
- [ ] Snapshot luôn khớp `sum(transactions.amount)` theo account.
- [ ] Có cảnh báo chủ động khi invariant mismatch > 0.

## 9. Reporting snapshot theo tháng
- [x] Tạo schema `monthly_currency_snapshots` và `monthly_category_snapshots`.
  - `Evidence: Migration /Users/quymao/dev/kakeibo-app/backend/src/main/resources/db/migration/V14__create_monthly_report_snapshots.sql`
- [x] Thêm repository + service rebuild snapshot tháng từ ledger.
  - `Evidence: Repository /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/persistence/reporting/MonthlyCurrencySnapshotRepository.java`
  - `Evidence: Repository /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/persistence/reporting/MonthlyCategorySnapshotRepository.java`
  - `Evidence: Service /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/MonthlyReportSnapshotService.java`
- [x] Update write-path để rebuild snapshot tháng theo `txn_date`.
  - `Evidence: Account write-path /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/AccountService.java`
  - `Evidence: Transaction write-path /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/TransactionService.java`
  - `Evidence: Import write-path /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/TransactionImportService.java`
  - `Evidence: OCR write-path /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/ReceiptOcrService.java`
- [x] `ReportingService.monthlySummary` ưu tiên đọc snapshot, fallback ledger nếu chưa có snapshot.
  - `Evidence: Implement /Users/quymao/dev/kakeibo-app/backend/src/main/java/com/example/kakeibo/api/service/ReportingService.java`
- [x] Bổ sung unit test cho luồng snapshot report.
  - `Evidence: Test /Users/quymao/dev/kakeibo-app/backend/src/test/java/com/example/kakeibo/api/service/ReportingServiceTest.java`
- [x] Thêm script backfill snapshot tháng cho dữ liệu hiện hữu.
  - `Evidence: Script /Users/quymao/dev/kakeibo-app/scripts/backfill_monthly_report_snapshots.sql`
