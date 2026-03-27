# Suica PDF Transaction Import – Design

## 1. Goals & Scope
- Allow users to upload a Suica balance-history PDF and import its rows as ledger transactions.
- Keep parsing logic backend-only using the existing `MobilePdfUtils` Suica profile (see `backend/sample.pdf` for the source shape).
- Ship a safe preview-first flow: parse → preview → user confirms → transactions are created.
- Stay opt-in and non-breaking for existing transaction CRUD APIs.

## 2. Backend Design
- **Entry points**
  - `POST /transactions/import/pdf/preview` (multipart `file`; optional `profileHint=SUICA|AUTO`, `locale`, `defaultCurrency`, `strictHeaderMatch`, `allowBalanceColumn`).
  - `POST /transactions/import/pdf/commit` (JSON body with `previewId`, `accountId`, optional `categoryId`, `noteTemplate`, `dedupeStrategy`, `selectedRowIds`).
  - Errors: 400 (bad request/file too large), 401, 422 (unsupported/encrypted/empty/NO_ROWS_PARSED), 404 (preview not found/expired), 409 (dedupe conflict when strategy is `abort`).
- **DTOs (new `TransactionImportDtos`)**
  - `ImportPreviewResponse`: `previewId`, `parserVersion`, `metadata` (accountLast4, currency, periodFrom/to, rawTitle), `stats` (pageCount, rawLines, bodyLines, parsedRows, warningsCount), `items` (id, txnDate, description, amountSigned, currency, type, runningBalance, rawLine), `warnings` (code, message, rowIndex, rawLine).
  - `ImportCommitRequest`: `previewId`, `accountId`, optional `categoryId` (default bucket for expenses), `noteTemplate` (supports placeholders like `{description}`), `dedupeStrategy` (`skip|abort|allow`), optional `selectedRowIds`.
  - `ImportCommitResponse`: counts of `created`, `skipped`, `warnings`, and a list of `skippedReasons` (rowId, reason).
- **Service flow**
  - Controller validates auth and multipart → `ParseOptions` built from request → `MobilePdfUtils.parse(InputStream, filename, options)`.
  - Save preview (see storage below), return DTO. No DB writes to transactions on preview.
  - Commit loads preview, filters `selectedRowIds`, maps `ParsedTransaction` to `TransactionEntity`:
    - `amount` uses `abs(amountSigned)`; `type` chooses category direction (`income` vs `expense`) based on `ParsedTransaction.type`.
    - `currency` must match target account currency; otherwise reject row with a skip reason.
    - `note` derived from `noteTemplate` (e.g., `{description} — {rawLine}`).
  - Dedupe before insert per row using `(userId, accountId, txnDate, amount, note hash)`:
    - `skip`: drop duplicates silently, record skip reason.
    - `abort`: fail the whole commit with 409.
    - `allow`: always insert (default is `skip`).
- **Storage for preview**
  - Table `transaction_import_sessions` with `id (UUID)`, `user_id`, `account_id?`, `parser_version`, `metadata_json`, `items_json`, `warnings_json`, `stats_json`, `created_at`, `expires_at`, `raw_sha256` (hash of uploaded bytes), `profile`.
  - Items stored as JSON to keep read path simple; TTL cleanup job removes expired sessions (e.g., 24h).
- **Validation & guards**
  - Reuse `ParseOptions.defaults()` limits (10 MB, 20 pages, 3s budget); configurable via app props.
  - Content-Type must be `application/pdf`; reject encrypted PDFs.
  - On commit, ensure preview belongs to current user and not expired.
  - Map parser errors to 422 codes; unexpected failures to 500.
- **Observability**
  - Log (sanitized): filename, bytes, profile, pageCount, parsedRows, warningsCount, parserVersion, outcome.
  - Metrics: preview success/fail counts, average parsed rows, dedupe hits, commit latency.

## 3. Frontend Design (Next.js)
- **Entry point & routing**
  - Add an “Import from PDF” button on `transactions/page.tsx` that links to `/transactions/import`.
  - New client page `src/app/transactions/import/page.tsx` with drag/drop uploader.
- **Flow**
  1. User selects target account (pre-filled with first account), optional default category for expenses.
  2. Upload PDF (drag/drop or click). Pre-check size (10 MB) and type (`application/pdf`).
  3. Call `POST /transactions/import/pdf/preview`; show progress + skeleton table.
  4. Render preview table (date, description, amount, type badge, running balance) with warning badges and summary chips (rows/warnings/parserVersion).
  5. Allow per-row selection (default all), dedupe strategy picker (`Skip duplicates`/`Abort on duplicates`/`Allow all`), and editable note template.
  6. “Import selected” triggers commit; show toast/banner with counts created/skipped and any skip reasons.
  7. Link back to `/transactions` with a prompt to refresh list after success.
- **UI/UX details**
  - States: empty (no file), loading, preview, error, committing, success.
  - Error cards for 422 cases (encrypted, unsupported, NO_ROWS_PARSED) with retry CTA.
  - Display warnings panel listing row index + message; hovering highlights the row.
  - Mobile: stack cards, enable horizontal scroll for table.
- **Client integration**
  - Use existing `ProtectedShell` and fetch helper, but for preview use `FormData` (no JSON header) and bearer token.
  - Keep `NEXT_PUBLIC_API_BASE_URL` for endpoints; reuse translation strings where possible.
  - Add light formatting helpers for yen (¥) but keep values as provided by API.

## 4. Data Mapping Notes
- Suica parser emits signed deltas; ledger API expects positive `amount`. Use `abs(amountSigned)` and categorize direction via `ParsedTransaction.type`.
- If `ParsedTransaction.currency` mismatches account currency, either fail row (skip reason) or fail commit when strategy is `abort`.
- Preserve `rawLine` in notes when debugging is needed; avoid storing PII-heavy data elsewhere.

## 5. Testing Strategy
- Backend: unit tests for controller validation, parse/commit service (happy path using `backend/sample.pdf`), dedupe branches, currency mismatch, expired preview. Integration test hitting multipart preview + commit into an in-memory DB.
- Frontend: component tests for uploader/preview states, error rendering, commit payload building (selected rows, dedupe flags), and navigation back to list.

## 6. Open Questions / Next Steps
- Do we need a server-side job queue for large commits, or is synchronous insert sufficient for ~100 rows?
- Should we auto-map categories based on station names or leave as manual default category for now?
- Confirm TTL for previews and whether to surface existing uploads (hash match) to avoid re-parsing.
