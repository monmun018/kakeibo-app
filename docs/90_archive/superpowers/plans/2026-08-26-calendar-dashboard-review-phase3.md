# Implementation Plan: Calendar and Dashboard Transaction Review — Phase 3

**Branch**: `feat/frontend-transaction-review-phase3`
**Base**: `feat/frontend-transaction-review-redesign` at Phase 2 merge `4f553c76`
**Spec**: `docs/90_archive/superpowers/specs/2026-08-26-transaction-review-and-money-display-design.md`

## Goal

Connect the approved shared transaction review surface to the two discovery entry points that still stop at summary context:

1. Calendar selected-day context and its transaction rows.
2. Dashboard “Danh mục chi tiêu hàng đầu” category ranking.

The result must let users move from a day/category summary to the exact matching transactions, inspect transaction details, and return to the originating context without losing filters or existing Calendar mutation workflows.

## Architecture and constraints

- Keep `TransactionScopedReviewSurface` under the transactions feature as the reusable review boundary. Calendar and Dashboard own their scope/query state; the shared surface must not import either feature.
- Use the canonical frontend `listTransactions` query contract for Dashboard drill-down. Do not add a backend endpoint, migration, or new dependency in this phase.
- Preserve Calendar add, edit, delete, and drag interactions. A transaction review action must close the existing mobile day dialog before opening the shared review surface; never nest dialogs.
- Keep desktop Calendar day context visible in its existing right-side layout. The shared surface may be used for transaction collection/detail review from that context.
- Dashboard category drill-down scope is the visible month range, `categoryId`, and `type=expense`. The “Mở toàn bộ Transactions” fallback must encode the same scope in its URL.
- Handle loading, empty, and recoverable error states explicitly. A server response capped at 100 items must not be presented as an unqualified complete result when the API reports more matches.
- Preserve keyboard accessibility, focus behavior, localized labels, and the existing i18n conventions.
- Use local date-key parsing for date-only values. Do not create date-only JavaScript values with `new Date("YYYY-MM-DD")`.
- Do not sum or compare mixed currencies as though they were one currency. Existing grouped-currency display behavior remains authoritative.
- Do not modify `/Users/quymao/Documents/merpay_transactions_kakeibo.csv`.

## Implementation tasks

### Task 1 — Extend the shared review surface for async scoped collections

Files in scope:

- `frontend/src/features/transactions/components/TransactionScopedReviewSurface.tsx`
- Its feature-local tests or `frontend/src/__tests__/` tests.

Work:

1. Add typed optional inputs for collection loading, recoverable error, retry, result count/partial-result messaging, and a “view all” destination where the host needs them.
2. Reuse the existing loading/error primitives and i18n patterns rather than introducing feature-specific markup.
3. Keep collection/detail navigation, controlled selection, edit/delete actions, currency grouping, and accessibility behavior from Phase 2 unchanged.
4. Add tests for loading, error/retry, empty, partial-result indication, view-all action, and existing controlled-selection behavior.

Acceptance:

- The surface is still usable synchronously by Phase 1/2 callers.
- No Calendar or Dashboard imports are introduced.
- Async state does not render stale transactions as the current query result.

### Task 2 — Integrate Calendar selected-day review

Files in scope:

- `frontend/src/features/calendar/CalendarScreen.tsx`
- `frontend/src/features/calendar/components/DayDetailPanel.tsx`
- Calendar tests.

Work:

1. Preserve the current selected-day fetch and DayDetailPanel layout/mutation callbacks.
2. Provide a clear, keyboard-accessible review affordance from the selected-day context and transaction rows.
3. Map `CalendarDayItem` to the canonical `Transaction` model without dropping status, account/category identity, transfer counterpart, note, date, or currency information.
4. Open the shared review surface with the selected-day collection and localized day context. On mobile, close the existing day dialog before opening it.
5. Route edit/delete from review back through the existing Calendar handlers so optimistic state, confirmation, and drag behavior remain intact.
6. Provide a view-all Transactions link with the selected date range and compatible active filters; omit filters that are not semantically compatible with transfers.
7. Add regression coverage for desktop/mobile entry, collection-to-detail navigation, close/back behavior, mutation delegation, and preservation of the selected-day scope.

Acceptance:

- A user can select a day, inspect matching transactions, open a transaction detail, and return without losing the day context.
- Existing add/edit/delete/drag tests and behavior remain green.
- No nested Headless UI dialogs are created.

### Task 3 — Integrate Dashboard category drill-down

Files in scope:

- `frontend/src/features/analytics/components/DashboardClient.tsx`
- `frontend/src/features/analytics/components/CategoryRanking.tsx`
- Analytics query/model files only when needed for typed query state.
- Dashboard tests.

Work:

1. Make each top-category row a clearly interactive, keyboard-accessible control while preserving the current amount, share, color, and visual hierarchy.
2. When activated, query transactions using `listTransactions` for the current month range with `categoryId=<selected id>` and `type=expense`; keep the query key scoped by all filter values.
3. Open the shared review surface for the selected category, with loading, empty, error/retry, and partial-result states.
4. Include the category name, month context, matching count, and a view-all Transactions link carrying the same `from`, `to`, `categoryId`, and `type` filters.
5. Preserve dashboard refresh behavior and avoid importing the transactions feature barrel if that would create a circular dependency; use the canonical API directly or a safe analytics-local query wrapper.
6. Add tests proving the request scope, accessible activation, loading/error/retry, result display, and navigation back to the dashboard.

Acceptance:

- Clicking a category shows only expense transactions for that category in the visible dashboard month.
- The URL fallback and displayed result scope agree.
- Categories with no matching transaction response render a useful empty state rather than a blank dialog.

### Task 4 — Verification and review gate

1. Run focused Calendar, Dashboard, and shared-review tests while iterating.
2. Run `cd frontend && npm test`, `npm run lint`, and `npm run build`.
3. Run `git diff --check` and inspect the final diff for scope leakage, accessibility regressions, stale query state, and i18n omissions.
4. Codex independently reviews the worker diff and test evidence before committing/cherry-picking.
5. Create the Phase 3 PR targeting `feat/frontend-transaction-review-redesign`; do not merge Phase 3 until the user explicitly confirms the review conditions.
6. Update PEA-19 with the Phase 3 branch/PR, verification evidence, and any known limitations.

## Review checklist

- [ ] Calendar selected-day context remains usable on desktop and mobile.
- [ ] Calendar review does not nest dialogs and delegates mutations safely.
- [ ] Dashboard category scope is month + category + expense.
- [ ] Async loading/error/empty/partial results are explicit.
- [ ] Currency and date display rules remain centralized and correct.
- [ ] Keyboard/focus/i18n behavior is covered.
- [ ] Tests, lint, build, and diff check pass.
