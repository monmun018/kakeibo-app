# Calendar UX Spec (Phase 1 + Phase 2)

## Goal
Provide a calendar-first workflow for frequent expense entry, with low cognitive load and fast daily review.

## Information Architecture
- Sidebar: `Ledger > Calendar`
- Route: `/calendar`

## UX Rules
- `txnDate` is treated as local date (`YYYY-MM-DD`) end-to-end.
- Primary action (`+ Add`) prefills:
  - selected day if any
  - otherwise today
- Month cell density first:
  - default show expense total only
  - show richer breakdown on selected day panel

## Phase 1 (Ship Fast, Low Risk)
1. Month view calendar grid.
2. Selected-day side panel:
   - day totals (income/expense/transfer count)
   - transaction list for that day
   - `Add`, `Edit`, `Delete`
3. Filters:
   - account, type
   - visible filter chips + `Clear filters`
4. Discoverability:
   - hover day-cell micro `+` button
   - double-click day-cell to add
   - one-time hint text for double-click
5. Navigation state memory:
   - selected day
   - active month
   - active filters

## Phase 2 (Enhancements)
1. Week and Day view modes.
2. Keyboard navigation:
   - `ArrowLeft/ArrowRight` previous/next day
   - `N` add transaction on selected day
   - `J/K` jump week
3. Advanced category filter (collapsed by default).
4. Drag-and-drop date move with undo toast.

## API Contract
- `GET /reports/calendar-month?month=YYYY-MM&accountId=&type=`
  - returns per-day aggregates for the month.
- `GET /reports/calendar-day?date=YYYY-MM-DD&accountId=&type=`
  - returns transaction list and totals for one day.

## Delivery Order
1. Backend API endpoints for month/day calendar data.
2. Frontend `/calendar` Phase 1.
3. Frontend Phase 2 additions (week/day mode + keyboard).
