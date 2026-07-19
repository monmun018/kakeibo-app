# Calendar Cell Desktop and Mobile Parity Design

## Goal

Apply the compact Calendar Month cell presentation already used on mobile to desktop so both breakpoints communicate income, expense, and transfer activity consistently.

## Scope

- Change only the Calendar Month day-cell presentation.
- Keep the existing month data contract, compact amount formatter, selection state, today state, keyboard behavior, double-click add, drag/drop, and day-detail behavior.
- Keep the per-cell add button desktop-only.
- Do not change Week view, Day view, filters, API endpoints, persistence, translations, or transaction mutations.

## Component Design

`CalendarDayCell` remains the single interactive boundary. Its outer element continues to own all pointer, keyboard, selection, and drag/drop behavior.

Replace the separate mobile and desktop content trees with one responsive content tree. Extract `CalendarCellActivitySummary` as a focused presentation primitive. The primitive receives the day aggregate, locale, and optional currency and renders the established activity rules:

- Expense only: `↓{expenseCount} {compact expenseTotal}`.
- Income only: `↑{incomeCount}` without an amount.
- Mixed income and expense: expense and income rows, each with its compact total.
- Transfers: `↔{transferCount}` on a separate row.
- Empty date: no activity rows.

Responsive Tailwind classes scale padding, day-number size, activity typography, and row spacing at `md`. The data and conditional rendering remain identical at every breakpoint. The desktop-only add button stays beside the day number and stops propagation before invoking `onAdd`.

The previous desktop-only net amount, localized transaction count, and category dots are removed because they conflict with the requested parity. Their aggregate fields remain intact for callers and other Calendar views.

## Accessibility and Interaction

- The outer cell keeps `role="button"`, `tabIndex`, `aria-pressed`, and its localized `aria-label`.
- Activity arrows are supporting visual content; the accessible label remains the complete verbal description.
- The add control remains a real button visible only at `md` and above.
- Selection, today, current-month opacity, double-click, keyboard, drag-over, drag-leave, and drop behavior remain unchanged.

## Testing

- Update `calendar-day-cell.test.tsx` first so it fails against the split mobile/desktop implementation.
- Assert one shared presentation contains the compact expense, income, and transfer rules.
- Assert legacy desktop net, transaction noun, and category dots are absent.
- Assert the desktop add button and every outer-cell interaction remain available.
- Run the focused Calendar cell test, full frontend tests, TypeScript lint, production build, and `git diff --check`.

## Acceptance Criteria

- Mobile and desktop Month cells render the same finance-summary rules.
- Responsive differences are limited to size, spacing, and the desktop-only add button.
- A reusable `CalendarCellActivitySummary` primitive owns activity-row rendering.
- No Calendar data fetch, API, or non-Month behavior changes.
- Existing interactions remain covered by regression tests.

