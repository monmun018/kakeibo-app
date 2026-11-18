# Mail Import UX Redesign Implementation Plan

> **For agentic workers:** Implement this plan task-by-task in the dedicated AGY worktree after the design is approved. Keep the candidate-to-transaction contract and the frontend review surface in one coherent delivery, but preserve the dependency order below.

**Goal:** Implement the approved Mail Import review experience so a candidate can be normalized and atomically confirmed into a canonical Ledger transaction, then provide the responsive queue, reusable transaction-like dialog, standardized header, persisted default account and truthful history foundation.

**Architecture:** Keep Mail Import ownership under `backend/src/main/java/kakeibo/contexts/imports/mail` and `frontend/src/features/mail-import`. Expose the existing backend application-service atomic confirm boundary through a review-snapshot HTTP contract; use the current Ledger validation and imported-transaction bridge rather than duplicating it in the UI. Compose the main page from the existing onboarding/settings/run/queue components, use one reusable review form for route and dialog, and add history screens backed by `GET /mail-import/runs`. Do not add auto-confirm rules, currency conversion, confidence score or fabricated run totals in this phase.

**Tech Stack:** Next.js App Router, React, TypeScript, Tailwind tokens, existing `Button`, `Surface`, `Badge`, `EmptyState`, `NotificationProvider`, Vitest and Testing Library.

**Spec:** `docs/10_product/proposals/mail-import-ux-redesign.md`

## Global Constraints

- Preserve the existing authenticated route and BFF/API boundaries.
- Use the existing candidate statuses, cursor pagination, 50-item bulk limit and optimistic `version` fencing.
- Keep `MailImportSettingsDialog` as the full setup/configuration surface; do not hide mandatory first-run setup behind an icon.
- Use row/list on desktop and card-row on mobile; actions must not depend on hover or swipe.
- Confirm/defer are quick actions; discard remains destructive and requires confirmation.
- Confirm must send the latest review snapshot to one atomic backend boundary; do not rely on a separate PATCH followed by a confirm action for the primary flow.
- Preserve Ledger invariants: Mail Import creates JPY expense transactions, validates owned account/category and fences every mutation with candidate version.
- Use `NotificationProvider` for transient success/info and inline feedback only for validation, section errors or recovery states.
- Do not display confidence, source email metadata, exchange-rate conversion, auto-confirm rules, pending aggregate badges or per-run transaction totals without an API contract.
- Run frontend commands from `frontend/`; do not track generated `next-env.d.ts`.

---

### Task 0: Canonical candidate confirmation contract

**Files:**
- Modify: `backend/src/main/java/kakeibo/api/contract/mailimport/MailImportDtos.java`
- Modify: `backend/src/main/java/kakeibo/api/controller/MailImportController.java`
- Modify: `backend/src/main/java/kakeibo/contexts/imports/mail/application/MailCandidateCommandService.java` only when wiring/visibility requires it; preserve the existing atomic overload.
- Modify: `frontend/src/features/mail-import/api.ts` and `frontend/src/features/mail-import/mail-import-types.ts`
- Test: existing Mail Import command/controller tests plus focused frontend API/form tests.

**Interfaces:**
- Consumes: current `CandidateReviewRequest`, `CandidateReviewUpdate`, `ImportedTransactionValidator`, `TransactionCommands` and candidate optimistic version.
- Produces: a confirm endpoint that accepts the latest editable review fields and validates, creates the Ledger transaction and transitions the candidate atomically.

- [ ] **Step 1: Add failing backend tests**

  Cover:

  ```text
  confirm accepts a review snapshot and creates the canonical JPY expense transaction;
  invalid account/category or incomplete fields leaves the candidate reviewable;
  Ledger creation failure rolls back candidate confirmation;
  stale version and duplicate confirmation do not create a second transaction;
  existing persisted-value confirm remains compatible where needed for bulk actions.
  ```

- [ ] **Step 2: Expose the existing application boundary**

  Extend the confirm request contract rather than duplicating validation in the controller. Keep ownership checks, account currency validation, category validation, idempotency key and candidate state transition inside the application service transaction.

- [ ] **Step 3: Update the frontend confirm API**

  The dialog's primary confirm sends the current amount/date/merchant/account/category/note plus `expectedVersion` in one request. Keep PATCH for an explicit `Lưu thay đổi` action. Map version conflicts and validation errors to field/section feedback.

- [ ] **Step 4: Run focused backend and frontend verification**

  Run the focused Mail Import backend tests, then from `frontend/` run the focused API/form tests and `npm run lint`.

- [ ] **Step 5: Review the actual diff**

  Run `git diff --check` and inspect all backend contract, application and frontend API changes before continuing to the UI tasks.

---

### Task 1: Responsive candidate review interactions

**Files:**
- Modify: `frontend/src/features/mail-import/MailCandidateQueue.tsx`
- Modify: `frontend/src/features/mail-import/api.ts` only if existing account/category option helpers need reuse; do not add endpoints.
- Modify: `frontend/src/features/mail-import/mail-import-types.ts` only for types already returned by existing APIs.
- Test: `frontend/src/__tests__/mail-candidate-queue.test.tsx`

**Interfaces:**
- Consumes: `listCandidates`, `candidateAction`, `bulkAction`, `listAccounts`, `listExpenseCategories`, existing `MailCandidate` and `version` fields.
- Produces: A queue where pending rows/cards expose visible `Xác nhận`, `Để sau`, `Bỏ`/overflow and review actions, with category/account quick mapping only where existing validation can be applied. Clicking a candidate opens the reusable transaction-like review surface.

- [ ] **Step 1: Add failing tests for visible candidate actions and preserved bulk behavior**

  Cover:

  ```text
  pending candidate renders merchant, amount, category/account controls and visible confirm/defer actions;
  clicking a candidate opens the review surface and confirm sends the latest review snapshot;
  discard still opens a confirmation dialog with the selected count;
  bulk partial outcomes remain visible and a failed outcome is not reported as full success;
  desktop/mobile representations expose equivalent actions without hover-only behavior.
  ```

- [ ] **Step 2: Run the focused queue test and verify the new assertions fail**

  Run: `cd frontend && npm test -- mail-candidate-queue.test.tsx`

  Expected: the new assertions fail against the current queue because row actions and quick mappings are not present.

- [ ] **Step 3: Implement the smallest responsive row/card composition**

  Keep the existing cursor/page behavior and status tabs. Render merchant/date/amount as the scan-first content, keep selection accessible, make actions visible in both desktop and mobile variants, and use existing notification/error components. Open a reusable transaction-like review form from the row; retain the detail route as a deep-link fallback. If inline category/account controls are added, load only existing account/category options and reuse the current JPY/account/category validation; do not invent confidence/source fields.

- [ ] **Step 4: Run focused tests and typecheck**

  Run:

  ```bash
  cd frontend && npm test -- mail-candidate-queue.test.tsx
  cd frontend && npm run lint
  ```

  Expected: focused queue tests pass and TypeScript/lint completes without generated-file churn.

- [ ] **Step 5: Review the task diff and commit the bounded change**

  Run: `git diff --check && git diff -- frontend/src/features/mail-import frontend/src/__tests__/mail-candidate-queue.test.tsx`

  Commit: `feat(frontend): add mail import review actions`

### Task 2: Reusable review dialog and default account

**Files:**
- Modify: `frontend/src/features/mail-import/MailCandidateDetail.tsx` or extract a shared review form beside it.
- Create/modify: dialog component under `frontend/src/features/mail-import` for the candidate review modal.
- Modify: `frontend/src/features/mail-import/MailCandidateQueue.tsx`, `api.ts` and types for dialog state and confirm payload.
- Modify: the existing user settings/profile backend contract only if no persisted preference already exists; do not use browser-only storage as the source of truth.
- Test: candidate review/dialog tests and default-account validation tests.

**Interfaces:**
- Consumes: the Task 0 confirm snapshot contract, existing account/category option APIs and the current JPY validation.
- Produces: one review form for route/dialog, direct account/category changes, primary Confirm/Save/Defer/Discard actions, and a persisted default account with safe fallback.

- [ ] **Step 1: Add failing tests for dialog and default-account behavior**

  Cover the current candidate values, account/category edits, atomic confirm payload, invalid/non-JPY default fallback, deleted default account fallback, version conflict feedback and keyboard-close behavior.

- [ ] **Step 2: Extract the shared form without changing validation semantics**

  Reuse the existing candidate fields and backend validation. The dialog should not create a second transaction command model or invent source/confidence/currency-conversion fields.

- [ ] **Step 3: Add persisted default account wiring**

  Store only the account identifier in the existing user preference boundary when available. If the repository has no suitable preference contract, stop this task for an explicit backend design/migration decision; never silently downgrade to device-local `localStorage`.

- [ ] **Step 4: Run focused tests and frontend lint**

  Run the focused candidate/dialog tests and `cd frontend && npm run lint`.

---

### Task 3: Main Mail Import status and command composition

**Files:**
- Modify: `frontend/src/features/mail-import/MailImportOnboarding.tsx`
- Modify: `frontend/src/features/mail-import/MailImportRunPanel.tsx` only for run-state presentation backed by the current `MailImportRun` contract.
- Modify: `frontend/src/app/(protected)/tools/mail-import/page.tsx` only if composition or page-level spacing requires it.
- Test: `frontend/src/__tests__/mail-import-onboarding.test.tsx`

**Interfaces:**
- Consumes: `getConnection`, `createRun`, `getRun`, current connection statuses and run statuses.
- Produces: A compact active-state status/command strip with range + `Đồng bộ ngay`, settings entry, run progress and recovery without removing the candidate queue.

- [ ] **Step 1: Add failing tests for ready, running, partial and setup states**

  Cover:

  ```text
  active connection exposes settings, range and sync controls;
  first-run connection keeps a visible setup path and does not hide required instructions;
  a queued/running run disables duplicate creation and remains visible;
  partial/failure states preserve the existing queue and use section feedback.
  ```

- [ ] **Step 2: Run the focused onboarding test and verify the new assertions fail**

  Run: `cd frontend && npm test -- mail-import-onboarding.test.tsx`

- [ ] **Step 3: Implement the composition using existing components and tokens**

  Keep the settings dialog as the setup surface, keep all three backend-supported ranges (`2w`, `1m`, `3m`), and avoid fake `last sync` or totals when no run response provides them. Use toast for transient run-start/completion feedback and inline run-panel error/retry for local recovery.

- [ ] **Step 4: Run focused tests and typecheck**

  Run: `cd frontend && npm test -- mail-import-onboarding.test.tsx && npm run lint`

- [ ] **Step 5: Review the task diff and commit the bounded change**

  Run: `git diff --check && git diff -- frontend/src/features/mail-import`

  Commit: `feat(frontend): streamline mail import run controls`

### Task 4: Mail Import history foundation

**Files:**
- Create: `frontend/src/features/mail-import/MailImportHistoryScreen.tsx`
- Create: `frontend/src/app/(protected)/tools/mail-import/history/page.tsx`
- Create: `frontend/src/app/(protected)/tools/mail-import/history/[runId]/page.tsx` only if the existing run detail can be rendered from `getRun` without unsupported summary data.
- Modify: `frontend/src/features/mail-import/api.ts` only to reuse the existing `listRuns`/`getRun` functions.
- Modify: `frontend/src/features/mail-import/index.ts` if exports are needed.
- Test: `frontend/src/__tests__/mail-import-history.test.tsx`

**Interfaces:**
- Consumes: current `MailImportRun` fields (`id`, `range`, `status`, `attemptCount`, `createdAt`, `updatedAt`) and existing run list/detail API functions.
- Produces: A locale-friendly list at `/tools/mail-import/history` with keyboard-accessible rows and a truthful run detail state; no fabricated candidate counts or totals.

- [ ] **Step 1: Add failing tests for history loading, formatting, empty/error and status labels**

  Cover reverse chronological rendering from the API response, locale-friendly date/time labels, all current run statuses, empty state, local retry, and navigation back to the queue.

- [ ] **Step 2: Run the focused history test and verify it fails**

  Run: `cd frontend && npm test -- mail-import-history.test.tsx`

- [ ] **Step 3: Implement the list using list rhythm and existing UI primitives**

  Show only range/status/attempt/time fields returned by the API. A run row may link to a detail page, but the detail page must explicitly say summary metrics are unavailable until a read-model contract exists rather than showing guessed totals.

- [ ] **Step 4: Add route-level navigation checks and run focused tests**

  Run: `cd frontend && npm test -- mail-import-history.test.tsx && npm run lint`

- [ ] **Step 5: Review the task diff and commit the bounded change**

  Run: `git diff --check && git diff -- frontend/src/app/(protected)/tools/mail-import frontend/src/features/mail-import`

  Commit: `feat(frontend): add mail import run history`

### Task 5: Integration verification and worker handoff review

**Files:**
- Modify only files required by a concrete failing test or review finding from Tasks 0-4.
- Test: existing mail import tests plus the focused tests above.

**Interfaces:**
- Consumes: the completed candidate contract and frontend changes from Tasks 0-4.
- Produces: a clean, reviewable branch diff with no unsupported UI claims.

- [ ] **Step 1: Run the relevant backend and full frontend verification sets**

  Run focused Mail Import backend tests and repository-required formatting/checks for changed Java files. Then run from `frontend/`:

  ```bash
  npm test
  npm run lint
  npm run build
  ```

- [ ] **Step 2: Inspect actual Git diff and route/source boundaries**

  Run:

  ```bash
  git status --short
  git diff --stat
  git diff --check
  rg -n "confidence|exchange|auto.?confirm|pendingCount|totalExpense|batch" frontend/src/features/mail-import frontend/src/app/'(protected)'/tools/mail-import
  ```

  Expected: unsupported mock fields are absent from rendered UI; backend changes are limited to the approved candidate confirmation/default-setting contracts and their tests.

- [ ] **Step 3: Commit only accepted implementation files**

  Stage explicit paths, preserve unrelated work, and use Conventional Commit messages matching the branch scope.
