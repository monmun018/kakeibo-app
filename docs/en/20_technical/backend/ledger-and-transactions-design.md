# Ledger And Transactions Design

## Purpose
- Consolidate the important technical design decisions around the current ledger-first behavior and the transactions core.
- This document primarily describes the current or legacy ledger-first direction, not the desired post-refactor target state.

## Scope
- Covers transaction semantics, read/write shape, balance projection intent, and calendar/reporting interaction.
- Excludes receipt/import-specific debt except where they touch ledger rules.

## Document Status
- This document describes the ledger-first architecture that exists or existed in the codebase.
- It should be read as current-state or legacy design context, not as the final target architecture.

## Technical Direction
- Transactions are the source of truth for balance-affecting data.
- Balance snapshots are cached/read-optimized views.
- Commands should support idempotency.
- Read models may diverge structurally from write models for reporting and UI efficiency.

### Note
- The bullets below reflect the older ledger-first direction.
- They should not be treated as the final target if the team adopts the newer transaction-centric design.

## Transaction Model
- In the current or legacy design, supported semantics include:
  - `OPENING_BALANCE`
  - `INCOME`
  - `EXPENSE`
  - `TRANSFER_IN`
  - `TRANSFER_OUT`
  - `ADJUSTMENT`
- Transfers are modeled as a paired movement in the older design.

## Architectural Notes
- The backend moved away from older service/package organization toward bounded contexts.
- `transactions` is currently the strongest DDD-oriented context in the codebase.
- `transactions.domain` now uses local account references instead of depending directly on `accounts.domain`.

## Read And Query Side
- Transaction listing is read-optimized.
- Calendar month and calendar day queries support the calendar workflow.
- Reporting composes monthly summaries and category totals from snapshots or read-side data.

### Note
- This section still uses the older read-side and projection framing.
- In a transaction-centric target design, projections and snapshots should be treated as optional optimizations for heavier workloads, not as the default for ordinary reads.

## Operational Caveats
- Full rollout hardening and reconciliation evidence are not fully closed in the legacy execution checklist.
- Some testing gaps remain around integration, idempotency, concurrency, and migration confidence.

## TODO
- Confirm whether the legacy task checklist should remain archived only or be converted into an active engineering runbook elsewhere.

## Related Documents
- [ledger-rules.md](../../10_business/business-rules/ledger-rules.md)
- [calendar.md](../../10_business/workflows/calendar.md)
