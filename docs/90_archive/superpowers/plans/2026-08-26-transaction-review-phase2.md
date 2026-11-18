# Transaction Review Phase 2 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a reusable, read-only transaction review surface and use it from the Transactions screen so selecting a row supports inspection first, with explicit edit/delete actions and accessible responsive presentation.

**Architecture:** `TransactionScopedReviewSurface` owns responsive drawer/fullscreen-dialog presentation and collection-to-detail navigation. `TransactionDetailView` owns read-only transaction field presentation. `TransactionsScreen` remains the owner of query state, selected transaction state, existing edit form state, delete confirmation state, and mutation callbacks. The shared review components receive typed data and callbacks; they do not import Calendar or Dashboard and do not perform mutations.

**Tech Stack:** Next.js App Router, React, TypeScript, Tailwind CSS, Headless UI Dialog, existing i18n and money-format helpers, Vitest, and Testing Library.

**Spec:** `docs/90_archive/superpowers/specs/2026-08-26-transaction-review-and-money-display-design.md` — Phase 2 shared review surface.

## Global Constraints

- Work only in `feat/frontend-transaction-review-phase2`, based on the merged Phase 1 parent branch.
- Use AGY as the bounded implementation coder; Codex independently reviews the diff and runs verification.
- Do not modify backend APIs, database migrations, Calendar, Dashboard, Mail Import, or unrelated transaction query/filter behavior in this phase.
- Do not add a dependency. Reuse the existing Headless UI, transaction model, money-format module, notification policy, and design tokens.
- Preserve the existing edit form and delete confirmation as the mutation boundaries. The review surface must close or transition before either mutation dialog opens; no nested dialogs.
- Preserve row keyboard activation, focus return, Escape dismissal, and accessible names containing the transaction label and amount.
- Keep desktop review presentation as a right-side panel and mobile/narrow presentation as a fullscreen dialog with an independently scrollable body.
- Keep all user-facing text localized in `en`, `ja`, and `vi`; do not hardcode currency symbols or suffixes.
- Do not include `/Users/quymao/Documents/merpay_transactions_kakeibo.csv` or any unrelated user changes.

## Task 1: Define the read-only transaction detail contract

**Files:**

- Create `frontend/src/features/transactions/components/TransactionDetailView.tsx`.
- Modify `frontend/src/features/transactions/index.ts` only if the component needs a public feature export.
- Modify `frontend/src/i18n/translations.ts` with the minimum `transactions.review` keys in English, Japanese, and Vietnamese.
- Test in a focused transaction review test file under `frontend/src/__tests__/` or the feature-local test directory.

**Interfaces:**

- Consumes the existing `Transaction` model and the screen's typed name/currency resolvers.
- Produces a read-only view with `onBack`, `onEdit`, and `onDelete` callbacks; it must not call transaction APIs or own mutation state.

**Steps:**

- [ ] Inspect the existing `Transaction` model, money formatter, i18n hook, semantic type/status conventions, and transaction row presentation.
- [ ] Write focused failing tests for a detail view that exposes the transaction label, signed amount with currency-aware formatting, date, type, category/account metadata, transfer destination when applicable, note/counterparty/status when present, and explicit Edit/Delete actions.
- [ ] Run the focused test and record the expected failure before implementing the component.
- [ ] Implement the smallest typed read-only component using existing tokens and responsive-safe layout. Omit unavailable fields instead of inventing data.
- [ ] Add localized labels for detail fields and actions in all supported locales.
- [ ] Run the focused test until it passes, then run `git diff --check`.
- [ ] Commit with `feat(frontend): add transaction detail review view`.

## Task 2: Build the responsive scoped review surface

**Files:**

- Create `frontend/src/features/transactions/components/TransactionScopedReviewSurface.tsx`.
- Extend the focused review tests from Task 1 or add `frontend/src/__tests__/transaction-review-surface.test.tsx`.
- Update `frontend/src/features/transactions/index.ts` if consumers require named exports.

**Interfaces:**

- Consumes a typed collection of transactions, the selected transaction id (when present), display resolvers, a scope title/description, and callbacks for close/edit/delete.
- Produces a responsive review surface: collection feed plus detail navigation, or a selected detail view with a back-to-collection/transactions action.

**Steps:**

- [ ] Write failing tests for open/close behavior, collection rendering, selecting an item to detail, back navigation without a second dialog, keyboard-reachable controls, and Escape dismissal.
- [ ] Run the focused test and confirm the failure is caused by the missing surface behavior.
- [ ] Implement the surface with one Headless UI dialog boundary and responsive classes: right-side panel on desktop, fullscreen panel on mobile/narrow layouts, sticky header, and independently scrollable content.
- [ ] Ensure the surface controls only presentation/navigation. It must not import Calendar/Dashboard or perform API calls, edit mutations, delete mutations, or global navigation.
- [ ] Keep a single dialog boundary when Edit/Delete is requested. Invoke the parent callback after the parent can close the review surface; never render the existing edit/delete dialog inside this surface.
- [ ] Run the focused tests and `git diff --check`; adjust only issues within this task.
- [ ] Commit with `feat(frontend): add responsive transaction review surface`.

## Task 3: Integrate review-first behavior into Transactions

**Files:**

- Modify `frontend/src/features/transactions/TransactionsScreen.tsx`.
- Modify `frontend/src/__tests__/transactions-feature.test.tsx` and/or the focused review test file.
- Modify `frontend/src/i18n/translations.ts` only for integration labels not covered by Task 1/2.

**Interfaces:**

- `TransactionsScreen` owns `reviewTransaction` and passes the selected transaction, current collection context, resolvers, and mutation callbacks into the shared surface.
- Existing `openEdit`, `pendingDeleteTxn`, confirmation dialog, success/error notifications, pagination, and query state remain the authoritative behavior.

**Steps:**

- [ ] Update the existing row-click regression test so clicking/activating a row opens read-only review and does not immediately expose edit fields.
- [ ] Add a test that the review's explicit Edit action closes the review surface before opening the existing edit form, and that the existing save path still works.
- [ ] Add a test that Delete from review closes the review surface before opening the existing confirmation dialog; keep the existing inline row delete action unchanged.
- [ ] Add a test for keyboard row activation and Escape/focus return where the current test utilities support it.
- [ ] Run the focused tests and confirm the failures before modifying production integration code.
- [ ] Replace row activation's direct `openEdit` call with review selection. Render the shared surface from `TransactionsScreen` with the current transaction collection context.
- [ ] Wire explicit review Edit/Delete callbacks to close review state first, then delegate to existing mutation entry points. Preserve reload, notifications, and error handling.
- [ ] Verify the row remains information-rich without making the default screen a dense data table; do not redesign unrelated list/filter sections in Phase 2.
- [ ] Run focused Transactions/review tests, then `npm run lint`, `npm test`, `npm run build`, and `git diff --check`.
- [ ] Commit with `feat(frontend): integrate transaction review into transactions`.

## Codex review and release gate

- [ ] Inspect the complete AGY diff independently for scope, ownership, accessibility, i18n, currency formatting, and dialog layering.
- [ ] Verify no Calendar/Dashboard imports or backend changes were introduced.
- [ ] Verify tests cover read-only-first behavior, explicit edit/delete, collection-detail back navigation, Escape/focus behavior, and no nested dialogs.
- [ ] Re-run the relevant frontend tests and full lint/test/build from the Phase 2 branch.
- [ ] Push `feat/frontend-transaction-review-phase2` and create one PR targeting `feat/frontend-transaction-review-redesign`.
- [ ] Include Phase 1 parent context, Phase 2 scope, test commands/results, and the explicit note that Phase 2 is not being merged into `master` in this step.
