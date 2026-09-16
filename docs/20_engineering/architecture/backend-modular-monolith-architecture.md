# Kiến Trúc Modular Monolith Backend

> **Trạng thái: historical/reference.** Tài liệu này giữ lại rationale của đợt modular-monolith trước đây. Không dùng cây package hoặc layer trong file này làm nguồn chuẩn mới; xem [Thiết kế backend dài hạn](backend-long-term-design.md) và [Kiến trúc backend hiện tại](current-backend-architecture.md).

## Mục đích

Tài liệu này ghi lại rationale của hướng modular monolith trước đây: một deployment Spring Boot, được chia theo bounded context và bảo vệ bằng Hexagonal boundaries. Command và Query được tách theo trách nhiệm; việc tách này không đồng nghĩa với event sourcing hoặc bắt buộc có hai database.

## Sơ đồ tổng quan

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

Đây là hướng dependency và ownership, không phải yêu cầu mọi context phải có rich domain, projection riêng hoặc phát event cho mọi command.

## Ranh giới chính

- `api` sở hữu HTTP contract, controller và mapping ở delivery boundary.
- `contexts/*/application` sở hữu use case, command/query, result và port cần thiết để hoàn thành use case.
- `contexts/*/domain` sở hữu business state, invariant, policy và domain event; không phụ thuộc Spring Data hoặc JPA.
- `contexts/*/infrastructure` triển khai port cho database, OCR, object storage, messaging và observability.
- `platform` chứa cơ chế dùng chung mang tính kỹ thuật như security và outbox publisher; không sở hữu nghiệp vụ của context.
- `sharedkernel` chỉ chứa primitive thực sự được chia sẻ và ổn định.

Port hướng vào application: application định nghĩa nhu cầu, infrastructure phụ thuộc vào contract đó để cung cấp adapter. Application không import adapter, JPA entity hoặc Spring Data repository.

## Ví dụ Command: tạo transaction

```text
POST /transactions
        │
        ▼
TransactionController
        │  Request DTO → RecordEntryCommand
        ▼
CanonicalTransactionApplicationService
        │  ownership / category / idempotency checks
        ▼
Transaction domain operation
        │
        ▼
Transaction write port
        │
        ▼
Một database transaction
  ├── persist transaction
  ├── update ledger state bắt buộc
  └── append outbox event
        │
        ▼
COMMIT → HTTP 201 Created
        │
        └── sau đó: outbox publisher → RabbitMQ → consumer
```

Consumer không tạo transaction chính. API trả thành công ngay khi business data và outbox đã commit atomically. RabbitMQ có thể được xử lý sau; lỗi publish không đảo ngược HTTP response đã trả và được publisher retry theo cơ chế outbox.

Những thay đổi phải nhìn thấy ngay hoặc quyết định transaction có hợp lệ hay không phải chạy đồng bộ trong command. Chỉ side effect chấp nhận eventual consistency mới chạy qua consumer.

## Ví dụ Query: danh sách transaction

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
SQL / read projection
        │
        ▼
Application result → API response
```

Query không đi qua RabbitMQ. List/detail đọc đồng bộ để bảo đảm read-your-writes cho dữ liệu vừa commit. CQRS ở đây là tách model và đường xử lý đọc/ghi khi có ích; read port vẫn có thể dùng cùng PostgreSQL và chỉ dùng projection riêng khi nhu cầu truy vấn yêu cầu.

## Event và Outbox

```text
Business operation
        │
        ▼
Domain/Application event
        │  chuyển sang integration contract có version
        ▼
Business row + outbox row — cùng database transaction
        │
        ▼
Outbox publisher job
        │
        ▼
RabbitMQ
        │
        ▼
Consumer của context khác → idempotent side effect
```

- Domain/application event diễn tả sự thật trong context sở hữu nghiệp vụ.
- Integration event là contract xuyên process/context và cần version ổn định.
- Outbox loại bỏ khoảng trống giữa commit business data và publish message bằng cách lưu cả hai trong cùng transaction.
- Consumer không được dùng để né transaction đồng bộ của command chính; consumer xử lý projection, notification hoặc side effect có thể trễ.

## Receipt là mẫu Hexagonal đã triển khai

`receipt.application.workflow` điều phối upload, OCR, draft, confirm, retry và query. Workflow chỉ dùng receipt domain model cùng các port do application sở hữu. Các adapter tương ứng nằm trong infrastructure:

- persistence adapter map `ReceiptSession`, `ReceiptProcessingJob`, `ReceiptDraft`, correction và confirm request sang JPA entity;
- OCR, parser và object-storage adapter implement application capability port;
- preview-token, metrics và outbox adapter che giấu JWT, Micrometer và persistence representation;
- `ReceiptOcrApplicationService` là façade ổn định cho controller, consumer và scheduled job.

Schema, endpoint, state machine và RabbitMQ contract không đổi trong refactor này.

## Policy cho DTO và record

Không tối ưu bằng cách đếm ít class nhất. Một record được giữ khi nó bảo vệ một boundary có semantics hoặc lifecycle riêng:

- HTTP request/response contract;
- application command/query có intent;
- domain value object hoặc invariant;
- persistence/external/cross-context projection;
- integration event có version;
- result có consumer hoặc vòng đời riêng.

Record nên được gộp khi chỉ copy 1:1 sang record kế tiếp và không thêm ownership, validation, semantics hay khả năng thay đổi độc lập. Trong receipt, mapping dừng ở `application/domain model ↔ JPA entity`; không thêm lớp `StoredRecord` trung gian.

## Guardrail và debt còn lại

ArchUnit khóa các nguyên tắc quan trọng: domain độc lập framework; application không phụ thuộc persistence/delivery; receipt application không import receipt infrastructure; context không truy cập persistence của context khác; package `receipt.workflow` cũ không được quay lại.

Kiến trúc chưa bắt buộc mọi feature có command/query handler riêng. Các context khác sẽ được chuẩn hóa theo nhu cầu nghiệp vụ, tránh tạo package và record rỗng chỉ để đồng dạng hình thức. Việc tăng độ tin cậy publisher/consumer và giảm record trên toàn repository là các thay đổi riêng.

## Tài liệu liên quan

- [Kiến trúc backend hiện tại](current-backend-architecture.md)
- [Sơ đồ package và context](../backend/backend-package-and-context-map.md)
- [Thiết kế ledger và transaction](../backend/ledger-and-transactions-design.md)
