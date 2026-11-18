# Quy Tắc Database Và Flyway Migration

## 1. Mục đích và Phạm vi

Tài liệu này là nguồn chuẩn cho các quy tắc về thiết kế schema PostgreSQL, viết Flyway migration và ranh giới truy cập dữ liệu trong backend Kakeibo (`backend/`).

## 2. Quy ước Flyway Migration

- Flyway được bật mặc định với thư mục migration tại `backend/src/main/resources/db/migration/`.
- Mọi thay đổi schema database (`CREATE TABLE`, `ALTER TABLE`, index, constraint, backfill) **bắt buộc** đi kèm một file migration mới.
- Đặt tên file theo định dạng `V<số-phiên-bản>__<mô-tả_snake_case>.sql` (ví dụ `V49__add_csv_preset_sessions.sql`).
- **Không** sửa đổi file migration đã được merge hoặc đã chạy trên môi trường khác; mọi điều chỉnh sau đó phải tạo version mới.

## 3. Khóa chính và kiểu dữ liệu chuẩn

- Khóa chính kiểu `UUID` trên PostgreSQL 18 mặc định dùng hàm native `uuidv7()` cho `DEFAULT` cột `id` (theo chuẩn đã thống nhất tại `V46__adopt_native_postgres_uuidv7.sql`).
- Không hardcode dữ liệu cá nhân thật hay credential trong seed/migration SQL.

## 4. Ranh giới sở hữu dữ liệu (Data Ownership)

- Mỗi bounded context sở hữu các bảng, JPA entity và repository persistence của riêng mình.
- **Không** truy cập trực tiếp bảng, JPA entity hoặc Spring Data repository thuộc bounded context khác; mọi trao đổi xuyên context phải đi qua application contract công khai (xem [Quy tắc đặt tên package và class backend](package-and-class-naming-policy.md)).
- Các mutation tài chính ảnh hưởng transaction, account hoặc balance phải đi qua canonical write contract của Ledger.

## 5. Tương thích, kiểm thử và rollout

- Migration liên quan đến constraint, concurrent mutation, outbox, auth hoặc schema thay đổi lớn phải có integration test chạy trên PostgreSQL thật qua Testcontainers (ví dụ `ReceiptSchemaMigrationTest`, `*PostgresIntegrationTest`).
- Không giữ database transaction mở trong lúc gọi HTTP/external I/O.
- Với thay đổi schema không tương thích ngược cho rolling deploy (ví dụ đổi contract refresh token hoặc khóa ngoại cần cửa sổ bảo trì), phải nêu rõ tác động migration, thứ tự triển khai và chiến lược rollback trong pull request (xem [Checklist thay đổi kiến trúc backend](architecture-change-checklist.md) và [Deployment, observability và security](../../30_operations/deployment-observability-and-security.md)).
