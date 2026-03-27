# Current Backend Architecture

## Purpose
- Describe the backend as it exists in the repository today.
- Highlight the DDD/hexagonal progress already made and the remaining uneven areas.

## Scope
- Backend package structure
- Current context organization
- Architecture guardrails
- High-level debt summary

## Summary
- Backend is a Spring Boot monolith with bounded-context-oriented packaging.
- Current architecture is `hybrid but improving`:
  - `identity`, `categories`, `budgets`, `accounts`, `transactions`, `reporting` are relatively close to strict hexagonal boundaries.
  - `receipt` and `imports` still carry significant application-layer coupling and remain the largest debt hotspots.

## Package Structure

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

## Context Organization
- Each context generally follows:
  - `application`
  - `domain`
  - `infrastructure`
- Most contexts also expose `application.port` as the outbound boundary.

## Current Quality Assessment

### Stronger Areas
- `transactions`
  - Clearer write/read separation
  - Domain invariants are stronger
  - Domain no longer depends directly on `accounts.domain`
- `accounts`
  - Application orchestration goes through ports/adapters
- `categories`, `budgets`, `identity`, `reporting`
  - Application layers are materially cleaner than a typical CRUD service

### Weaker Areas
- `receipt`
  - Large service mixing DTOs, web concerns, persistence, OCR/LLM integrations, and cross-context orchestration
- `imports`
  - Application service still depends on web DTOs, multipart concerns, JPA entities, and direct repositories

## Architecture Guardrails
- ArchUnit currently enforces:
  - no legacy package references
  - domain independence from Spring Web/Data/JPA
  - controllers do not access infrastructure persistence directly
  - selected application contexts do not depend on `api.contract` or infrastructure implementations
  - `transactions.domain` does not depend on other context domains

## Need Confirmation
- Whether the team wants strict hexagonal enforcement widened to every context immediately after `receipt` and `imports` are refactored.

## Related Documents
- [backend-package-and-context-map.md](../backend/backend-package-and-context-map.md)
- [receipt-and-imports-technical-debt.md](../backend/receipt-and-imports-technical-debt.md)
