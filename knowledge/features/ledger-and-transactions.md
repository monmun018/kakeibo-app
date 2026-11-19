---
title: Ledger & Transactions
category: feature
status: canonical
verified_against:
  - backend/src/main/java/kakeibo/contexts/ledger
  - backend/src/main/java/kakeibo/api/controller/AccountController.java
  - backend/src/main/java/kakeibo/api/controller/CategoryController.java
  - backend/src/main/java/kakeibo/api/controller/TransactionController.java
  - frontend/src/features/accounts
  - frontend/src/features/categories
  - frontend/src/features/transactions
last_verified: 2026-11-19
migrated_from:
  - docs/10_product/business-rules/ledger-rules.md
  - docs/20_engineering/backend/transactions-target-design.md
  - docs/10_product/roadmap/2026-09-05-account-deletion-archive-backup-design.md
---

# Ledger & Transactions

> Xương sống tài chính của Kakeibo: quản lý **Accounts (Ví)**, **Categories (Danh mục)**, **Transactions (Thu/Chi/Chuyển khoản/Điều chỉnh)**, khóa trường nguồn ngân hàng và cơ chế **Archive & Safe Account Deletion**.

## Tóm tắt & Phạm vi

- **Trạng thái**: `canonical` (đã triển khai đầy đủ trên Backend V40–V46 và Frontend).
- **Chính xác hóa so với tài liệu cũ**:
  - `TRANSFER` trong mã nguồn là **một bản ghi giao dịch chuẩn duy nhất** (`account_id` → `to_account_id`), không phải 2 bản ghi outflow/inflow tách rời.
  - **Account Archive & Safe Deletion** đã triển khai hoàn chỉnh (migration `V41`, `V42`).
  - **Split transactions** (`transaction_splits` trong thiết kế đích) **chưa** triển khai trong code hiện tại.

## Nghiệp vụ & Quy tắc cốt lõi

### 1. Accounts (`WalletAccount`)
- Hỗ trợ 4 loại ví: `cash`, `bank`, `card`, `ewallet`; 3 tiền tệ chuẩn: `JPY`, `USD`, `VND`.
- Có thể gắn `AccountProvider` (all JPY): `MUFG=101`, `SMBC=102`, `MIZUHO=103`, `SUICA=201`, `PAYPAY=202`, `PAIDY=301`.
- **Số dư khởi tạo (`startingBalance`)**: không tính vào thu nhập/chi tiêu. Nếu ví chưa có giao dịch, sửa `startingBalance` cập nhật trực tiếp baseline; nếu đã có giao dịch, hệ thống tạo giao dịch `ADJUSTMENT` để cân bằng.
- **Khóa tiền tệ**: không thể đổi `currency` của ví sau khi đã phát sinh giao dịch (`AccountCurrencyCannotChangeException`).
- **Điều chỉnh số dư (`POST /accounts/{id}/adjust-balance`)**: tạo bản ghi `ADJUSTMENT` để đưa `current_balance` về `targetBalance`.

### 2. Categories
- Gắn cứng chiều `income` hoặc `expense`; hỗ trợ cây cha–con (`parentId`), `sortOrder`, `icon`, `color`.
- Khi người dùng đăng ký mới, `DefaultCategoryProvisioningService` tự cấp danh mục mặc định theo locale (`JP`: 17 danh mục, `VN`: 15+ danh mục, `EN` fallback).
- **Xóa danh mục**: dọn trước các tham chiếu soft-deleted; nếu còn giao dịch active đang dùng thì chặn (`CategoryHasTransactionsException`).
- Đổi tên/loại danh mục kích hoạt đồng bộ lại monthly reporting snapshots cho các tháng liên quan (`CategoryReportRebuildEvent`).

### 3. Transactions & Transfers
- 5 loại giao dịch: `OPENING_BALANCE`, `INCOME`, `EXPENSE`, `TRANSFER`, `ADJUSTMENT`; trạng thái ghi sổ `POSTED` / `PENDING`; xóa mềm qua `deleted_at`.
- **Bất biến bắt buộc**:
  - Số tiền phải dương (`Money.requirePositive()`), ngoại trừ `ADJUSTMENT`.
  - `counterpartyName` tối đa 255 ký tự; `note` tối đa 500 ký tự.
  - Tiền tệ giao dịch phải khớp tiền tệ của ví; `TRANSFER` yêu cầu 2 ví khác nhau cùng tiền tệ.
  - `INCOME` chỉ đi với category `income`; `EXPENSE` chỉ đi với category `expense`.
  - Tạo mới yêu cầu `commandKey` chống ghi trùng khi retry HTTP.
- **Khóa nguồn ngân hàng (`sourceMode`)**: giao dịch nhập từ MUFG mặc định `STRICT` (1). Sửa trường bị khóa yêu cầu `confirmSourceUnlock = true` (chuyển sang `FLEXIBLE` = 2); có thể khôi phục nguyên bản qua `POST /transactions/{id}/reset-from-source`.

### 4. Archive & Safe Account Deletion (V41 / V42)
- **Archive (`archived_at`)**: ví đã lưu trữ bị khóa mọi ghi/sửa/xóa/adjust (`AccountArchivedException`), nhưng vẫn giữ nguyên trong lịch sử, Net Worth và báo cáo cũ.
- **Safe Deletion Flow**:

```mermaid
sequenceDiagram
    participant U as Người dùng
    participant FE as AccountDeletionModal
    participant BE as AccountController / Ledger
    participant DB as PostgreSQL

    U->>FE: Chọn xóa ví
    FE->>BE: GET /accounts/{id}/deletion-preview
    BE-->>FE: Số giao dịch, transfer, previewRevision, mô phỏng số dư ví đối ứng
    opt Người dùng chọn sao lưu trước
        FE->>BE: Tạo & xác minh Backup ZIP (backupJobId)
    end
    FE->>BE: POST /accounts/{id}/delete (policy, previewRevision, idempotencyKey, confirmationAccountName)
    BE->>DB: Khóa các ví liên quan theo thứ tự UUID tăng dần
    BE->>DB: Xử lý transfer (PRESERVE_COUNTERPART / DELETE_RELATED / NONE) + rebuild snapshot trong transaction
    BE->>DB: Ghi account_source_cleanups (dọn nguồn sau commit)
    BE-->>FE: Operation receipt (hỗ trợ GET /accounts/deletion-operations/{operationId})
```

- Khi chọn `PRESERVE_COUNTERPART`: transfer gắn ví bị xóa được chuyển thành **Converted Deletion Transfer** (`origin_kind = 'account_deletion_transfer'`), giữ nguyên số dư ví còn lại, **loại trừ** khỏi báo cáo thu/chi, ngân sách, cashflow và lịch; các trường cốt lõi (`accountId`, `type`, `categoryId`, `currency`) bị khóa bất biến và hiển thị qua `ConvertedTransferBadge`.

## Kiến trúc & Điểm chạm mã nguồn

- **Backend Controllers (`backend/src/main/java/kakeibo/api/controller/`)**:
  - `AccountController`: `POST|GET /accounts`, `PATCH /accounts/{id}`, `POST /accounts/{id}/{adjust-balance,archive,unarchive,delete}`, `GET /accounts/{id}/deletion-preview`, `GET /accounts/deletion-operations/{operationId}`.
  - `AccountProviderController`: `GET /account-providers`.
  - `CategoryController`: `POST|GET /categories`, `PATCH /categories/{id}`, `POST /categories/{id}/delete`.
  - `TransactionController`: `POST|GET /transactions`, `GET|PATCH /transactions/{id}`, `POST /transactions/{id}/{delete,reset-from-source}` (`size` tối đa 100).
- **Backend Context**: `backend/src/main/java/kakeibo/contexts/ledger/{account,category,transaction}/`.
- **Frontend**:
  - `frontend/src/features/accounts/` (`/accounts`)
  - `frontend/src/features/categories/` (`/categories`)
  - `frontend/src/features/transactions/` (`/transactions`, `/transactions/new`)

## Giới hạn đã biết

- Chưa hỗ trợ **Split Transactions** (chia một giao dịch vào nhiều danh mục) và **Recurring Transactions**.
- Chưa hỗ trợ chuyển khoản xuyên tiền tệ (cross-currency transfer).

## Liên quan
- [Kiến trúc Backend](../architecture/backend-architecture.md)
- [Budgets & Reporting](budgets-and-reporting.md)
- [Data Portability](data-portability.md)
- [Glossary](../glossary.md)
