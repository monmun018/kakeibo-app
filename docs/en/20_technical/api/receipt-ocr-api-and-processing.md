# Receipt OCR API And Processing

## Purpose
- Preserve the technical design intent of the receipt OCR flow and its processing pipeline.

## Scope
- Covers upload/process/draft/confirm/feedback behavior and pipeline expectations.
- Business semantics are documented separately.

## Flow Summary
- User creates a receipt capture
- Uploads one or more files
- System runs OCR and parsing asynchronously
- Draft is produced
- User updates or confirms draft
- Final ledger entries are created exactly once

## Technical Design Expectations
- User-scoped access through JWT-authenticated API
- Async processing with status tracking
- Draft persistence before final confirmation
- Exactly-once safety for confirm flow
- Audit storage for OCR text, parse result, confidence, and model/prompt versions

## Functional Surfaces
- create receipt
- upload file
- process receipt
- get receipt status
- get/update draft
- confirm draft
- submit feedback

## Current Caveat
- Current implementation is too tightly coupled to DTOs, web concerns, persistence, and external adapters.
- It should be decomposed into smaller use cases with explicit ports.

## Related Documents
- [receipt-ocr.md](../../10_business/workflows/receipt-ocr.md)
- [receipt-and-imports-technical-debt.md](../backend/receipt-and-imports-technical-debt.md)
