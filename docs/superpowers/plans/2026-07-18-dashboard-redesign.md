# Phase 2 Dashboard Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build an actionable, localized monthly dashboard that follows the Phase 2 information hierarchy without changing backend contracts or increasing the seven-request load.

**Architecture:** Add a focused pure presentation-model module for deterministic ranking, cumulative spending, attention, and month bounds. Rewrite the currently active `DashboardClient` into small local section components that consume this model, while leaving the older analytics component family untouched for Phase 3.

**Tech Stack:** Next.js App Router, React, TypeScript, Tailwind CSS, Recharts, Vitest, Testing Library.

## Global Constraints

- Preserve the existing seven API endpoints and all route/auth behavior.
- Do not render fake data, AI claims, an ideal spending line, an Upcoming placeholder, an account strip, or a donut chart.
- Budget thresholds: Over above 100% or negative remaining; Warning at 80% or above; Healthy below 80%.
- Attention contains at most three items and recent uncategorized counts must be labelled recent.
- Recharts `ResponsiveContainer` must use a numeric height.
- Localize all new dashboard copy in English, Japanese, and Vietnamese.

---

### Task 1: Dashboard presentation model

**Files:**
- Create: `frontend/src/features/analytics/dashboard-overview-model.ts`
- Create: `frontend/src/__tests__/dashboard-overview-model.test.ts`

**Interfaces:**
- Consumes: monthly summary category totals, budgets, cashflow days, and recent transactions.
- Produces: `getMonthRange(month, now)`, `buildCumulativeExpense(days)`, `buildCategoryRanking(monthly)`, `buildBudgetRisks(budgets)`, and `buildAttentionItems(budgets, transactions)`.

- [ ] **Step 1: Write failing pure-function tests** for current/past month boundaries, cumulative expenses, top-five aggregation, Over/Warning/Healthy ordering, and the three-item attention cap.
- [ ] **Step 2: Run `cd frontend && npm test -- dashboard-overview-model.test.ts`** and confirm failure because the module does not exist.
- [ ] **Step 3: Implement typed, side-effect-free helpers** with finite-number normalization and deterministic sorting.
- [ ] **Step 4: Re-run the focused test** and confirm all model cases pass.
- [ ] **Step 5: Commit** with `test(frontend): define dashboard overview model` followed by `feat(frontend): add dashboard overview model`, or one coherent `feat(frontend)` commit if the red/green cycle is preserved in the working history.

### Task 2: Actionable dashboard hierarchy

**Files:**
- Modify: `frontend/src/features/analytics/components/DashboardClient.tsx`
- Modify: `frontend/src/i18n/translations.ts`
- Create: `frontend/src/__tests__/dashboard-client.test.tsx`
- Modify: `frontend/src/__tests__/protected-shell.test.tsx`

**Interfaces:**
- Consumes: the Task 1 model helpers and the existing seven BFF responses.
- Produces: localized Header, Financial status, Attention, Spending pace, Category ranking, Budget overview, and Recent transactions sections.

- [ ] **Step 1: Add failing component tests** proving the semantic section order, dominant net value, maximum-three attention items, horizontal category ranking, absence of donut/account/upcoming content, and one numeric-height chart.
- [ ] **Step 2: Run `cd frontend && npm test -- dashboard-client.test.tsx protected-shell.test.tsx`** and confirm the Phase 2 expectations fail against the old dashboard.
- [ ] **Step 3: Rewrite `DashboardClient`** into focused local section components, use only `AreaChart` for cumulative expense, and preserve the existing page-level loading/error behavior.
- [ ] **Step 4: Add `dashboard.*` translation keys** for all three locales and use `t()` for every dashboard label and empty state.
- [ ] **Step 5: Update the existing chart sizing regression** to expect a single `ResponsiveContainer` at numeric height 300 and `minWidth={0}`.
- [ ] **Step 6: Re-run the focused tests** and confirm they pass.
- [ ] **Step 7: Commit** as `feat(frontend): redesign actionable dashboard`.

### Task 3: Month navigation and request bounds

**Files:**
- Modify: `frontend/src/__tests__/dashboard-client.test.tsx`
- Modify: `frontend/src/features/analytics/components/DashboardClient.tsx`

**Interfaces:**
- Consumes: `getMonthRange` from Task 1.
- Produces: a future-capped month input that reloads the same seven endpoints with selected-month summary, budget, and cashflow query bounds.

- [ ] **Step 1: Add a failing interaction test** that changes the month and asserts the exact monthly-summary, budget, and cashflow URLs while the total remains seven calls for that load.
- [ ] **Step 2: Run the focused DashboardClient test** and confirm the month interaction fails.
- [ ] **Step 3: Bind selected month state to the native month input**, set `max` to the current month, and derive request bounds through `getMonthRange`.
- [ ] **Step 4: Re-run focused tests** and confirm request and UI assertions pass.
- [ ] **Step 5: Commit** as `feat(frontend): add dashboard month selection`.

### Task 4: Full verification and delivery

**Files:**
- Modify only if verification exposes a Phase 2 regression.

**Interfaces:**
- Consumes: completed Phase 2 implementation.
- Produces: a verified branch and draft pull request.

- [ ] **Step 1: Run `cd frontend && npm run lint`** and fix only Phase 2 type errors.
- [ ] **Step 2: Run `cd frontend && npm test`** and confirm the full suite passes.
- [ ] **Step 3: Run `cd frontend && npm run build`** and confirm the production build succeeds; revert generated `next-env.d.ts` drift if Next.js changes it.
- [ ] **Step 4: Inspect `git diff --check`, `git status --short`, and the branch diff from `origin/master`** to ensure no user-owned untracked files are included.
- [ ] **Step 5: Push `feat/frontend-dashboard-redesign`** to the private `monmun018/kakeibo-app` origin.
- [ ] **Step 6: Open a draft PR** containing Phase 2 summary, verification results, API/config impact, and screenshot limitation if local runtime is unavailable.
