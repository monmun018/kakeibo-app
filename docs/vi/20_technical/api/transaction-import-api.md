# API Import Giao Dịch

## Mục đích
- Ghi lại thiết kế kỹ thuật của luồng import giao dịch từ PDF.

## Phạm vi
- Hình dạng endpoint, hành vi API, chiến lược storage, validation, và các mối quan tâm kỹ thuật.

## Tóm tắt flow
- Import theo hướng preview-first:
  - parse file PDF tải lên
  - lưu preview session
  - cho người dùng xác nhận các dòng đã chọn
  - commit ledger transactions

## Các endpoint chính
- `POST /transactions/import/pdf/preview`
  - upload kiểu multipart
  - tùy chọn parse/profile nếu cần
- `POST /transactions/import/pdf/commit`
  - body JSON gồm preview reference, target account, dedupe strategy, và row selection

## Kỳ vọng thiết kế
- Preview không được ghi transaction.
- Commit phải enforce kiểm tra ownership và expiry trên preview session.
- Dedupe strategy phải được khai báo rõ.
- Sai khác tiền tệ không được chuyển đổi ngầm.

## Ghi chú storage
- Preview session lưu metadata, parsed items, warnings, stats, và raw hash.
- Hết hạn/làm sạch session là một phần của ý đồ thiết kế.

## Ghi chú observability
- Ghi log parser profile, số lượng dòng, warnings, và kết quả commit.
- Theo dõi thành công/thất bại của preview và độ trễ của commit.

## Lưu ý hiện tại
- Phần triển khai hiện vẫn nằm trong một context kiến trúc còn yếu và phụ thuộc quá trực tiếp vào web/persistence concerns.

## Tài liệu liên quan
- [transaction-import.md](../../10_business/workflows/transaction-import.md)
- [receipt-and-imports-technical-debt.md](../backend/receipt-and-imports-technical-debt.md)
