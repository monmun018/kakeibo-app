# Navigation UX Spec v1 (PC-first, Scalable IA)

## 1. Objective
- Improve day-to-day navigation speed for core workflows.
- Use desktop space effectively (especially left side).
- Keep architecture scalable as features grow.

## 2. Information Architecture (Target)
```text
Overview
  Dashboard

Ledger
  Transactions
  Accounts
  Categories
  Budgets

Tools
  Import PDF
  Automation (future)

System
  Settings
  Profile
```

### IA rules
- `Ledger` is the primary workflow area.
- `Profile` belongs to `System`, not core workflow.
- New feature pages must be assigned to one group before implementation.

## 3. Navigation Model

### 3.1 Primary navigation
- Desktop: fixed left sidebar (grouped sections above).
- Mobile/tablet: collapsible drawer using the same IA.

### 3.2 Secondary navigation
- Inside complex modules (example: Transactions):
  - `List`
  - `Import`
  - `History`

### 3.3 Breadcrumb
- Required for deep paths.
- Example:
  - `Transactions / Import / History / File Detail`

### 3.4 Tabs
- Use tabs for peer views inside a page context (overview/detail/log-like splits).
- Do not use tabs to replace main sidebar sections.

## 4. Navigation State Memory

Implement a frontend `navigationState` service.

### Responsibilities
- Remember last visited subpage per module.
- Restore scroll position per route.
- Persist filter/query state (especially Transactions).
- Persist sidebar open/collapsed state.

### Suggested key model
- `nav:lastRoute:{module}`
- `nav:scroll:{pathname}`
- `nav:filters:{pathname}`
- `nav:sidebar`

### Data policy
- Store locally (browser storage).
- Reset only on explicit user action (not on regular page switches).
- Support versioned keys to avoid stale schema issues.

## 5. Deep Navigation Support

### Required route pattern (example)
- `/transactions`
- `/transactions/import`
- `/transactions/import/history`
- `/transactions/import/history/[fileId]`

### UX requirements
- Back-navigation must restore previous scroll/filter context.
- Breadcrumb must be route-driven (single source of truth).
- Deep links must open correct section/subsection without manual re-navigation.

## 6. Primary Action Placement

Primary action: `New Transaction`.

### Placement decision
- Desktop: place in page header top-right of content area (closest to working surface).
- Sidebar may include optional quick-action, but header CTA is primary.
- Mobile: sticky FAB or header action button.

### Rationale
- Reduces pointer travel compared with sidebar-only placement.
- Keeps action near transaction table/filter context.

## 7. Layout Guidance (Desktop)
- Sidebar width: `240-280px`.
- Main content fills remaining width.
- Sidebar supports collapsed icon-only mode.
- Active section and subgroup state must stay visible.

## 8. Implementation Phases

### Phase 1
- Add grouped sidebar IA.
- Move `Profile` to `System`.
- Keep existing pages/routes.

### Phase 2
- Add `navigationState` service with scroll/filter/sidebar persistence.
- Add breadcrumb + secondary nav in Transactions.

### Phase 3
- Add deep navigation for import history/detail.
- Add `Automation` placeholder under `Tools`.

## 9. Acceptance Criteria
- User can switch among all Ledger pages in <= 2 clicks.
- Returning to Transactions restores prior filters and scroll.
- Deep link to file detail opens correct breadcrumb trail.
- `Profile` is no longer shown as a primary workflow item.
- `New Transaction` is visible in content header on desktop.
