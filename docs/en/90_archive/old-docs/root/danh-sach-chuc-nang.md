# Danh sách chức năng Kakeibo

## 1. Xác thực và người dùng
- Đăng ký, đăng nhập, làm mới token.
- Quên mật khẩu/đặt lại mật khẩu.
- Lấy và cập nhật thông tin hồ sơ người dùng (`/users/me`).
- Phân quyền cơ bản theo vai trò người dùng.

## 2. Quản lý tài khoản tài chính
- Tạo/sửa/xóa tài khoản (ví, ngân hàng, thẻ...).
- Theo dõi số dư hiện tại và số dư khởi tạo.
- Hỗ trợ style hiển thị tài khoản (màu/icon).

## 3. Giao dịch
- Tạo giao dịch thu/chi.
- Danh sách và lịch sử giao dịch.
- Phân loại giao dịch theo danh mục.
- Hỗ trợ nghiệp vụ chuyển khoản (transfer-aware ledger model).

## 4. Danh mục chi tiêu
- Quản lý danh mục thu/chi.
- Gán style danh mục (màu/icon) để hiển thị trực quan.

## 5. Ngân sách (Budgets)
- Tạo và quản lý ngân sách theo kỳ/tháng.
- Theo dõi mức sử dụng ngân sách theo danh mục.

## 6. Import giao dịch
- Import giao dịch từ PDF.
- Quy trình import gồm: bắt đầu import, lịch sử import, xem chi tiết từng file import.
- Có cơ chế phiên import và xử lý xung đột dữ liệu import.

## 7. Dashboard và báo cáo
- Trang Dashboard phân tích dòng tiền (đang ở trạng thái beta).
- KPI tổng quan: thu nhập, chi tiêu, ròng, số dư.
- Biểu đồ dòng tiền theo ngày.
- Phân tích theo danh mục (donut chart).
- Tổng hợp số dư theo tài khoản.

## 8. Lịch (Calendar)
- Trang lịch để xem giao dịch theo ngày.
- Nền tảng cho các pha mở rộng UX lịch theo tài liệu kiến trúc.

## 9. Điều hướng và trải nghiệm sử dụng
- Sidebar theo nhóm chức năng (Overview, Ledger, Tools).
- Mục thao tác nhanh “Tạo giao dịch mới”.
- Breadcrumb theo route.
- Hỗ trợ đa ngôn ngữ trên giao diện.

## 10. Vận hành hệ thống
- Health check endpoint.
- Global exception handler trả lỗi API nhất quán.
- Cấu hình bảo mật (JWT, CORS, Spring Security).
- Flyway migration cho quản lý thay đổi schema DB.

## 11. OCR hóa đơn/biên lai (レシートOCR)
- Đã chính thức hóa đặc tả chức năng theo 3 mức:
  - 機能要求
  - 概要設計・UX設計
  - 詳細設計
- Luồng mục tiêu: upload ảnh hóa đơn -> OCR/parse -> review draft -> confirm tạo giao dịch theo cơ chế exactly-once.
- Có lưu audit dữ liệu parse (raw text/parsed/confidence) để debug và cải tiến chất lượng.
- Trạng thái hiện tại: **đã chốt thiết kế chính thức, đang chờ triển khai code**.
- Tài liệu chuẩn: `docs/architecture/19-receipt-ocr-official-spec.md`.
