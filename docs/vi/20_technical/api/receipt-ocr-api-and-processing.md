# API Và Xử Lý Receipt OCR

## Mục đích
- Ghi lại ý đồ thiết kế kỹ thuật của luồng receipt OCR và pipeline xử lý của nó.

## Phạm vi
- Bao phủ hành vi upload/process/draft/confirm/feedback và các kỳ vọng của pipeline.
- Ngữ nghĩa nghiệp vụ được ghi ở tài liệu riêng.

## Tóm tắt flow
- Người dùng tạo một receipt capture
- Tải lên một hoặc nhiều file
- Hệ thống chạy OCR và parse bất đồng bộ
- Tạo ra draft
- Người dùng cập nhật hoặc xác nhận draft
- Ledger entry cuối cùng được tạo đúng một lần

## Kỳ vọng thiết kế kỹ thuật
- Truy cập theo người dùng thông qua API xác thực JWT
- Xử lý bất đồng bộ có theo dõi trạng thái
- Lưu draft trước khi xác nhận cuối cùng
- Tính an toàn exactly-once cho flow confirm
- Lưu audit cho OCR text, kết quả parse, confidence, và phiên bản model/prompt

## Các bề mặt chức năng
- create receipt
- upload file
- process receipt
- get receipt status
- get/update draft
- confirm draft
- submit feedback

## Lưu ý hiện tại
- Phần triển khai hiện đang coupling quá chặt với DTOs, web concerns, persistence, và external adapters.
- Nó nên được phân rã thành các use case nhỏ hơn với ports minh bạch.

## Tài liệu liên quan
- [receipt-ocr.md](../../10_business/workflows/receipt-ocr.md)
- [receipt-and-imports-technical-debt.md](../backend/receipt-and-imports-technical-debt.md)
