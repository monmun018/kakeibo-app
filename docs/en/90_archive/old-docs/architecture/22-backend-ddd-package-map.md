# Backend DDD Package Map (Big-bang)

## Summary
- Public API contract giữ nguyên endpoint/path/status/body như trước.
- Backend chuẩn hóa theo package:
  - `com.example.kakeibo.bootstrap`
  - `com.example.kakeibo.api`
  - `com.example.kakeibo.contexts`
  - `com.example.kakeibo.sharedkernel`
  - `com.example.kakeibo.platform`

## Context Ownership
- `contexts.identity`
  - auth/register/login/refresh/reset, user profile, token lifecycle.
  - persistence: `contexts.identity.infrastructure.persistence`.
- `contexts.accounts`
  - account lifecycle + balance adjustment policy.
  - persistence: `contexts.accounts.infrastructure.persistence`.
- `contexts.categories`
  - category lifecycle + ordering.
  - persistence: `contexts.categories.infrastructure.persistence`.
- `contexts.transactions`
  - transaction write model, transfer pair, read model/outbox/projection.
  - persistence: `contexts.transactions.infrastructure.persistence`.
- `contexts.imports`
  - PDF import preview/commit/history application flow.
- `contexts.budgets`
  - budget policy/query.
  - persistence: `contexts.budgets.infrastructure.persistence`.
- `contexts.reporting`
  - monthly summary/calendar query + snapshot update.
  - persistence: `contexts.reporting.infrastructure.persistence`.
- `contexts.receipt`
  - receipt OCR workflow + draft/confirm/feedback.
  - persistence: `contexts.receipt.infrastructure.persistence`.

## API Adapter Layout
- `api/controller/*`: HTTP adapter (includes auth controller).
- `api/contract/{auth,users,accounts,categories,transactions,budgets,reporting,imports,receipt,common}`: request/response contracts.
- `api/error/*`: error contract + exception types + handler mapping.

## Boundary Rules (enforced by ArchUnit)
- Cấm legacy package: `ledger..`, `persistence..`, `auth..`, `observability..`, `config..`, `api.service..`.
- `domain` không phụ thuộc Spring Web/Data/JPA.
- `api.controller` không truy cập trực tiếp `contexts..infrastructure.persistence..` hoặc `contexts..infrastructure.events..`.
- `contexts..application` không phụ thuộc `api.controller`.
