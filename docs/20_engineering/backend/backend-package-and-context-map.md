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
│   │   │   └── port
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

## Cách đọc layout

Đây là snapshot của source tree, không phải template phải copy cho mọi khu vực. Một khu vực chỉ tạo
package khi có responsibility hoặc boundary thực tế; có thể đặt service, domain model, repository và
persistence implementation trực tiếp ở mức hiện có nếu chưa cần phân nhỏ hơn.

- `application` điều phối use case và các contract mà khu vực cần công bố hoặc tiêu thụ.
- `domain` giữ invariant và model nghiệp vụ khi khu vực có rule cần bảo vệ.
- `infrastructure` giữ JPA, SDK, messaging và chi tiết kỹ thuật của khu vực.
- Interface chỉ được thêm khi biểu đạt capability nghiệp vụ/xuyên khu vực hoặc cô lập công nghệ biến động.
  Không tạo `port/in`, `port/out`, `usecase` hay `adapter` chỉ để làm cây thư mục đồng dạng.
- CRUD đơn giản có thể dùng application service và repository nội bộ; không bắt buộc tách command,
  query, handler, mapper hoặc domain policy riêng.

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
- `application` nên phụ thuộc vào domain và các application contract có owner rõ, không phụ thuộc vào HTTP DTOs hay persistence classes.
- `infrastructure` nên chứa chi tiết external/persistence và triển khai các capability contract khi có boundary thực sự.
- Context không import entity/repository persistence của context khác; liên kết xuyên context lưu bằng scalar ID và gọi qua application contract.
- `ledger` không phụ thuộc ngược vào `reporting`, `imports`, hoặc `receipt`.
- `sharedkernel` chỉ nên chứa shared domain primitives nhỏ gọn.

## Tài liệu liên quan
- [backend-modular-monolith-architecture.md](../architecture/backend-modular-monolith-architecture.md)
- [current-backend-architecture.md](../architecture/current-backend-architecture.md)
- [ledger-and-transactions-design.md](ledger-and-transactions-design.md)
