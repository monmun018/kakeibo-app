# Workflow Lịch

## Mục đích
- Mô tả workflow xem lại transaction theo lịch từ góc nhìn người dùng.

## Phạm vi
- Tập trung vào hành vi người dùng, điều hướng, và các quy tắc hiển thị.
- Các endpoint kỹ thuật được liên kết từ tài liệu kỹ thuật.

## Mục tiêu workflow
- Cho phép người dùng xem lại và nhập liệu nhanh theo mô hình tư duy dựa trên lịch.

## Điểm vào
- Khái niệm route: `Ledger > Calendar`

## Quy tắc cho người dùng
- Ngày transaction được hiểu là ngày địa phương.
- Hành động thêm mới nên tự điền sẵn ngày đang chọn hoặc ngày hôm nay.
- Mật độ thông tin theo tháng quan trọng hơn chi tiết trong từng ô.
- Vùng chi tiết của ngày được chọn nên hiển thị tổng và các transaction của ngày đó.

## UX theo từng giai đoạn

### Giai đoạn 1
- Month view
- Panel bên hiển thị ngày được chọn
- Bộ lọc theo account/type
- Xóa bộ lọc
- Khả năng khám phá hành động thêm mới

### Giai đoạn 2
- Week view và day view
- Điều hướng bằng bàn phím
- Bộ lọc nâng cao
- Kéo thả đổi ngày kèm khả năng undo

## Tài liệu liên quan
- [navigation-and-core-ux.md](navigation-and-core-ux.md)
- [ledger-and-transactions-design.md](../../20_engineering/backend/ledger-and-transactions-design.md)
