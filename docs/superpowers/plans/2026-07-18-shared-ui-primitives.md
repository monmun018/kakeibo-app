# Phase 3 Shared UI Primitives Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace duplicated finance-screen presentation with canonical slot-based primitives and remove the unused analytics implementation without changing feature behavior.

**Architecture:** Domain-agnostic primitives live in `frontend/src/components/ui` and accept mapped React content plus presentation state. Dashboard, Transactions, Calendar, and Budgets retain their API types, formatting, thresholds, routing, mutations, and event handlers.

**Tech Stack:** Next.js App Router, React 19, TypeScript, Tailwind CSS, Vitest, Testing Library.

## Global Constraints

- Migrate only Dashboard, Transactions, Calendar, and the Budget progress consumer named by the Phase 3 brief.
- Do not add feature adapters that only pass fields through.
- `BudgetProgress` receives precomputed `status` and `percentage`; it contains no threshold business rule.
- Preserve API endpoints, request counts, routes, domain models, keyboard behavior, mutations, notifications, pagination, month selection, and Calendar drag behavior.
- Delete analytics legacy only in a separate final commit after import graph, typecheck, full test, and production build all pass.
- Preserve numeric Recharts container heights.

---

### Task 1: Canonical primitive contracts

**Files:**
- Modify: `frontend/src/components/ui/page-header.tsx`
- Replace: `frontend/src/components/ui/tx-item.tsx` with `frontend/src/components/ui/transaction-row.tsx`
- Modify: `frontend/src/components/ui/empty-state.tsx`
- Create: `frontend/src/components/ui/budget-progress.tsx`
- Modify: `frontend/src/__tests__/ui-foundation.test.tsx`

**Interfaces:**
- `PageHeader`: existing slots plus `variant?: "framed" | "plain"` and `controls?: ReactNode`.
- `TransactionRow`: `tone`, content slots, optional `onActivate`, `actions`, `density`, `contained`, `draggable`, and `onDragStart`.
- `EmptyState`, `LoadingState`, `ErrorState`: `variant?: "card" | "compact"`; LoadingState exposes status semantics.
- `BudgetProgress`: precomputed `percentage`, `status`, and optional label/status/meta slots.

- [ ] **Step 1: Add failing primitive tests** that render all slots, assert page-header variants, keyboard row activation, nested action isolation, drag forwarding, async-state semantics, and clamped progress width with unchanged percentage label.
- [ ] **Step 2: Run `cd frontend && npm test -- ui-foundation.test.tsx`** and confirm failures identify the missing contracts.
- [ ] **Step 3: Implement the minimal slot-based primitives** without importing feature types or encoding budget thresholds.
- [ ] **Step 4: Re-run the focused test and `npm run lint`** and confirm both pass.
- [ ] **Step 5: Commit** as `feat(frontend): add canonical finance ui primitives`.

### Task 2: Dashboard and Budgets migration

**Files:**
- Modify: `frontend/src/features/analytics/components/DashboardClient.tsx`
- Modify: `frontend/src/app/(protected)/budgets/page.tsx`
- Modify: `frontend/src/__tests__/dashboard-client.test.tsx`
- Modify: `frontend/src/__tests__/protected-shell.test.tsx`

**Interfaces:**
- Consumes the Task 1 primitives with values already mapped by each feature.
- Produces unchanged Dashboard data flow and unchanged editable Budget rows using shared presentation.

- [ ] **Step 1: Add failing regression assertions** for canonical header, transaction row, error/empty state, and budget progress behavior while retaining seven Dashboard calls, section order, month bounds, attention cap, and chart sizing.
- [ ] **Step 2: Run the focused Dashboard and shell tests** and confirm the new assertions fail against local duplicated markup.
- [ ] **Step 3: Migrate Dashboard header, recent rows, async states, and budget progress** while leaving Phase 2 mapping and thresholds in feature code.
- [ ] **Step 4: Migrate the Budgets progress bar** while leaving its existing status calculation and save form in the route.
- [ ] **Step 5: Re-run focused tests and `npm run lint`** and confirm no behavior regression.
- [ ] **Step 6: Commit** as `refactor(frontend): share dashboard and budget presentation`.

### Task 3: Transactions and Calendar migration

**Files:**
- Modify: `frontend/src/app/(protected)/transactions/page.tsx`
- Modify: `frontend/src/app/(protected)/calendar/page.tsx`
- Modify: `frontend/src/components/calendar/DayDetailPanel.tsx`
- Modify: `frontend/src/__tests__/transactions-bff.test.tsx`
- Create: `frontend/src/__tests__/day-detail-panel.test.tsx`

**Interfaces:**
- Transactions maps history rows into `TransactionRow` and header controls into `PageHeader`.
- Calendar maps `DayDetailItem` into `TransactionRow`, forwarding activation, delete, and drag handlers.

- [ ] **Step 1: Add failing Transactions tests** for header controls, row activation/delete isolation, and canonical page error state.
- [ ] **Step 2: Add failing DayDetailPanel tests** for compact loading/empty states, edit/delete behavior, keyboard activation, and drag callback forwarding.
- [ ] **Step 3: Run the two focused suites** and confirm failures correspond to the missing migrations.
- [ ] **Step 4: Migrate Transactions** without changing fetch, filters, pagination, edit, delete, or import behavior.
- [ ] **Step 5: Migrate Calendar header and day-detail rows/states** without changing date selection, dialog state, or drag behavior.
- [ ] **Step 6: Re-run focused suites and `npm run lint`** and confirm they pass.
- [ ] **Step 7: Commit** as `refactor(frontend): share transaction and calendar presentation`.

### Task 4: Pre-cleanup verification gate

**Files:**
- No production files change.

**Interfaces:**
- Produces recorded proof that the legacy analytics implementation is unused and the migrated application is healthy before deletion.

- [ ] **Step 1: Run an `rg` import graph check** for every legacy component, `dashboard-view-model`, and `analytics/types`; verify consumers are confined to the legacy cluster and its legacy test.
- [ ] **Step 2: Run `cd frontend && npm run lint`** and require exit code 0.
- [ ] **Step 3: Run `cd frontend && npm test`** and require zero failures.
- [ ] **Step 4: Run `cd frontend && npm run build`** and require exit code 0; restore generated `next-env.d.ts` drift if present.
- [ ] **Step 5: Stop cleanup if any gate fails**; fix the migration in its prior commit scope and repeat all four checks.

### Task 5: Analytics legacy cleanup

**Files:**
- Delete: `frontend/src/features/analytics/components/AccountBalances.tsx`
- Delete: `frontend/src/features/analytics/components/BudgetProgressCard.tsx`
- Delete: `frontend/src/features/analytics/components/CategoryDonut.tsx`
- Delete: `frontend/src/features/analytics/components/DailyCashflowChart.tsx`
- Delete: `frontend/src/features/analytics/components/DashboardFilters.tsx`
- Delete: `frontend/src/features/analytics/components/DashboardSummaryStrip.tsx`
- Delete: `frontend/src/features/analytics/components/KpiRow.tsx`
- Delete: `frontend/src/features/analytics/components/RecentActivityPanel.tsx`
- Delete: `frontend/src/features/analytics/components/UpcomingPanel.tsx`
- Delete: `frontend/src/features/analytics/dashboard-view-model.ts`
- Delete: `frontend/src/features/analytics/types.ts`
- Delete: `frontend/src/__tests__/dashboard-view-model.test.ts`
- Modify: `frontend/src/__tests__/ui-foundation.test.tsx`

**Interfaces:**
- Keeps `DashboardClient.tsx` and `dashboard-overview-model.ts` active.
- Produces a source guard that fails if removed filenames or imports return.

- [ ] **Step 1: Add and run a failing source guard** that lists the exact legacy paths and expects them not to exist.
- [ ] **Step 2: Delete only the exact verified legacy files** listed above.
- [ ] **Step 3: Run the source guard** and confirm it passes.
- [ ] **Step 4: Repeat import graph, `npm run lint`, full `npm test`, and `npm run build`** and require all checks to pass.
- [ ] **Step 5: Commit only deletion and guard changes** as `refactor(frontend): remove legacy analytics components`.

### Task 6: Delivery

**Files:**
- Modify only if final verification exposes a Phase 3 regression.

**Interfaces:**
- Produces a reviewed branch and draft pull request targeting `master`.

- [ ] **Step 1: Run fresh `npm run lint`, `npm test`, `npm run build`, and `git diff --check`** and record results.
- [ ] **Step 2: Inspect `git status`, commits, and `origin/master...HEAD`** to ensure `.superpowers/brainstorm/` and `docs/current-ui-summary.md` remain outside the branch.
- [ ] **Step 3: Run the available authenticated runtime for 390×844 and 1440×1000 screenshots**; if unavailable, record that limitation without fabricating images.
- [ ] **Step 4: Push `feat/frontend-shared-ui-primitives`** to the private origin.
- [ ] **Step 5: Open a draft PR to `master`** with summary, commit boundaries, validation, API/config impact, and screenshots or runtime limitation.
