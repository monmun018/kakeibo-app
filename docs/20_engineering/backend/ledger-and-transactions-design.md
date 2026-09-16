# Thiết Kế Ledger Và Transactions

> **Trạng thái: historical/reference.** File này mô tả các quyết định ledger-first cũ và chỉ giữ giá trị truy vết. Dùng [transactions-target-design.md](transactions-target-design.md) cho transaction target design và [Thiết kế backend dài hạn](../architecture/backend-long-term-design.md) cho nguyên tắc kiến trúc chung.

## Mục đích
- Tổng hợp các quyết định thiết kế kỹ thuật quan trọng xoay quanh kiến trúc ledger-first hiện tại và phần lõi transactions.
- Tài liệu này chủ yếu mô tả current state / legacy direction, không phải target state sau refactor.

## Phạm vi
- Bao phủ ngữ nghĩa transaction, hình thái read/write, ý định của balance projection, và tương tác với calendar/reporting.
- Loại trừ debt riêng của receipt/import, trừ khi chúng chạm vào ledger rules.

## Trạng thái tài liệu
- Đây là tài liệu mô tả kiến trúc ledger-first đang hoặc đã từng tồn tại trong codebase.
- Nếu cần hiểu thiết kế đích sau khi hoàn thiện refactor, đọc [transactions-target-design.md](transactions-target-design.md).
- Nếu cần quyết định implementation theo hướng mới, ưu tiên tài liệu target design hơn tài liệu này.

## Định hướng kỹ thuật
- Transaction là nguồn sự thật cho dữ liệu ảnh hưởng đến số dư.
- Balance snapshot là các view được cache và tối ưu cho đọc.
- Command nên hỗ trợ idempotency.
- Read model có thể khác cấu trúc với write model để phục vụ reporting và UI hiệu quả hơn.

### Ghi chú
- Các bullet dưới đây phản ánh ledger-first direction cũ.
- Chúng không còn là đích kiến trúc cuối cùng nếu team đi theo transaction-centric design mới.

## Mô hình transaction
- Trong current/legacy design, các ngữ nghĩa được hỗ trợ gồm:
  - `OPENING_BALANCE`
  - `INCOME`
  - `EXPENSE`
  - `TRANSFER_IN`
  - `TRANSFER_OUT`
  - `ADJUSTMENT`
- Transfer được mô hình hóa như một cặp dịch chuyển trong mô hình cũ.
- Đây là điểm khác với target design mới, nơi transfer là một transaction duy nhất có `account_id` và `to_account_id`.

## Ghi chú kiến trúc
- Backend đã rời xa cách tổ chức service/package cũ để chuyển sang bounded context.
- `transactions` hiện là context định hướng DDD mạnh nhất trong codebase.
- `transactions.domain` giờ dùng local account references thay vì phụ thuộc trực tiếp vào `accounts.domain`.

## Phía read và query
- Danh sách transaction được tối ưu cho đọc.
- Các truy vấn lịch tháng và lịch ngày hỗ trợ workflow dạng lịch.
- Reporting tổng hợp summary theo tháng và tổng theo category từ snapshots hoặc dữ liệu read-side.

### Ghi chú
- Tài liệu này vẫn nói theo ngôn ngữ read-side/projection của mô hình cũ.
- Trong target design mới, projection/snapshot chỉ là tối ưu tùy chọn cho workload nặng, không phải mặc định của mọi read path.

## Lưu ý vận hành
- Việc hardening rollout đầy đủ và bằng chứng reconciliation vẫn chưa được khép kín hoàn toàn trong checklist thực thi cũ.
- Vẫn còn khoảng trống test quanh integration, idempotency, concurrency, và độ tin cậy của migration.

## Tài liệu liên quan
- [ledger-rules.md](../../10_product/business-rules/ledger-rules.md)
- [calendar.md](../../10_product/workflows/calendar.md)
- [transactions-target-design.md](transactions-target-design.md)
