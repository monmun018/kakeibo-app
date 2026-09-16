# Technical Debt Của Receipt Và Imports

## Mục đích
- Ghi lại các khoản nợ kiến trúc chính còn lại trong backend, tập trung vào `receipt` và `imports`.

## Phạm vi
- Bao phủ coupling, vi phạm ranh giới, và các mục tiêu refactor tiếp theo quan trọng nhất.
- Đây không phải là tài liệu yêu cầu sản phẩm.

## Tóm tắt
- `receipt` và `imports` là hai backend context đã được chuẩn hóa ranh giới layer theo mô hình pragmatic Layered DDD + CQRS.
- Việc loại bỏ các façade ôm đồm và chuyển sang use case/command service gắn gọn giúp codebase đạt chuẩn ranh giới kiến trúc trên toàn repo.

## Debt của receipt

### Trạng thái trước refactor
- Trước khi phân rã, service OCR của receipt từng ôm quá nhiều trách nhiệm:
  - HTTP DTOs từ `api.contract`
  - tích hợp OCR và LLM
  - object storage
  - repository trực tiếp và JPA entities
  - orchestration sang accounts và reporting

### Tác động và Cải thiện
- Application layer đã tách sạch khỏi web concerns và infrastructure concerns.
- Được phân rã thành các use case / command service nhỏ hơn:
  - register upload
  - upload binary
  - process job
  - list/detail/preview
  - get/update draft
  - retry receipt
  - confirm draft
- Web concerns và storage concerns nằm tại infrastructure/API adapters.

## Debt của imports

### Trạng thái và Hướng mục tiêu
- Luồng import đã được tách biệt giữa API controller và application orchestration.
- Giao tiếp với Ledger đi qua contract công khai (`TransactionCommands`).
- Phụ thuộc persistence được cô lập hoàn toàn ở `imports.infrastructure.persistence`.

## Debt thứ cấp

### Độ bao phủ ArchUnit
- Quy tắc Layered DDD hiện tại đã bao phủ toàn bộ các context bao gồm `receipt` và `imports`.

### Identity phụ thuộc ranh giới bảo mật
- Việc phát hành token và password hashing được cô lập sau các adapter ở `infrastructure`.

### Reporting sử dụng read-side query contract
- Reporting truy cập dữ liệu Ledger qua `TransactionQueryRepository` / `TransactionQueryService` đọc một chiều, không truy cập trực tiếp domain write repository hay entity persistence.

## Tài liệu liên quan
- [current-backend-architecture.md](../architecture/current-backend-architecture.md)
- [transaction-import-api.md](../api/transaction-import-api.md)
- [receipt-ocr-api-and-processing.md](../api/receipt-ocr-api-and-processing.md)
