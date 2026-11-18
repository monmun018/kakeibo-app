# Transaction List and Filter Refinement Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Hoàn thiện màn hình Transactions để người dùng nhìn thấy đủ ngữ cảnh giao dịch, quản lý bộ lọc bằng URL/chips rõ ràng, và phân biệt chính xác trạng thái dữ liệu.

**Architecture:** Giữ `TransactionsScreen` là owner của query state và mutation flow; tách các phép tính trình bày thuần (status, filter chips, currency-safe page summary) khỏi JSX để có thể kiểm thử độc lập. Không mở rộng backend trong Phase 4: API hiện tại đã trả `total` theo toàn bộ server-side result set nhưng chưa trả aggregate income/expense; vì vậy UI chỉ hiển thị aggregate theo các item đang tải, nhóm riêng theo currency và ghi rõ phạm vi, không cộng ngầm nhiều currency.

**Tech Stack:** Next.js App Router, React, TypeScript, Tailwind CSS, Vitest, Testing Library, `Intl.NumberFormat` qua `lib/money-format.ts`.

**Spec:** `docs/90_archive/superpowers/specs/2026-08-26-transaction-review-and-money-display-design.md`

## Global Constraints

- Transactions tiếp tục là grouped feed, không chuyển thành spreadsheet/data table.
- URL là nguồn sự thật cho deep-link; `router.replace(..., { scroll: false })` được dùng khi thay đổi filter và page.
- `categoryId` phải bị clear/disable/omit khi `type=transfer`.
- Không hardcode locale, currency suffix, hoặc `.00`; dùng `useI18n()` và `formatMoney()` với currency cụ thể.
- Không thêm dependency, migration, backend contract, hoặc thay đổi file CSV ngoài phạm vi.
- Giữ row keyboard-accessible, delete secondary + confirmation, và không phụ thuộc hover trên mobile.
- Chỉ commit các file thuộc Phase 4; chạy `git diff --check` trước khi bàn giao.

---

### Task 1: Tạo presentation helpers cho row, filter chip và summary

**Files:**
- Create: `frontend/src/features/transactions/transaction-list-presentation.ts`
- Test: `frontend/src/__tests__/transaction-list-presentation.test.ts`

**Interfaces:**
- `getPostingStatusLabel(status: string | undefined, labels: { posted: string; pending: string }): string | undefined` chuẩn hóa `POSTED`/`PENDING` và giữ nguyên status lạ để không mất thông tin.
- `summarizeVisibleTransactions(items: Transaction[]): Array<{ currency: string; income: number; expense: number }>` nhóm tổng theo currency, bỏ transfer khỏi income/expense và không cộng chéo currency.
- `hasActiveTransactionFilters(state: { choice: "all" | "1m" | "3m" | "custom"; from: string; to: string; type: "" | TransactionType; accountId: string; categoryId: string; query: string }): boolean` tính cả query.

- [ ] **Step 1: Viết test đỏ cho status, summary và active-filter semantics**

  Bao phủ `POSTED`, `PENDING`, status chưa biết, status rỗng; hai currency khác nhau; transfer không làm tăng income/expense; và query đơn độc làm filter active.

- [ ] **Step 2: Chạy focused test để xác nhận fail đúng nguyên nhân**

  Run: `cd frontend && npm test -- --run src/__tests__/transaction-list-presentation.test.ts`

  Expected: FAIL vì module/helper chưa tồn tại hoặc chưa có behavior được yêu cầu.

- [ ] **Step 3: Implement helper thuần và tối thiểu**

  Dùng `Map` để giữ thứ tự currency xuất hiện, chuẩn hóa currency rỗng thành `VND` chỉ ở fallback hiển thị, và không dùng browser storage hay locale trong helper.

- [ ] **Step 4: Chạy lại focused test**

  Run: `cd frontend && npm test -- --run src/__tests__/transaction-list-presentation.test.ts`

  Expected: PASS.

- [ ] **Step 5: Commit helper và regression tests**

  ```bash
  git add frontend/src/features/transactions/transaction-list-presentation.ts frontend/src/__tests__/transaction-list-presentation.test.ts
  git commit -m "feat(frontend): add transaction list presentation helpers"
  ```

### Task 2: Cải thiện transaction row metadata và money/date presentation

**Files:**
- Modify: `frontend/src/features/transactions/TransactionsScreen.tsx`
- Modify: `frontend/src/components/ui/transaction-row.tsx` chỉ khi cần thêm một prop generic cho metadata; không đưa logic transaction vào component UI.
- Modify: `frontend/src/i18n/translations.ts`
- Test: `frontend/src/__tests__/transactions-feature.test.tsx`

**Interfaces:**
- Row giữ primary title là note/counterparty hoặc fallback category/transfer; subtitle hiển thị category · account và posting status nếu có.
- `TransactionRow` vẫn nhận `ReactNode`, giữ `role="button"`, keyboard activation và action boundary hiện tại.

- [ ] **Step 1: Viết test đỏ cho metadata/status, currency và accessibility copy**

  Thêm fixture `postingStatus: "PENDING"` và currency JPY; assert row hiển thị nhãn pending, category/account, `¥` không có `.00`, và accessible name dùng translation thay vì chuỗi hardcode.

- [ ] **Step 2: Chạy test để xác nhận regression test chưa được đáp ứng**

  Run: `cd frontend && npm test -- --run src/__tests__/transactions-feature.test.tsx`

  Expected: FAIL ở assertion mới.

- [ ] **Step 3: Implement row presentation**

  Dùng helper từ Task 1, locale hiện tại từ `useI18n()`, và `formatMoney(Math.abs(amount), currency, { locale })`. Không dùng `toLocaleDateString("vi-VN")`; date group/exact date dùng locale hiện tại và chỉ hiển thị một lần có ý nghĩa.

- [ ] **Step 4: Chạy focused tests và refactor sau khi xanh**

  Run: `cd frontend && npm test -- --run src/__tests__/transactions-feature.test.tsx src/__tests__/transaction-list-presentation.test.ts`

  Expected: PASS, không làm mất các test edit/delete/review surface.

- [ ] **Step 5: Commit row improvements**

  ```bash
  git add frontend/src/features/transactions/TransactionsScreen.tsx frontend/src/components/ui/transaction-row.tsx frontend/src/i18n/translations.ts frontend/src/__tests__/transactions-feature.test.tsx
  git commit -m "feat(frontend): enrich transaction list row context"
  ```

### Task 3: Hiển thị applied filter chips và thống nhất advanced-filter UX

**Files:**
- Modify: `frontend/src/features/transactions/TransactionsScreen.tsx`
- Modify: `frontend/src/features/transactions/components/TransactionsFilter.tsx`
- Modify: `frontend/src/i18n/translations.ts`
- Test: `frontend/src/__tests__/transactions-feature.test.tsx`

**Interfaces:**
- Tạo danh sách chip từ canonical state: date range/custom range, query, type, account, category.
- Mỗi chip có nút remove có accessible label; remove chip reset page về `0`, cập nhật state, URL và navigation mirror.
- “Clear all” xóa toàn bộ filter kể cả query mà không cần mở dialog; chuyển type sang transfer phải xóa category cả trong modal lẫn URL/query.

- [ ] **Step 1: Viết test đỏ cho chip rendering/removal và query count**

  Mount với URL chứa `query`, `categoryId`, `accountId`, `type`; assert các chip hiển thị; click remove category/query; assert `router.replace` bỏ đúng parameter và request kế tiếp vẫn giữ filter không liên quan.

- [ ] **Step 2: Chạy focused test để quan sát failure**

  Run: `cd frontend && npm test -- --run src/__tests__/transactions-feature.test.tsx`

  Expected: FAIL vì chips/removal chưa có hoặc active count chưa tính query.

- [ ] **Step 3: Implement chip model và một hàm apply state chung**

  Reuse `buildTransactionsUrl` và `getCompatibleCategoryId`; mọi handler filter phải reset page, ghi URL bằng `router.replace`, rồi mirror vào `navigationState`. Label chip lấy account/category từ reference data, fallback ID nếu data chưa tải.

- [ ] **Step 4: Chuẩn hóa copy và control trong dialog**

  Thay label type hardcode bằng translation; bổ sung translation cho chip remove, query, date range, account/category và clear-all ở cả English/Japanese/Vietnamese. Giữ Category searchable, single-select, disabled khi transfer.

- [ ] **Step 5: Chạy test và commit**

  Run: `cd frontend && npm test -- --run src/__tests__/transactions-feature.test.tsx`

  ```bash
  git add frontend/src/features/transactions/TransactionsScreen.tsx frontend/src/features/transactions/components/TransactionsFilter.tsx frontend/src/i18n/translations.ts frontend/src/__tests__/transactions-feature.test.tsx
  git commit -m "feat(frontend): make transaction filters visible and removable"
  ```

### Task 4: Sửa result summary, empty state và local loading state

**Files:**
- Modify: `frontend/src/features/transactions/TransactionsScreen.tsx`
- Modify: `frontend/src/components/ui/empty-state.tsx` chỉ nếu skeleton primitive hiện tại chưa đủ để giữ layout list.
- Modify: `frontend/src/i18n/translations.ts`
- Test: `frontend/src/__tests__/transactions-feature.test.tsx`

**Interfaces:**
- Count dùng `total` từ server-side filtered result set.
- Income/expense visible summary dùng output nhóm currency của Task 1; mỗi currency là một value riêng, có nhãn scope rõ ràng để không giả vờ là aggregate toàn bộ result set.
- `total === 0` với filter active dùng `transactions.empty.noMatches`; không có filter và không có transaction dùng `transactions.noData`.
- Khi refetch mà đã có rows, giữ rows và hiển thị loading indicator cục bộ; không thay toàn trang bằng spinner.

- [ ] **Step 1: Viết test đỏ cho no-data/no-match, multi-currency summary và local loading**

  Assert no-filter empty dùng copy no-data; filtered empty dùng no-match + description; response có VND và JPY không tạo một tổng VND duy nhất; refetch giữ transaction cũ trong DOM trong lúc request pending.

- [ ] **Step 2: Chạy focused test để xác nhận fail đúng behavior**

  Run: `cd frontend && npm test -- --run src/__tests__/transactions-feature.test.tsx`

  Expected: FAIL ở các assertion mới, không sửa test để khớp implementation cũ.

- [ ] **Step 3: Implement summary/empty/loading behavior**

  Dùng `hasActiveTransactionFilters` và `summarizeVisibleTransactions`; format từng value bằng `formatMoney(..., { locale })`; thêm text scope theo translation. Chỉ render full empty state sau khi query không loading và không có error.

- [ ] **Step 4: Chạy focused tests rồi kiểm tra visual semantics bằng DOM assertions**

  Run: `cd frontend && npm test -- --run src/__tests__/transactions-feature.test.tsx src/__tests__/transaction-list-presentation.test.ts`

  Expected: PASS; test phải xác nhận status/amount/date vẫn đọc được không cần hover.

- [ ] **Step 5: Commit result-state refinement**

  ```bash
  git add frontend/src/features/transactions/TransactionsScreen.tsx frontend/src/components/ui/empty-state.tsx frontend/src/i18n/translations.ts frontend/src/__tests__/transactions-feature.test.tsx
  git commit -m "feat(frontend): clarify transaction result states"
  ```

### Task 5: Bổ sung deep-link và navigation regression coverage

**Files:**
- Modify: `frontend/src/__tests__/transactions-feature.test.tsx`
- Modify: `frontend/src/features/transactions/TransactionsScreen.tsx` chỉ khi test chứng minh URL/state precedence hoặc back-context còn lỗi.
- Modify: `frontend/src/features/transactions/components/TransactionScopedReviewSurface.tsx` chỉ khi test chứng minh collection-to-detail back navigation bị regression.

- [ ] **Step 1: Viết test đỏ cho URL-over-sessionStorage**

  Seed `navigationState` bằng filter cũ, mount với URL filter mới, assert request đầu tiên dùng URL và URL filter được giữ sau render.

- [ ] **Step 2: Viết test đỏ cho transfer/category canonicalization**

  Mount URL có `type=transfer&categoryId=...`, assert request và rendered chips không có category; switching type in dialog preserves unrelated account/query.

- [ ] **Step 3: Viết test đỏ cho review collection-to-detail back navigation**

  Activate a transaction row, assert one review dialog; click back/close, assert collection returns without nested dialogs and the list filter URL remains unchanged.

- [ ] **Step 4: Chạy focused tests, implement minimal fixes nếu test fail**

  Run: `cd frontend && npm test -- --run src/__tests__/transactions-feature.test.tsx src/__tests__/day-detail-panel.test.tsx`

  Expected: PASS with no changes to Calendar/Dashboard behavior outside the tested navigation contract.

- [ ] **Step 5: Commit regression coverage/fixes**

  ```bash
  git add frontend/src/__tests__/transactions-feature.test.tsx frontend/src/features/transactions/TransactionsScreen.tsx frontend/src/features/transactions/components/TransactionScopedReviewSurface.tsx
  git commit -m "test(frontend): cover transaction filter deep links"
  ```

### Task 6: Phase 4 verification and handoff

**Files:**
- No production changes unless verification exposes a concrete defect.

- [ ] **Step 1: Chạy toàn bộ frontend test suite**

  Run: `cd frontend && npm test -- --run`

  Expected: all existing and new tests pass; skipped tests remain explainable.

- [ ] **Step 2: Chạy typecheck/lint**

  Run: `cd frontend && npm run lint`

  Expected: `next typegen && tsc --noEmit` succeeds.

- [ ] **Step 3: Chạy production build**

  Run: `cd frontend && npm run build`

  Expected: Next production build succeeds with no new warnings that indicate a functional issue.

- [ ] **Step 4: Kiểm tra diff và phạm vi**

  Run: `git diff --check && git status --short && git diff --stat origin/feat/frontend-transaction-review-redesign...HEAD`

  Expected: chỉ có Phase 4 files/commits, không có secret, generated `next-env.d.ts`, dependency lock churn, hoặc `/Users/quymao/Documents/merpay_transactions_kakeibo.csv`.

- [ ] **Step 5: Bàn giao cho Codex review và tạo PR**

  Ghi lại focused/full verification, review findings, và limitation của summary aggregate trong PR description; push branch `feat/frontend-transaction-review-phase4` và mở PR vào `feat/frontend-transaction-review-redesign` sau khi Codex chấp nhận diff.
