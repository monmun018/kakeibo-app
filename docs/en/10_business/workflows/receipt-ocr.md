# Receipt OCR Workflow

## Purpose
- Describe the intended user workflow for receipt-to-ledger capture.

## Scope
- Business flow and user expectations only.
- Technical pipeline and implementation debt are linked separately.

## Workflow Goal
- Convert uploaded receipt images into an editable draft and confirm final ledger entries safely.

## User Flow
1. User creates a receipt capture and uploads one or more image files.
2. System runs OCR and parsing asynchronously.
3. User reviews a draft with parsed fields and warnings.
4. User edits the draft if needed.
5. User confirms the draft.
6. System creates final ledger transaction data exactly once.

## Business Requirements
- User data must remain private and user-scoped.
- Draft review must happen before final ledger write.
- Retry and feedback should be available for poor parse quality.
- Parse/audit traces should be retained for debugging and quality improvement.

## Current Status
- Feature intent and flow are clear.
- Production readiness is not complete in the current codebase.

## Related Documents
- [transaction-import.md](transaction-import.md)
- [receipt-ocr-api-and-processing.md](../../20_technical/api/receipt-ocr-api-and-processing.md)
- [receipt-and-imports-technical-debt.md](../../20_technical/backend/receipt-and-imports-technical-debt.md)
