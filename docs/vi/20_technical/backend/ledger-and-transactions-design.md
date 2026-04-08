# Thiết Kế Ledger Và Transactions

## Mục đích
- Tổng hợp các quyết định thiết kế kỹ thuật quan trọng xoay quanh hành vi ledger-first và phần lõi transactions.

## Phạm vi
- Bao phủ ngữ nghĩa transaction, hình thái read/write, ý định của balance projection, và tương tác với calendar/reporting.
- Loại trừ debt riêng của receipt/import, trừ khi chúng chạm vào ledger rules.

## Định hướng kỹ thuật
- Transaction là nguồn sự thật cho dữ liệu ảnh hưởng đến số dư.
- Balance snapshot là các view được cache và tối ưu cho đọc.
- Command nên hỗ trợ idempotency.
- Read model có thể khác cấu trúc với write model để phục vụ reporting và UI hiệu quả hơn.

## Mô hình transaction
- Các ngữ nghĩa được hỗ trợ gồm:
  - `OPENING_BALANCE`
  - `INCOME`
  - `EXPENSE`
  - `TRANSFER_IN`
  - `TRANSFER_OUT`
  - `ADJUSTMENT`
- Transfer được mô hình hóa như một cặp dịch chuyển.

## Ghi chú kiến trúc
- Backend đã rời xa cách tổ chức service/package cũ để chuyển sang bounded context.
- `transactions` hiện là context định hướng DDD mạnh nhất trong codebase.
- `transactions.domain` giờ dùng local account references thay vì phụ thuộc trực tiếp vào `accounts.domain`.

## Phía read và query
- Danh sách transaction được tối ưu cho đọc.
- Các truy vấn lịch tháng và lịch ngày hỗ trợ workflow dạng lịch.
- Reporting tổng hợp summary theo tháng và tổng theo category từ snapshots hoặc dữ liệu read-side.

## Lưu ý vận hành
- Việc hardening rollout đầy đủ và bằng chứng reconciliation vẫn chưa được khép kín hoàn toàn trong checklist thực thi cũ.
- Vẫn còn khoảng trống test quanh integration, idempotency, concurrency, và độ tin cậy của migration.

## TODO
- Xác nhận xem checklist tác vụ cũ nên chỉ giữ ở archive hay được chuyển thành engineering runbook đang hoạt động ở nơi khác.

## Tài liệu liên quan
- [ledger-rules.md](../../10_business/business-rules/ledger-rules.md)
- [calendar.md](../../10_business/workflows/calendar.md)
- [transactions-target-design.md](transactions-target-design.md)
