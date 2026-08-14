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

## Tổ chức source
- Chi tiết quy tắc tổ chức source code, ranh giới feature và luồng dữ liệu BFF được quy định tại [source-organization.md](./source-organization.md).
- Các request bảo vệ từ trình duyệt đi qua module API của feature (nằm dưới `features/<feature-name>/`) thay vì gọi trực tiếp `bffRequest` dùng chung hoặc `bffFetch` từ màn hình/component.

## Ghi chú triển khai điều hướng
- Sidebar theo nhóm là mô hình điều hướng desktop chính được định hướng.
- Mobile/tablet nên tái sử dụng cùng kiến trúc thông tin thông qua drawer.
- Deep navigation nên hỗ trợ các đường dẫn lịch sử/chi tiết import.
- Việc lưu UI state được định hướng cho scroll, filters, và trạng thái sidebar.

## Ghi chú bề mặt auth
- `/` tiếp tục là entrypoint cho đăng nhập và đăng ký.
- Đăng nhập email/password vẫn là flow nền.
- Google Sign-In là flow popup bổ sung dùng Google Identity Services khi có cấu hình `NEXT_PUBLIC_GOOGLE_CLIENT_ID`.
- Google Sign-In gửi Google ID token đến Next.js Route Handler. Spring xác thực token này và chỉ trả cặp JWT của ứng dụng cho BFF phía server.
- Trình duyệt chỉ nhận cookie phiên opaque với `HttpOnly`, `SameSite=Lax`. Auth JSON không trả token; token không được lưu trong `localStorage`, `sessionStorage`, hoặc biến global của trình duyệt.
- Request được bảo vệ từ trình duyệt gọi cùng origin qua `/api/bff/*`. Next.js đọc phiên trong Redis, phối hợp single-flight khi refresh access token sắp hết hạn, rồi gọi Spring qua mạng service riêng với `Authorization: Bearer ...`.
- Request thay đổi dữ liệu tại BFF/auth bắt buộc `Origin` khớp chính xác `APP_ORIGIN`. Phiên thiếu/hết hạn trả `401` và chỉ redirect đăng nhập một lần; sự cố backend, Redis, hoặc refresh trả `503` và giữ phiên để có thể phục hồi.
- Logout xóa phiên Redis và làm hết hạn cookie opaque. Các tùy chọn UI cục bộ không thuộc auth và vẫn có thể nằm trong browser storage.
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
  - [Quy tắc ngôn ngữ thiết kế UI/UX](../../40_standards/frontend/ui-ux-language-policy.md)
- Notification theo policy `toast-first`: dùng `NotificationProvider` / `useNotification()` cho các thông báo success và info có tính chất tạm thời.
- Chỉ giữ alert inline cho lỗi validation, lỗi load/save gắn với một vùng cụ thể, hoặc trạng thái recovery/persistent như undo cần bám vào đúng surface hiện tại.

## Cần xác nhận
- Kế hoạch rapid mode có còn là định hướng đang áp dụng cho branch frontend hiện tại hay không.

## Tài liệu liên quan
- [source-organization.md](./source-organization.md)
- [navigation-and-core-ux.md](../../10_product/workflows/navigation-and-core-ux.md)
- [calendar.md](../../10_product/workflows/calendar.md)
- [color-system.md](./color-system.md)
- [dashboard-actionable-overview-spec.md](./dashboard-actionable-overview-spec.md)
- [Tiêu chuẩn repository](../../40_standards/README.md)
