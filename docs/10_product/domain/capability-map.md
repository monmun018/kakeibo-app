# Bản Đồ Capability

## Mục đích
- Cung cấp danh sách ngắn gọn về các capability hiện tại của sản phẩm.
- Tách biệt capability đã bàn giao với capability mới bàn giao một phần hoặc còn mang tính tạm thời.

## Phạm vi
- Tập trung vào tính năng hiển thị cho người dùng và hành vi sản phẩm.
- Không đi vào chi tiết triển khai kỹ thuật.

## Các capability cốt lõi đã bàn giao

### Identity và người dùng
- Đăng ký, đăng nhập, làm mới token.
- Quên mật khẩu và đặt lại mật khẩu.
- Đọc và cập nhật hồ sơ hiện tại.

### Accounts
- Tạo, cập nhật, và xóa account.
- Hiển thị balance snapshot hiện tại.
- Cấu hình icon và màu sắc.

### Categories
- Tạo, cập nhật, liệt kê, và xóa category thu/chi.
- Tùy biến category bằng icon và màu sắc.

### Transactions
- Tạo khoản thu và chi.
- Tạo chuyển khoản giữa các account.
- Cập nhật và xóa entry.
- Liệt kê transaction có hỗ trợ lọc.
- Xem lại transaction trong các góc nhìn theo lịch.

### Budgets
- Thiết lập ngân sách hàng tháng theo category.
- Xem số đã chi, còn lại, và phần trăm sử dụng.

### Reporting
- Tổng quan theo tháng theo tiền tệ và category.
- Reporting theo lịch tháng và lịch ngày.

### Import
- Xem trước các dòng PDF được hỗ trợ trước khi commit.
- Commit các dòng import đã chọn vào ledger.
- Xem lịch sử import và chi tiết.

## Các capability bàn giao một phần hoặc còn hạn chế

### Dashboard
- Dashboard phân tích đã tồn tại nhưng vẫn dùng hành vi mock/beta trong codebase hiện tại.

### Receipt OCR
- Luồng đầu cuối đã tồn tại về mặt ý tưởng và một phần trong code.
- Mức sẵn sàng production vẫn chưa hoàn tất.

### Các profile PDF import
- Suica là profile parser được triển khai rõ ràng nhất.
- Pasmo và Icoca vẫn chưa hoàn thiện.

### Cải tiến điều hướng
- IA có thể mở rộng và grouped navigation đã được thiết kế.
- Một số công cụ dự kiến và hành vi lưu trạng thái điều hướng vẫn mới ở mức một phần.

## Phạm vi tương lai
- Chia sẻ hộ gia đình và role phong phú hơn.
- Giao dịch lặp lại.
- Savings goals.
- Tích hợp ứng dụng di động.
- Analytics nâng cao.
- Cải thiện chất lượng OCR nâng cao.
- Automation trong mục Tools.

## Tài liệu liên quan
- [domain-overview.md](domain-overview.md)
- [roadmap-and-future-scope.md](../roadmap/roadmap-and-future-scope.md)
- [product-gaps-and-known-limitations.md](../business-rules/product-gaps-and-known-limitations.md)
