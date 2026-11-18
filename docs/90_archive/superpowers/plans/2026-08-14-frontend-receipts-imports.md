# Frontend Receipts and Imports Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Migrate Receipt OCR and PDF Import to feature-owned APIs and screens with thin routes and unchanged upload/import behavior.

**Architecture:** `features/receipts` owns receipt DTOs, API calls, status helpers, inbox/detail screens, multipart upload, draft/confirm orchestration, and preview URLs. `features/import-pdf` owns typed preview/commit/history APIs and all import screens; public account/category APIs provide reference data.

**Tech Stack:** Next.js App Router, React, TypeScript, `bffRequest`, FormData, Vitest, Testing Library.

## Global Constraints

- Base branch is `refactor/frontend-feature-boundaries` after #40 merge.
- Child branch is `refactor/frontend-receipts-imports`, targeting the parent branch only.
- Use Node 24.x; do not change backend, dependencies, translations, navigation, runtime manifests, or endpoint contracts.
- `bffRequest` imports are limited to feature API modules.
- Preserve FormData fields, upload headers, idempotency behavior, polling intervals, request bodies, routes, notifications, and redirect compatibility.
- Legacy transport inventory must be exactly 4 after migration.

---

### Task 1: Establish red boundary/API assertions

**Files:** `frontend/src/__tests__/frontend-source-boundaries.test.ts`, `core-pages-bff-source.test.ts`, `tools-presentation.test.tsx`, `receipt-ocr-api.test.ts`, `pdf-import-flow.test.tsx`, and new `receipts-imports-feature-boundaries.test.ts`.

- [ ] Require the five route files to render public feature screens and contain no transport helper.
- [ ] Require receipt/import BFF calls to be in feature API modules and change the legacy inventory from 8 to 4.
- [ ] Keep FormData, exact URL, method, body, and idempotency tests red until feature APIs are wired.
- [ ] Run:

```bash
npm test -- src/__tests__/receipts-imports-feature-boundaries.test.ts src/__tests__/frontend-source-boundaries.test.ts src/__tests__/core-pages-bff-source.test.ts src/__tests__/receipt-ocr-api.test.ts src/__tests__/pdf-import-flow.test.tsx
```

### Task 2: Establish Receipt API and models

**Files:** create `frontend/src/features/receipts/{api.ts,model.ts,status.ts,index.ts}`; create `ReceiptInboxScreen.tsx` and `ReceiptDetailScreen.tsx`; remove `frontend/src/app/(protected)/tools/receipt-ocr/api.ts`; update receipt API tests.

**Interfaces:**

- `listReceipts({ limit, cursor? })` calls `GET /receipts?...`.
- `registerReceiptUpload(input)` calls `POST /receipts/uploads/register` with the existing JSON body.
- `uploadReceiptBinary(uploadUrl, file)` sends the existing FormData file field without a JSON Content-Type.
- `getReceipt`, `getReceiptDraft`, `updateReceiptDraft`, `retryReceipt`, and `confirmReceiptDraft` preserve paths, methods, bodies, and idempotency headers.
- `toReceiptBffUrl(path)` preserves existing preview URL mapping.

- [ ] Move exact response/input types and status helpers.
- [ ] Implement the functions above through `bffRequest`, preserving FormData behavior and canonical response shapes.
- [ ] Point `receipt-ocr-api.test.ts` at the feature API and keep URL, FormData, error, and idempotency assertions.

### Task 3: Move Receipt screens and routes

**Files:** create `frontend/src/features/receipts/ReceiptInboxScreen.tsx` and `ReceiptDetailScreen.tsx`; modify both receipt route pages, `tools-presentation.test.tsx`, and preserve `receipt-ocr-status.test.ts`.

- [ ] Move inbox state while preserving five-second polling, cursor pagination, selected-file summary, register-then-upload sequence, notifications, router destination, preview links, and rendered classes.
- [ ] Move detail state while preserving reference defaults, receipt polling, draft conversion, expected-version fields, idempotency-key reset dependencies, preview behavior, retry, and confirmation result.
- [ ] Load accounts/categories via public feature APIs and convert errors with `extractErrorMessage(error, t)`.
- [ ] Replace both route files with public wrappers and run:

```bash
npm test -- src/__tests__/receipt-ocr-api.test.ts src/__tests__/receipt-ocr-status.test.ts src/__tests__/tools-presentation.test.tsx src/__tests__/receipts-imports-feature-boundaries.test.ts
```

### Task 4: Move PDF Import APIs, flow, and history screens

**Files:** create/modify `frontend/src/features/import-pdf/{api.ts,model.ts,ImportHistoryScreen.tsx,ImportHistoryDetailScreen.tsx,PdfImportFlow.tsx}`; modify the three PDF route pages, `pdf-import-flow.test.tsx`, and `tools-presentation.test.tsx`.

**Interfaces:**

- `createImportPreview(file, profileHint, defaultCurrency)` preserves FormData fields `file`, `profileHint`, and `defaultCurrency` and POSTs `/transactions/import/pdf/preview`.
- `commitImport(input)` preserves JSON keys `previewId`, `accountId`, `categoryId`, `noteTemplate`, `dedupeStrategy`, and `selectedRowIds` and POSTs `/transactions/import/pdf/commit`.
- `listImportHistory(page, size)` and `getImportHistoryDetail(fileId)` preserve query/path contracts.

- [ ] Implement typed APIs through `bffRequest`; remove local request/parsing/fallback logic.
- [ ] Refactor `PdfImportFlow` to use public account/category APIs and preserve upload/review/issues/confirm state, selection, notifications, and links.
- [ ] Move history list/detail implementations into feature screens, preserving pagination, loading/error/empty states, metadata, preview JSON, copy behavior, and links.
- [ ] Make all three PDF routes thin wrappers and run:

```bash
npm test -- src/__tests__/pdf-import-flow.test.tsx src/__tests__/tools-presentation.test.tsx src/__tests__/receipts-imports-feature-boundaries.test.ts src/__tests__/frontend-source-boundaries.test.ts
```

### Task 5: Verify, review, commit, and merge child #41

- [ ] Confirm `git diff --check refactor/frontend-feature-boundaries...HEAD` is clean, legacy inventory is exactly 4, redirect routes are untouched, and no out-of-scope files changed.
- [ ] Run Node 24 `npm run lint`, `npm test`, and `npm run build`; restore only generated `frontend/next-env.d.ts` drift.
- [ ] Run Antigravity final review for FormData, JSON/idempotency contracts, polling, thin routes, public imports, and circular imports; fix bounded findings and rerun affected tests.
- [ ] Commit:

```bash
git commit -m "refactor(frontend): move receipts and imports into features"
```

- [ ] Push `refactor/frontend-receipts-imports`, open the child PR against `refactor/frontend-feature-boundaries`, self-check, and squash-merge only into parent. Do not target `master`.
