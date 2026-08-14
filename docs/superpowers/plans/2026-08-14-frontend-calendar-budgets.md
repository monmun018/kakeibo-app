# Frontend Calendar and Budgets Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move Calendar and Budgets into feature ownership with thin App Router routes and feature API boundaries while preserving all existing behavior.

**Architecture:** `features/calendar` owns calendar reporting reads, calendar models, screen state, and calendar-specific components; transaction writes reuse the existing public transactions API. `features/budgets` owns budget reads/writes, models, screen state, and budget orchestration; both routes render public screen entrypoints only.

**Tech Stack:** Next.js App Router, React, TypeScript, Vitest, Testing Library, shared `bffRequest`, `extractErrorMessage`, Tailwind CSS.

## Global Constraints

- Base branch is `refactor/frontend-feature-boundaries` at `6558e335`.
- Child branch is `refactor/frontend-calendar-budgets`, targeting the parent branch only.
- Use Node 24.x; do not change `package.json`, lockfiles, backend code, translations, navigation, runtime manifests, or API endpoints.
- UI must preserve current notification conventions and consumer-finance presentation policy.
- New BFF calls belong only to `features/calendar/api.ts` and `features/budgets/api.ts`.
- Do not add global state or generic abstractions.
- The parent branch must remain the integration branch; do not target `master`.

---

### Task 1: Establish failing feature-boundary tests

**Files:**
- Modify: `frontend/src/__tests__/core-pages-bff-source.test.ts`
- Modify: `frontend/src/__tests__/frontend-source-boundaries.test.ts`
- Modify: `frontend/src/__tests__/shared-ui-adoption.test.ts`
- Create or modify: `frontend/src/__tests__/calendar-budgets-feature-boundaries.test.ts`
- Preserve: `frontend/src/__tests__/calendar-mobile-page.test.tsx`

**Interfaces:**
- The tests must require `CalendarPage` and `BudgetsPage` to render `CalendarScreen` and `BudgetsScreen` from public feature entrypoints.
- The tests must require the two screen files to contain no direct BFF transport or response fallback logic.
- The legacy transport inventory must shrink from exactly 10 entries to exactly 8 by removing the Calendar and Budgets route paths.

- [ ] **Step 1: Add red assertions**

Assert the route wrappers, public imports, feature-owned calendar components, canonical API module ownership, and allowlist size. Keep exact browser request assertions in the existing calendar/budget regression tests.

- [ ] **Step 2: Run the focused tests and verify they fail for the missing feature boundaries**

Run from `frontend`:

```bash
npm test -- src/__tests__/core-pages-bff-source.test.ts src/__tests__/calendar-budgets-feature-boundaries.test.ts src/__tests__/frontend-source-boundaries.test.ts src/__tests__/shared-ui-adoption.test.ts
```

Expected: failures identify the current page-owned transport and missing public feature screens.

---

### Task 2: Move Calendar into feature ownership

**Files:**
- Create: `frontend/src/features/calendar/index.ts`
- Create: `frontend/src/features/calendar/api.ts`
- Create: `frontend/src/features/calendar/model.ts`
- Create: `frontend/src/features/calendar/CalendarScreen.tsx`
- Move: `frontend/src/components/calendar/CalendarDayCell.tsx` to `frontend/src/features/calendar/components/CalendarDayCell.tsx`
- Move: `frontend/src/components/calendar/CalendarWeekRow.tsx` to `frontend/src/features/calendar/components/CalendarWeekRow.tsx`
- Move: `frontend/src/components/calendar/DayDetailPanel.tsx` to `frontend/src/features/calendar/components/DayDetailPanel.tsx`
- Move: `frontend/src/components/calendar/CalendarCellActivitySummary.tsx` to `frontend/src/features/calendar/components/CalendarCellActivitySummary.tsx`
- Modify: `frontend/src/app/(protected)/calendar/page.tsx`
- Modify: `frontend/src/__tests__/calendar-mobile-page.test.tsx`
- Modify: `frontend/src/__tests__/calendar-day-cell.test.tsx`
- Modify: `frontend/src/__tests__/day-detail-panel.test.tsx`

**Interfaces:**
- `listCalendarMonth(params: CalendarMonthQuery): Promise<CalendarMonthResponse>` calls `GET /reports/calendar-month?...`.
- `listCalendarDay(params: CalendarDayQuery): Promise<CalendarDayResponse>` calls `GET /reports/calendar-day?...`.
- `CalendarScreen` consumes `listCalendarMonth`, `listCalendarDay`, `listAccountOptions`, `listCategoryOptions`, and the existing transaction API functions.
- Calendar models define the canonical response/item shapes currently declared in the route.

- [ ] **Step 1: Add canonical Calendar API and model contracts**

Keep query serialization identical: `month=YYYY-MM`, optional `accountId`, `type`, and `categoryId`; day queries use `date=YYYY-MM-DD` with the same optional filters. Map no alternate array/object response shape because the backend contract is already canonical.

- [ ] **Step 2: Move the screen and business-specific presentation components mechanically**

Preserve date helpers, navigation state, keyboard shortcuts, local hint key, month/week/day views, drag/drop data payload, create/edit/delete flows, request bodies, notifications, and existing Tailwind classes. Replace only transport calls, DTO imports, and relative paths.

- [ ] **Step 3: Make the route a thin public wrapper**

```tsx
import { CalendarScreen } from "../../../features/calendar";

export default function CalendarPage() {
  return <CalendarScreen />;
}
```

- [ ] **Step 4: Run Calendar regression and boundary tests**

```bash
npm test -- src/__tests__/calendar-mobile-page.test.tsx src/__tests__/calendar-day-cell.test.tsx src/__tests__/day-detail-panel.test.tsx src/__tests__/calendar-budgets-feature-boundaries.test.ts src/__tests__/core-pages-bff-source.test.ts
```

Expected: all Calendar behavior and boundary tests pass.

---

### Task 3: Move Budgets into feature ownership

**Files:**
- Create: `frontend/src/features/budgets/index.ts`
- Create: `frontend/src/features/budgets/api.ts`
- Create: `frontend/src/features/budgets/model.ts`
- Create: `frontend/src/features/budgets/BudgetsScreen.tsx`
- Modify: `frontend/src/app/(protected)/budgets/page.tsx`
- Modify: `frontend/src/__tests__/protected-shell.test.tsx`
- Modify: `frontend/src/__tests__/shared-ui-adoption.test.ts`

**Interfaces:**
- `listBudgets(month: string): Promise<Budget[]>` calls `GET /budgets?month=${month}-01`.
- `saveBudget(input: SetBudgetInput): Promise<void>` calls `POST /budgets` with `{ categoryId, month: `${month}-01`, amount }`.
- `BudgetsScreen` consumes `listBudgets`, `saveBudget`, and public `listCategoryOptions`.

- [ ] **Step 1: Add canonical budget API/model contracts**

Define `Budget`, `BudgetCategory`, and `SetBudgetInput` from the existing backend DTO contract. Keep numeric values and month formatting unchanged.

- [ ] **Step 2: Move the screen mechanically and replace transport**

Preserve month state, money fraction mode, draft sanitization, quick-adjust presets, optimistic row updates, rollback, timer cleanup, success highlights, and exact notification/error translations. Replace local `request<T>()`, `Array.isArray` category fallback, direct BFF calls, and page-owned DTO declarations with feature API calls.

- [ ] **Step 3: Make the route and shared UI audit feature-aware**

Make `budgets/page.tsx` render only `BudgetsScreen`; update shared UI adoption to inspect `features/budgets/BudgetsScreen.tsx` while retaining `BudgetProgress` as a shared primitive.

- [ ] **Step 4: Run Budget regression and boundary tests**

```bash
npm test -- src/__tests__/protected-shell.test.tsx src/__tests__/shared-ui-adoption.test.ts src/__tests__/calendar-budgets-feature-boundaries.test.ts src/__tests__/frontend-source-boundaries.test.ts src/__tests__/core-pages-bff-source.test.ts
```

Expected: all Budget behavior and boundary tests pass.

---

### Task 4: Review complete #40 diff and run gates

**Files:**
- Modify only files listed in Tasks 1–3.

- [ ] **Step 1: Inspect scope and source boundaries**

```bash
git diff --check refactor/frontend-feature-boundaries...HEAD
git diff --stat refactor/frontend-feature-boundaries...HEAD
```

Confirm there are no backend, dependency, translation, navigation, runtime, or unrelated shared-business changes; routes contain no BFF imports; feature APIs are the only new transport importers; and the legacy inventory is exactly 8.

- [ ] **Step 2: Run all focused frontend tests**

```bash
npm test -- src/__tests__/calendar-mobile-page.test.tsx src/__tests__/calendar-day-cell.test.tsx src/__tests__/day-detail-panel.test.tsx src/__tests__/protected-shell.test.tsx src/__tests__/calendar-budgets-feature-boundaries.test.ts src/__tests__/frontend-source-boundaries.test.ts src/__tests__/shared-ui-adoption.test.ts src/__tests__/core-pages-bff-source.test.ts
```

- [ ] **Step 3: Run Node 24 full gates**

```bash
node --version
npm run lint
npm test
npm run build
```

Restore only generated `frontend/next-env.d.ts` drift after build and verify `git status --short` is clean.

- [ ] **Step 4: Obtain independent Antigravity review**

Review the complete child diff for exact request contracts, no behavior drift, no circular feature imports, no deep imports outside public entrypoints, and no out-of-scope files. Resolve actionable findings with a bounded worker fix and rerun affected tests.

- [ ] **Step 5: Commit the child implementation**

```bash
git add frontend/src/app frontend/src/features frontend/src/components frontend/src/__tests__
git commit -m "refactor(frontend): move calendar and budgets into features"
```

- [ ] **Step 6: Push and merge only into the parent branch**

Open a child PR from `refactor/frontend-calendar-budgets` to `refactor/frontend-feature-boundaries`, run self-check, and squash-merge only after local gates and GitHub mergeability are confirmed. Do not target `master`.
