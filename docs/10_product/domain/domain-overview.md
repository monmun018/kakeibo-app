# Tổng Quan Domain

## Mục đích
- Tóm tắt domain sản phẩm bằng ngôn ngữ nghiệp vụ.
- Xác định các vùng nghiệp vụ chính mà không đi vào thiết kế mức code.

## Phạm vi
- Bao phủ các vùng sản phẩm hiện có trong repository.
- Loại trừ chi tiết API thấp tầng, package, persistence, và deployment.

## Mục tiêu cốt lõi của sản phẩm
Kakeibo là ứng dụng quản lý chi tiêu gia đình, tập trung vào việc ghi nhận dòng tiền rõ ràng, xem lại mô hình chi tiêu, và giúp người dùng tin cậy vào ledger của mình.

## Các vùng nghiệp vụ chính

### Identity và quyền truy cập người dùng
- Đăng ký, đăng nhập, làm mới token, đặt lại mật khẩu.
- Quản lý hồ sơ người dùng hiện tại.
- Cung cấp ranh giới sở hữu cho toàn bộ dữ liệu theo người dùng.

### Accounts
- Biểu diễn tiền mặt, tài khoản ngân hàng, ví điện tử, thẻ, và các ví tương tự.
- Chứa các thuộc tính hiển thị như icon và màu sắc.
- Hiển thị balance snapshot dễ đọc cho người dùng.

### Categories
- Tổ chức các khoản thu và chi.
- Hỗ trợ nhãn do người dùng tự định nghĩa và cấu trúc cha-con tùy chọn.

### Transactions
- Ghi nhận các luồng thu, chi, chuyển khoản, số dư đầu kỳ, và điều chỉnh.
- Là nguồn sự thật nghiệp vụ cho dòng tiền.
- Hỗ trợ lịch sử, lọc, và xem lại theo lịch.

### Budgets
- Định nghĩa mục tiêu ngân sách hàng tháng theo category.
- So sánh mục tiêu với chi tiêu thực tế.

### Reporting
- Hiển thị tổng quan theo tháng, tổng theo category, và các góc nhìn dạng lịch.
- Trình bày các summary tối ưu cho đọc, được suy ra từ dữ liệu ledger.

### Import
- Cho phép người dùng xem trước và xác nhận transaction được trích xuất từ các file PDF được hỗ trợ.
- Hỗ trợ parser hiện vẫn mới ở mức một phần và đang tiếp tục hoàn thiện.

### Receipt OCR
- Cho phép người dùng tải ảnh hóa đơn lên, xem dữ liệu draft đã parse, và xác nhận ledger entry cuối cùng.
- Phần triển khai hiện đã tồn tại nhưng chưa sẵn sàng production.

### Notifications
- Hộp thư thông báo trong ứng dụng (in-app notification inbox) đã bàn giao, lưu trữ bền vững trong PostgreSQL, phân tách theo tài khoản người dùng (account-scoped), và được chiếu bất đồng bộ từ các sự kiện nghiệp vụ (event-projected).
- Nhận diện sự kiện từ receipt ready, mail import candidate ready, hoàn tất/thất bại export/backup, và cảnh báo ngưỡng ngân sách (budget thresholds 80%/100%).
- Thời gian lưu trữ mặc định 90 ngày (`NOTIFICATION_RETENTION_DAYS`), hỗ trợ đánh dấu đã đọc (read) và ẩn thông báo (dismiss).
- Frontend tách riêng polling số lượng chưa đọc (`unread-count`) và chỉ tải trang danh sách khi mở drawer; các hành động chuyển hướng được resolve nội bộ an toàn.

## Quan hệ trong domain
- Một người dùng sở hữu accounts, categories, budgets, transactions, imports, receipts, và notifications.
- Transaction tham chiếu tới một account và tùy chọn một category.
- Chuyển khoản tạo ra cặp outflow/inflow giữa hai account.
- Budget so sánh chi tiêu theo category với mục tiêu theo tháng.
- Reporting đọc từ dữ liệu transaction định hướng ledger và các snapshot.
- Notifications được chiếu bất đồng bộ từ các sự kiện của receipt, mail import, export và budget.

## Ranh giới sản phẩm hiện tại
- Chia sẻ hộ gia đình và role nâng cao là phạm vi tương lai.
- Savings goals và analytics phong phú hơn là phạm vi tương lai.
- Thông báo qua push (web/mobile push), email, SMS, và tùy chọn thông báo theo danh mục (per-category notification preferences) là phạm vi tương lai.

## Tài liệu liên quan
- [capability-map.md](capability-map.md)
- [ledger-rules.md](../business-rules/ledger-rules.md)
- [domain-terms.md](domain-terms.md)
