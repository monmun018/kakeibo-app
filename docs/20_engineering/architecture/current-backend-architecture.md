# Kiến Trúc Backend Hiện Tại

## Mục đích
- Mô tả backend đúng như trạng thái hiện tại trong repository.
- Làm rõ phần tiến triển DDD/hexagonal đã đạt được và các khu vực còn chưa đồng đều.

## Phạm vi
- Cấu trúc package backend
- Tổ chức context hiện tại
- Các guardrail kiến trúc
- Tóm tắt debt ở mức cao

## Tóm tắt
- Backend là một Spring Boot monolith với packaging theo bounded context.
- Kiến trúc hiện tại là `lai nhưng đang cải thiện`:
  - `identity`, `categories`, `budgets`, `accounts`, `transactions`, `reporting` đã khá gần với ranh giới hexagonal chặt chẽ.
  - `receipt` và `imports` vẫn còn coupling đáng kể ở application layer và là hai điểm nóng debt lớn nhất.

## Cấu trúc package

```text
com.example.kakeibo
├── api
├── bootstrap
├── contexts
│   ├── accounts
│   ├── budgets
│   ├── categories
│   ├── identity
│   ├── imports
│   ├── receipt
│   ├── reporting
│   └── transactions
├── platform
└── sharedkernel
```

## Tổ chức context
- Mỗi context nhìn chung theo cấu trúc:
  - `application`
  - `domain`
  - `infrastructure`
- Phần lớn context cũng công khai `application.port` làm ranh giới outbound.

## Đánh giá chất lượng hiện tại

### Các vùng mạnh hơn
- `transactions`
  - Tách read/write rõ hơn
  - Domain invariants mạnh hơn
  - Domain không còn phụ thuộc trực tiếp vào `accounts.domain`
- `accounts`
  - Điều phối ở application đi qua ports/adapters
- `categories`, `budgets`, `identity`, `reporting`
  - Application layer sạch hơn đáng kể so với một CRUD service điển hình

### Các vùng yếu hơn
- `receipt`
  - Service lớn trộn DTOs, web concerns, persistence, tích hợp OCR/LLM, và orchestration xuyên context
- `imports`
  - Application service vẫn phụ thuộc vào web DTOs, multipart concerns, JPA entities, và repository trực tiếp

## Guardrail kiến trúc
- ArchUnit hiện đang enforce:
  - không tham chiếu đến package cũ
  - domain độc lập với Spring Web/Data/JPA
  - controller không truy cập trực tiếp lớp persistence ở infrastructure
  - một số application context không phụ thuộc vào `api.contract` hay implementation infrastructure
  - `transactions.domain` không phụ thuộc vào domain của context khác

## Cần xác nhận
- Team có muốn mở rộng strict hexagonal enforcement cho mọi context ngay sau khi refactor `receipt` và `imports` hay không.

## Tài liệu liên quan
- [backend-package-and-context-map.md](../backend/backend-package-and-context-map.md)
- [receipt-and-imports-technical-debt.md](../backend/receipt-and-imports-technical-debt.md)
