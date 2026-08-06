# Sơ Đồ Package Và Context Của Backend

## Mục đích
- Ghi lại layout package backend canonical và các ranh giới ownership.

## Phạm vi
- Tập trung vào tổ chức code và ranh giới trách nhiệm.
- Không lặp lại ngữ nghĩa nghiệp vụ hay chi tiết deployment.

## Layout package backend

```text
backend/src/main/java/com/example/kakeibo
├── api
│   ├── contract
│   ├── controller
│   ├── error
│   └── mapper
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
│   ├── config
│   ├── observability
│   └── security
└── sharedkernel
    └── domain
```

## Mẫu context

```text
contexts/<context>
├── application
│   ├── command
│   ├── port
│   ├── query
│   └── usecase
├── domain
│   ├── event
│   ├── model
│   ├── policy
│   ├── repository
│   └── service
└── infrastructure
    ├── external
    ├── messaging
    └── persistence
```

## Ý nghĩa từng package trong context

Mẫu dưới đây dùng placeholder tổng quát:

- `{context}`: bounded context hoặc feature area, ví dụ `accounts`, `transactions`, `receipt`.
- `{Item}`: aggregate/entity chính trong context, ví dụ `Account`, `Transaction`, `Receipt`.

```text
contexts/{context}
│
├── application
│   │
│   ├── command
│   │   Input cho các hành động thay đổi dữ liệu.
│   │   Ví dụ: Create{Item}, Rename{Item}, Delete{Item}
│   │
│   ├── query
│   │   Input cho các hành động đọc dữ liệu.
│   │   Ví dụ: Get{Item}, List{Item}s
│   │
│   ├── usecase
│   │   Điều phối nghiệp vụ application-level.
│   │   Nhận command/query -> gọi domain -> gọi port -> trả kết quả.
│   │
│   ├── port
│   │   Contract mà application dùng để giao tiếp qua ranh giới.
│   │
│   │   Nếu context đủ lớn, có thể tách tiếp:
│   │   - port/in: cửa vào application; controller/API gọi các interface này.
│   │   - port/out: thứ application cần từ bên ngoài như persistence, context khác, event publisher.
│   │
│   └── dto
│       Object trao đổi dữ liệu giữa API và application khi cần.
│       Không chứa business rule.
│
├── domain
│   │
│   ├── model
│   │   Trái tim nghiệp vụ.
│   │   Entity, aggregate, value object, enum.
│   │   Ví dụ: {Item}, {Item}Id, {Item}Name, Money, Balance.
│   │
│   ├── event
│   │   Business event đã xảy ra.
│   │   Ví dụ: {Item}Created, {Item}Deleted.
│   │
│   ├── policy
│   │   Business rule phức tạp được tách khỏi entity/use case.
│   │   Ví dụ: không được xóa {Item} khi còn dữ liệu phụ thuộc.
│   │
│   ├── repository
│   │   Contract lưu trữ theo ngôn ngữ domain.
│   │   Domain chỉ biết "tôi cần lưu/đọc {Item}", không biết PostgreSQL, JPA, Hibernate.
│   │
│   └── service
│       Domain logic không thuộc riêng một entity nào.
│       Ví dụ: tính tổng balance của nhiều account.
│
└── infrastructure
    │
    ├── persistence
    │   │
    │   ├── entity
    │   │   Model dành riêng cho database.
    │   │   Thường chứa annotation như @Entity, @Table.
    │   │
    │   ├── repository
    │   │   Repository framework-specific, ví dụ Spring Data JpaRepository.
    │   │
    │   ├── mapper
    │   │   Chuyển đổi giữa domain model và database entity.
    │   │
    │   └── adapter
    │       Implement các port/out bằng database hoặc storage cụ thể.
    │
    ├── external
    │   Adapter gọi hệ thống/context bên ngoài.
    │   Ví dụ: Transactions context, OCR service, AWS S3, payment gateway.
    │
    └── messaging
        Adapter xử lý message/event async.
        Ví dụ: RabbitMQ producer, Kafka consumer, SNS publisher, outbox processor.
```

## Trạng thái hiện tại của code

- Một số package con hiện chỉ có `package-info.java`. Đây là slot kiến trúc được scaffold sẵn để giữ layout DDD/hexagonal, không có nghĩa là đã có implementation trong package đó.
- Một số context hiện còn đặt class trực tiếp dưới `domain`, `application`, hoặc `infrastructure/persistence` thay vì tách sâu vào `model`, `usecase`, `entity`, `repository`, `adapter`.
- Khi thêm hoặc refactor code mới, ưu tiên đi theo ý định package ở trên nếu thay đổi đủ lớn. Với thay đổi nhỏ, giữ nhất quán với context hiện tại để tránh churn không cần thiết.

## Ngoại lệ đáng chú ý
- `transactions.infrastructure.events`
- `receipt.infrastructure.llm`
- `receipt.infrastructure.ocr`
- `receipt.infrastructure.maintenance`

## Tóm tắt ownership
- `identity`
  - auth flows, profile, token lifecycle
- `accounts`
  - vòng đời account và orchestration liên quan đến balance
- `categories`
  - vòng đời category và usage guards
- `transactions`
  - luồng ghi ledger, query path, projections, hạ tầng kiểu outbox
- `budgets`
  - mục tiêu budget và truy vấn chi tiêu
- `reporting`
  - tổng hợp theo tháng, góc nhìn lịch, snapshots
- `imports`
  - các flow preview/commit/history của import
- `receipt`
  - các flow OCR, parsing, draft, confirm, feedback

## Ý định ranh giới
- `api.controller` nên ánh xạ HTTP contracts sang application commands/queries.
- `application` nên phụ thuộc vào domain và ports, không phụ thuộc vào HTTP DTOs hay persistence classes.
- `infrastructure` nên triển khai ports và chứa chi tiết external/persistence.
- `sharedkernel` chỉ nên chứa shared domain primitives nhỏ gọn.

## Tài liệu liên quan
- [current-backend-architecture.md](../architecture/current-backend-architecture.md)
- [ledger-and-transactions-design.md](ledger-and-transactions-design.md)
