# Tiền và nghĩa vụ

Mở **Tiền và nghĩa vụ** trong menu (đường dẫn `/finance`). Trên mobile, mở menu **Thêm**.

## Thẻ và sao kê

Chọn **Thiết lập thẻ tín dụng**, tài khoản thẻ, ngày chốt kỳ và ngày thanh toán. Preview hiển thị số dư hiện tại; lịch sử trước ngày bắt đầu chỉ trở thành dư nợ hoặc tiền có sẵn, không sinh thêm giao dịch tiền.

**Chốt kỳ tiếp theo** lấy giao dịch đã ghi sổ trong kỳ, bỏ qua pending. Thanh toán thẻ chuyển tiền từ tài khoản ngân hàng/tiền mặt sang thẻ; phí được ghi thành chi phí riêng. Tiền trả dư giữ thành credit, các kỳ được phân bổ theo hạn trả cũ nhất. **Mở lại kỳ** trước khi sửa giao dịch thuộc sao kê đã chốt. Nếu lịch sử trước ngày bắt đầu thay đổi, mở lại kỳ đầu rồi đối soát dư nợ chuyển sang; thao tác này không tạo tiền mới.

## Vay và cho vay

**Thêm khoản vay / cho vay** ghi người đối ứng, hướng vay, tiền tệ, tiền gốc và ngày. Tạo khoản mới có giải ngân sẽ ghi tiền vào/ra ví; chọn khoản tồn đầu kỳ để chỉ theo dõi nghĩa vụ hiện có. Dùng số gốc đầu kỳ bằng 0 nếu muốn liên kết từng giao dịch giải ngân cũ, tránh tính nợ hai lần. Trả/thu gốc giảm nghĩa vụ; phí/lãi được phân loại riêng. Chỉ lưu trữ khoản đã hết gốc.

## Nộp/rút và đối soát

**Nộp / rút tiền** chuyển tiền giữa hai tài khoản cùng tiền tệ. **Đối soát số dư** so sánh tiền thực tế với số dư đã ghi sổ đến ngày hiện tại. Pending và giao dịch tương lai được hiển thị riêng. Chênh lệch khác 0 cần lý do; chênh lệch bằng 0 chỉ lưu mốc kiểm tra. Tiền gốc, chuyển tiền và điều chỉnh không phải thu nhập kiếm được hay chi tiêu.

## Sửa lịch sử và hoàn tác

**Phân loại lại giao dịch** tìm một giao dịch cũ đã ghi sổ, xem preview, rồi chuyển thành thanh toán thẻ, tiền gốc vay/cho vay, chuyển tiền hoặc điều chỉnh. Giữ nguyên ID và nguồn. Giao dịch nguồn đang khóa hoặc thuộc kỳ đã chốt phải được xử lý nguồn/mở kỳ trước. Không tự phân loại lại hàng loạt.

Có nút **Đảo giao dịch** trong lịch sử khoản vay, thẻ, mốc đối soát và lịch sử chuyển tiền/phân loại lại. Preview cho thấy tác động trước khi xác nhận. Đảo chuyển đổi trả lại giao dịch thông thường, cho phép chỉnh sửa tiếp; dấu vết thao tác vẫn được giữ. Nghĩa vụ có thanh toán phụ thuộc phải đảo theo thứ tự hợp lệ.

Khi dữ liệu đã thay đổi ở tab khác, form giữ nội dung, cập nhật phiên bản và yêu cầu preview lại. Lỗi mạng chưa rõ đã ghi nhận hay chưa cho phép gửi lại cùng khóa để tránh tạo trùng.

## Backup và cấu hình

Backup schema 3 thêm `finance.json`, có checksum và kiểm tra quan hệ giữa tiền, nghĩa vụ, receipt và link. Hỗ trợ đọc schema 1/2 cũ. Clean restore khôi phục cả lịch sử tài chính. Merge (kể cả backup cũ) chỉ hỗ trợ khi sổ tài chính đích trống, quan hệ tiền/currency/account phù hợp; xung đột bị hủy nguyên tử. Merge cập nhật số dư từ baseline đích và ledger kết hợp. Sau restore, các mốc đối soát và carry được đánh dấu cần kiểm tra lại.

Migration `V46__finance_workflows.sql` mở rộng loại giao dịch và thêm ba bảng tài chính. `app.finance.time-zone` (biến môi trường `APP_FINANCE_TIME_ZONE`) mặc định `Asia/Tokyo`; ngày nghiệp vụ được tính riêng với UTC lưu trữ. Không hỗ trợ FX, tự tính lãi hoặc tự phân loại dữ liệu cũ.

## Ảnh minh họa

Ảnh sử dụng dữ liệu giả trong fixture trình duyệt, không phải dữ liệu tài chính thật.

![Desktop](desktop.png)

![Preview đối soát](preview.png)

![Mobile](mobile.png)
