# Receipt And Imports Technical Debt

## Purpose
- Capture the main architecture debt remaining in the backend, with focus on `receipt` and `imports`.

## Scope
- Covers coupling, boundary violations, and the most important follow-up refactor targets.
- This is not a product requirements document.

## Summary
- `receipt` and `imports` are the two backend contexts still most clearly below the architecture bar already reached by the main ledger contexts.
- They remain the main blockers to repo-wide strict hexagonal enforcement.

## Receipt Debt

### Current State
- `ReceiptOcrService` mixes:
  - HTTP DTOs from `api.contract`
  - `UserPrincipal`
  - `MultipartFile`
  - OCR and LLM integrations
  - object storage
  - direct repositories and JPA entities
  - orchestration into accounts and reporting

### Impact
- Application layer is not cleanly separated from web and infrastructure concerns.
- Cross-context dependencies are too concrete.
- Service is large and hard to test in isolation.

### Target Direction
- Split into smaller use cases:
  - create receipt
  - upload file
  - queue process
  - get status
  - get/update draft
  - confirm draft
  - submit feedback
- Move web and storage concerns to adapters.
- Introduce receipt-specific ports and results.

## Imports Debt

### Current State
- `TransactionImportService` mixes:
  - HTTP DTOs from `api.contract`
  - `UserPrincipal`
  - `MultipartFile`
  - direct repositories and JPA entities from multiple contexts
  - orchestration into accounts and reporting

### Impact
- Import flow remains a persistence-coupled service rather than a port-driven context.
- Hard to reuse and hard to enforce clean boundaries with ArchUnit.

### Target Direction
- Introduce import-specific ports for:
  - session store
  - account/category lookup
  - transaction write
  - dedupe/query support
  - projection refresh
- Keep multipart/auth mapping in controller or API adapter layer.

## Secondary Debt

### ArchUnit coverage is partial
- Strict application-layer dependency rules do not yet cover `receipt` and `imports`.

### Identity still contains framework/security coupling
- Token issuance and password hashing are still concrete application dependencies.

### Reporting still uses transaction query handlers directly
- Better than direct repository access, but not a fully independent read-port boundary.

## Related Documents
- [current-backend-architecture.md](../architecture/current-backend-architecture.md)
- [transaction-import-api.md](../api/transaction-import-api.md)
- [receipt-ocr-api-and-processing.md](../api/receipt-ocr-api-and-processing.md)
