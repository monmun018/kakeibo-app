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
│   ├── repository
│   └── service
└── infrastructure
    ├── external
    ├── messaging
    └── persistence
```

## Package Meaning Inside A Context

The template below uses generic placeholders:

- `{context}`: bounded context or feature area, such as `accounts`, `transactions`, or `receipt`.
- `{Item}`: primary aggregate/entity in the context, such as `Account`, `Transaction`, or `Receipt`.

```text
contexts/{context}
│
├── application
│   │
│   ├── command
│   │   Input for write actions that change data.
│   │   Examples: Create{Item}, Rename{Item}, Delete{Item}
│   │
│   ├── query
│   │   Input for read actions.
│   │   Examples: Get{Item}, List{Item}s
│   │
│   ├── usecase
│   │   Application-level business orchestration.
│   │   Receives command/query -> calls domain -> calls ports -> returns result.
│   │
│   ├── port
│   │   Contracts used by the application across boundaries.
│   │
│   │   For larger contexts, this may be split further:
│   │   - port/in: application entry points called by controllers/API.
│   │   - port/out: dependencies the application needs, such as persistence, other contexts, or event publishers.
│   │
│   └── dto
│       Data exchange objects between API and application when needed.
│       Must not contain business rules.
│
├── domain
│   │
│   ├── model
│   │   Core business model.
│   │   Entities, aggregates, value objects, enums.
│   │   Examples: {Item}, {Item}Id, {Item}Name, Money, Balance.
│   │
│   ├── event
│   │   Business events that have happened.
│   │   Examples: {Item}Created, {Item}Deleted.
│   │
│   ├── policy
│   │   Complex business rules extracted from entities/use cases.
│   │   Example: a {Item} cannot be deleted while dependent data still exists.
│   │
│   ├── repository
│   │   Storage contracts expressed in domain language.
│   │   Domain knows "I need to save/read {Item}", not PostgreSQL, JPA, or Hibernate.
│   │
│   └── service
│       Domain logic that does not naturally belong to one entity.
│       Example: calculating total balance across multiple accounts.
│
└── infrastructure
    │
    ├── persistence
    │   │
    │   ├── entity
    │   │   Database-specific model.
    │   │   Usually holds annotations such as @Entity and @Table.
    │   │
    │   ├── repository
    │   │   Framework-specific repository, such as Spring Data JpaRepository.
    │   │
    │   ├── mapper
    │   │   Converts between domain model and database entity.
    │   │
    │   └── adapter
    │       Implements port/out contracts using a concrete database or storage backend.
    │
    ├── external
    │   Adapter for external systems or other contexts.
    │   Examples: Transactions context, OCR service, AWS S3, payment gateway.
    │
    └── messaging
        Adapter for async messages/events.
        Examples: RabbitMQ producer, Kafka consumer, SNS publisher, outbox processor.
```

## Current Code Status

- Some child packages currently contain only `package-info.java`. These are scaffolded architecture slots for the intended DDD/hexagonal layout, not evidence that implementation already exists there.
- Some contexts still place classes directly under `domain`, `application`, or `infrastructure/persistence` instead of splitting them further into `model`, `usecase`, `entity`, `repository`, or `adapter`.
- When adding or refactoring code, prefer the package intent above if the change is large enough. For small changes, stay consistent with the current context to avoid unnecessary churn.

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
