# Workflow Receipt OCR

## Mục đích
- Mô tả workflow người dùng dự kiến cho việc chuyển hóa đơn thành ledger entry.

## Phạm vi
- Chỉ bao phủ luồng nghiệp vụ và kỳ vọng của người dùng.
- Pipeline kỹ thuật và technical debt được liên kết riêng.

## Mục tiêu workflow
- Chuyển ảnh hóa đơn tải lên thành bản draft có thể chỉnh sửa và xác nhận ledger entry cuối cùng một cách an toàn.

## Luồng người dùng
1. Người dùng tạo một receipt capture và tải lên một hoặc nhiều file ảnh.
2. Hệ thống chạy OCR và parse bất đồng bộ.
3. Người dùng xem lại bản draft có các trường đã parse và cảnh báo.
4. Người dùng chỉnh sửa draft nếu cần.
5. Người dùng xác nhận draft.
6. Hệ thống tạo dữ liệu ledger transaction cuối cùng đúng một lần.

## Yêu cầu nghiệp vụ
- Dữ liệu người dùng phải luôn riêng tư và theo phạm vi người dùng.
- Việc xem lại draft phải diễn ra trước khi ghi dữ liệu cuối cùng vào ledger.
- Cần có khả năng retry và feedback cho trường hợp chất lượng parse kém.
- Dấu vết parse/audit cần được giữ lại để phục vụ debug và cải thiện chất lượng.

## Trạng thái hiện tại
- Ý định tính năng và flow đã khá rõ.
- Mức sẵn sàng production trong codebase hiện tại vẫn chưa hoàn tất.

## Tài liệu liên quan
- [transaction-import.md](transaction-import.md)
- [receipt-ocr-api-and-processing.md](../../20_engineering/api/receipt-ocr-api-and-processing.md)
- [receipt-and-imports-technical-debt.md](../../20_engineering/backend/receipt-and-imports-technical-debt.md)
