# Thiết kế Kiến trúc State Management & Persistent Top Header (TanStack Query + Zustand)

- **Ngày tạo**: 2026-08-20
- **Trạng thái**: Đã phê duyệt (Approved)
- **Phạm vi**: Cài đặt nền tảng (@tanstack/react-query + zustand) + Persistent Top Header Slot trong AppShell + Chuyển đổi thí điểm màn Dashboard/Analytics.

---

## 1. Bối cảnh & Mục tiêu

### Vấn đề hiện tại
1. **Server State thủ công**: Các màn hình đang dùng tổ hợp `useState` (data, loading, error) + `useEffect` + cờ `cancelled` để fetch dữ liệu từ API qua BFF. Việc này gây lặp code, khó cache dữ liệu, không có deduplication và dễ phát sinh race condition.
2. **Header bị reload/flicker khi đổi trang**: Khung thanh ngang `CompactHeader` (chiều cao 72px, border-b) đang nằm cục bộ bên trong từng page. Khi chuyển trang, thanh header cũ bị unmount và mount lại từ đầu. Kết hợp với việc render sớm Skeleton (`if (loading) return <Skeleton />`), thanh header bị chớp/biến mất tạm thời rồi mới xuất hiện lại.

### Mục tiêu thiết kế
1. **Server state chuẩn hóa**: Áp dụng `@tanstack/react-query` v5 để quản lý fetch dữ liệu, caching, background refetching, và trạng thái loading/error.
2. **Global client state tinh gọn**: Áp dụng `zustand` v5 để quản lý global UI state (bắt đầu với Header Slot Store).
3. **Persistent Top Header (Zero Flicker)**: Đưa khung Header cố định (`h-[72px]`, `border-b`, `sticky`) lên [`AppShell`](file:///Users/quymao/dev/kakeibo-app/frontend/src/components/app-shell.tsx). Các page con truyền `title`, `controls`, `actions` lên thông qua Zustand Header Store.
4. **Thí điểm Dashboard**: Chuyển đổi màn hình Dashboard / Analytics sang kiến trúc mới làm chuẩn mực (pilot) cho các feature tiếp theo.

---

## 2. Kiến trúc & Thiết kế chi tiết

```
[ RootLayout ] (src/app/layout.tsx)
 └── QueryProvider (@tanstack/react-query)
      └── I18nProvider
           └── NotificationCenterProvider
                └── NotificationProvider
                     └── [ AppShell ] (src/components/app-shell.tsx)
                          ├── [ Sidebar ] (Persistent)
                          ├── [ Top Header 72px ] (Persistent - đọc từ useHeaderStore)
                          │    ├── Title Slot
                          │    ├── Controls Slot (vd: MonthNavigator)
                          │    └── Actions Slot (vd: Nút + Thêm)
                          └── [ Page Body ] (Scrollable)
                               └── {children} (vd: DashboardClient gọi useDashboardData + usePageHeader)
```

### 2.1. Tầng Foundation

#### Dependencies
* `@tanstack/react-query`
* `zustand`

#### QueryClient Configuration ([`src/lib/query-client.ts`](file:///Users/quymao/dev/kakeibo-app/frontend/src/lib/query-client.ts))
* Cấu hình singleton an toàn cho SSR / Hydration:
  - `staleTime`: 60.000 ms (1 phút)
  - `gcTime`: 300.000 ms (5 phút)
  - `refetchOnWindowFocus`: `false`
  - `retry`: 1

#### QueryProvider ([`src/components/query-provider.tsx`](file:///Users/quymao/dev/kakeibo-app/frontend/src/components/query-provider.tsx))
* Client component bọc `QueryClientProvider` tích hợp tại [`src/app/layout.tsx`](file:///Users/quymao/dev/kakeibo-app/frontend/src/app/layout.tsx).

---

### 2.2. Tầng Persistent Top Header (Zustand)

#### Header Store ([`src/stores/header-store.ts`](file:///Users/quymao/dev/kakeibo-app/frontend/src/stores/header-store.ts))
* Quản lý trạng thái slot:
  ```ts
  export type HeaderSlotConfig = {
    title?: ReactNode;
    controls?: ReactNode;
    actions?: ReactNode;
    hidden?: boolean;
  };
  ```
* Actions: `setHeader(config)`, `clearHeader()`.

#### Hook `usePageHeader` ([`src/hooks/use-page-header.ts`](file:///Users/quymao/dev/kakeibo-app/frontend/src/hooks/use-page-header.ts))
* Đăng ký cấu hình slot khi mount và tự động gọi `clearHeader()` khi unmount.

#### Tích hợp `AppShell` ([`src/components/app-shell.tsx`](file:///Users/quymao/dev/kakeibo-app/frontend/src/components/app-shell.tsx))
* Render khung Top Header cố định `sticky top-0 z-20 h-[72px]` phía trên khu vực `<main>`.
* **Backward Compatibility**: Chỉ render header nếu `hasHeaderContent` là `true` và `!hidden`. Các trang chưa migrate vẫn hiển thị bình thường.

---

### 2.3. Chuyển đổi màn hình Dashboard / Analytics

#### Query Key Factory & Custom Hook ([`src/features/analytics/queries.ts`](file:///Users/quymao/dev/kakeibo-app/frontend/src/features/analytics/queries.ts))
* `analyticsKeys.dashboard(month)`
* `useDashboardData(month, range)`: Bọc `useQuery`, lấy dữ liệu từ `fetchDashboardData`.

#### Refactor [`DashboardClient.tsx`](file:///Users/quymao/dev/kakeibo-app/frontend/src/features/analytics/components/DashboardClient.tsx)
* Xóa bỏ các state cục bộ `loading`, `error`, `data` và `useEffect` fetch.
* Gọi `usePageHeader(...)` để gắn Tiêu đề, `MonthNavigator`, và nút "+ Thêm giao dịch".
* `DashboardCardsSkeleton` chỉ render phần thẻ số liệu bên dưới, không can thiệp vào Header 72px.

---

## 3. Kế hoạch Kiểm thử & Xác minh

1. **Unit Tests**:
   - `header-store.test.ts`: Kiểm tra việc cập nhật và dọn dẹp state của header store.
2. **Integration Tests**:
   - `dashboard-client.test.tsx`: Cập nhật bọc `QueryProvider`, kiểm tra render dữ liệu, loading state, error state, và tương tác đổi tháng.
   - `app-shell.test.tsx` / `protected-shell.test.tsx`: Kiểm tra Top Header hiển thị chính xác các slot được truyền từ page con.
3. **Automated Verifications**:
   - `npm run lint` (Type check)
   - `npm test` (Unit & Integration tests)
   - `npm run build` (Next.js production build)
