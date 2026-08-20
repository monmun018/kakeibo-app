# Design Spec: Persistent Top Header Full Rollout & Layout Grid Alignment

## Context & Background
In PR #79, we established the `@tanstack/react-query` and `zustand` foundation along with a persistent `h-[72px]` sticky Top Header slot in `AppShell` and piloted it on the `Dashboard` screen.

When the sidebar is collapsed (icon-only mode, 72px wide), on wider desktop screens, a horizontal alignment mismatch occurs between the Top Header and the page content:
- The `<header>` element content currently stretches 100% of the viewport width with padding `px-8` (left-aligned at 104px from screen left).
- The `<main>` page content container is wrapped with `max-w-7xl mx-auto` (1280px wide centered). On wide viewports (e.g. 1400px+), centering creates an offset indentation where content cards start much further to the right than the header title.

Furthermore, remaining screens (`Transactions`, `Budgets`, `Calendar`, `Accounts`, `Categories`, `Profile`, `Settings`, `Tools` and its sub-pages) still use embedded `<CompactHeader>` or `<PageHeader>` inside page bodies rather than the unified `usePageHeader` slot hook.

---

## Goals & Invariants
1. **Unified Vertical Alignment Grid**:
   - Wrap the inner content of `<header data-testid="app-shell-top-header">` in `mx-auto flex w-full max-w-7xl items-center justify-between`.
   - Wrap `<main>` content consistently with `mx-auto max-w-7xl` and matching padding `px-4 sm:px-6 lg:px-8`.
   - Ensure the Top Header title/controls and page cards are 100% vertically aligned on the exact same left grid line regardless of sidebar collapsed/expanded state or screen resolution.
2. **Complete Screen Migration to `usePageHeader`**:
   - Migrate all protected feature screens to register their `title`, `controls`, and `actions` through `usePageHeader`.
   - Remove internal `<CompactHeader>` and `<PageHeader>` invocations from child page components so no duplicate headers exist.
3. **Zero-Flicker & Pre-Paint Synchronization**:
   - Ensure `usePageHeader` runs synchronously before paint (`useIsomorphicLayoutEffect`), guaranteeing zero layout shift across page navigations.
4. **Test Suite Integrity & Regression Prevention**:
   - Maintain 100% test pass rate across unit tests and component tests (`npm test` and `npm run lint`).

---

## Detailed Screen Specifications

### 1. AppShell Layout Alignment (`frontend/src/components/app-shell.tsx`)
- Outer `<header data-testid="app-shell-top-header">`:
  - `className="sticky top-0 z-20 flex h-[72px] shrink-0 items-center border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)]/85 px-4 backdrop-blur-md transition-colors sm:px-6 lg:px-8"`
- Inner `<header>` container:
  - `<div className="mx-auto flex w-full max-w-7xl items-center justify-between">`
- Inner `<main>` container:
  - `<main data-testid="app-shell" className="flex-1 min-w-0 overflow-y-auto px-4 pb-24 pt-4 md:px-6 md:pb-12 lg:px-8 lg:pb-12">`
  - `<div className="mx-auto max-w-7xl">{children}</div>`

### 2. Transactions Screen (`frontend/src/features/transactions/TransactionsScreen.tsx`)
- Call `usePageHeader`:
  - `title`: `t("nav.transactions")`
  - `controls`: Search input / date & category filter controls (if present in header)
  - `actions`: Link button `+ Thêm giao dịch` (`/transactions/new`)
- Remove internal `<CompactHeader>` from body.

### 3. Budgets & Categories Screens (`frontend/src/features/budgets/BudgetsScreen.tsx`, `CategoriesScreen.tsx`)
- Call `usePageHeader`:
  - `title`: `t("nav.budgets")`
  - `controls`: `MonthNavigator` or period selector
  - `actions`: `+ Tạo ngân sách` action button
- Remove internal `<CompactHeader>` from body.

### 4. Calendar Screen (`frontend/src/features/calendar/CalendarScreen.tsx`)
- Call `usePageHeader`:
  - `title`: `t("nav.calendar")`
  - `controls`: `MonthNavigator` and Day/Month view toggles
  - `actions`: `+ Thêm giao dịch` action button
- Remove internal `<CompactHeader>` from body.

### 5. Accounts Screen (`frontend/src/features/accounts/AccountsScreen.tsx`)
- Call `usePageHeader`:
  - `title`: `t("nav.accounts")`
  - `actions`: `+ Thêm tài khoản` action button
- Remove internal `<CompactHeader>` from body.

### 6. Profile & Settings Screens (`frontend/src/features/profile/ProfileScreen.tsx`, `frontend/src/features/settings/SettingsScreen.tsx`)
- Call `usePageHeader`:
  - `title`: `t("nav.profile")` / `t("nav.settings")`
- Remove internal `<CompactHeader>` from body.

### 7. Tools Hub & Sub-pages (`frontend/src/app/(protected)/tools/page.tsx`, etc.)
- Tools hub: Call `usePageHeader({ title: t("nav.tools") })`.
- Tool detail/subpages (Export, Backup, Import CSV, Import PDF, Mail Import, Receipt OCR):
  - Register tool title and back navigation controls via `usePageHeader`.
  - Remove duplicate headers.

---

## Verification Plan
1. **Automated Unit & Component Tests**:
   - `npm --prefix frontend test`: All test files pass.
   - Update tests that assert on headers to verify they render within `app-shell-top-header`.
2. **TypeScript & Linter Checks**:
   - `npm --prefix frontend run lint`: 0 errors.
3. **Manual Visual Layout Checks**:
   - Verify alignment of header title and content cards in both collapsed (72px) and expanded (280px) sidebar modes on desktop and mobile.
