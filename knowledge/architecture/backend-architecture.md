---
title: Kiến trúc Backend
category: architecture
status: canonical
verified_against:
  - backend/src/main/java/kakeibo
  - backend/src/main/resources/db/migration
last_verified: 2026-11-19
migrated_from:
  - docs/20_engineering/architecture/current-backend-architecture.md
  - docs/20_engineering/architecture/backend-long-term-design.md
  - docs/20_engineering/backend/backend-package-and-context-map.md
---

# Kiến trúc Backend

> Backend là một **single-module Spring Boot 4 / Java 25 modular monolith** áp dụng **Pragmatic Layered DDD + CQRS**, được bảo vệ tự động bằng ArchUnit và kiểm tra vệ sinh mã nguồn.

## Cấu trúc package cấp cao (`backend/src/main/java/kakeibo`)

- `api/`: HTTP adapters (`controller/`), request/response DTO (`contract/`), và `mapper/`.
- `bootstrap/`: khởi động ứng dụng (`KakeiboApplication`).
- `contexts/`: 7 bounded contexts nghiệp vụ độc lập.
- `platform/`: hạ tầng dùng chung (`config/`, `messaging/outbox/`, `observability/`, `realtime/`, `security/`).
- `sharedkernel/`: primitive dùng chung (`application/`, `domain/` như `Currency`, `Money`).

## Bản đồ 7 Bounded Contexts

| Context | Đường dẫn | Trách nhiệm chính | Mức độ kiến trúc |
| --- | --- | --- | --- |
| **`identity`** | `contexts/identity` | Đăng ký, đăng nhập, Google OAuth, Refresh Token Family rotation, Trusted Sessions, Step-up Reauth, User Profile | Layered + DB-backed session authority |
| **`ledger`** | `contexts/ledger/{account,category,transaction,budget}` | Nguồn sự thật tài chính: ví, danh mục, giao dịch, chuyển khoản, archive/safe deletion, ngân sách tháng | Pragmatic DDD (sâu ở `transaction`, gọn ở `category`) |
| **`reporting`** | `contexts/reporting` | Read-side một chiều từ ledger: monthly summary, calendar month/day, net worth, cashflow range, FX conversion, monthly snapshots | Read-model + synchronous snapshot rebuild |
| **`imports`** | `contexts/imports/{statement,mufg,rules,mail}` | Nhập sao kê PDF (Suica), MUFG Direct CSV + rules (MongoDB source registry), Mail Import (Gmail + Mercari) | Staging → Preview → Commit qua Ledger contracts |
| **`receipt`** | `contexts/receipt` | Upload đa tài sản, OCR/KIE, draft review, bounding-box evidence, confirm tạo giao dịch | Layered DDD chặt (`receipt.application` không phụ thuộc JPA/Spring Data) |
| **`dataportability`** | `contexts/dataportability/{csv,backup,shared}` | Preset CSV import (PayPay, Kakeibo Export), async CSV/XLSX export, Full JSON ZIP backup & restore | Async job worker (`SKIP LOCKED`) + snapshot consistency |
| **`notifications`** | `contexts/notifications` | Hộp thư thông báo in-app theo user, project bất đồng bộ từ RabbitMQ domain events, lưu 90 ngày | Event-driven projection + SSE thin signal |

## Giao thức ghi tài chính (Financial Write Protocol)

Mọi thay đổi sổ cái (`INCOME`, `EXPENSE`, `TRANSFER`, `ADJUSTMENT`, sửa/xóa giao dịch, safe account deletion) tuân theo 5 nguyên tắc:

1. **Atomic Commit**: ghi bản ghi giao dịch, cập nhật delta số dư ví, lưu khóa idempotency (`transaction_commands`) và ghi bản ghi outbox trong **cùng một transaction PostgreSQL**.
2. **Row Locking chống race condition**: khóa hàng (`SELECT ... FOR UPDATE`) trên các tài khoản bị ảnh hưởng; với `TRANSFER` và account safe deletion luôn khóa theo **thứ tự UUID tăng dần** để tránh deadlock.
3. **Optimistic Locking**: dùng `@Version` để phát hiện xung đột cập nhật song song (như sửa draft OCR hoặc duyệt mail candidate).
4. **Derived Balance**: `wallet_accounts.current_balance` là cached snapshot, luôn có thể tái tính từ `starting_balance` + toàn bộ giao dịch hợp lệ.
5. **Synchronous Snapshot Rebuild**: `MonthlySnapshotRebuildConsumer` lắng nghe `TransactionReportRebuildEvent`, `CategoryReportRebuildEvent` và `BackupRestoreReportRebuildEvent` với `Propagation.MANDATORY`, gom trùng và ghi lại `monthly_*_snapshots` ngay trong `beforeCommit` của transaction ghi.

## Quy tắc ranh giới & ArchUnit Guardrails

Các quy tắc sau được kiểm tra tự động trong `./gradlew check`:

- Tầng `domain` không phụ thuộc Spring Web, Spring Data hay JPA.
- `api.controller` không truy cập trực tiếp persistence ở `infrastructure`.
- Tầng `application` không phụ thuộc Spring Security, JDBC hay persistence implementation.
- Không có vòng phụ thuộc giữa các domain package; `ledger` không được phụ thuộc `reporting`, `imports` hoặc `receipt`.
- `receipt.application` hoàn toàn độc lập khỏi `receipt.infrastructure`.
- `ledger.category` không chạm trực tiếp persistence của `ledger.transaction` (đi qua capability contract `TransactionCategoryUsage`).
- Liên kết giữa các context dùng scalar UUID + application contract, không import JPA entity/repository xuyên context.

## Cơ sở dữ liệu & Migration

- PostgreSQL 18 với Flyway (`backend/src/main/resources/db/migration/V<n>__*.sql`).
- Khóa chính ưu tiên `uuidv7()` native của PostgreSQL 18 (từ `V46__adopt_native_postgres_uuidv7.sql`).
- Chi tiết quy tắc xem tại [database-and-migration-policy.md](../../docs/40_standards/backend/database-and-migration-policy.md).

## Nợ kỹ thuật kiến trúc đã ghi nhận

- Luồng MUFG import vẫn còn phụ thuộc trực tiếp vào một số domain repository/command service của `ledger`.
- Luồng Backup/Restore vẫn còn dùng trực tiếp một số JPA repository của `ledger`.
- Vẫn còn vòng gọi hai chiều giữa `identity` và `ledger` (ví dụ cấp default categories khi đăng ký và tra cứu `baseCurrency`).

## Liên quan
- [Tổng quan hệ thống](system-overview.md)
- [Tiêu chuẩn đặt tên & package Backend](../../docs/40_standards/backend/package-and-class-naming-policy.md)
- [Checklist thay đổi kiến trúc](../../docs/40_standards/backend/architecture-change-checklist.md)
