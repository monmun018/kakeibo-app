# Full State Management & Persistent Top Header Rollout Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Roll out unified grid alignment in `AppShell` (eliminating collapsed sidebar indentations), migrate all remaining screens to persistent `usePageHeader` slots, and establish `@tanstack/react-query` server state caching and mutations across all feature domains.

**Architecture:** Wrap `<header>` and `<main>` in `AppShell` with matching `max-w-7xl mx-auto` containers. For each feature domain (`accounts`, `budgets`, `calendar`, `transactions`, `profile`, `settings`, `tools`), implement typed query key factories (`*Keys`), queries, and mutation hooks that invalidate related cache domains, and register page header slots via `usePageHeader`.

**Tech Stack:** Next.js App Router (16.x), React 19, `@tanstack/react-query` v5, `zustand` v5, TypeScript, Tailwind CSS, Vitest.

**Spec:** `docs/90_archive/superpowers/specs/2026-08-20-state-management-and-top-header-full-rollout-design.md`

## Global Constraints
- Node engine: `>=24.14.0 <25`
- Package manager: `npm`
- Preserve 100% test pass rate across Vitest suites
- No hardcoded colors or magic numbers; use design tokens and semantic variables

---

### Task 1: AppShell Grid Alignment & Pre-Paint Layout Synchronization

**Files:**
- Modify: `frontend/src/components/app-shell.tsx`
- Modify: `frontend/src/__tests__/app-shell-header.test.tsx`
- Modify: `frontend/src/__tests__/protected-shell.test.tsx`

**Interfaces:**
- Produces: Corrected `AppShell` markup with `<div className="mx-auto flex w-full max-w-7xl items-center justify-between">` inside `<header data-testid="app-shell-top-header">`.

- [ ] **Step 1: Write failing test in `app-shell-header.test.tsx` checking for `max-w-7xl` container inside header**

```tsx
it("renders header content within a centered max-w-7xl container matching page width", () => {
  render(
    <AppShell initialSession={{ authenticated: true, user: { name: "Test" } }}>
      <div>Content</div>
    </AppShell>
  );
  useHeaderStore.getState().setHeader({ title: "Aligned Header" });
  const header = screen.getByTestId("app-shell-top-header");
  const container = header.querySelector(".max-w-7xl");
  expect(container).toBeInTheDocument();
});
```

- [ ] **Step 2: Run test to verify RED state**

Run: `npm --prefix frontend test src/__tests__/app-shell-header.test.tsx`
Expected: FAIL

- [ ] **Step 3: Update `frontend/src/components/app-shell.tsx` with inner `max-w-7xl` container**

```tsx
{!headerHidden && hasHeaderContent ? (
  <header
    data-testid="app-shell-top-header"
    className="sticky top-0 z-20 flex h-[72px] shrink-0 items-center border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)]/85 px-4 backdrop-blur-md transition-colors sm:px-6 lg:px-8"
  >
    <div className="mx-auto flex w-full max-w-7xl items-center justify-between">
      <div className="flex min-w-0 flex-1 items-center gap-2 sm:gap-4">
        <h1 className="shrink-0 whitespace-nowrap text-lg font-bold tracking-normal text-[var(--color-text-strong)] sm:text-2xl">
          {headerTitle}
        </h1>
        {headerControls ? (
          <div className="flex min-w-0 items-center gap-1.5 sm:gap-2">{headerControls}</div>
        ) : null}
      </div>
      {headerActions ? (
        <div className="flex shrink-0 items-center gap-1.5 sm:gap-2">{headerActions}</div>
      ) : null}
    </div>
  </header>
) : null}
```

- [ ] **Step 4: Run test to verify GREEN state**

Run: `npm --prefix frontend test src/__tests__/app-shell-header.test.tsx`
Expected: PASS

---

### Task 2: Accounts Feature State & Header Migration

**Files:**
- Create: `frontend/src/features/accounts/queries.ts`
- Modify: `frontend/src/features/accounts/index.ts`
- Modify: `frontend/src/features/accounts/AccountsScreen.tsx`
- Modify: `frontend/src/__tests__/accounts-feature.test.tsx` (or feature tests)

**Interfaces:**
- Produces: `accountsKeys`, `useAccounts()`, `useCreateAccountMutation()`, `useUpdateAccountMutation()`, `useDeleteAccountMutation()`
- Refactors: `AccountsScreen` to use React Query hooks and `usePageHeader`.

- [ ] **Step 1: Create `frontend/src/features/accounts/queries.ts`**

```ts
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { createAccount, deleteAccount, listAccounts, updateAccount } from "./api";
import type { Account } from "./model";
import { analyticsKeys } from "../analytics/queries";

export const accountsKeys = {
  all: ["accounts"] as const,
  list: () => [...accountsKeys.all, "list"] as const,
};

export function useAccounts() {
  return useQuery({
    queryKey: accountsKeys.list(),
    queryFn: listAccounts,
    staleTime: 60 * 1000,
  });
}

export function useCreateAccountMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (data: Parameters<typeof createAccount>[0]) => createAccount(data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: accountsKeys.all });
      queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
    },
  });
}

export function useUpdateAccountMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, data }: { id: string; data: Parameters<typeof updateAccount>[1] }) =>
      updateAccount(id, data),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: accountsKeys.all });
      queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
    },
  });
}

export function useDeleteAccountMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => deleteAccount(id),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: accountsKeys.all });
      queryClient.invalidateQueries({ queryKey: analyticsKeys.all });
    },
  });
}
```

- [ ] **Step 2: Refactor `AccountsScreen.tsx` to use queries and `usePageHeader`**
- Replace manual `useState`/`useEffect` list fetch with `useAccounts()`.
- Replace inline `CompactHeader` with `usePageHeader({ title: t("nav.accounts"), actions: <AddAccountButton ... /> })`.
- Use mutations for create, update, delete.

- [ ] **Step 3: Run accounts tests**

Run: `npm --prefix frontend test`

---

### Task 3: Budgets & Categories Feature State & Header Migration

**Files:**
- Create: `frontend/src/features/budgets/queries.ts`
- Create: `frontend/src/features/categories/queries.ts`
- Modify: `frontend/src/features/budgets/index.ts`
- Modify: `frontend/src/features/categories/index.ts`
- Modify: `frontend/src/features/budgets/BudgetsScreen.tsx`
- Modify: `frontend/src/features/categories/CategoriesScreen.tsx`

**Interfaces:**
- Produces: `budgetsKeys`, `categoriesKeys`, `useBudgets(month)`, `useCategories()`, `useSaveBudgetMutation()`, `useCreateCategoryMutation()`, `useUpdateCategoryMutation()`, `useDeleteCategoryMutation()`.
- Refactors: `BudgetsScreen` and `CategoriesScreen` to use React Query hooks and `usePageHeader`.

- [ ] **Step 1: Create `budgets/queries.ts` and `categories/queries.ts`**
- [ ] **Step 2: Refactor `BudgetsScreen.tsx` to use queries, mutations, and `usePageHeader`**
- [ ] **Step 3: Run budgets and categories tests**

Run: `npm --prefix frontend test`

---

### Task 4: Calendar Feature State & Header Migration

**Files:**
- Create: `frontend/src/features/calendar/queries.ts`
- Modify: `frontend/src/features/calendar/index.ts`
- Modify: `frontend/src/features/calendar/CalendarScreen.tsx`

**Interfaces:**
- Produces: `calendarKeys`, `useCalendarSummary(month)`
- Refactors: `CalendarScreen` to use `useCalendarSummary` and `usePageHeader`.

- [ ] **Step 1: Create `calendar/queries.ts`**
- [ ] **Step 2: Refactor `CalendarScreen.tsx` to register `usePageHeader` with month navigator controls and action buttons**
- [ ] **Step 3: Run calendar tests**

Run: `npm --prefix frontend test src/__tests__/calendar*`

---

### Task 5: Transactions Feature State & Header Migration

**Files:**
- Create: `frontend/src/features/transactions/queries.ts`
- Modify: `frontend/src/features/transactions/index.ts`
- Modify: `frontend/src/features/transactions/TransactionsScreen.tsx`

**Interfaces:**
- Produces: `transactionsKeys`, `useTransactions(filters)`, `useCreateTransactionMutation()`, `useDeleteTransactionMutation()`
- Refactors: `TransactionsScreen` to use `usePageHeader` with search / filter controls and action button.

- [ ] **Step 1: Create `transactions/queries.ts`**
- [ ] **Step 2: Refactor `TransactionsScreen.tsx` to use queries, mutations, and `usePageHeader`**
- [ ] **Step 3: Run transactions tests**

Run: `npm --prefix frontend test`

---

### Task 6: Profile, Settings & Tools Hub Migration

**Files:**
- Create: `frontend/src/features/profile/queries.ts`
- Create: `frontend/src/features/settings/queries.ts`
- Modify: `frontend/src/features/profile/ProfileScreen.tsx`
- Modify: `frontend/src/features/settings/SettingsScreen.tsx`
- Modify: `frontend/src/app/(protected)/tools/page.tsx`
- Modify: `frontend/src/app/(protected)/tools/export/page.tsx`
- Modify: `frontend/src/app/(protected)/tools/backup/page.tsx`
- Modify: `frontend/src/app/(protected)/tools/import-csv/page.tsx`

**Interfaces:**
- Produces: `profileKeys`, `settingsKeys`, `useUserProfile()`, `useUserSettings()`
- Refactors: `ProfileScreen`, `SettingsScreen`, `ToolsPage`, and tool subpages to use `usePageHeader`.

- [ ] **Step 1: Create profile/settings queries and hooks**
- [ ] **Step 2: Refactor `ProfileScreen`, `SettingsScreen`, and `tools` pages to use `usePageHeader`**
- [ ] **Step 3: Run tools, settings, and profile tests**

Run: `npm --prefix frontend test`

---

### Task 7: End-to-End Verification & Quality Gate

**Files:**
- Audit all remaining `.tsx` and `.ts` files under `frontend/src/app/(protected)` and `frontend/src/features`.

- [ ] **Step 1: Run TypeScript type-checking**

Run: `npm --prefix frontend run lint`
Expected: 0 errors (`tsc --noEmit`).

- [ ] **Step 2: Run complete frontend test suite**

Run: `npm --prefix frontend test`
Expected: 100% pass across all test suites.
