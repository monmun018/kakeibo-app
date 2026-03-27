# Receipt OCR Official Feature Spec

## 0. Positioning
- This document promotes `レシート/領収書 -> 明細登録` to an official product feature specification.
- Scope is aligned with the current codebase stack: Next.js frontend, Spring Boot backend, PostgreSQL schema centered on `transactions`.
- Implementation status at doc publication:
  - Requirements, architecture, and detailed design are finalized.
  - Engineering implementation is pending (to be delivered by phased rollout).

---

## 1. 機能要求 (Functional Requirements)

### 1.1 Feature Goal
- Let users capture a receipt image and convert it into an editable ledger draft quickly.
- Ensure user confirmation is safe and exactly-once before creating final `transactions`.
- Preserve OCR and parse traces for debugging and quality improvements.

### 1.2 User Stories
1. As a user, I want to upload one or multiple receipt images and get parsed fields automatically.
2. As a user, I want to review and edit parsed values before saving.
3. As a user, I want to avoid duplicate transaction creation even if I double-click save or retry.
4. As an operator, I want logs and confidence data to investigate parse failures.

### 1.3 Functional Requirements
- `FR-01 Upload`: User can upload 1..N image files per receipt capture.
- `FR-02 Process`: System runs OCR -> normalize -> parse pipeline asynchronously and tracks status.
- `FR-03 Draft`: System creates a transaction draft with header fields and optional line items.
- `FR-04 Review`: User can edit merchant/date/amount/category/items before confirm.
- `FR-05 Confirm`: Confirm creates final ledger transaction(s) with exactly-once guarantee.
- `FR-06 Retry`: User can re-run processing for failed/low-confidence parse.
- `FR-07 Feedback`: User can submit wrong-field feedback for quality improvement.
- `FR-08 Audit`: System stores OCR text, parse result, model/prompt version, and confidence score.

### 1.4 Non-Functional Requirements
- `NFR-01 Reliability`: Confirm API must be idempotent and transaction-safe.
- `NFR-02 Performance`: First parse result should be returned in practical interactive time for normal receipts.
- `NFR-03 Security`: Receipt data is private; access must be user-scoped via JWT auth.
- `NFR-04 Traceability`: Each parse attempt must be reproducible by stored model/prompt versions.
- `NFR-05 Operability`: Pipeline metrics and failure reasons must be observable.

### 1.5 Scope / Out of Scope
- In scope (v1):
  - Receipt upload, parse draft, manual correction, confirm to `transactions`.
  - Exactly-once confirm and audit-ready storage.
- Out of scope (v1):
  - Fully offline OCR on client devices.
  - Auto-booking split transactions from complex receipts.
  - Cross-user household approval flow.

### 1.6 Business Rules
- Draft is editable until confirmed.
- Confirmed draft cannot be confirmed again.
- One idempotency key always returns one logical confirm result.
- Currency mismatch between receipt and selected account must be blocked or explicitly corrected by user.

### 1.7 Acceptance Criteria
- User can complete upload -> review -> confirm without leaving the flow.
- Duplicate confirm attempts do not produce duplicate final `transactions`.
- Failed parse always yields actionable error state and retry path.
- Parse metadata exists for every completed job.

### 1.8 Level-1 Review Findings (Need to Consider in Level 2)
- Define where processing runs first: in-process worker vs queue-backed worker.
- Define retention and masking policy for OCR raw text.
- Define confidence thresholds for auto-highlight in review UI.
- Define multi-currency handling UX when account currency differs.

---

## 2. 概要設計・UX設計 (High-Level & UX Design)

### 2.1 System Context
1. Frontend uploads receipt files and polls/streams job status.
2. Backend API persists receipt/job metadata and triggers processing.
3. OCR/LLM worker produces structured parse JSON and confidence.
4. User reviews draft and confirms into canonical `transactions`.

### 2.2 Logical Components
- `Frontend (Next.js)`
  - Capture UI, processing status, review editor, confirm action.
- `Receipt API (Spring Boot)`
  - Upload session creation, process trigger, status read, draft edit, confirm, feedback.
- `Processing Worker`
  - Preprocess, OCR, normalization, parse, validate-retry, confidence scoring.
- `Storage`
  - Object storage for images.
  - PostgreSQL for receipt/job/draft/confirm idempotency/audit records.

### 2.3 End-to-End Flow
1. User taps `レシート追加` and uploads images.
2. API returns receipt id and upload targets.
3. User starts processing.
4. Worker executes OCR pipeline and stores draft.
5. User opens review screen:
  - merchant/date/total/subtotal/tax
  - suggested category
  - optional line items
6. User edits fields if needed and confirms.
7. API performs exactly-once commit into `transactions`.
8. UI shows success and links to transaction history.

### 2.4 UX States
- `Idle`: no files uploaded.
- `Uploading`: file transfer in progress.
- `Processing`: OCR/parse running.
- `Ready`: draft available for review.
- `Low confidence`: draft available with warning badges.
- `Failed`: parse failed, show reason + retry.
- `Confirmed`: final transaction created.

### 2.5 UX Rules
- Show confidence per field and at document level.
- Highlight fields likely wrong (`low confidence` or validation warning).
- Save button requires explicit user action after review.
- Re-run processing keeps previous attempts for comparison.
- Keyboard-first edit path for desktop; tap-first cards for mobile.

### 2.6 Error & Recovery UX
- OCR failed -> show reason, keep uploaded image, allow `Re-run`.
- Parse JSON invalid -> auto-retry internally, show fallback if still failed.
- Confirm conflict -> show already-confirmed guidance with transaction link.
- Network timeout -> keep idempotency key and allow safe retry.

### 2.7 Rollout Strategy
- Phase 1: total-only draft (merchant/date/total, no item table required).
- Phase 2: schema-validated parse + confidence + editable items.
- Phase 3: quality loop from feedback and parser prompt/model upgrades.

### 2.8 Level-2 Review Findings (Need to Consider in Level 3)
- Need strict DB constraints for exactly-once commit (`unique source_draft_id`, lock strategy).
- Need explicit state machine for receipt/job/draft transitions.
- Need API contract for idempotency replay response.
- Need lifecycle jobs: cleanup expired drafts and old OCR payloads.

---

## 3. 詳細設計 (Detailed Design)

### 3.1 DB Detailed Design (PostgreSQL + Flyway)

#### 3.1.1 Naming and Compatibility Policy
- Existing canonical ledger table remains `transactions` (not introducing a new final `expenses` table).
- All new schema changes are additive and backward-compatible.
- JSON payload columns use `TEXT` in v1 to match current codebase style, with optional migration to `jsonb` later.

#### 3.1.2 DDL Proposal (v1)
```sql
CREATE TABLE receipts (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users (id),
    status VARCHAR(30) NOT NULL,
    uploaded_files_json TEXT NOT NULL,
    ocr_text TEXT,
    ocr_engine VARCHAR(60),
    ocr_version VARCHAR(60),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE receipt_parse_jobs (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    receipt_id UUID NOT NULL REFERENCES receipts (id),
    status VARCHAR(30) NOT NULL,
    llm_model VARCHAR(80),
    prompt_version VARCHAR(40),
    raw_llm_output TEXT,
    parsed_json TEXT,
    confidence_score NUMERIC(5,4),
    error_message TEXT,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE transaction_drafts (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users (id),
    receipt_id UUID REFERENCES receipts (id),
    merchant_name VARCHAR(160),
    purchased_at DATE,
    currency VARCHAR(10),
    subtotal NUMERIC(18,2),
    tax NUMERIC(18,2),
    total NUMERIC(18,2),
    category_suggested_id UUID REFERENCES categories (id),
    items_json TEXT,
    parse_warnings_json TEXT,
    confidence_score NUMERIC(5,4),
    is_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    confirmed_transaction_id UUID REFERENCES transactions (id),
    confirmed_at TIMESTAMPTZ,
    lock_version INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE draft_confirm_requests (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    draft_id UUID NOT NULL REFERENCES transaction_drafts (id),
    user_id UUID NOT NULL REFERENCES users (id),
    idempotency_key VARCHAR(120) NOT NULL,
    status VARCHAR(20) NOT NULL,
    response_payload TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, draft_id, idempotency_key)
);

ALTER TABLE transactions
    ADD COLUMN IF NOT EXISTS receipt_id UUID REFERENCES receipts (id),
    ADD COLUMN IF NOT EXISTS source_draft_id UUID REFERENCES transaction_drafts (id);

CREATE UNIQUE INDEX IF NOT EXISTS ux_transactions_source_draft
    ON transactions (source_draft_id)
    WHERE source_draft_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_receipts_user_created
    ON receipts (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_receipt_parse_jobs_receipt_created
    ON receipt_parse_jobs (receipt_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_transaction_drafts_user_confirmed
    ON transaction_drafts (user_id, is_confirmed, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_draft_confirm_requests_draft_created
    ON draft_confirm_requests (draft_id, created_at DESC);
```

#### 3.1.3 State Constraints
- `receipts.status`: `UPLOADED|PROCESSING|READY|FAILED`
- `receipt_parse_jobs.status`: `QUEUED|RUNNING|SUCCEEDED|FAILED`
- `draft_confirm_requests.status`: `PROCESSING|SUCCEEDED|FAILED`
- Check constraints can be introduced in v2; in v1 enforce via application enum.

#### 3.1.4 Retention Policy
- `ocr_text` and `raw_llm_output`: default retention 90 days.
- `receipt_parse_jobs`: keep latest N attempts per receipt (e.g., 5) plus failed samples for debugging.
- Cleanup runs by scheduled backend job (daily).

### 3.2 Backend Package and Class Design

#### 3.2.1 New Persistence Layer
- `persistence/receipt/ReceiptEntity.java`
- `persistence/receipt/ReceiptParseJobEntity.java`
- `persistence/receipt/TransactionDraftEntity.java`
- `persistence/receipt/DraftConfirmRequestEntity.java`
- Repositories:
  - `ReceiptRepository`
  - `ReceiptParseJobRepository`
  - `TransactionDraftRepository`
  - `DraftConfirmRequestRepository`

#### 3.2.2 New API Layer
- DTOs: `api/dto/ReceiptOcrDtos.java`
- Controller:
  - `api/controller/ReceiptOcrController.java`
  - base path: `/receipts` and `/drafts`
- Service:
  - `api/service/ReceiptOcrService.java` (orchestrator)
  - `api/service/ReceiptConfirmService.java` (exactly-once confirm)
- Processor abstraction:
  - `api/service/ocr/OcrProcessor.java`
  - `api/service/ocr/LocalOcrProcessor.java`
  - `api/service/ocr/LlmParser.java`

### 3.3 API Detailed Contract
- Product-level API contract is defined in this section (`/receipts`, `/drafts`).

#### 3.3.1 POST `/receipts`
- Purpose: create receipt placeholder and upload targets.
- Request:
```json
{
  "files": [
    { "fileName": "receipt-1.jpg", "contentType": "image/jpeg", "sizeBytes": 321455 }
  ]
}
```
- Response `201`:
```json
{
  "receiptId": "uuid",
  "status": "UPLOADED",
  "uploads": [
    { "fileName": "receipt-1.jpg", "objectKey": "receipts/{user}/{uuid}/receipt-1.jpg", "uploadUrl": "..." }
  ]
}
```
- Validation:
  - max files per receipt (config, default 5)
  - allowed types (`image/jpeg`, `image/png`, optional `application/pdf`)
  - max file size per file.

#### 3.3.2 POST `/receipts/{receiptId}/process`
- Purpose: enqueue processing.
- Request:
```json
{
  "forceReprocess": false
}
```
- Response `202`:
```json
{
  "receiptId": "uuid",
  "jobId": "uuid",
  "status": "QUEUED"
}
```

#### 3.3.3 GET `/receipts/{receiptId}`
- Purpose: get receipt status and latest parse summary.
- Response `200`:
```json
{
  "receiptId": "uuid",
  "status": "READY",
  "latestJob": {
    "jobId": "uuid",
    "status": "SUCCEEDED",
    "confidenceScore": 0.88,
    "startedAt": "2026-03-02T10:00:00Z",
    "finishedAt": "2026-03-02T10:00:03Z"
  }
}
```

#### 3.3.4 GET `/receipts/{receiptId}/draft`
- Purpose: fetch editable draft.
- Response `200`:
```json
{
  "draftId": "uuid",
  "receiptId": "uuid",
  "merchantName": "AEON",
  "purchasedAt": "2026-03-01",
  "currency": "JPY",
  "subtotal": 1200,
  "tax": 120,
  "total": 1320,
  "categorySuggestedId": "uuid-or-null",
  "items": [{ "name": "milk", "qty": 1, "unitPrice": 220, "amount": 220 }],
  "warnings": [{ "code": "LOW_CONFIDENCE_DATE", "message": "Date confidence is low" }],
  "confidenceScore": 0.88,
  "isConfirmed": false
}
```

#### 3.3.5 PATCH `/drafts/{draftId}`
- Purpose: user edits draft fields.
- Request:
```json
{
  "merchantName": "Aeon Mall",
  "purchasedAt": "2026-03-01",
  "currency": "JPY",
  "total": 1320,
  "categoryId": "uuid",
  "items": [{ "name": "milk", "qty": 1, "unitPrice": 220, "amount": 220 }]
}
```
- Response: updated draft payload (`200`).
- Rule: reject update if `isConfirmed=true`.

#### 3.3.6 POST `/drafts/{draftId}/confirm`
- Required header: `Idempotency-Key: <client-generated-key>`
- Request:
```json
{
  "accountId": "uuid",
  "categoryId": "uuid-or-null",
  "noteTemplate": "{merchant} / receipt OCR",
  "txnDateOverride": "2026-03-01"
}
```
- Success `200`:
```json
{
  "draftId": "uuid",
  "transactionId": "uuid",
  "status": "CONFIRMED",
  "confirmedAt": "2026-03-02T10:01:00Z"
}
```
- Conflict `409` cases:
  - draft already confirmed by another idempotency key.
  - account/category ownership invalid at confirm time.

#### 3.3.7 POST `/receipts/{receiptId}/feedback`
- Request:
```json
{
  "wrongField": "total",
  "correctedValue": "1320",
  "note": "OCR read 1820"
}
```
- Response `202` accepted.

### 3.4 Detailed State Machines

#### 3.4.1 Receipt lifecycle
1. `UPLOADED`: metadata exists, waiting for process.
2. `PROCESSING`: at least one active job.
3. `READY`: latest job succeeded and draft exists.
4. `FAILED`: latest job failed; user can retry.

Transition rules:
- Only owner user can trigger transition.
- `READY -> PROCESSING` allowed by reprocess request.
- `FAILED -> PROCESSING` allowed.

#### 3.4.2 Parse job lifecycle
- `QUEUED -> RUNNING -> SUCCEEDED`
- `QUEUED -> RUNNING -> FAILED`
- Terminal states immutable.

#### 3.4.3 Draft lifecycle
- Draft is editable while `is_confirmed=false`.
- Confirm sets `is_confirmed=true`, `confirmed_transaction_id`, `confirmed_at`.
- No unconfirm operation in v1.

### 3.5 Confirm Exactly-Once (Transactional Algorithm)

#### 3.5.1 Pseudocode
```text
BEGIN TX
  req = find_or_insert_confirm_request(user_id, draft_id, idem_key)
  if req.status == SUCCEEDED:
      return req.response_payload

  draft = SELECT ... FOR UPDATE WHERE id=:draft_id AND user_id=:user_id
  if draft.is_confirmed:
      mark req FAILED (or keep PROCESSING with conflict payload)
      return 409

  validate account/category ownership and currency consistency
  build final transaction payload from draft (+ request overrides)

  insert transactions(source_draft_id=draft.id, receipt_id=draft.receipt_id, ...)
  -- DB unique index on source_draft_id is hard guarantee

  update draft set is_confirmed=true, confirmed_transaction_id=:txId, confirmed_at=now
  update req set status=SUCCEEDED, response_payload=:success_json
COMMIT
return success_json
```

#### 3.5.2 Concurrency Notes
- Race with same idempotency key: unique constraint on `(user_id,draft_id,idempotency_key)` prevents duplicates.
- Race with different keys: `FOR UPDATE` + unique `transactions.source_draft_id` prevents double final writes.
- On unique violation, service converts to deterministic conflict response.

### 3.6 OCR/Parse Pipeline Detailed Behavior

#### 3.6.1 Input
- Source files from object storage by `uploaded_files_json`.
- Optional preprocessing enabled by config.

#### 3.6.2 OCR step
- Output:
  - `ocr_text`
  - optional line blocks/bboxes in parsed payload.
- Failure categories:
  - unsupported file
  - unreadable text
  - timeout

#### 3.6.3 Parse step
- LLM local parser consumes normalized OCR text and outputs strict JSON schema.
- Retry policy:
  - max retries default 2
  - retry only on schema/validation failure.

#### 3.6.4 Validation rules
- `total >= 0`
- if `subtotal` and `tax` present: `abs((subtotal + tax) - total) <= tolerance`
- if items present: `abs(sum(item.amount) - subtotal) <= tolerance`
- date not in unrealistic future beyond configured threshold.

#### 3.6.5 Draft materialization
- If validation passes: upsert one draft per receipt (latest successful parse).
- Keep job history; do not delete older jobs on reprocess.

### 3.7 Security and Data Governance
- All endpoints require authenticated user and owner-check on resource.
- `Idempotency-Key` max length and allowed charset must be validated.
- Raw OCR/LLM payload never returned in list endpoints by default.
- Optional admin/debug endpoint can expose raw payload behind role guard (out of v1 scope).

### 3.8 Error Code Catalog
- `RECEIPT_NOT_FOUND` -> 404
- `DRAFT_NOT_FOUND` -> 404
- `DRAFT_ALREADY_CONFIRMED` -> 409
- `IDEMPOTENCY_KEY_REQUIRED` -> 400
- `OCR_PROCESSING_FAILED` -> 422
- `OCR_PARSE_INVALID` -> 422
- `CURRENCY_MISMATCH` -> 409
- `VALIDATION_ERROR` -> 400

### 3.9 Config and Runtime Parameters
- `receipt.ocr.max-files-per-receipt` (default `5`)
- `receipt.ocr.max-file-size-bytes` (default `10_485_760`)
- `receipt.ocr.allowed-content-types`
- `receipt.ocr.retry.max-parse-retries` (default `2`)
- `receipt.ocr.retention.days` (default `90`)
- `receipt.ocr.cleanup.cron` (daily)
- `receipt.ocr.model.name` / `receipt.ocr.prompt.version`

### 3.10 Scheduled Jobs
- `ReceiptOcrCleanupJob`
  - remove or anonymize expired raw payloads by retention policy.
  - remove orphan receipts without files after grace period.
- `ReceiptJobWatchdog`
  - mark long-running `RUNNING` jobs as `FAILED` after timeout threshold.

### 3.11 Test Matrix (Detailed)
- Unit:
  - state transition guards
  - draft edit validation
  - idempotency replay behavior
  - parse validation formula rules
- Integration:
  - upload -> process -> draft -> confirm success
  - retry confirm with same key returns same payload
  - concurrent confirm with different keys results in one success + one conflict
  - cleanup job removes aged payloads only
- Contract tests:
  - DTO schema compatibility for frontend consumers.

### 3.12 Implementation Sequence (Code Sprint Order)
1. Flyway migrations + entities + repositories.
2. DTOs + controller skeleton + validation.
3. Service with confirm transaction/idempotency logic.
4. Processor abstraction + mock/local OCR parser adapter.
5. Cleanup scheduler + metrics/logging.
6. Integration tests for critical paths.

### 3.13 Open Items
- Decide object storage adapter (`local disk`, `S3`, compatible service) for each environment.
- Decide initial OCR backend (`Tesseract` vs external service) for JP receipts.
- Decide whether multiple line items create one transaction with note JSON or split transactions in v2.
