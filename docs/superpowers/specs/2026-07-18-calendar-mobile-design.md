# Phase 4 Calendar Mobile Design

## Goal

Make Calendar Month view readable and operable at a 390px viewport without horizontal overflow or dense day-cell copy, while preserving the full desktop calendar, mobile day-detail bottom sheet, and existing add, select, keyboard, edit, delete, and drag-and-drop behavior.

## Scope

- Redesign only the mobile presentation of Calendar Month day cells and the minimum surrounding responsive layout needed to prevent overflow.
- Add exact income and expense transaction counts to the existing calendar-month response.
- Keep Week view, Day view, day-detail content, filters, persistence, and transaction mutations behaviorally unchanged.
- Do not add database migrations, domain entities, new endpoints, extra month-view requests, or client state-management dependencies.
- Do not create mock screens.

## Data Contract

The current `GET /reports/calendar-month` response exposes `transactionCount` and `transferCount`, but it cannot split a mixed day into income and expense counts. Extend each day aggregate additively with:

```text
incomeCount: long
expenseCount: long
```

`CalendarMonthQueryHandler` calculates both counts in the same pass that already calculates `incomeTotal`, `expenseTotal`, and `transferCount`. The application result and API DTO carry the values through to the frontend. Existing fields and endpoint/filter semantics remain unchanged, and no additional request is introduced.

Counts reflect the active account, type, and category filters because they are calculated from the already-filtered transaction rows.

## Responsive Day Cell

`CalendarDayCell` remains the single interaction boundary. It renders two responsive presentations from the same aggregate:

- Mobile, below `md`: compact finance summary.
- `md` and above: the existing desktop presentation unchanged.

The outer interactive cell continues to own selection, keyboard activation, double-click add, drag-over, drop, selection styling, today styling, and current-month opacity. Responsive content inside the cell does not add a second interactive target.

### Mobile content rules

Every cell always displays the day number. Today keeps the existing distinctive day-number treatment.

Activity rows follow these rules:

- Expense only: `↓{expenseCount} {compact expenseTotal}`.
- Income only: `↑{incomeCount}` without an amount.
- Mixed income and expense: one expense row and one income row; both rows include their compact total.
- Transfer count greater than zero: show `↔{transferCount}` as a separate activity token/row.
- No income, expense, or transfer activity: display only the day number.

Mobile hides the desktop net amount, category dots, localized transaction noun, and per-cell add button. Tapping the cell still selects the date and opens the complete day-detail bottom sheet. Add remains available from the calendar header and from the day-detail sheet.

The mobile cell has a minimum 44px interactive footprint and uses fixed-width-safe, non-wrapping activity rows. Text truncates instead of expanding the seven-column grid.

### Desktop preservation

At `md` and above, retain the current minimum height, net amount, transaction count with label, category dots, hover add button, highlight backgrounds, and drag/drop affordances. Existing desktop markup and callbacks are not remapped into a new domain abstraction.

## Compact Amount Formatting

Add a focused calendar presentation formatter that accepts a numeric total, locale, and optional ISO currency code. It uses a deterministic lowercase suffix with at most one fractional digit, removes a trailing `.0`, and uses the locale only for the currency symbol and decimal separator:

```text
980 -> ¥980
4800 -> ¥4.8k
120000 -> ¥120k
1500000 -> ¥1.5m
```

Values below 1,000 are not abbreviated. Values from 1,000 through 999,999 use `k`; values at or above 1,000,000 use `m`. The formatter must return a stable no-symbol fallback when the currency is absent or `Intl` cannot resolve it.

Currency selection stays in the Calendar feature:

1. Use the selected account's currency when an account filter is active.
2. Otherwise use the currency when every loaded account shares the same currency.
3. Otherwise omit the currency symbol to avoid assigning a false unit to mixed-currency totals.

The shared day-cell component receives the already-selected currency/locale presentation inputs and does not own account or base-currency business decisions.

## Surrounding Mobile Layout

The Month grid remains seven columns and must fit its available width at 390px. Mobile weekday headings use centered, compact labels and safe horizontal padding. The calendar card and grid use `min-w-0`, and day-cell content uses `overflow-hidden` so no child forces horizontal scrolling.

Header controls may wrap into multiple rows, but interactive controls retain at least a 40px control height. The existing application bottom navigation safe-area spacing remains the shell's responsibility.

## Accessibility and Interaction

- Each day remains keyboard focusable with `role="button"`, `aria-pressed`, Enter, and Space behavior.
- The visible mobile summary is decorative supporting content; the day cell receives an accessible label describing date and counts/totals without relying on arrow symbols alone.
- Today and selected-day states remain distinguishable without depending only on activity colors.
- The bottom sheet continues to use Headless UI `Dialog`, supports dismissal, and renders the complete `DayDetailPanel`.
- Desktop drag payload, drop handling, add dialog, edit/delete dialogs, and notification behavior remain unchanged.

## Testing Strategy

### Backend

- Query-handler tests cover expense-only, income-only, mixed, transfer, and filtered rows and assert exact `incomeCount`/`expenseCount` values.
- Controller/contract serialization tests verify the two additive fields are present in `calendar-month` day aggregates.

### Frontend

- Formatter tests cover values below 1,000, thousands with one decimal, six-digit values, locale/currency output, and the mixed-currency no-symbol path.
- `CalendarDayCell` tests cover empty, expense-only, income-only, mixed, and transfer activity.
- Tests assert mobile content omits net, category dots, transaction noun, and add button while desktop content remains available through responsive markup.
- Interaction tests assert click, keyboard activation, double-click add, and drag/drop callback forwarding remain attached to the outer cell.
- Calendar-page tests assert selecting a day still opens the mobile day-detail dialog.
- A 390px responsive contract test ensures the grid/day-cell class contract contains no forced minimum width or horizontal-scroll dependency.

## Verification

Run:

```bash
cd backend && ./gradlew test
cd frontend && npm run lint
cd frontend && npm test
cd frontend && npm run build
```

Also run `git diff --check` and inspect the Calendar Month view at 390px when an authenticated local runtime is available. If the runtime is unavailable, record that limitation in the pull request rather than fabricating screenshots.

## Commit Boundaries

1. Calendar mobile design and implementation plan.
2. Additive calendar-month income/expense count contract with backend tests.
3. Compact formatter and responsive day-cell presentation with frontend tests.
4. Calendar page integration and mobile bottom-sheet regression coverage.

## Acceptance Criteria

- Calendar Month view fits and remains readable at 390px without horizontal overflow.
- Mobile day cells implement the approved expense, income, mixed, transfer-only, empty, and today rules.
- Mobile day cells hide net, category dots, the transaction noun, and the per-cell add button.
- Tap still opens the full day-detail bottom sheet.
- Desktop Month layout and add/select/keyboard/drag/drop behavior remain intact.
- Calendar-month returns exact income and expense counts without additional requests or database changes.
- Backend tests, frontend typecheck, full frontend tests, production build, and diff checks pass.
