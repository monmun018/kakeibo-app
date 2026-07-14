# Frontend Và Điều Hướng

## Mục đích
- Tổng hợp frontend stack và các ghi chú triển khai điều hướng.

## Phạm vi
- Bao phủ kiến trúc frontend, mô hình điều hướng, và định hướng triển khai rapid-mode.
- Không lặp lại ngữ nghĩa workflow nghiệp vụ vượt quá nhu cầu triển khai.

## Frontend stack
- Next.js App Router
- TypeScript
- Tailwind CSS
- Protected layout được xác thực ở server với AppShell client được giữ ổn định

## Ghi chú triển khai điều hướng
- Sidebar theo nhóm là mô hình điều hướng desktop chính được định hướng.
- Mobile/tablet nên tái sử dụng cùng kiến trúc thông tin thông qua drawer.
- Deep navigation nên hỗ trợ các đường dẫn lịch sử/chi tiết import.
- Việc lưu UI state được định hướng cho scroll, filters, và trạng thái sidebar.

## Ghi chú bề mặt auth
- `/` tiếp tục là entrypoint cho đăng nhập và đăng ký.
- Đăng nhập email/password vẫn là flow nền.
- Google Sign-In là flow popup bổ sung dùng Google Identity Services khi có cấu hình `NEXT_PUBLIC_GOOGLE_CLIENT_ID`.
- Browser chỉ xác thực bằng một opaque session cookie có `HttpOnly`. Next.js giữ cặp access/refresh token do backend cấp trong Redis và là bề mặt API duy nhất browser truy cập.
- Login, register, Google auth, logout và request nghiệp vụ dùng các handler same-origin `/api/auth/**` và `/api/bff/**` có allowlist. Client không đọc hoặc lưu JWT.
- Protected server layout kiểm tra Redis session trước khi render AppShell. Khi chuyển trang, shell được giữ nguyên và chỉ content boundary thay đổi.
- Locale được bootstrap từ cookie không nhạy cảm `kakeibo_locale` ngay trong server render, vì vậy HTML đầu tiên và `I18nProvider` dùng cùng ngôn ngữ, không còn hiển thị EN trước do `useEffect`.
- UI bảo mật ở profile cần phân biệt giữa:
  - user đã có mật khẩu và có thể đổi mật khẩu
  - user chỉ có Google và cần hành động "thiết lập mật khẩu" lần đầu

## Định hướng rapid capture
- Rapid mode tại `transactions/new` là mô hình tương tác frontend được định hướng.
- Batch mode có thể tiếp tục là phương án fallback trong giai đoạn chuyển tiếp.

## Ghi chú guideline UX
- Tương tác nút nên có ít nhất các trạng thái default, hover, pressed, disabled, loading, và success khi phù hợp.
- Motion và feedback nên tăng cảm giác chắc chắn trong hành động tài chính thay vì tạo nhiễu.
- Visual language ở cấp màn hình, hierarchy, và component fit nên theo policy:
  - [../../../rule/frontend-ui-ux-language-policy.md](../../../rule/frontend-ui-ux-language-policy.md)
- Notification theo policy `toast-first`: dùng `NotificationProvider` / `useNotification()` cho các thông báo success và info có tính chất tạm thời.
- Chỉ giữ alert inline cho lỗi validation, lỗi load/save gắn với một vùng cụ thể, hoặc trạng thái recovery/persistent như undo cần bám vào đúng surface hiện tại.

## Cần xác nhận
- Kế hoạch rapid mode có còn là định hướng đang áp dụng cho branch frontend hiện tại hay không.

## Tài liệu liên quan
- [navigation-and-core-ux.md](../../10_business/workflows/navigation-and-core-ux.md)
- [calendar.md](../../10_business/workflows/calendar.md)
- [color-system.md](./color-system.md)
- [dashboard-actionable-overview-spec.md](./dashboard-actionable-overview-spec.md)
- [../../../rule/README.md](../../../rule/README.md)
