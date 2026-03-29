# API Và Xử Lý Receipt OCR

## Mục đích
- Ghi lại ý đồ thiết kế kỹ thuật của luồng receipt OCR và pipeline xử lý của nó.

## Phạm vi
- Bao phủ hành vi register upload, upload binary, xử lý bất đồng bộ, draft review/edit, retry, confirm, và các kỳ vọng của pipeline.
- Ngữ nghĩa nghiệp vụ được ghi ở tài liệu riêng.

## Tóm tắt flow
- Người dùng đăng ký một OCR session cho đúng một file
- Tải file binary lên session đó
- Hệ thống enqueue job và chạy OCR/AI parse bất đồng bộ
- Tạo ra draft
- Người dùng cập nhật, retry nếu cần, hoặc xác nhận draft
- Ledger entry cuối cùng được tạo đúng một lần

## Kỳ vọng thiết kế kỹ thuật
- Truy cập theo người dùng thông qua API xác thực JWT
- Xử lý bất đồng bộ có theo dõi trạng thái
- Lưu draft trước khi xác nhận cuối cùng
- Tính an toàn exactly-once cho flow confirm
- Lưu audit cho OCR text, kết quả parse, confidence, và phiên bản model/prompt

## Các bề mặt chức năng
- register upload
- upload binary
- retry receipt
- list/get receipt status
- get/update draft
- confirm draft
- get preview

## Lưu ý hiện tại
- Flow active hiện chỉ còn v2; các lớp và bảng legacy của receipt OCR v1 đã được loại bỏ.
- Pipeline vẫn đang tập trung nhiều orchestration trong `ReceiptOcrApplicationService`; nếu tiếp tục tách nhỏ thì nên tách theo use case hoặc command handler.

## Tài liệu liên quan
- [receipt-ocr.md](../../10_business/workflows/receipt-ocr.md)
- [receipt-and-imports-technical-debt.md](../backend/receipt-and-imports-technical-debt.md)
