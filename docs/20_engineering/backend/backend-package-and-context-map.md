# Sơ Đồ Package Và Context Của Backend

> **Trạng thái: reference snapshot.** Layout dưới đây phản ánh một thời điểm của source tree và không bắt buộc mọi feature dùng cùng layer. Quyết định kiến trúc mới phải theo [Thiết kế backend dài hạn](../architecture/backend-long-term-design.md) và [checklist thay đổi kiến trúc](../../40_standards/backend/architecture-change-checklist.md).

## Mục đích
- Ghi lại layout package backend và các ranh giới ownership tại thời điểm tài liệu được cập nhật.

## Phạm vi
- Tập trung vào tổ chức code và ranh giới trách nhiệm tại thời điểm tài liệu được cập nhật.
- Không lặp lại ngữ nghĩa nghiệp vụ hay chi tiết deployment.

## Layout package backend

```text
backend/src/main/java/kakeibo
├── api
│   ├── contract
│   ├── controller
│   └── mapper
├── bootstrap
├── contexts
│   ├── identity
│   ├── imports
│   ├── ledger
│   │   ├── account
│   │   ├── budget
│   │   ├── category
│   │   └── transaction
│   ├── receipt
│   │   ├── application
│   │   │   ├── port
│   │   │   └── workflow
│   │   ├── domain
│   │   │   └── model
│   │   └── infrastructure
│   │       ├── llm
│   │       ├── messaging
│   │       ├── observability
│   │       ├── ocr
│   │       └── persistence
│   ├── reporting
├── platform
│   ├── config
│   ├── messaging
│   │   └── outbox
│   ├── observability
│   └── security
└── sharedkernel
    ├── application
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

- `{context}`: bounded context hoặc feature area, ví dụ `ledger/transaction`, `reporting`, `receipt`.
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

- Chỉ tạo package khi có implementation thực tế; không scaffold cây DDD bằng `package-info.java` rỗng.
- Class có thể nằm trực tiếp dưới `application`, `domain`, hoặc `infrastructure/persistence` khi chưa cần một lớp phân cấp sâu hơn.
- `receipt.application` giữ orchestration chi tiết cho các use case (register upload, upload binary, process job, draft edit, retry, confirm draft).
- Receipt workflow chỉ phụ thuộc domain model và các application capability contract. JPA, OCR, parser, storage, token, metrics và outbox implementation thuộc infrastructure.
- `imports.persistence` sở hữu import session; outbox dùng chung thuộc `platform.messaging.outbox`.

## Ngoại lệ đáng chú ý
- `transactions.infrastructure.events`
- `receipt.infrastructure.llm`
- `receipt.infrastructure.ocr`
- `receipt.infrastructure.messaging`
- `receipt.infrastructure.observability`
- `receipt.infrastructure.maintenance`

## Tóm tắt ownership
- `identity`
  - auth flows, profile, token lifecycle
- `ledger`
  - chứa bốn feature `account`, `category`, `transaction`, `budget`
  - sở hữu vòng đời dữ liệu tài chính và các application contract đọc/ghi ledger
- `reporting`
  - read-side một chiều trên ledger: tổng hợp tháng, lịch, cashflow, net worth, snapshots
- `imports`
  - các flow preview/commit/history của import
- `receipt`
  - các flow OCR, parsing, draft, confirm, feedback

## Ý định ranh giới
- `api.controller` nên ánh xạ HTTP contracts sang application commands/queries.
- `application` nên phụ thuộc vào domain và ports, không phụ thuộc vào HTTP DTOs hay persistence classes.
- `infrastructure` nên triển khai ports và chứa chi tiết external/persistence.
- Context không import entity/repository persistence của context khác; liên kết xuyên context lưu bằng scalar ID và gọi qua application contract.
- `ledger` không phụ thuộc ngược vào `reporting`, `imports`, hoặc `receipt`.
- `sharedkernel` chỉ nên chứa shared domain primitives nhỏ gọn.

## Tài liệu liên quan
- [backend-modular-monolith-architecture.md](../architecture/backend-modular-monolith-architecture.md)
- [current-backend-architecture.md](../architecture/current-backend-architecture.md)
- [ledger-and-transactions-design.md](ledger-and-transactions-design.md)
