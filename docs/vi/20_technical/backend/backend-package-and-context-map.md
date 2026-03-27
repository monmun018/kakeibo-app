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
│   └── repository
└── infrastructure
    ├── external
    ├── messaging
    └── persistence
```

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
