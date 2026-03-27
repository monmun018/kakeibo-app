# Transaction Import API

## Purpose
- Preserve the technical design of the PDF transaction import flow.

## Scope
- Endpoint shape, API behavior, storage strategy, validation, and technical concerns.

## Flow Summary
- Preview-first import:
  - parse uploaded PDF
  - persist preview session
  - let user confirm selected rows
  - commit ledger transactions

## Main Endpoints
- `POST /transactions/import/pdf/preview`
  - multipart upload
  - optional parse/profile options
- `POST /transactions/import/pdf/commit`
  - JSON body with preview reference, target account, dedupe strategy, and row selection

## Design Expectations
- Preview must not write transactions.
- Commit must enforce ownership and expiry checks on preview sessions.
- Dedupe strategy must be explicit.
- Currency mismatch should not be silently converted.

## Storage Notes
- Preview sessions store metadata, parsed items, warnings, stats, and raw hash.
- Session expiry/cleanup is part of the design intent.

## Observability Notes
- Log parser profile, row counts, warnings, and commit outcome.
- Track preview success/failure and commit latency.

## Current Caveat
- Current implementation still lives in an architecture-weaker context and depends on web/persistence concerns too directly.

## Related Documents
- [transaction-import.md](../../10_business/workflows/transaction-import.md)
- [receipt-and-imports-technical-debt.md](../backend/receipt-and-imports-technical-debt.md)
