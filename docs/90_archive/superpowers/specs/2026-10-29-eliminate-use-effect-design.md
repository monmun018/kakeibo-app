# Thiết kế loại bỏ 100% `useEffect` trên Frontend

**Ngày:** 2026-10-29
**Phạm vi:** Toàn bộ `frontend/src/**/*.{ts,tsx}` (37 file nguồn + 1 file test)
**Mục tiêu:** Loại bỏ hoàn toàn việc sử dụng `useEffect` trong codebase Frontend (React 19.2.8 + Next.js 16 App Router + TanStack Query v5), thay thế bằng các pattern chuẩn của React 18/19 và khóa chặt bằng bài test kiến trúc tự động.

## 1. Bối cảnh & Vấn đề

Từ React 18/19, tài liệu chính thức của React (*You Might Not Need an Effect*) khuyến nghị không sử dụng `useEffect` cho:
- **Data Fetching & Polling**: Dễ gây race condition, thiếu cache, waterfall requests và boilerplate quản lý state `loading`/`error`.
- **Derived State & Props Synchronization**: Gây render thừa (cascading renders) và dễ dẫn đến lỗi stale state.
- **User Actions / Event-driven side effects**: Nên đặt trực tiếp trong Event Handlers nơi sự kiện phát sinh.
- **External Store Subscription**: Nên sử dụng `useSyncExternalStore`.
- **DOM Node Lifecycle (Mount/Unmount)**: React 19 hỗ trợ trả về hàm cleanup trực tiếp từ Ref Callback (`ref={(node) => { ...; return () => cleanup(); }}`).

## 2. Kiến trúc thay thế (Phương án A)

### Cụm 1: Server State Fetching & Polling → `@tanstack/react-query`
Mở rộng hoặc tạo mới các module `queries.ts` trong từng feature domain:
- `features/export`: Sử dụng `useAccounts()`, `useCategories()`, `useQuery` cho danh sách lịch sử export và `useQuery` với `refetchInterval: 2000` khi job đang ở trạng thái chưa kết thúc (`PENDING` / `PROCESSING`).
- `features/backup`: Sử dụng `useQuery` cho lịch sử phục hồi (`enabled: activeTab === "history"`) và `useQuery` với `refetchInterval: 2000` cho tiến trình backup job.
- `features/banks-mufg`: Tạo `features/banks-mufg/queries.ts` (`useMufgSetup`, `useMufgRules`) và kết hợp `useAccounts()`, `useCategories()`.
- `features/import-pdf`: Tạo `features/import-pdf/queries.ts` (`usePdfImportHistory`, `usePdfImportHistoryDetail`) và kết hợp `useAccounts()`, `useCategories()`.
- `features/import-csv`: Tạo `features/import-csv/queries.ts` (`useCsvImportHistory`) và kết hợp `useAccounts()`, `useCategories()`.
- `features/mail-import`: Tạo `features/mail-import/queries.ts` (`useMailConnection`, `useMailRuns`, `useMailRunPolling`, `useMailCandidates`) kết hợp `useAccounts()`.
- `features/receipts`: Tạo `features/receipts/queries.ts` (`useReceipts`, `useReceiptCapabilities`, `useReceiptDetail`, `useReceiptDraft`) có hỗ trợ `initialData` và fallback `refetchInterval: 10000` khi SSE mất kết nối.

### Cụm 2: Derived State, Props/URL Sync & Form Reset → Render Derivation & Event Handlers
- Khởi tạo state từ URL hoặc `localStorage` trực tiếp trong lazy initializer `useState(() => ...)`.
- Dùng pattern **Adjusting state during render** của React (`if (prevKey !== currentKey) { setPrevKey(currentKey); ... }`) hoặc tính toán giá trị dẫn xuất (`useMemo`) cho các trường hợp đồng bộ props/URL (`AccountsScreen`, `TransactionsScreen`, `TransactionsFilter`, `TransactionFormFields`, `TransactionScopedReviewSurface`, `BudgetsScreen`, `MailCandidateReviewDialog`, `ReceiptReviewForm`, `MufgRulesScreen`).
- Dùng thuộc tính `values` của `react-hook-form` trong `ProfileScreen`.
- Chuyển tác vụ lưu `localStorage` / `navigationState` / invalidate query vào trực tiếp Event Handlers (`SettingsScreen`, `CalendarScreen`, `NotificationCenter`).
- Derive trạng thái mở menu/sheet theo `pathname` trong `app-shell.tsx` và `mobile-bottom-navigation.tsx`.

### Cụm 3: Browser APIs, SSE & DOM Lifecycle → `useSyncExternalStore` + React 19 Ref Callback Cleanup
- `use-is-phone.ts`, `i18n-provider.tsx`, `theme-provider.tsx`, `useReceiptEventStream.ts`: Sử dụng `useSyncExternalStore`.
- `use-page-header.ts`: Sử dụng `useLayoutEffect`.
- `login-page.tsx`, `error.tsx`, `CalendarScreen.tsx`, `ReceiptDetailScreen.tsx`, `ReceiptReviewForm.tsx`, `ReceiptImageViewer.tsx`, `TransactionsScreen.tsx`, `BudgetsScreen.tsx`, `AccountDeletionModal.tsx`: Sử dụng React 19 Ref Callback Cleanup hoặc quản lý timer trực tiếp trong hàm.

### Cụm 4: Kiểm thử & Khóa kiến trúc
- Cập nhật `transaction-review-surface.test.tsx` bỏ `React.useEffect`.
- Thêm kiểm tra tự động trong `ledger-feature-boundaries.test.ts` quét toàn bộ `frontend/src/**/*.{ts,tsx}` cấm sử dụng `useEffect`.
