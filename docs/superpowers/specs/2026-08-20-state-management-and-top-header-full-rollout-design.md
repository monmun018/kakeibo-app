# Design Spec: Full State Management (@tanstack/react-query) & Persistent Top Header Rollout

## Context & Objectives
Following the successful pilot in PR #79, this specification establishes the full rollout of:
1. **Unified Grid Layout & Pre-Paint Alignment in `AppShell`**: Resolving the horizontal indentation mismatch between the sticky header and content cards when the sidebar is collapsed (72px).
2. **Global Client Top Header (`usePageHeader`) across all remaining protected screens**: Removing embedded `<CompactHeader>` / `<PageHeader>` from child views to eliminate duplicate headers and guarantee zero layout jump during route transitions.
3. **Comprehensive Server State Management (`@tanstack/react-query`) across all feature domains**: Replacing manual `useState`/`useEffect` data fetching with type-safe query factories (`*Keys`) and mutations with cross-feature cache invalidation.

---

## Architecture & Design Details

### 1. AppShell Layout Alignment Grid (`frontend/src/components/app-shell.tsx`)
To eliminate the horizontal offset when the sidebar collapses:
- Outer `<header data-testid="app-shell-top-header">`:
  - `className="sticky top-0 z-20 flex h-[72px] shrink-0 items-center border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)]/85 px-4 backdrop-blur-md transition-colors sm:px-6 lg:px-8"`
- Inner `<header>` container (matches main content width exactly):
  - `<div className="mx-auto flex w-full max-w-7xl items-center justify-between">`
- Main content container:
  - `<main data-testid="app-shell" className="flex-1 min-w-0 overflow-y-auto px-4 pb-24 pt-4 md:px-6 md:pb-12 lg:px-8 lg:pb-12">`
  - `<div className="mx-auto max-w-7xl">{children}</div>`

---

### 2. Feature-by-Feature State Management & Header Slot Breakdown

#### A. Transactions (`features/transactions`)
- **Query Factory & Hooks (`features/transactions/queries.ts`)**:
  - `transactionsKeys.all`: `["transactions"]`
  - `transactionsKeys.list(filters)`: `["transactions", "list", filters]`
  - `useTransactions(filters)`: `useQuery({ queryKey: transactionsKeys.list(filters), queryFn: () => fetchTransactions(filters) })`
  - `useCreateTransactionMutation()`: on success, invalidates `transactionsKeys.all`, `analyticsKeys.all`, `accountsKeys.all`, `budgetsKeys.all`, `calendarKeys.all`.
  - `useUpdateTransactionMutation()`, `useDeleteTransactionMutation()`.
- **Header Slot (`TransactionsScreen.tsx`)**:
  - `usePageHeader({ title: t("nav.transactions"), controls: <TransactionFilters ... />, actions: <AddTransactionButton /> })`.

#### B. Budgets & Categories (`features/budgets`, `features/categories`)
- **Query Factory & Hooks (`features/budgets/queries.ts`, `features/categories/queries.ts`)**:
  - `budgetsKeys.all`, `budgetsKeys.byMonth(month)`, `useBudgets(month)`
  - `categoriesKeys.all`, `useCategories()`
  - `useSaveBudgetMutation()`: invalidates `budgetsKeys.all`, `analyticsKeys.all`
  - `useCategoryMutations()`: invalidates `categoriesKeys.all`, `budgetsKeys.all`, `transactionsKeys.all`
- **Header Slot (`BudgetsScreen.tsx`, `CategoriesScreen.tsx`)**:
  - `usePageHeader({ title: t("nav.budgets"), controls: <MonthNavigator value={month} onChange={setMonth} />, actions: <CreateBudgetButton /> })`.

#### C. Calendar (`features/calendar`)
- **Query Factory & Hooks (`features/calendar/queries.ts`)**:
  - `calendarKeys.all`, `calendarKeys.month(month)`, `useCalendarSummary(month)`
- **Header Slot (`CalendarScreen.tsx`)**:
  - `usePageHeader({ title: t("nav.calendar"), controls: <MonthNavigator ... />, actions: <AddTransactionButton /> })`.

#### D. Accounts (`features/accounts`)
- **Query Factory & Hooks (`features/accounts/queries.ts`)**:
  - `accountsKeys.all`, `useAccounts()`
  - `useCreateAccountMutation()`, `useUpdateAccountMutation()`, `useDeleteAccountMutation()`: invalidates `accountsKeys.all`, `analyticsKeys.all`, `transactionsKeys.all`
- **Header Slot (`AccountsScreen.tsx`)**:
  - `usePageHeader({ title: t("nav.accounts"), actions: <AddAccountButton onClick={() => setShowModal(true)} /> })`.

#### E. Profile & Settings (`features/profile`, `features/settings`)
- **Query Factory & Hooks (`features/profile/queries.ts`, `features/settings/queries.ts`)**:
  - `profileKeys.me`, `useUserProfile()`, `useUpdateProfileMutation()`
  - `settingsKeys.all`, `useUserSettings()`, `useUpdateSettingsMutation()`
- **Header Slot (`ProfileScreen.tsx`, `SettingsScreen.tsx`)**:
  - `usePageHeader({ title: t("nav.profile") })` / `usePageHeader({ title: t("nav.settings") })`.

#### F. Tools Hub & Tool Subpages (`app/(protected)/tools/*`)
- **Tools Hub (`app/(protected)/tools/page.tsx`)**:
  - `usePageHeader({ title: t("nav.tools") })`.
- **Tool Workflows (Export, Backup, Import CSV/PDF, Mail Import, Receipt OCR)**:
  - Header with tool title, back button in controls/title area, and tool action buttons.
  - Queries for export history, backup history, OCR job status, and mail candidate lists.

---

## Invalidation Matrix
When mutations occur, the following cache domains are synchronized:

| Mutation | Invalidated Queries |
| :--- | :--- |
| **Create/Update/Delete Transaction** | `transactions`, `analytics`, `accounts`, `budgets`, `calendar` |
| **Save Budget** | `budgets`, `analytics` |
| **Create/Update/Delete Category** | `categories`, `budgets`, `transactions`, `analytics` |
| **Create/Update/Delete Account** | `accounts`, `analytics`, `transactions` |
| **Update Profile / Settings** | `profile`, `settings`, `users` |

---

## Verification & Quality Strategy
1. **Component & Unit Testing**:
   - Wrap all updated screen test suites with `<QueryProvider>` and `<AppShell>`.
   - Verify that data mutations trigger expected cache updates and re-renders.
   - Verify top header renders titles, controls, and actions within `[data-testid="app-shell-top-header"]`.
2. **Type Checking & Linting**:
   - `npm --prefix frontend run lint` (`tsc --noEmit`) passes with 0 errors.
3. **Full Suite Pass**:
   - `npm --prefix frontend test`: 100% passing tests across all test suites.
