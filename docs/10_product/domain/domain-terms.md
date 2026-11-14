# Thuật Ngữ Domain

## Mục đích
- Cung cấp từ vựng dùng chung cho thảo luận về sản phẩm và kỹ thuật.

## Phạm vi
- Thuật ngữ được định nghĩa ở mức sản phẩm/domain, không phải mức code.

## Thuật ngữ

### Account
- Một thực thể giống ví, biểu diễn nơi tiền được lưu trữ hoặc chuyển đi/chuyển đến.

### Category
- Nhãn do người dùng quản lý, mô tả ý nghĩa nghiệp vụ của khoản thu hoặc chi.

### Transaction
- Một lần dịch chuyển tiền đơn lẻ được ghi vào ledger.

### Transfer
- Một lần chuyển tiền giữa hai account, không phải income hay expense.

### Opening Balance
- Số dư của account tại ngày hiệu lực ban đầu, dùng làm baseline để tính số dư cùng với các giao dịch ledger.

### Adjustment
- Một ledger transaction dùng để hiệu chỉnh, giúp account khớp với số dư thực tế mong muốn.

### Balance Snapshot
- Góc nhìn số dư hiện tại dễ đọc, được suy ra từ dữ liệu ledger.

### Budget
- Mức mục tiêu cho một category trong một khoảng thời gian, hiện tập trung vào chu kỳ tháng.

### Import Preview
- Góc nhìn các dòng đã parse nhưng chưa commit, được trích xuất từ một PDF tải lên.

### Receipt Draft
- Bản nháp đã parse nhưng còn chỉnh sửa được, sinh ra từ OCR hóa đơn trước khi xác nhận cuối cùng.

### Idempotency
- Cơ chế bảo vệ chống tạo trùng bản ghi tài chính khi cùng một thao tác kiểu confirm bị thử lại.

## Tài liệu liên quan
- [domain-overview.md](domain-overview.md)
- [ledger-rules.md](../business-rules/ledger-rules.md)
