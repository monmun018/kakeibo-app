# Frontend Receipt OCR and PDF Import Feature Ownership Design

**Issue:** #41
**Parent:** #34

## Goal

Move Receipt OCR and PDF Import transport, DTOs, upload orchestration, and history screens into feature ownership while preserving upload flows, polling, draft editing, confirmation idempotency, preview behavior, import review, and redirects.

## Receipt OCR boundary

Create `features/receipts` with `api.ts`, `model.ts`, `status.ts`, public `index.ts`, `ReceiptInboxScreen`, and `ReceiptDetailScreen`. The feature API owns receipt list/detail reads, draft read/update/confirm, upload registration and multipart binary upload, retry, preview-content URL mapping, canonical DTOs, and error propagation.

Receipt screens use public account/category APIs for reference data. They do not parse alternate array/object response shapes or call `localizedBffFetch` directly. `bffRequest` remains the sole transport boundary, including FormData requests.

## PDF Import boundary

Keep `features/import-pdf` as the feature owner and add typed `api.ts`/`model.ts` plus `ImportHistoryScreen` and `ImportHistoryDetailScreen`. The API owns account/category reference loading through public feature APIs, multipart preview creation, JSON commit, paged history, and history-detail reads. `PdfImportFlow` keeps its existing state machine and presentation but uses typed feature APIs.

## Route and compatibility policy

Thin public route wrappers are required for `/tools/receipt-ocr`, `/tools/receipt-ocr/[receiptId]`, `/tools/import-pdf/start`, `/tools/import-pdf/history`, and `/tools/import-pdf/history/[fileId]`. Legacy `/transactions/import/**` redirect routes remain unchanged and tested.

No route URLs, backend endpoints, multipart field names, request bodies, idempotency headers, polling intervals, or notification messages change.

## Verification

Retain receipt OCR API/FormData and PDF flow regression tests, add source-boundary tests, and reduce the legacy transport inventory from 8 to 4 (`profile`, `settings`, analytics dashboard, and mail-import API). Run Node 24 lint, full tests, and build.
