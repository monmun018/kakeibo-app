# Kiến Trúc Backend Hiện Tại

> **Trạng thái: current snapshot.** File này mô tả code đang có, không phải quyết định đích. Đọc [Thiết kế backend dài hạn](backend-long-term-design.md) trước khi tạo boundary hoặc abstraction mới.

## Mục đích
- Mô tả backend đúng như trạng thái hiện tại trong repository.
- Làm rõ cấu trúc pragmatic Layered DDD + CQRS đã chuẩn hóa.

## Phạm vi
- Cấu trúc package backend
- Tổ chức context hiện tại
- Các guardrail kiến trúc
- Tóm tắt debt ở mức cao

## Tóm tắt
- Backend là một Spring Boot monolith với packaging theo bounded context và tổ chức pragmatic Layered DDD + CQRS.
- Các feature tài chính được gom vào bounded context `ledger`. Các context ngang hàng gồm `dataportability`, `identity`, `imports`, `notifications`, `receipt` và `reporting`.
- Application contract là ranh giới giao tiếp đích giữa các context. Một số dependency hiện tại vẫn cần xử lý, gồm MUFG truy cập repository Ledger, backup/restore dùng JPA repository Ledger và vòng gọi hai chiều giữa Identity và Ledger.
- `receipt` đã chuyển sang kiến trúc Layered DDD: workflow thuộc application và chỉ dùng domain model/contract; JPA, OCR, parser, storage, metrics, token và outbox nằm ở infrastructure (với adapter cho công nghệ bên thứ ba).
- Command ghi business state đồng bộ; Query đọc đồng bộ. Event/outbox chỉ vận chuyển side effect chấp nhận eventual consistency.

## Cấu trúc package

```text
kakeibo
├── api
├── bootstrap
├── contexts
│   ├── dataportability
│   ├── identity
│   ├── imports
│   ├── ledger
│   │   ├── account
│   │   ├── budget
│   │   ├── category
│   │   └── transaction
│   ├── notifications
│   ├── receipt
│   └── reporting
├── platform
└── sharedkernel
```

## Tổ chức context
- Mỗi context nhìn chung theo cấu trúc:
  - `application`
  - `domain`
  - `infrastructure`
- Các context công khai application contract để phục vụ giao tiếp xuyên ranh giới.

## Đánh giá chất lượng hiện tại

### Hướng dependency
- `ledger` không phụ thuộc `reporting`, `imports`, hoặc `receipt`.
- `reporting` đọc ledger qua application/domain contract và không import persistence model hoặc repository/entity của ledger.
- Receipt gọi `TransactionCommands` để ghi giao dịch và `ImportedTransactionTargetResolver` để tra account/category. Statement Import cũng dùng contract Ledger. MUFG vẫn có các dependency trực tiếp vào domain repository và command service Ledger.
- `receipt.application` không phụ thuộc `receipt.infrastructure`, JPA hoặc Spring Data; infrastructure triển khai các capability contract mà application/domain yêu cầu.
- Quan hệ database xuyên context dùng các cột UUID scalar; schema vật lý và khóa ngoại hiện hữu không đổi.

## Guardrail kiến trúc
- ArchUnit hiện đang enforce:
  - không tham chiếu đến package cũ
  - domain độc lập với Spring Web/Data/JPA
  - controller không truy cập trực tiếp lớp persistence ở infrastructure
  - application package trong `contexts` không phụ thuộc Spring Security, Spring JDBC hoặc các package persistence được rule chỉ định
  - các rule xuyên context chặn những đường truy cập persistence được chỉ định cho Identity, Imports, Receipt và Reporting
  - kiểm tra vòng phụ thuộc hiện áp dụng cho các package domain
  - `ledger` không phụ thuộc reporting
  - transaction domain không phụ thuộc domain của context khác
  - package `receipt.workflow` cũ không được tồn tại
  - receipt application không phụ thuộc receipt infrastructure, JPA hoặc Spring Data
  - category không truy cập transaction persistence; transaction feature sở hữu capability kiểm tra
    và dọn dẹp transaction phục vụ category lifecycle

## Tính nhất quán

- Command trả thành công sau khi business state và outbox bắt buộc đã commit trong cùng database transaction.
- Query list/detail đọc đồng bộ để có read-your-writes; CQRS hiện tại không bắt buộc database đọc riêng.
- RabbitMQ consumer chỉ xử lý side effect/projection chấp nhận eventual consistency, không thực hiện thay command chính.

## Tài liệu liên quan
- [backend-modular-monolith-architecture.md](backend-modular-monolith-architecture.md)
- [backend-long-term-design.md](backend-long-term-design.md)
- [backend-package-and-context-map.md](../backend/backend-package-and-context-map.md)
- [receipt-and-imports-technical-debt.md](../backend/receipt-and-imports-technical-debt.md)
