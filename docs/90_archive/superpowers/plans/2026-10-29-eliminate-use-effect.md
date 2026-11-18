# Eliminate 100% `useEffect` Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Loại bỏ 100% `useEffect` trên toàn bộ `frontend/src` bằng TanStack Query v5, Render-time Derived State, Event Handlers, `useSyncExternalStore`, và React 19 Ref Callback Cleanup, kèm bài test kiến trúc khóa chặt.

**Architecture:** Thay thế toàn bộ 62 lệnh gọi `useEffect` trong 37 file nguồn và 1 file test theo 4 cụm độc lập: (1) Server State & Polling sang `@tanstack/react-query`, (2) Derived State & Form/URL Sync sang render computation/event handlers, (3) Browser Store/SSE/DOM Lifecycle sang `useSyncExternalStore` và React 19 ref cleanup callbacks, (4) Thêm boundary test cấm `useEffect` trên toàn bộ `frontend/src`.

**Tech Stack:** Next.js 16.3.3, React 19.2.8, TypeScript 6, `@tanstack/react-query` v5.101.4, `react-hook-form` v7.85.0, Vitest 4.

**Spec:** `docs/90_archive/superpowers/specs/2026-10-29-eliminate-use-effect-design.md`

## Global Constraints

- Không còn bất kỳ import hoặc lời gọi `useEffect` hay `React.useEffect` nào trong toàn bộ `frontend/src/**/*.{ts,tsx}`.
- Giữ nguyên 100% hành vi nghiệp vụ, thông báo lỗi/thành công (`useNotification`), và tương thích với toàn bộ test hiện có.
- `npm run lint` (TypeScript typecheck) và `npm test` (Vitest) phải pass 100%.

---

### Task 1: Hooks, Global Providers & App Shell (`hooks/`, `components/`, `app/`)

**Files:**
- Modify: `frontend/src/hooks/use-page-header.ts`
- Modify: `frontend/src/hooks/use-is-phone.ts`
- Modify: `frontend/src/components/theme-provider.tsx`
- Modify: `frontend/src/components/i18n-provider.tsx`
- Modify: `frontend/src/components/mobile-bottom-navigation.tsx`
- Modify: `frontend/src/components/app-shell.tsx`
- Modify: `frontend/src/components/notification-center/NotificationCenter.tsx`
- Modify: `frontend/src/app/(protected)/error.tsx`
- Modify: `frontend/src/app/(public)/login-page.tsx`

- [ ] **Step 1: Chuyển `use-page-header.ts`, `use-is-phone.ts`, `theme-provider.tsx`, `i18n-provider.tsx` sang `useLayoutEffect` / `useSyncExternalStore`**
- [ ] **Step 2: Chuyển `mobile-bottom-navigation.tsx`, `app-shell.tsx`, `NotificationCenter.tsx` sang derived state & event handlers**
- [ ] **Step 3: Chuyển `error.tsx` và `login-page.tsx` sang React 19 ref callbacks**
- [ ] **Step 4: Chạy test kiểm tra**

---

### Task 2: Export, Backup, Settings, Profile, Accounts & Budgets

**Files:**
- Modify: `frontend/src/features/export/ExportScreen.tsx`
- Modify: `frontend/src/features/backup/BackupScreen.tsx`
- Modify: `frontend/src/features/accounts/AccountsScreen.tsx`
- Modify: `frontend/src/features/accounts/components/AccountDeletionModal.tsx`
- Modify: `frontend/src/features/settings/SettingsScreen.tsx`
- Modify: `frontend/src/features/profile/ProfileScreen.tsx`
- Modify: `frontend/src/features/budgets/BudgetsScreen.tsx`

- [ ] **Step 1: Chuyển `ExportScreen.tsx` và `BackupScreen.tsx` sang `useQuery` + `refetchInterval`**
- [ ] **Step 2: Chuyển `AccountsScreen.tsx` và `AccountDeletionModal.tsx` sang render-time state sync & managed polling**
- [ ] **Step 3: Chuyển `SettingsScreen.tsx`, `ProfileScreen.tsx`, `BudgetsScreen.tsx` sang event handlers & render-time sync**
- [ ] **Step 4: Chạy test kiểm tra**

---

### Task 3: Banks MUFG, Import PDF, Import CSV & Mail Import

**Files:**
- Modify: `frontend/src/features/banks-mufg/BanksHubScreen.tsx`
- Modify: `frontend/src/features/banks-mufg/MufgImportScreen.tsx`
- Modify: `frontend/src/features/banks-mufg/MufgRulesScreen.tsx`
- Modify: `frontend/src/features/import-pdf/ImportHistoryScreen.tsx`
- Modify: `frontend/src/features/import-pdf/ImportHistoryDetailScreen.tsx`
- Modify: `frontend/src/features/import-pdf/PdfImportFlow.tsx`
- Modify: `frontend/src/features/import-csv/CsvImportFlow.tsx`
- Modify: `frontend/src/features/mail-import/MailImportSettingsDialog.tsx`
- Modify: `frontend/src/features/mail-import/MailCandidateReviewDialog.tsx`
- Modify: `frontend/src/features/mail-import/MailCandidateQueue.tsx`
- Modify: `frontend/src/features/mail-import/MailImportRunPanel.tsx`
- Modify: `frontend/src/features/mail-import/MailImportOnboarding.tsx`
- Modify: `frontend/src/features/mail-import/MailImportHistoryScreen.tsx`

- [ ] **Step 1: Chuyển Banks MUFG (`BanksHubScreen`, `MufgImportScreen`, `MufgRulesScreen`) sang `useQuery` & derived state**
- [ ] **Step 2: Chuyển Import PDF & CSV (`ImportHistoryScreen`, `ImportHistoryDetailScreen`, `PdfImportFlow`, `CsvImportFlow`) sang `useQuery`**
- [ ] **Step 3: Chuyển Mail Import (6 files) sang `useQuery` / render-time state sync**
- [ ] **Step 4: Chạy test kiểm tra**

---

### Task 4: Transactions, Calendar & Receipts + Architectural Test Gate

**Files:**
- Modify: `frontend/src/features/calendar/CalendarScreen.tsx`
- Modify: `frontend/src/features/transactions/TransactionsScreen.tsx`
- Modify: `frontend/src/features/transactions/NewTransactionScreen.tsx`
- Modify: `frontend/src/features/transactions/components/TransactionsFilter.tsx`
- Modify: `frontend/src/features/transactions/components/TransactionFormFields.tsx`
- Modify: `frontend/src/features/transactions/components/TransactionScopedReviewSurface.tsx`
- Modify: `frontend/src/features/receipts/hooks/useReceiptAutosave.ts`
- Modify: `frontend/src/features/receipts/hooks/useReceiptEventStream.ts`
- Modify: `frontend/src/features/receipts/components/ReceiptImageViewer.tsx`
- Modify: `frontend/src/features/receipts/components/ReceiptReviewForm.tsx`
- Modify: `frontend/src/features/receipts/ReceiptInboxScreen.tsx`
- Modify: `frontend/src/features/receipts/ReceiptDetailScreen.tsx`
- Modify: `frontend/src/__tests__/transaction-review-surface.test.tsx`
- Modify: `frontend/src/__tests__/ledger-feature-boundaries.test.ts`

- [ ] **Step 1: Chuyển `CalendarScreen.tsx` và nhóm `transactions/*` (6 files) sang derived state, event handlers & ref callbacks**
- [ ] **Step 2: Chuyển nhóm `receipts/*` (6 files) sang `useSyncExternalStore`, `useQuery`, render-time sync & ref callbacks**
- [ ] **Step 3: Cập nhật `transaction-review-surface.test.tsx` và thêm bài test khóa chặt 0 `useEffect` trong `ledger-feature-boundaries.test.ts`**
- [ ] **Step 4: Chạy `npm run lint` và `npm test` toàn bộ frontend**
