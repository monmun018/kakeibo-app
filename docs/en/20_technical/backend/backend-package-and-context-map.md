# Backend Package And Context Map

## Purpose
- Document the canonical backend package layout and ownership boundaries.

## Scope
- Focuses on code organization and responsibility boundaries.
- Does not repeat business semantics or deployment detail.

## Backend Package Layout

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

## Context Template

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

## Notable Exceptions
- `transactions.infrastructure.events`
- `receipt.infrastructure.llm`
- `receipt.infrastructure.ocr`
- `receipt.infrastructure.maintenance`

## Ownership Summary
- `identity`
  - auth flows, profile, token lifecycle
- `accounts`
  - account lifecycle and balance-related orchestration
- `categories`
  - category lifecycle and usage guards
- `transactions`
  - ledger write path, query path, projections, outbox-ish infrastructure
- `budgets`
  - budget targets and spending queries
- `reporting`
  - monthly summaries, calendar views, snapshots
- `imports`
  - import preview/commit/history flows
- `receipt`
  - OCR, parsing, draft, confirm, feedback flows

## Boundary Intent
- `api.controller` should map HTTP contracts to application commands/queries.
- `application` should depend on domain and ports, not on HTTP DTOs or persistence classes.
- `infrastructure` should implement ports and hold external/persistence details.
- `sharedkernel` should hold small shared domain primitives only.

## Related Documents
- [current-backend-architecture.md](../architecture/current-backend-architecture.md)
- [ledger-and-transactions-design.md](ledger-and-transactions-design.md)
