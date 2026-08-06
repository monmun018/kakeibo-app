# Workflow Import Giao Dịch

## Mục đích
- Mô tả luồng nghiệp vụ để import transaction từ PDF vào ledger.

## Phạm vi
- Bao phủ luồng hướng người dùng, quyết định nghiệp vụ, và các giới hạn đáng chú ý.
- Chi tiết API và storage được giữ trong tài liệu kỹ thuật.

## Mục tiêu workflow
- Cho phép người dùng xem trước an toàn các dòng đã parse trước khi có bất kỳ ghi chép nào vào ledger.

## Luồng người dùng
1. Người dùng chọn một file PDF được hỗ trợ.
2. Hệ thống parse file và hiển thị bản xem trước.
3. Người dùng chọn account, category mặc định nếu cần, và các dòng sẽ import.
4. Người dùng chọn hành vi dedupe.
5. Người dùng xác nhận import.
6. Hệ thống ghi các dòng đã chọn vào ledger và hiển thị kết quả tạo mới/bỏ qua.

## Kỳ vọng nghiệp vụ
- Bản xem trước không được tạo dữ liệu ledger.
- Bước commit phải truyền đạt rõ các dòng được tạo và các dòng bị bỏ qua.
- Cách xử lý trùng lặp phải minh bạch.
- Sai khác tiền tệ/account phải được hiển thị thay vì ép chuyển ngầm.

## Giới hạn hiện tại
- Độ bao phủ của parser hiện tốt nhất với Suica.
- Hỗ trợ rộng hơn cho các profile khác vẫn chưa hoàn chỉnh.

## Tài liệu liên quan
- [receipt-ocr.md](receipt-ocr.md)
- [transaction-import-api.md](../../20_engineering/api/transaction-import-api.md)
- [receipt-and-imports-technical-debt.md](../../20_engineering/backend/receipt-and-imports-technical-debt.md)
