# Quy Tắc Thành Phần UI Dùng Chung Và Đa Ngôn Ngữ (i18n)

## 1. Mục đích và Phạm vi

Tài liệu này là nguồn chuẩn cho hai quy tắc bắt buộc ở frontend (`frontend/src/`):
1. Tái sử dụng các thành phần UI dùng chung dưới `frontend/src/components/ui/*`.
2. Đảm bảo đối ứng đa ngôn ngữ đầy đủ 3 ngôn ngữ (`en`, `ja`, `vi`) cho mọi bề mặt giao diện.

Xem cùng [Ngôn ngữ thiết kế UI/UX](ui-ux-language-policy.md) và [Kiến trúc boundary, BFF và kiểm thử frontend](architecture-and-verification-policy.md).

---

## 2. Quy tắc Thành phần UI Dùng Chung (`components/ui/*`)

### Danh mục primitive chuẩn hiện hành
- **Action & Control**: `Button`, `buttonClassName` (`button.tsx`), `ActionMenu` (`action-menu.tsx`), `ToggleSwitch` (`toggle-switch.tsx`), `SegmentedTabs` (`segmented-tabs.tsx`).
- **Form Field**: `TextField`, `SelectField`, `TextareaField`, `fieldControlClassName` (`field.tsx`).
- **Layout & Framing**: `DialogShell` (`dialog-shell.tsx`), `Surface` (`surface.tsx`), `PageHeader` (`page-header.tsx`), `CompactHeader` (`compact-header.tsx`), `MonthNavigator` (`month-navigator.tsx`).
- **Finance & State**: `TransactionRow` (`transaction-row.tsx`), `BudgetProgress` (`budget-progress.tsx`), `MoneyText` (`money-text.tsx`), `Badge` (`badge.tsx`), `EmptyState`, `LoadingState` (`empty-state.tsx`), `Skeleton` (`skeleton.tsx`).

### Quy tắc bắt buộc
- Các form, dialog, toolbar và danh sách `MUST` tái sử dụng shared UI primitives từ `components/ui/*` (như `Button` / `buttonClassName`, `TextField`, `SelectField`, `TextareaField`, `EmptyState`, `TransactionRow`, `BudgetProgress`) thay vì tự viết `<button>`, `<input>`, `<select>` hoặc `<textarea>` với class thủ công rời rạc.
- `SelectField` là primitive bắt buộc duy nhất cho dropdown chọn 1 giá trị: `features/**` `MUST NOT` sử dụng thẻ `<select>` thô (được kiểm tra tự động bởi `frontend/src/__tests__/shared-ui-adoption.test.ts`). Dùng `size="sm"` (`36px`, `rounded-[12px]`) cho toolbar/filter và `size="md"` (`44px`, `rounded-[14px]`) cho form/dialog.
- Không sao chép các chuỗi class focus ring, border, radius hay disabled state khỏi primitive; nếu cần gắn style button lên thẻ `<Link>` hoặc trigger đặc biệt, dùng `buttonClassName(...)` hoặc `fieldControlClassName`.
- Khi primitive mặc định xung đột với mental model của màn hình (theo [Ngôn ngữ thiết kế UI/UX §13](ui-ux-language-policy.md#13-component-dùng-chung-không-quyết-định-ngôn-ngữ-màn-hình)), `SHOULD` mở rộng variant chính thức hoặc tạo composition nhẹ trên nền primitive thay vì bỏ qua design system.
- `components/ui/*` `MUST` giữ trạng thái presentation-only: không import từ `features/*`, không gọi BFF và không chứa logic nghiệp vụ (được kiểm tra tự động bởi `frontend/src/__tests__/frontend-source-boundaries.test.ts` và `frontend/src/__tests__/shared-ui-adoption.test.ts`).

---

## 3. Quy tắc Đa Ngôn Ngữ 3 Ngôn Ngữ (`en` / `ja` / `vi`)

### Kiến trúc hiện hành
- Bộ ngôn ngữ được hỗ trợ bắt buộc: `en` (English, `defaultLocale`), `ja` (日本語), `vi` (Tiếng Việt).
- Từ điển đặt theo từng locale tại `frontend/src/i18n/locales/en.ts`, `frontend/src/i18n/locales/ja.ts` và `frontend/src/i18n/locales/vi.ts`, được gom và export tại `frontend/src/i18n/translations.ts`.
- Toàn bộ client component tiêu thụ bản dịch qua `I18nProvider` và hook `useI18n()` (`t(key, params)`) tại `frontend/src/components/i18n-provider.tsx`.

### Quy tắc bắt buộc
- **Không hardcode UI text**: Mọi tiêu đề, nhãn form, placeholder, nút bấm, thông báo toast, trạng thái rỗng, label điều hướng và mô tả lỗi hướng người dùng cuối `MUST` đi qua `t(...)`.
- **Đồng bộ cả 3 ngôn ngữ**: Khi thêm mới, đổi tên hoặc xóa bất kỳ key dịch nào, bắt buộc cập nhật đồng thời cả `en.ts`, `ja.ts` và `vi.ts` với cấu trúc key lồng nhau giống hệt nhau và giá trị chuỗi không rỗng.
- **Tách transport khỏi localization**: Tầng `bffRequest` không nhận `t` và không tự dịch thông điệp; việc chuyển mã lỗi ổn định từ server sang text hiển thị phải thực hiện tại controller/presentation bằng `presentApiError(error, t)` (xem [Frontend & BFF](../../../knowledge/architecture/frontend-and-bff.md)).
- **Kiểm tra tự động**: `frontend/src/__tests__/i18n-translations.test.ts` đối soát toàn bộ cây key lồng nhau và đảm bảo không có key bị thiếu, dư hoặc chuỗi rỗng trên cả 3 locale `en`, `ja`, `vi`.
