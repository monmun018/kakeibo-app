# Phase 3 Shared UI Primitives Design

## Goal

Remove the clear presentation duplication between Dashboard, Transactions, Calendar, and Budgets by adopting a small set of canonical slot-based UI primitives. Preserve each feature's data mapping, business rules, API behavior, and interactions.

## Scope

- Canonical transaction row across Dashboard recent transactions, Transactions history, and Calendar day detail.
- Canonical page header across Dashboard, Transactions, and Calendar.
- Canonical empty, loading, and error states across those three screens.
- Canonical budget progress presentation across Dashboard and Budgets.
- Remove the unused pre-Phase-2 analytics implementation after proving it has no consumers.
- Do not migrate unrelated application routes in this phase.
- Do not change API endpoints, request counts, route behavior, domain models, or backend code.

## Architecture

Shared primitives remain under `frontend/src/components/ui`. They accept already-mapped React content and presentation state, not API response objects or feature domain types. Feature code owns formatting, labels, threshold decisions, routing, mutations, and event handlers.

No feature adapter is introduced when the adapter would only pass fields through. A feature may keep a small local mapping function when it derives titles, subtitles, amounts, or actions from its own model.

### PageHeader

Extend the existing `PageHeader` with:

- a `variant` that supports the current framed header and the plain, border-bottom treatment used by the target finance screens;
- a `controls` slot below the title/action row for search, filters, and calendar/month controls;
- existing `eyebrow`, `title`, `description`, and `actions` slots unchanged.

Dashboard supplies the month input and add action. Transactions supplies add, search, and filter controls. Calendar supplies its existing navigation and view controls. The primitive owns only layout and typography.

### TransactionRow

Replace the unused `TxItem` with a canonical `TransactionRow` whose slots are:

- `leading` for the type icon;
- `title` and optional `subtitle`;
- `amount` and optional `amountMeta`;
- optional `actions`;
- optional activation and keyboard behavior;
- optional draggable attributes and drag callback;
- visual `tone` for income, expense, or transfer;
- density/containment variants needed by compact embedded lists and standalone cards.

The primitive does not accept transaction objects, account/category IDs, currencies, or localized labels. Dashboard maps recent API items, Transactions maps its editable history items, and Calendar maps `DayDetailItem`. Delete, edit, navigation, and drag behavior stay in those features.

The row must remain keyboard-accessible when activatable. Nested actions must remain separately operable and must not trigger the row activation accidentally.

### Async States

Keep `EmptyState`, `LoadingState`, and `ErrorState` as the canonical exports and add only the presentation variants needed by the target screens:

- default card;
- compact/embedded presentation;
- accessible loading status semantics;
- optional action slots.

Dashboard keeps its layout-specific skeleton composition but builds it from the canonical `Skeleton`; its page-level failure uses `ErrorState`. Calendar day-detail loading and empty states use compact canonical states. Transactions continues to use the same canonical states and replaces its remaining ad-hoc page error alert with `ErrorState` when behavior is equivalent.

### BudgetProgress

Create a purely presentational `BudgetProgress` with:

- required numeric `percentage` already calculated by the feature;
- required `status` already selected by the feature;
- optional label, status label, and meta slots;
- clamped visual bar width while preserving the original percentage text supplied by the feature;
- canonical status colors and accessible progress semantics.

The component contains no threshold logic. Dashboard continues to use the Phase 2 `over` / `warning` / `healthy` thresholds from its presentation model. Budgets continues to decide its existing statuses in the route.

## Targeted Feature Migration

### Dashboard

- Use `PageHeader` for greeting, description, selected month, and add action.
- Use `TransactionRow` for the recent transaction list.
- Use `BudgetProgress` for budget overview rows.
- Use canonical `ErrorState` and `Skeleton`; keep section-specific empty copy through `EmptyState` compact mode.
- Preserve seven requests per load, month selection, section order, attention cap, and numeric Recharts height.

### Transactions

- Use `PageHeader` for the page title, add action, search, and filters.
- Use `TransactionRow` inside the existing date grouping.
- Use canonical async states for loading, empty, and page-level error.
- Preserve filtering, pagination, edit, delete, import, and notification behavior.

### Calendar

- Use `PageHeader` for calendar navigation and view controls.
- Use `TransactionRow` inside `DayDetailPanel` while preserving edit, delete, and desktop drag behavior.
- Use compact canonical loading and empty states in day detail.
- Preserve month/week/day selection, add flows, drag behavior, and dialog state.

### Budgets

- Use `BudgetProgress` inside the existing editable category budget rows.
- Preserve the route's current status decision and all save/highlight/form behavior.

## Legacy Analytics Cleanup

Delete only files proven to have no import consumer:

- `AccountBalances.tsx`
- `BudgetProgressCard.tsx`
- `CategoryDonut.tsx`
- `DailyCashflowChart.tsx`
- `DashboardFilters.tsx`
- `DashboardSummaryStrip.tsx`
- `KpiRow.tsx`
- `RecentActivityPanel.tsx`
- `UpcomingPanel.tsx`
- `dashboard-view-model.ts`
- `types.ts`, whose imports are confined to the legacy files above
- `frontend/src/__tests__/dashboard-view-model.test.ts`, which exclusively describes the removed view model

`DashboardClient.tsx` and `dashboard-overview-model.ts` remain active.

Cleanup is a separate commit after the primitive migrations. Before deletion, run and record:

1. an import-graph search proving the legacy exports have no consumers;
2. frontend typecheck;
3. the full frontend test suite;
4. the production frontend build.

After deletion, repeat the import-graph search, typecheck, full tests, and production build before committing the cleanup.

## Testing Strategy

- Primitive contract tests cover slots, variants, tone, progress clamping, accessible progress/status semantics, keyboard activation, nested action isolation, and drag callback forwarding.
- Dashboard tests preserve section order, seven-request behavior, month bounds, attention cap, and chart sizing while asserting shared primitive usage through behavior rather than implementation details.
- Transactions tests cover search/filter results, row edit/delete activation, loading/empty/error states, and pagination.
- Calendar tests cover day-detail rendering, add/edit/delete, and drag start on desktop-capable markup.
- Budgets tests cover percentage/status rendering and save behavior after migration.
- A source-level guard verifies removed analytics filenames and imports do not return.

## Commit Boundaries

1. Design and implementation plan.
2. Canonical primitive contracts and implementations.
3. Dashboard and Budgets migration.
4. Transactions and Calendar migration.
5. Analytics legacy cleanup only, after the required pre-cleanup verification gate.

## Acceptance Criteria

- Dashboard, Transactions, and Calendar render transaction rows through one canonical primitive without sharing feature domain models.
- The three target screens use one canonical page header and canonical async-state family.
- Dashboard and Budgets use `BudgetProgress`; the shared component contains no threshold business rule.
- Existing mapping and behavior remain in each feature.
- The unused analytics implementation is removed in its own verified commit.
- No clear duplicate remains for the four Phase 3 patterns in the target screens.
- Typecheck, full tests, production build, and diff checks pass.
- The branch is published as a draft pull request with desktop/mobile screenshots when an authenticated runtime is available.
