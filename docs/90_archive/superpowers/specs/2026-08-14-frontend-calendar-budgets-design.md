# Frontend Calendar and Budgets Feature Ownership Design

**Issue:** #40
**Parent:** #34
**Base:** `refactor/frontend-feature-boundaries` at `6558e335`

## Goal

Move Calendar and Budgets out of App Router page ownership while preserving the current UX, request contracts, notification behavior, and local state interactions.

## Boundaries

### Calendar

Create `features/calendar` with a public screen entrypoint, feature-owned reporting API contracts, and calendar-specific presentation components. The feature owns:

- month/day reporting reads from `/reports/calendar-month` and `/reports/calendar-day`;
- calendar DTO/model types and date/filter query mapping;
- calendar screen state, drag-to-move behavior, edit/delete/create orchestration, and calendar presentation components.

Calendar transaction mutations reuse the public `features/transactions` API. Calendar must not duplicate BFF transport or transaction DTO mapping.

Reference data uses the existing public `features/accounts` and `features/categories` entrypoints.

### Budgets

Create `features/budgets` with a public screen entrypoint, API module, and feature model. The feature owns:

- `GET /budgets?month=YYYY-MM-01`;
- `POST /budgets` with `{ categoryId, month, amount }`;
- budget response types and category-to-budget view mapping;
- month selection, draft amounts, optimistic row save state, timers, and budget presentation.

Budget category options use the public `features/categories` API. Generic visual primitives such as `BudgetProgress` remain under `components/ui`.

## Route contract

The corresponding routes become render-only wrappers:

```tsx
import { CalendarScreen } from "../../../features/calendar";

export default function CalendarPage() {
  return <CalendarScreen />;
}
```

```tsx
import { BudgetsScreen } from "../../../features/budgets";

export default function BudgetsPage() {
  return <BudgetsScreen />;
}
```

No route page may import `localizedBffFetch`, `bffRequest`, define a local `request<T>()`, parse response alternatives, or own feature DTOs.

## API and error policy

Feature API modules are the only new BFF callers. They use the existing `bffRequest` contract and return canonical response shapes. Screens convert caught errors through `extractErrorMessage(error, t)` and keep section-specific translations. No backend endpoint or response contract changes are part of #40.

## State and UX constraints

- Keep Calendar navigation state, keyboard shortcuts, local hint persistence, responsive day panel behavior, filters, drag/drop, edit/delete/create flows, and exact request bodies unchanged.
- Keep Budgets month selection, money fraction mode, draft sanitization, optimistic updates, quick adjustments, success timers, rollback, and exact request body unchanged.
- Keep `NotificationProvider` for transient success messages.
- Do not introduce global state, a generic calendar/budget abstraction, or a new dependency.
- Move existing business-specific calendar components into `features/calendar/components`; leave generic UI primitives shared.

## Verification

Add boundary/source tests for public feature imports, thin routes, API-only BFF ownership, and removal of the two legacy transport consumers from the allowlist (`10` to `8`). Preserve existing rendered calendar and budget request regression coverage, then run Node 24 `npm run lint`, `npm test`, and `npm run build`.
