# Transaction Import Workflow

## Purpose
- Describe the business flow for importing transactions from PDF into the ledger.

## Scope
- User-facing flow, business decisions, and notable limitations.
- API and storage details are kept in technical docs.

## Workflow Goal
- Let users safely preview parsed rows before any ledger write occurs.

## User Flow
1. User selects a supported PDF file.
2. System parses the file and shows a preview.
3. User chooses account, optional category default, and rows to import.
4. User selects dedupe behavior.
5. User confirms import.
6. System writes selected rows into the ledger and shows created/skipped outcomes.

## Business Expectations
- Preview must not create ledger data.
- Commit must clearly communicate rows created and rows skipped.
- Duplicate handling must be explicit.
- Currency/account mismatch must be surfaced rather than silently coerced.

## Current Limitations
- Parser coverage is strongest for Suica.
- Broader profile support remains incomplete.

## Related Documents
- [receipt-ocr.md](receipt-ocr.md)
- [transaction-import-api.md](../../20_technical/api/transaction-import-api.md)
- [receipt-and-imports-technical-debt.md](../../20_technical/backend/receipt-and-imports-technical-debt.md)
