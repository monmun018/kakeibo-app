# Transaction Review and Money Display Design

**Date:** 2026-08-26
**Status:** Approved for implementation planning
**Review:** AGY final advisory review completed; 0 blockers and 0 high-severity findings remain
**Scope:** Calendar, Transactions, Dashboard category drill-down, transaction presentation, money formatting, and the backend query/reporting contracts required by those flows

## Context

Kakeibo currently has the core pieces for this workflow: Calendar already owns a responsive day-detail experience, Transactions already has a search/filter surface, Dashboard already renders category ranking and recent transactions, and the frontend has a shared money-format module. The user-visible problem is that these pieces do not yet form one coherent review workflow.

The primary product goal is **detailed review and reconciliation of spending**, while preserving quick transaction entry as a secondary action.

The design must follow the consumer-finance direction: feed-first history, quiet visual hierarchy, clear totals, local errors, and no admin-style spreadsheet as the default transaction experience.

## Goals

- Let a user select a Calendar date and review that date without losing Calendar context.
- Let a user select a Dashboard top-spending category and verify the underlying transactions for the same reporting period.
- Make advanced transaction filtering useful for reconciliation, including Category and Account.
- Ensure search and filtering represent the full result set, not only the currently loaded page.
- Display VND and JPY without artificial `.00` decimals while preserving decimals for currencies that use them.
- Make every transaction row useful enough to scan without opening a detail view.
- Use one consistent read-only transaction review surface across Calendar, Dashboard, and Transactions.
- Make multi-currency aggregation explicit and mathematically safe.

## Non-goals

- Replacing Calendar month/week/day navigation.
- Replacing the existing transaction create/edit form.
- Introducing a generic global state library.
- Turning the consumer Transactions screen into a dense operations table.
- Adding automatic exchange-rate acquisition as part of this UX change.
- Redesigning budgets, import workflows, or receipt OCR screens.

## Design principles

1. **Review before mutation.** Clicking a transaction opens read-only details. Editing is an explicit secondary action.
2. **One source of truth.** Calendar and Dashboard drill-downs use the canonical Transactions query contract rather than maintaining separate transaction lists.
3. **Context stays visible.** A user can understand the selected date, month, category, and active filters at all times.
4. **Progressive disclosure.** The row contains the information needed for scanning; the drawer contains the complete record and actions.
5. **Currency is part of the value.** A number without its currency is not a complete money value.
6. **Totals must be comparable.** Raw amounts from different currencies must never be added together.

## Recommended interaction pattern

Introduce a shared conceptual **Transaction Review Surface** with two presentations:

- Desktop: a right-side drawer/panel that preserves the current page.
- Mobile and narrow tablet: a fullscreen dialog with a sticky header and an independent scroll region.

Navigation to the full Transactions page remains available as an explicit escape hatch. It receives the same filters as the review surface through a canonical query state.

The shared surface owns presentation and review behavior only. It must not own Calendar selection state, Dashboard period state, or transaction mutation orchestration.

## Calendar design

### Desktop layout

At the wide-screen breakpoint, keep a two-column layout:

```text
┌──────────────────────────────┬─────────────────────────┐
│ Calendar month/week          │ Selected day review      │
│                             │ summary + transaction feed│
│                             │ [View all transactions]  │
└──────────────────────────────┴─────────────────────────┘
```

The review panel should be approximately 380–420px wide. Selecting a different day updates the panel in place; it must not navigate away, close, or reset Calendar filters.

### Mobile and tablet layout

Selecting a date opens the review surface as a fullscreen dialog:

- The dialog uses the full available mobile height so the interaction does not change unpredictably based on transaction count.
- The content region scrolls independently from the sticky header and action area.
- The header remains sticky and contains the selected date, summary, and close control.
- The surface must close with Escape, the close button, or the normal dialog dismissal gesture.
- It must not open a second nested dialog when a transaction is selected.

### Day review content

The header displays:

- Full localized date.
- Transaction count.
- Total income.
- Total expense.
- Net, when income or expense exists.
- Transfer count when relevant.

The body displays a chronological transaction feed by default. Each item includes:

- Transaction type icon and semantic color.
- Note or counterparty as the primary title when available.
- Category and account as supporting metadata.
- Transfer source and destination for transfers.
- Signed amount and source currency.
- Posting/import status when present.

Category grouping may be offered as a secondary view later, but it must not prevent chronological scanning of the day's activity.

The empty state keeps the quick “Add transaction” action. Loading must use rows/skeletons that preserve the panel structure. Day-level errors stay attached to the panel and offer retry where supported.

The “View all transactions” action navigates to the canonical Transactions list with:

```text
from = selected date
to = selected date
```

and preserves the active Calendar account, type, and category filters when they are compatible.

## Transactions search and advanced filters

### Primary toolbar

The Transactions page keeps a lightweight primary toolbar:

- Search input.
- Type quick filter.
- Advanced filter button with active-filter count.
- Import and export actions as secondary actions.

Applied filters appear as removable chips near the result summary. “Clear all” is available without reopening the dialog.

### Advanced filter model

The filter model should support the following fields:

```text
dateRange: all | currentMonth | last3Months | custom
from?: YYYY-MM-DD
to?: YYYY-MM-DD
type?: income | expense | transfer
categoryId?: UUID
accountId?: UUID
search?: string
currency?: ISO-4217 code
amountMin?: decimal
amountMax?: decimal
postingStatus?: status
```

The first release must include `dateRange`, `from`, `to`, `type`, `categoryId`, `accountId`, and `search`. Category and Account are single-select in the first release because the current transaction query contract already uses singular `categoryId` and `accountId`. The model and URL naming must remain extensible to multi-select later. Amount range, currency, and posting status may follow if the backend query contract is not already available.

Category selection should be searchable. Category controls are disabled or hidden when `type=transfer`.

Account selection should make it easy to distinguish cash, bank, and other wallets. The first release uses one account at a time; the UI must not imply that totals include other accounts.

### Query and result semantics

Search and filter must operate on the server-side result set. The UI must not present a page-local search result as if it were a complete search result.

The result region displays:

- Number of matching transactions.
- Total income in the matching scope.
- Total expense in the matching scope.
- Active filter chips.
- Loading state that preserves the list layout.
- A distinct empty state for “no transactions” versus “no results for these filters”.

Filter changes reset pagination to the first page but must not reset unrelated navigation state. Applying a filter keeps the user's chosen values visible in the dialog and on the page.

The filter state should be serializable in the URL for drill-down links and recoverable navigation. Existing local navigation-state persistence may remain as a convenience, but it must not create a second conflicting source of truth.

URL state is authoritative for direct navigation and drill-down links. On Transactions mount and URL changes, URL parameters take precedence over persisted navigation state. When a user changes filters, the screen updates the URL with `router.replace(..., { scroll: false })`; session/local navigation state may mirror the result for return-context convenience only.

### Backend search contract

The first release requires a server-side search contract. `GET /transactions` accepts an optional `query` parameter in addition to the existing `from`, `to`, `accountId`, `categoryId`, `type`, `page`, and `size` parameters.

The backend implementation must extend `ListTransactionsQuery` and the transaction projection repository with `query`. Search is case-insensitive and matches the user-owned transaction's `note` and `counterpartyName`; blank query behaves as no search filter. The frontend may call the input “Search”, but its transport mapping is the canonical `query` parameter.

The frontend `TransactionListQuery` and transaction API mapper must send `query` to the BFF/backend. The server returns the filtered total and page content so result counts, pagination, and summary scope are not page-local approximations.

## Dashboard category drill-down

Every top-spending category row is an interactive review target. The row should have a clear affordance, keyboard focus state, and accessible label describing the category and amount.

Clicking the row opens the Transaction Review Surface with:

- Category name, icon/color, and selected reporting month.
- Total spending for that category.
- Number of matching transactions.
- Percentage of total spending.
- Budget spent/limit/remaining when a budget exists.
- Matching expense transactions.
- “Open full Transactions” action.

The drill-down query must be equivalent to:

```text
from = first day of selected month
to = last applicable day of selected month
categoryId = selected category
type = expense
```

The full Transactions action must carry the same filter values. Closing the surface returns the user to the Dashboard with its month and scroll context intact.

### Multi-currency rule for Dashboard ranking

The reporting contract returns category summaries grouped by currency. A category ranking must not flatten those summaries and add raw values from VND, JPY, USD, or other currencies.

The reporting contract must provide an explicit base-currency category total by extending `MonthlySummaryResponse` with `categoryRankingInBase`. The response adds a list of:

```text
BaseCategorySummary(
  UUID categoryId,
  String categoryName,
  String color,
  decimal totalInBase,
  decimal share
)
```

`categoryRankingInBase` is computed by the backend using the user's base currency. The preferred behavior is:

- Rank categories using totals converted to the user's base currency.
- Label the ranking and total as base-currency values.
- Keep the original transaction currency visible in the detail list.
- Expose enough metadata to explain that the ranking is converted when the account currency differs from the base currency.
- Resolve category color through the user-owned category query; use a stable neutral fallback when a historical category no longer has color metadata.

If the product later offers per-currency ranking, currency must become an explicit user-selected scope; it must never be inferred from the first summary or silently mixed.

## Transaction list design

The default history remains a grouped feed, not a spreadsheet table. Group by date with a light header containing the date, count, income total, and expense total.

Each row must expose the following without hover:

```text
Primary:   counterparty or note; fallback to category/transfer label
Metadata:  category · account · status
Amount:    signed amount + source currency
Context:   date group; exact date when outside the group or needed
```

Example:

```text
Sushi Bar                              -¥2,400
Ăn uống · Cash · Posted
```

For transfers:

```text
Cash → Bank                            ¥50,000
Transfer · Internal movement · Posted
```

Rows retain keyboard access, focus state, and delete action semantics. Delete remains secondary and requires confirmation. On mobile, no essential action may depend on hover.

Clicking a row opens the shared read-only review surface. The surface provides explicit “Edit” and “Delete” actions. The existing edit form remains the mutation boundary.

Uncategorized and pending records should be visually recognizable but not visually dominant. Imported/source metadata is supporting information, not a replacement for the user-facing category and account.

## Review surface hierarchy

The shared pattern contains two distinct levels and must not use one component name for both:

- `TransactionScopedReviewSurface`: a date/category-scoped summary and collection feed. Desktop presentation is a right-side panel; mobile presentation is the fullscreen review dialog.
- `TransactionDetailView`: a read-only view of one transaction with all fields and explicit Edit/Delete actions.

On mobile, selecting a row inside `TransactionScopedReviewSurface` swaps the current dialog content to `TransactionDetailView`. The detail view has a “Back to [date/category]” control that returns to the collection without opening a nested dialog. Selecting Edit swaps the content to the existing transaction form in the same surface; the edit form remains the mutation boundary. Desktop may show the detail view as a nested panel region only when focus order and back navigation remain clear.

## Money display policy

### Canonical formatter boundary

Keep money formatting behind one presentation module, but split responsibilities by intent:

- `formatMoney`: full amount with currency.
- `formatCompactMoney`: calendar/chart compact amount.
- `formatSignedMoney`: income/expense/transfer sign policy.
- `MoneyText`: shared UI rendering component.
- `MoneyInput`: currency-aware input and validation behavior.

The formatter API should accept explicit value, currency, locale, sign policy, precision policy, and display mode. It must be pure and deterministic when all options are supplied. Browser-only preference storage must not be required to render a correct server or test result.

### Fraction digits

The default precision is the currency's standard precision from `Intl.NumberFormat`/ISO currency metadata. The legacy global two-decimal default must be removed. If an explicit user precision override is retained for budget input compatibility, it must be opt-in; `currency-default` remains the display default.

- VND: zero fraction digits.
- JPY: zero fraction digits.
- USD/EUR and similar currencies: normally two fraction digits.

Do not force `minimumFractionDigits=2` for all currencies. An optional explicit override may exist for a specialized report, but it must never be the default transaction display policy.

### Currency rendering

- Transaction rows display the source currency, preferably with a symbol plus code when the symbol is ambiguous.
- Aggregated cross-currency values display the base currency and an explanatory label where conversion occurred.
- No screen may hardcode `đ`, `¥`, or another currency suffix when the transaction currency is available from data.
- Numeric values use tabular numerals and right alignment in summary/value positions.
- Input fields follow the selected account currency and reject unsupported fractional input for zero-decimal currencies unless the domain explicitly permits it.
- The existing transaction form layout remains in place, but its amount input uses currency-aware `step` and validation: zero-decimal currencies use `step=1` and reject fractional values.
- Compact amounts use locale-aware currency formatting with a deterministic fallback; English-only `K/M/B` suffixes are not the default for localized screens.
- Existing chart/calendar call sites using `formatCompactAmount` must migrate to `formatCompactMoney(value, { currency, locale })`; no legacy compact formatter may remain on localized money surfaces after Phase 1.

### Aggregation safety

Every aggregate must declare its currency scope:

- Single-currency aggregate: raw amount plus that currency.
- Base-currency aggregate: converted amount plus base currency and conversion context.
- Mixed-currency list: no total unless converted or grouped by currency.

This rule applies to Dashboard ranking, Calendar totals, Transactions summaries, budgets, and charts.

## Shared component and ownership boundaries

The design should preserve the feature-first structure:

- `features/calendar`: selected date, Calendar filters, calendar reporting queries, and Calendar composition.
- `features/transactions`: canonical transaction query state, transaction review surface, list rendering, and transaction mutation entry points.
- `features/analytics`: Dashboard month context and category drill-down invocation; it must not duplicate transaction filtering logic.
- `lib/money-format.ts` or a focused `lib/money/` module: pure money rules only; no feature-specific state.
- `components/ui`: generic row, drawer/dialog, skeleton, button, and accessibility primitives only.

The shared review surface receives typed data and callbacks. It must not import Calendar or Dashboard feature modules, and generic UI modules must not import feature modules.

When `type=transfer`, the category filter is cleared, disabled, and omitted from the URL/query. Calendar and Dashboard drill-down builders must never send both `categoryId` and `type=transfer`.

## State, loading, error, and accessibility requirements

- Preserve the current selected date/month/filter state when opening and closing a review surface.
- Show a local skeleton while a day/category result loads; do not replace the whole page with a spinner.
- Keep section-specific errors close to the affected surface and provide retry when possible.
- Distinguish no data from no matching results.
- Dialog/drawer focus moves to the heading, Escape closes it, and focus returns to the triggering control.
- Rows are keyboard reachable and expose an accessible name containing the primary label and amount.
- Color is supplementary; income/expense/transfer must also use icon, sign, or text.
- The mobile surface must not require horizontal scrolling for essential transaction information.

## Delivery phases

### Phase 1: money and query foundations

- Finalize currency-default precision and remove hardcoded currency suffixes.
- Extend the backend transaction query contract with `query` search matching note and counterparty name, then map it through the BFF and frontend query model.
- Define canonical URL-first transaction filter state and server-side search semantics.
- Add `categoryRankingInBase` to the reporting response and compute it on the backend using `FxConversionService`.

### Phase 2: shared review surface

- Implement read-only transaction review behavior and responsive drawer/dialog presentation.
- Reuse the surface from Transactions first.

### Phase 3: Calendar and Dashboard integration

- Connect selected Calendar day to the review surface.
- Connect Dashboard category ranking to the month/category/expense filter.
- Preserve return context for both flows.

### Phase 4: list and filter refinement

- Add Category and Account advanced filters.
- Improve row metadata, status visibility, empty states, and result summaries.
- Add deep-link and navigation-state regression coverage.

## Acceptance criteria

### Calendar

- Selecting a date reveals the date's transactions in one interaction.
- Desktop selection keeps the right-side panel open and updates it in place.
- Mobile selection opens a fullscreen review surface with independent scrolling.
- “View all transactions” carries the selected date filter.
- Existing keyboard selection, add, edit, delete, and drag/drop behavior remains intact.

### Transactions

- Advanced filters include Category and Account.
- Active filters are visible and removable without reopening the dialog.
- Search/filter results represent the full server-side result set.
- The result summary reflects the active scope.
- Each row exposes category, account, amount, currency, and relevant status without hover.
- Clicking a row opens read-only review; editing is explicit.

### Dashboard

- Clicking a top category opens only that month's expense transactions for that category.
- The drill-down shows total, count, share, and budget context when available.
- “Open full Transactions” preserves the same filter.
- Category ranking never adds raw amounts from different currencies.

### Money

- VND and JPY show no `.00` by default.
- USD/EUR-like currencies retain their normal decimal precision.
- No transaction screen hardcodes a currency suffix.
- Mixed-currency aggregates are either converted to base currency with a label or kept separated.

### Quality

- Existing Calendar, Dashboard, and Transactions regression tests remain valid or are updated to the approved contract.
- Add tests for zero-decimal currencies, currency-specific formatting, server-side filter mapping, category drill-down query parameters, and review-surface keyboard behavior.
- Update Dashboard ranking fixtures to assert `categoryRankingInBase` rather than raw cross-currency summation.
- Add tests for URL-over-sessionStorage precedence, transfer/category filter clearing, query-to-backend mapping, and collection-to-detail back navigation without nested dialogs.
- Update day-detail interaction tests so selecting a row opens read-only review; Edit is a separate explicit action.
- Add backend tests for `query` matching, base-currency category aggregation, UUID category identifiers, and neutral category-color fallback.
- Respect the frontend data-table policy and notification policy.

## Verification plan

Before implementation is considered complete, run the focused frontend tests for Calendar, Dashboard, Transactions, and money formatting, then run:

```text
cd frontend
npm run lint
npm test
npm run build
```

When Phase 1 changes backend query or reporting contracts, also run:

```text
cd backend
./gradlew spotlessCheck test
```

The implementation review must also verify that unrelated user changes, including the existing untracked CSV file, are not included in the change.

## Fixed implementation defaults

- Mobile uses a fullscreen review dialog in the first release.
- Category and Account are single-select in the first release; future multi-select support may extend the query model without changing the review pattern.
- Dashboard ranking consumes an explicit `categoryRankingInBase` response field computed by the backend; it must not perform raw cross-currency arithmetic in the frontend.
- The backend transport name for free-text search is `query`; the UI may label it Search.
- URL filter state takes precedence over persisted navigation state.
- Transfer filters never carry a category constraint.

The product behavior is fixed by this spec: review-first interaction, canonical filtered transactions, currency-safe aggregation, and currency-default precision.
