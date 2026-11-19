---
title: Statement Import (PDF, Preset CSV & MUFG Direct)
category: feature
status: canonical
verified_against:
  - backend/src/main/java/kakeibo/contexts/imports/statement
  - backend/src/main/java/kakeibo/contexts/imports/mufg
  - backend/src/main/java/kakeibo/contexts/imports/rules
  - backend/src/main/java/kakeibo/contexts/dataportability/csv
  - backend/src/main/java/kakeibo/api/controller/TransactionImportController.java
  - backend/src/main/java/kakeibo/api/controller/CsvImportController.java
  - backend/src/main/java/kakeibo/api/controller/MufgImportController.java
  - frontend/src/features/import-pdf
  - frontend/src/features/import-csv
  - frontend/src/features/banks-mufg
last_verified: 2026-11-19
migrated_from:
  - docs/10_product/workflows/transaction-import.md
  - docs/20_engineering/api/transaction-import-api.md
  - docs/20_engineering/backend/csv-import-preset-design.md
  - docs/30_operations/mufg-bank-import-rollout.md
---

# Statement Import (PDF, Preset CSV & MUFG Direct)

> Kakeibo hiện vận hành **3 pipeline nhập sao kê độc lập**, mỗi pipeline theo mô hình **Upload & Preview không ghi sổ → Review/Cấu hình → Commit nguyên tử vào Ledger**.

## So sánh nhanh 3 pipeline

| Pipeline | Định dạng hỗ trợ | Kho lưu trữ | Trạng thái | Route Frontend |
| --- | --- | --- | --- | --- |
| **1. PDF Statement** | Mobile Suica PDF (text-based) | PostgreSQL | `SUICA` sẵn sàng; `PASMO`/`ICOCA` mới stub | `/tools/import-pdf` |
| **2. Preset CSV** | PayPay CSV (JP & EN), Kakeibo Export CSV (14 cột) | PostgreSQL | Đã triển khai đầy đủ (v1) | `/tools/csv` |
| **3. MUFG Direct Bank CSV** | MUFG Direct CSV (`Windows-31J`, 9 cột) + Auto-Rules | PostgreSQL + MongoDB | Đã triển khai (`provider_code=101`) | `/banks/mufg` |

## 1. PDF Statement Import (`/transactions/import/pdf`)

- **Parser (`PdfStatementParser`, `PARSER_VERSION = "1.1.0"`, Apache PDFBox)**:
  - **`SUICA`**: hỗ trợ đầy đủ bảng lịch sử số dư Mobile Suica nhiều trang (lặp header, ký tự `¥`/`\`, suy luận chuyển năm từ ngày footer, kiểm tra running balance + delta).
  - **`PASMO` & `ICOCA`**: mới ở mức stub (`supports()` trả `false`, ném `UnsupportedFormatException`).
- **Endpoints (`TransactionImportController`)**:
  - `POST /transactions/import/pdf/preview` (`multipart/form-data`): parse & trả preview (không ghi ledger).
  - `POST /transactions/import/pdf/commit`: kiểm tra quyền sở hữu, hạn preview, tiền tệ, chống trùng (`dedupeStrategy` + `idempotencyKey`) và ghi vào Ledger.
  - `GET /transactions/import/pdf/history?page=0&size=20`, `GET /transactions/import/pdf/history/{id}`.
- **Giới hạn**: chỉ nhận PDF dạng text (PDF scan ảnh báo `PDF_TEXT_EMPTY`; PDF có mật khẩu báo `EncryptedPdfException`).

## 2. Preset-Based CSV Import (`/import/csv`)

Được thiết kế và triển khai sau sự cố [PayPay CSV Import 2026-11-16](../operations/incidents.md) nhằm loại bỏ hoàn toàn chế độ map cột tự do (`GENERIC`) dễ lỗi.

- **Endpoints (`CsvImportController`)**:
  - `GET /import/csv/presets`: danh sách preset đang hoạt động.
  - `POST /import/csv/upload` (`file`, tùy chọn `presetId`): tự nhận diện header hoặc xác thực theo `presetId` (từ chối header lạ/mơ hồ/lệch bằng `422`: `CSV_PRESET_UNSUPPORTED`, `CSV_PRESET_AMBIGUOUS`, `CSV_PRESET_MISMATCH`).
  - `PATCH /import/csv/sessions/{sessionId}`: cập nhật `presetOptions`, `unmatchedStrategy`, `targetAccountId`.
  - `POST /import/csv/sessions/{sessionId}/commit`: trả `importedCount`, `errorCount`, `filteredCount`, `duplicateCount`, `errorReportAvailable`.
  - `GET /import/csv/sessions/{sessionId}`, `GET /import/csv/sessions/{sessionId}/error-report` (`text/csv`), `GET /import/csv/history?limit=15`.
- **Các Preset đang hỗ trợ (UTF-8, chấp nhận BOM, dấu phẩy)**:
  1. **`PAYPAY` (schema v1, `PayPayCsvAdapter`)**:
     - Nhận diện cả header tiếng Nhật (`取引日`, `出金金額（円）`, `入金金額（円）`, `取引内容`, `取引先`, `取引方法`, `取引番号`) lẫn tiếng Anh (`Date & Time`, `Amount Outgoing (Yen)`, ...).
     - Luôn lọc `TOP_UP` (`チャージ`/`Top-Up`); mặc định lọc các dòng điểm (`POINTS_EARNED`, `INVESTED`, `POINTS_REMOVED`, `POINTS_EXPIRED`) trừ khi bật `includePointTransactions=true`.
     - Chế độ ví: `SINGLE_ACCOUNT` (chọn 1 ví JPY) hoặc `BY_METHOD` (`methodAccountIds`, tùy chọn `AUTO_CREATE` cho ví PayPay Balance/Point/Card; dòng thanh toán kết hợp nhiều nguồn yêu cầu map tường minh).
     - Khóa chống trùng: `paypay-csv:v1:<sha256>` tính trên `[txId, normalizedTypeToken, ISO timestamp, direction+JPY amount]` (vì `Transaction ID` của PayPay không duy nhất theo dòng); tuần tự hóa theo user bằng PostgreSQL `pg_advisory_xact_lock`.
  2. **`KAKEIBO_EXPORT` (schema v1, `KakeiboExportCsvAdapter`)**:
     - Khớp đúng 14 cột xuất từ `CsvTransactionWriter`; hỗ trợ `posted` `income`/`expense`/`transfer`; từ chối dòng chưa posted hoặc dòng hệ thống (`origin_kind` / `excluded_from_reporting=true`).
- **Giới hạn**: `KAKEIBO_EXPORT` không có mã giao dịch nguồn nên nhập lại cùng file có thể tạo trùng; session cũ trước khi chuyển sang preset trả `409 CSV_SESSION_REUPLOAD_REQUIRED`.

## 3. MUFG Direct Bank CSV Import & Rules (`/banks/mufg`)

```mermaid
sequenceDiagram
    participant U as Trình duyệt
    participant BE as MufgImportService
    participant MG as MongoDB (bank_source_documents)
    participant PG as PostgreSQL (Ledger & Rules)

    U->>BE: POST /banks/mufg/imports/preview (Windows-31J CSV)
    BE->>BE: Parse 9 cột + kiểm tra chuỗi số dư (running balance)
    BE->>MG: Dedupe theo mufg:row:<sha256>
    BE->>PG: Đánh giá Bank Import Rules theo độ ưu tiên
    BE-->>U: Preview + HMAC-SHA256 previewToken (TTL 30 phút)
    U->>BE: POST /banks/mufg/imports/commit (previewToken)
    BE->>MG: Chiếm lease RESERVED nguyên tử
    BE->>PG: Ghi giao dịch (source_mode=STRICT) + metadata nguồn
    BE->>MG: Chuyển trạng thái COMMITTED
    BE-->>U: Kết quả commit
```

- **Endpoints (`MufgImportController`, `BankImportRuleController`)**:
  - `GET /banks/mufg/setup`: danh sách ví MUFG (`provider_code = 101`), rules, rule templates.
  - `POST /banks/mufg/imports/preview`, `POST /banks/mufg/imports/commit`, `POST /banks/mufg/imports/reset`.
  - Rules CRUD: `GET|POST /banks/mufg/rules`, `PATCH /banks/mufg/rules/{ruleId}`, `POST /banks/mufg/rules/{ruleId}/delete`, `GET /banks/mufg/rule-templates`, `POST /banks/mufg/rule-templates/{templateKey}/enable`.
- **Dual-DB & Source Locking**:
  - PostgreSQL (`V37`, `V38`: `wallet_accounts.provider_code`, `transaction_source_metadata`, `bank_import_rules`) + MongoDB (`bank_source_documents` có sparse TTL tự dọn lease bỏ dở nhờ `MongoReservationReconciliationJob`).
  - Chế độ `STRICT` (1) khóa các trường gốc từ ngân hàng (`SOURCE_FIELD_LOCKED`); chỉnh sửa yêu cầu `confirmSourceUnlock: true` để chuyển sang `FLEXIBLE` (2), và có thể khôi phục nguyên bản từ MongoDB qua `/reset`.

## Giới hạn đã biết

- Trong nhóm ngân hàng trực tiếp mới chỉ có MUFG (`provider_code = 101`) và bắt buộc có MongoDB.
- Luồng MUFG import còn phụ thuộc trực tiếp vào một số domain repository/command service của `ledger` (xem [Kiến trúc Backend](../architecture/backend-architecture.md)).

## Liên quan
- [Ledger & Transactions](ledger-and-transactions.md)
- [Data Portability](data-portability.md)
- [Incidents (PayPay CSV 2026-11-16)](../operations/incidents.md)
