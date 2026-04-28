# Frontend Data Table Design Policy

## Purpose
- Define when and how the frontend should use data tables.
- Keep table-heavy workflows usable without pushing consumer finance screens into generic admin UI.
- Provide a checklist for transactions, import review, OCR review, budgets, accounts, and operational tools.

## Status
- This document is the **source of truth** for data table behavior and table-level UX.
- Use together with [frontend-ui-ux-language-policy.md](./frontend-ui-ux-language-policy.md) and [frontend-notification-policy.md](./frontend-notification-policy.md).

## Reference
- Adapted for Kakeibo from Dmitry Sergushkin, "Best Practices for Usable and Efficient Data table in Applications", UX Planet, January 12, 2025:
  - https://medium.com/ux-planet/best-practices-for-usable-and-efficient-data-table-in-applications-4a1d1fb29550

## Normative Terms
- `MUST`: required default behavior
- `SHOULD`: preferred default unless there is a strong reason not to
- `MUST NOT`: disallowed by default

## When To Use A Table
- Use a data table when users need structured comparison, scanning across columns, sorting, filtering, export, or bulk actions.
- Do not use a table just because data is list-shaped.
- Consumer finance screens such as `transactions` and `activity history` `SHOULD` default to feed/list rhythm unless column comparison or bulk operation is the primary task.
- Operational screens such as import review, OCR review, reconciliation, or debug tooling may use denser tables.

## Core Rules

### 1. Search And Filters Must Be Fast And Visible
- Tables with more than one screen of data `SHOULD` provide quick search.
- Search `SHOULD` support task-relevant fields such as note, category, account, recipient, amount, and date.
- Active filters `MUST` be visible near the table and removable without opening a modal.
- Already-applied filters `SHOULD NOT` appear as available choices in the same selector unless the UI clearly supports editing them.
- Filter changes `SHOULD` update the result immediately or show a clear loading state.

### 2. Preserve Context While Scrolling
- Large tables `SHOULD` keep column headers visible while scrolling vertically.
- Tables with horizontal overflow `SHOULD` keep the key identity column visible, such as transaction date, file row, account, or import candidate.
- Frozen headers or columns `MUST` have a subtle visual separator so users can distinguish fixed and scrollable regions.

### 3. Column Layout Must Support Scanning
- Text columns `SHOULD` be left-aligned.
- Money, quantities, percentages, and other comparable numbers `SHOULD` be right-aligned and use tabular numeric styling when available.
- Dates and times `SHOULD` use consistent alignment and fixed formats within the same table.
- Header labels `MUST` be visually distinct from cells through weight, height, background, or border.
- Column padding `SHOULD` be consistent; avoid cramped numeric columns and oversized text columns.
- Important values `MUST NOT` be hidden behind hover-only controls.

### 4. Column Width And Visibility Need Rules
- If a table can contain long text, it `SHOULD` define truncation, wrapping, or resize behavior explicitly.
- Resizable columns are preferred for operational tables with variable-width content.
- Column customization is appropriate only when the table has many optional columns or distinct workflows.
- Saved table views `SHOULD` remember visible columns, sort, filters, and page size when the workflow is repetitive.

### 5. Sorting Must Be Predictable
- Sortable columns `MUST` show current direction and be keyboard-accessible.
- Default sort `SHOULD` match user expectation:
  - transaction history: newest first
  - import review: file order or highest confidence first, depending on task
  - budgets: risk or spent percentage first when the screen is about monitoring
- Do not reset sort and filters after small inline updates unless the data meaningfully moves.

### 6. Bulk Actions Must Be Safe
- Bulk actions `MUST` appear only after selection or in a clearly secondary toolbar.
- Bulk destructive actions `MUST` require confirmation and describe the number of affected rows.
- Long-running bulk actions `SHOULD` show progress.
- Reversible bulk actions `SHOULD` offer undo through the notification policy.
- Selection state `MUST` remain understandable across pagination, filtering, and sorting.

### 7. Inline Editing Must Be Limited And Recoverable
- Inline editing is allowed for quick, low-risk corrections such as category, note, status, or import mapping.
- High-risk edits such as amount, account transfer structure, or confirmed transaction identity `SHOULD` use a focused form or confirmation flow.
- Inline edits `MUST` provide validation close to the edited cell or row.
- Each inline edit `SHOULD` have clear save/cancel behavior or commit-on-blur behavior with reliable undo.
- Status changes in tables `SHOULD` provide immediate visual feedback and use semantic color/icons.

### 8. Export Must Respect The Current View
- Tables that support operational review or reporting `SHOULD` support export when users reasonably need offline review or sharing.
- Export `MUST` make clear whether it includes selected rows, filtered rows, current page, or all results.
- Export `SHOULD` preserve active filters and visible columns by default.
- Large exports `SHOULD` show progress or an async completion notification.

### 9. Loading, Empty, And Error States Must Match Table Shape
- Table loading `SHOULD` use skeleton rows that match the final column structure.
- Avoid full-page spinners when only the table body is loading.
- Empty state copy `SHOULD` explain whether there is no data or filters hide all data.
- Section-local errors `SHOULD` stay attached to the table region and offer retry when possible.

### 10. Pagination And Infinite Loading Must Fit The Task
- Use pagination when users need control, totals, stable selection, or export across known result sets.
- Use "load more" or infinite loading only for browse-style feeds where exact position and total count matter less.
- Pagination controls `MUST` expose current range, total count when known, and rows per page when useful.
- In consumer screens, avoid admin copy such as `page size`; use task language that matches the screen.

### 11. Complex Rows Need Hierarchy, Not More Columns
- If each record needs primary and secondary information, use two-line rows or expandable detail rows instead of adding many low-value columns.
- Primary row content `MUST` remain scannable without opening details.
- Expandable row content `SHOULD` avoid nested cards unless it represents a distinct sub-record.

### 12. Accessibility And Mobile Behavior Are Required
- Table controls `MUST` be reachable by keyboard.
- Sort state, selection state, and row actions `MUST` be announced through labels or accessible text.
- On narrow screens, tables `SHOULD` transform into a list/card-row layout when horizontal comparison is not essential.
- If horizontal scrolling is required on mobile, provide clear affordance and keep the key column visible where practical.

## Kakeibo Defaults
- `transactions`: feed/list first; table only for advanced review, import, reconciliation, or export-focused views.
- `budgets`: table or compact rows are acceptable when comparing category, budget, spent, remaining, and status.
- `accounts`: use rows/cards for everyday management; table only if multi-currency comparison becomes the primary task.
- `receipt OCR` and `import PDF/CSV`: operational tables are appropriate; prioritize inline category/status correction, confidence, validation, and bulk confirm.
- `reports`: tables should support export, clear numeric alignment, and current-filter preservation.

## Anti-Patterns
- Turning every history screen into a dense spreadsheet.
- Search/filter bars that visually dominate the actual table.
- Money values left-aligned in mixed-width columns.
- Hidden row actions that cannot be used on touch devices.
- Bulk delete always visible as a primary action.
- Empty table states that look like system errors.
- Exports that silently ignore filters or include more rows than the user expects.
- Inline edits that save silently without validation, feedback, or recovery.

## Review Checklist
- Is a table the right pattern, or should this be a feed/list?
- Are search and active filters fast, visible, and removable?
- Are headers and key columns visible when the table scrolls?
- Are text, money, dates, and statuses aligned for scanning?
- Does selection remain clear across sort, filter, and pagination?
- Are destructive bulk actions confirmed and recoverable?
- Are inline edits scoped to low-risk fields with validation?
- Does export match selected/filtered/visible data expectations?
- Do loading, empty, and error states preserve table structure?
- Does mobile behavior remain usable without hover-only actions?
