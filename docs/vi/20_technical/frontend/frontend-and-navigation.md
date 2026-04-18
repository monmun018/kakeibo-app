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
- Layout ứng dụng theo kiểu protected shell

## Ghi chú triển khai điều hướng
- Sidebar theo nhóm là mô hình điều hướng desktop chính được định hướng.
- Mobile/tablet nên tái sử dụng cùng kiến trúc thông tin thông qua drawer.
- Deep navigation nên hỗ trợ các đường dẫn lịch sử/chi tiết import.
- Việc lưu UI state được định hướng cho scroll, filters, và trạng thái sidebar.

## Ghi chú bề mặt auth
- `/` tiếp tục là entrypoint cho đăng nhập và đăng ký.
- Đăng nhập email/password vẫn là flow nền.
- Google Sign-In là flow popup bổ sung dùng Google Identity Services khi có cấu hình `NEXT_PUBLIC_GOOGLE_CLIENT_ID`.
- Đăng nhập Google sẽ đổi Google ID token lấy cặp JWT nội bộ hiện có của ứng dụng ở backend, nên phần còn lại của frontend vẫn giữ nguyên cách đọc `accessToken` / `refreshToken` từ local storage.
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
