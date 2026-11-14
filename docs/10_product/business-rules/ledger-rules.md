# Quy Tắc Ledger

## Mục đích
- Ghi lại các ngữ nghĩa nghiệp vụ quan trọng của dòng tiền.
- Giữ business invariant tách biệt khỏi chi tiết triển khai.

## Phạm vi
- Áp dụng cho accounts, transactions, balances, reporting, và hành vi xác nhận import/OCR.

## Các quy tắc cốt lõi

### Transaction là nguồn sự thật
- Dòng tiền được biểu diễn bằng ledger transaction.
- Balance snapshot thân thiện cho việc đọc chỉ là derived view, không phải bản ghi nghiệp vụ gốc.

### Số dư đầu kỳ
- Một account mới có thể được khởi tạo với opening balance.
- Opening balance là baseline của account tại ngày hiệu lực. Số dư hiện tại được tính từ baseline và tác động của các giao dịch ledger. Thao tác thiết lập baseline không tạo giao dịch thu hoặc chi.

### Thay đổi số dư thủ công
- Việc hiệu chỉnh thủ công nên được biểu diễn bằng adjustment transaction.
- Hệ thống cần tránh chỉnh trực tiếp balance mà không có audit trail.

### Ngữ nghĩa chuyển khoản
- Transfer là một cặp dịch chuyển tiền giữa hai account cùng thuộc một người dùng.
- Nó không được coi là income hay expense.

### Quyền sở hữu account và tiền tệ
- Account là dữ liệu theo người dùng.
- Transactions và imports phải tôn trọng tính tương thích tiền tệ của account.

### Chiều của category
- Category dạng income không nên dùng cho expense entry.
- Category dạng expense không nên dùng cho income entry.

### Chống tạo trùng khi retry
- Các thao tác kiểu confirm như xác nhận receipt draft hoặc gửi command cần tránh tạo trùng dữ liệu tài chính.
- Idempotency và transaction safety là bắt buộc ở các luồng người dùng có thể retry.

### Ràng buộc khi xóa
- Account và category đã được dùng trong ledger không nên bị xóa tùy tiện.
- Sản phẩm ưu tiên tính toàn vẹn dữ liệu và khả năng audit hơn là sự tiện lợi mang tính phá hủy.

## Các lưu ý đã biết
- Một số luồng cũ hoặc chuyển tiếp vẫn dựa vào projection và kiểm tra vận hành, thay vì vòng invariant hoàn chỉnh.
- Receipt OCR và import vẫn chưa đạt cùng mức chất lượng kiến trúc với các context ledger chính.

## Tài liệu liên quan
- [domain-overview.md](../domain/domain-overview.md)
- [product-gaps-and-known-limitations.md](product-gaps-and-known-limitations.md)
- [ledger-and-transactions-design.md](../../20_engineering/backend/ledger-and-transactions-design.md)
