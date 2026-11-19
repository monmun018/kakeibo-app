---
title: Thuật ngữ Domain (Glossary)
category: reference
status: canonical
verified_against:
  - backend/src/main/java/kakeibo/sharedkernel/domain
  - backend/src/main/java/kakeibo/contexts/ledger
  - backend/src/main/java/kakeibo/contexts/identity
last_verified: 2026-11-19
migrated_from:
  - docs/10_product/domain/domain-terms.md
  - docs/10_product/domain/domain-overview.md
---

# Thuật ngữ Domain (Glossary)

> Tập hợp định nghĩa ngắn gọn, thống nhất giữa sản phẩm và mã nguồn để tránh hiểu sai khi thiết kế hoặc trao đổi kỹ thuật.

## Tài chính & Sổ cái (Ledger)

| Thuật ngữ | Định nghĩa |
| --- | --- |
| **Account (`WalletAccount`)** | Ví/tài khoản chứa tiền của người dùng (`cash`, `bank`, `card`, `ewallet`), gắn một loại tiền tệ cố định (`JPY`, `USD`, `VND`), có thể gắn `AccountProvider` (như `MUFG=101`, `SUICA=201`, `PAYPAY=202`). |
| **Starting Balance (Opening Balance)** | Số dư khởi tạo ban đầu (`starting_balance`, `starting_balance_at`) làm mốc tính số dư ví; **không** được tính vào thu nhập hay chi tiêu. |
| **Current Balance** | Số dư hiện tại lưu trên `wallet_accounts` dạng cached snapshot, luôn có thể tái dựng từ `starting_balance` cộng toàn bộ giao dịch hợp lệ. |
| **Adjustment (`ADJUSTMENT`)** | Giao dịch điều chỉnh số dư thủ công tạo qua `POST /accounts/{id}/adjust-balance` (hoặc khi chỉnh `startingBalance` trên ví đã có giao dịch) để đồng bộ số dư thực tế. |
| **Category** | Nhãn phân loại do người dùng sở hữu, gắn cứng chiều `income` hoặc `expense`, hỗ trợ cấu trúc cha–con (`parentId`), `icon`, `color`, `sortOrder`. |
| **Transaction** | Bản ghi tài chính chuẩn duy nhất (`OPENING_BALANCE`, `INCOME`, `EXPENSE`, `TRANSFER`, `ADJUSTMENT`), có `posting_status` (`POSTED` / `PENDING`) và soft-delete qua `deleted_at`. |
| **Transfer (`TRANSFER`)** | Một bản ghi giao dịch chuẩn duy nhất có `account_id` (nguồn) và `to_account_id` (đích) cùng tiền tệ; **không** tính vào tổng thu nhập/chi tiêu báo cáo. |
| **Converted Deletion Transfer** | Giao dịch chuyển khoản được chuyển đổi khi xóa an toàn một ví theo chính sách `PRESERVE_COUNTERPART` (`origin_kind = 'account_deletion_transfer'`). Giữ nguyên số dư ví còn lại nhưng bị loại trừ khỏi báo cáo thu/chi, ngân sách và lịch. |
| **Budget** | Hạn mức chi tiêu theo tháng cho từng expense category (`month` chuẩn hóa về ngày 1 của tháng). Phát sự kiện ngưỡng 80% và 100% sang Notification Inbox. |
| **Base Currency** | Tiền tệ cơ sở trong hồ sơ người dùng dùng để quy đổi Net Worth, Monthly Summary và Cashflow Range qua `FxConversionService`. |

## Xác thực & Phiên (Identity & BFF)

| Thuật ngữ | Định nghĩa |
| --- | --- |
| **BFF (Backend-for-Frontend)** | Lớp route handler Next.js (`/api/auth/*`, `/api/bff/*`) giữ token phía server trong Redis và chỉ cấp cookie `kakeibo_session` dạng opaque cho trình duyệt. |
| **Refresh-Token Family** | Chuỗi refresh token gắn với một phiên đăng nhập (`familyId` / claim `fid` trong Access JWT) lưu trên PostgreSQL, hỗ trợ xoay thế hệ (`gen`) và phát hiện tái sử dụng (`token_reuse_detected`). |
| **Trusted Browser Session** | Phiên trên thiết bị tin cậy có hạn idle 30 ngày, hạn absolute 90 ngày và cơ chế rollover sang family kế nhiệm trong 30 ngày cuối. |
| **Step-Up Re-authentication** | Bước xác thực lại (mật khẩu hoặc Email OTP 6 chữ số) tạo proof dùng 1 lần (`X-Reauth-Grant` ở browser → `X-Reauth-Proof` ở backend) cho tác vụ nhạy cảm như đổi mật khẩu, thu hồi thiết bị khác, export/backup và restore. |

## Nhập dữ liệu, OCR & Realtime

| Thuật ngữ | Định nghĩa |
| --- | --- |
| **Command Idempotency** | Chống ghi trùng khi retry HTTP nhờ `commandKey` / `X-Idempotency-Key` lưu tại `transaction_commands`. |
| **Source Dedupe** | Chống nhập trùng cùng một bản ghi từ PDF, CSV, MUFG, Mail hoặc OCR nhờ metadata nguồn (`transaction_source_metadata` hoặc `bank_source_documents` trên MongoDB). |
| **Source Mode (`STRICT` / `FLEXIBLE`)** | Chế độ khóa trường gốc trên giao dịch nhập từ ngân hàng MUFG: `STRICT` khóa trường ngân hàng; sửa tay yêu cầu `confirmSourceUnlock=true` để chuyển sang `FLEXIBLE`. |
| **Thin Signal + REST Read** | Mẫu thiết kế Realtime SSE của Kakeibo: SSE chỉ phát tín hiệu gọn (`RealtimeSignal`), frontend tự gọi lại REST/invalidate cache để lấy dữ liệu mới nhất. |

## Liên quan
- [Tổng quan hệ thống](architecture/system-overview.md)
- [Ledger & Transactions](features/ledger-and-transactions.md)
- [Auth & Sessions](features/auth-and-sessions.md)
