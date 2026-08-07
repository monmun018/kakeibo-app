# Receipt Hexagonal Boundaries Design

## Trạng thái

Thiết kế đã được thống nhất cho PR refactor đưa backend Kakeibo tiến gần kiến trúc modular monolith, DDD, Hexagonal và CQRS mục tiêu. PR này tập trung vào `receipt`; độ tin cậy nâng cao của outbox và việc giảm record trên toàn backend được tách khỏi phạm vi.

## Bối cảnh

PR #35 đã gom domain tài chính vào `ledger`, tách reporting read-side và làm rõ ownership của imports, receipt, platform và shared kernel. Tuy nhiên `kakeibo.contexts.receipt.workflow` vẫn phụ thuộc trực tiếp vào:

- JPA entity và Spring Data repository trong `receipt.infrastructure.persistence`;
- OCR, object storage và text parser implementation trong infrastructure;
- RabbitMQ/outbox representation và metrics implementation;
- một support object công khai trực tiếp repository và infrastructure service cho mọi use case.

Tên package đã tốt hơn trước, nhưng hướng dependency thực tế chưa phải Hexagonal. Việc chỉ di chuyển `workflow` vào `application` sẽ làm ArchUnit fail mà không giải quyết coupling.

## Mục tiêu

1. Đặt receipt workflow dưới application layer và chỉ cho phép nó phụ thuộc domain model cùng application-owned port.
2. Để infrastructure implement persistence, OCR, parser, storage, messaging và observability port.
3. Giữ nguyên HTTP contract, database schema, Flyway migration và hành vi OCR hiện tại.
4. Không tạo port hoặc record chỉ để forwarding; port đại diện capability thật.
5. Dùng ArchUnit để khóa hướng dependency sau refactor.
6. Viết tài liệu canonical mô tả kiến trúc tổng quan, package, Command flow, Query flow và Event/Outbox flow.

## Ngoài phạm vi

- Không thêm command bus, query bus hoặc event sourcing.
- Không tách database hoặc deployment.
- Không đổi retry, locking, dead-letter hay idempotency strategy của outbox/RabbitMQ.
- Không chuyển default-category provisioning sang event.
- Không refactor toàn bộ record trong identity, ledger, imports hoặc reporting.
- Không thay đổi API response, endpoint hay receipt state machine.

## Kiến trúc tổng quan

Tài liệu canonical phải giữ sơ đồ sau làm sơ đồ trung tâm:

```text
                         KAKEIBO
                    Modular Monolith
                            │
              ┌─────────────┴─────────────┐
              │     Bounded Contexts      │
              │                           │
              │  identity, ledger,        │
              │  imports, receipt,        │
              │  reporting               │
              └─────────────┬─────────────┘
                            │
                Hexagonal boundaries
                inbound / application /
                  domain / outbound
                            │
               ┌────────────┴────────────┐
               │                         │
          Command side               Query side
               │                         │
       Application use case         Query handler
               │                         │
          Domain model              Read port
               │                         │
       Repository/ports             Projection
               │                         │
          Write model               Read model
               │
        Domain/Application event
               │
     Integration-event transformation
               │
        Outbox — same DB transaction
               │
        Outbox publisher job
               │
           RabbitMQ
               │
       Consumer của context khác
```

Sơ đồ diễn tả hướng kiến trúc, không bắt buộc mọi context phải có rich domain, read database riêng hoặc phát event cho mọi command.

## Package mục tiêu

```text
kakeibo
├── api
│   ├── contract
│   ├── controller
│   └── mapper
├── bootstrap
├── contexts
│   ├── identity
│   ├── ledger
│   │   ├── account
│   │   ├── category
│   │   ├── transaction
│   │   └── budget
│   ├── imports
│   ├── receipt
│   │   ├── application
│   │   │   ├── workflow
│   │   │   └── port
│   │   ├── domain
│   │   └── infrastructure
│   │       ├── persistence
│   │       ├── ocr
│   │       ├── llm
│   │       ├── messaging
│   │       └── observability
│   └── reporting
├── platform
│   ├── config
│   ├── messaging/outbox
│   ├── observability
│   └── security
└── sharedkernel
```

Chỉ package có implementation thật mới được commit. Không dùng `package-info.java` rỗng để scaffold cây mục tiêu.

## Receipt domain model và persistence model

Workflow cần state có semantics riêng nhưng không được dùng JPA entity. Các state có vòng đời nghiệp vụ được đặt dưới `receipt.domain.model`:

- receipt session;
- processing job;
- receipt draft;
- draft correction;
- confirm request.

OCR/parser result chỉ phục vụ orchestration được sở hữu bởi application port tương ứng, không đặt trong domain. Infrastructure giữ JPA entity riêng và mapper hai chiều. Domain/application model không chứa annotation Spring hoặc JPA. Mapper được kiểm thử bằng round-trip test cho các field quyết định behavior và concurrency như ID, status, stage, version, attempt number, timestamps, error và audit metadata.

Không tạo thêm một `StoredRecord` giữa application model và JPA entity. Chuỗi mapping tối đa là:

```text
Application/domain model ↔ JPA entity
```

## Application capability ports

Port được nhóm theo capability, không theo từng method repository:

- `ReceiptSessionStore`: tạo, tìm, lock khi cần, lưu và liệt kê session.
- `ReceiptDraftStore`: tìm/lưu draft, correction và cleanup raw payload theo capability draft.
- `ReceiptJobStore`: tìm/lưu/claim processing job và quản lý attempt.
- `ReceiptConfirmationStore`: idempotent confirm request và locking cần thiết.
- `ReceiptObjectStoragePort`: upload, load, delete và presigned access cho receipt file.
- `ReceiptOcrPort`: OCR input và application-owned OCR result/audit model.
- `ReceiptTextParserPort`: parse OCR text thành application-owned parsed result/audit model.
- `ReceiptEventOutboxPort`: append integration event vào durable outbox; port không công khai `OutboxEventEntity`.
- `ReceiptMetricsPort`: ghi nhận metric theo operation có nghĩa; application không biết Micrometer.

Nếu hai capability luôn thay đổi cùng nhau trong một transaction, application service điều phối chúng; không gộp tất cả thành một generic `ReceiptRepository` hoặc `ReceiptContext` bag.

## Receipt workflow

Các use case hiện tại được chuyển vào `kakeibo.contexts.receipt.application.workflow` sau khi dependency đã đi qua port:

- register upload;
- upload binary;
- retry;
- list/detail/draft/preview query;
- update draft;
- confirm draft;
- process queued job;
- cleanup raw payload;
- fail timed-out jobs.

`ReceiptOcrApplicationService` tiếp tục là façade ổn định cho controller, consumer và scheduled job. Public command/query/result hiện tại được giữ để tránh thay đổi API/application contract ngoài phạm vi.

`ReceiptOcrUseCaseSupport` không còn công khai repository getter. Shared logic được tách thành helper application có dependency là capability port, hoặc chuyển về use case sở hữu nếu chỉ có một caller.

## Command example

Insert transaction được dùng làm ví dụ canonical để giải thích command side:

```text
POST /transactions
        │
        ▼
TransactionController
        │  Request DTO → RecordEntryCommand
        ▼
CanonicalTransactionApplicationService
        │  validate ownership/category/idempotency
        ▼
Transaction domain operation
        │
        ▼
Transaction write port
        │
        ▼
DB transaction
  ├── persist transaction
  ├── update required ledger state
  └── append outbox event
        │
        ▼
COMMIT → HTTP 201 Created
        │
        └── later: outbox publisher → RabbitMQ → consumers
```

Consumer không insert transaction chính. Response thành công dựa trên commit của business data và outbox trong cùng transaction. RabbitMQ failure sau commit được xử lý bởi retry hiện hữu và không đổi HTTP result.

## Query example

```text
GET /transactions
        │
        ▼
TransactionController
        │  HTTP filters → ListTransactionsQuery
        ▼
ListTransactionsQueryHandler
        │
        ▼
TransactionReadPort
        │
        ▼
SQL/read projection
        │
        ▼
Application result → API response
```

Transaction list/detail tiếp tục đọc đồng bộ để có read-your-writes. Reporting có thể đọc ledger qua application port hoặc projection; reporting không import ledger repository/entity.

## Event và Outbox

- Command thay đổi business state đồng bộ.
- Domain/application event mô tả sự thật đã xảy ra.
- Integration event là messaging contract có version.
- Outbox được ghi cùng DB transaction với business state.
- Publisher và RabbitMQ thuộc infrastructure/platform.
- Consumer chỉ xử lý side effect chấp nhận eventual consistency.

PR này chỉ làm dependency của receipt event append đi qua application port. Nó không thay đổi schema, delivery semantics, retry hoặc consumer behavior.

## Record policy

Một record được giữ khi nó bảo vệ ít nhất một trong các boundary sau:

- HTTP contract;
- application command/query có intent;
- domain value object hoặc invariant;
- persistence/external/cross-context projection;
- versioned integration event;
- application result có consumer hoặc lifecycle riêng.

Record bị loại hoặc gộp khi chỉ copy 1:1 sang record kế tiếp và không có semantics, ownership, validation hoặc lifecycle khác. PR này chỉ áp dụng policy cho type mới trong receipt, không chạy cleanup record toàn repository.

## Error handling và transaction

- Validation/ownership/not-found/conflict behavior giữ nguyên.
- Transaction annotation tiếp tục đặt ở application boundary hoặc use case cần atomicity.
- Adapter không tự mở business transaction ẩn làm thay đổi behavior.
- Persistence adapter map optimistic version và locking semantics như hiện tại.
- OCR/parser/storage exception được adapter chuyển sang application-owned failure contract hoặc exception đã có; workflow không import infrastructure exception.
- Ghi outbox thất bại phải làm rollback operation đang yêu cầu atomic event append như hiện tại.

## ArchUnit guardrails

Test kiến trúc phải fail khi:

1. `kakeibo.contexts.receipt.application..` phụ thuộc `kakeibo.contexts.receipt.infrastructure..`.
2. Application phụ thuộc `jakarta.persistence`, Spring Data hoặc Spring Security.
3. API controller truy cập persistence trực tiếp.
4. Receipt/imports/reporting truy cập persistence của context khác.
5. Package receipt workflow cũ còn tồn tại hoặc có consumer phụ thuộc vào nó.

Spring stereotype như `@Service` và transaction annotation tại application boundary vẫn được phép; rule tập trung vào delivery, persistence và external implementation dependency.

## Testing strategy

TDD được áp dụng cho production change:

1. Viết ArchUnit rule mới và quan sát fail trên dependency hiện tại.
2. Thêm port/adapter contract test hoặc mapper round-trip test và quan sát fail trước implementation.
3. Chuyển từng capability theo vòng red-green-refactor.
4. Chạy focused receipt tests sau mỗi capability.
5. Chạy toàn bộ `test`, `spotlessCheck` và `build` trước PR.

Hai test mobile PDF thiếu `sample.pdf` tiếp tục skip. PR không thêm fixture hoặc thay đổi assumption đó.

## Tài liệu canonical

PR cập nhật tài liệu dưới `docs/20_engineering` để bao gồm:

- sơ đồ kiến trúc tổng quan được duyệt;
- package tree và ownership;
- Command flow insert transaction;
- Query flow transaction/reporting;
- Event/Outbox/RabbitMQ flow;
- strong consistency so với eventual consistency;
- record policy;
- dependency rules và các debt còn lại.

Tài liệu mô tả đúng code sau refactor, không trình bày target chưa được implement như trạng thái hiện tại.

## Acceptance criteria

- [ ] Receipt workflow nằm dưới `receipt.application.workflow`.
- [ ] Không class nào dưới `receipt.application..` import `receipt.infrastructure..`, JPA hoặc Spring Data.
- [ ] Persistence, OCR, parser, storage, messaging/outbox và metrics được truy cập qua application-owned capability port.
- [ ] API contract, database schema và Flyway migration không đổi.
- [ ] Receipt behavior và transaction semantics hiện tại được giữ bằng test.
- [ ] ArchUnit khóa dependency direction và package cũ.
- [ ] Tài liệu canonical có đủ sơ đồ tổng quan, Command, Query, package và Event/Outbox flow.
- [ ] `./gradlew spotlessCheck`, `./gradlew test` và `./gradlew build` thành công.
- [ ] Hai mobile PDF tests tiếp tục skip khi không có fixture.
