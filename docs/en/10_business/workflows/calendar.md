# Calendar Workflow

## Purpose
- Describe the calendar-first transaction review workflow from a user perspective.

## Scope
- Focuses on user behavior, navigation, and visible rules.
- Technical endpoints are linked from technical docs.

## Workflow Goal
- Enable fast daily review and entry around a calendar mental model.

## Entry Point
- Route concept: `Ledger > Calendar`

## User Rules
- Transaction date is treated as a local date.
- Add action should prefill the selected day or today.
- Month density matters more than per-cell detail.
- Selected-day detail view should show totals and transactions for that day.

## Phase-Oriented UX

### Phase 1
- Month view
- Selected-day side panel
- Account/type filters
- Clear filters
- Discoverability for add action

### Phase 2
- Week and day views
- Keyboard navigation
- Advanced filtering
- Drag and drop date move with undo

## Related Documents
- [navigation-and-core-ux.md](navigation-and-core-ux.md)
- [ledger-and-transactions-design.md](../../20_technical/backend/ledger-and-transactions-design.md)
