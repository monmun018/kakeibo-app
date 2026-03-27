# Technical Debt Của Receipt Và Imports

## Mục đích
- Ghi lại các khoản nợ kiến trúc chính còn lại trong backend, tập trung vào `receipt` và `imports`.

## Phạm vi
- Bao phủ coupling, vi phạm ranh giới, và các mục tiêu refactor tiếp theo quan trọng nhất.
- Đây không phải là tài liệu yêu cầu sản phẩm.

## Tóm tắt
- `receipt` và `imports` là hai backend context hiện vẫn thấp hơn rõ rệt so với chuẩn kiến trúc mà các context ledger chính đã đạt được.
- Chúng vẫn là các vật cản lớn nhất đối với việc áp dụng strict hexagonal enforcement trên toàn repo.

## Debt của receipt

### Trạng thái hiện tại
- `ReceiptOcrService` đang trộn:
  - HTTP DTOs từ `api.contract`
  - `UserPrincipal`
  - `MultipartFile`
  - tích hợp OCR và LLM
  - object storage
  - repository trực tiếp và JPA entities
  - orchestration sang accounts và reporting

### Tác động
- Application layer chưa tách sạch khỏi web concerns và infrastructure concerns.
- Phụ thuộc xuyên context quá cụ thể.
- Service lớn và khó test độc lập.

### Hướng mục tiêu
- Tách thành các use case nhỏ hơn:
  - create receipt
  - upload file
  - queue process
  - get status
  - get/update draft
  - confirm draft
  - submit feedback
- Chuyển web concerns và storage concerns xuống adapters.
- Bổ sung ports và result riêng cho receipt.

## Debt của imports

### Trạng thái hiện tại
- `TransactionImportService` đang trộn:
  - HTTP DTOs từ `api.contract`
  - `UserPrincipal`
  - `MultipartFile`
  - repository trực tiếp và JPA entities từ nhiều context
  - orchestration sang accounts và reporting

### Tác động
- Luồng import vẫn là một service gắn chặt với persistence thay vì một context điều khiển qua port.
- Khó tái sử dụng và khó enforce ranh giới sạch bằng ArchUnit.

### Hướng mục tiêu
- Bổ sung các port riêng cho import cho:
  - session store
  - account/category lookup
  - transaction write
  - hỗ trợ dedupe/query
  - projection refresh
- Giữ ánh xạ multipart/auth ở controller hoặc API adapter layer.

## Debt thứ cấp

### Độ bao phủ ArchUnit mới ở mức một phần
- Các quy tắc phụ thuộc chặt ở application layer vẫn chưa bao phủ `receipt` và `imports`.

### Identity vẫn còn coupling với framework/security
- Việc phát hành token và password hashing vẫn là các phụ thuộc cụ thể của application.

### Reporting vẫn dùng trực tiếp transaction query handlers
- Tốt hơn truy cập repository trực tiếp, nhưng chưa phải ranh giới read-port độc lập hoàn toàn.

## Tài liệu liên quan
- [current-backend-architecture.md](../architecture/current-backend-architecture.md)
- [transaction-import-api.md](../api/transaction-import-api.md)
- [receipt-ocr-api-and-processing.md](../api/receipt-ocr-api-and-processing.md)
