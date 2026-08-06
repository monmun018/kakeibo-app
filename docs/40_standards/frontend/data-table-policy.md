# Quy Tắc Thiết Kế Bảng Dữ Liệu Frontend

## Mục đích

- Xác định khi nào và cách frontend nên dùng bảng dữ liệu.
- Giữ các flow nhiều dữ liệu dễ sử dụng mà không biến màn hình tài chính cá nhân thành giao diện quản trị chung chung.
- Cung cấp checklist cho giao dịch, import, OCR, ngân sách, tài khoản và công cụ vận hành.

## Trạng thái

Đây là nguồn chuẩn cho hành vi và UX cấp bảng. Dùng cùng [Ngôn ngữ thiết kế UI/UX](ui-ux-language-policy.md) và [Thông báo frontend](notification-policy.md).

## Thuật ngữ chuẩn tắc

- `MUST`: hành vi mặc định bắt buộc.
- `SHOULD`: hành vi ưu tiên, chỉ bỏ qua khi có lý do rõ ràng.
- `MUST NOT`: mặc định không được phép.

## Khi nào dùng bảng

- Dùng bảng khi người dùng cần so sánh theo cột, scan dữ liệu có cấu trúc, sắp xếp, lọc, export hoặc thao tác hàng loạt.
- Không dùng bảng chỉ vì dữ liệu có dạng danh sách.
- Màn hình tài chính cá nhân như lịch sử giao dịch `SHOULD` ưu tiên feed/list, trừ khi so sánh cột hoặc thao tác hàng loạt là nhiệm vụ chính.
- Màn hình vận hành như review import, OCR, đối soát hoặc debug có thể dùng bảng dày hơn.

## Quy tắc cốt lõi

### 1. Tìm kiếm và bộ lọc

- Bảng dài hơn một màn hình `SHOULD` có tìm kiếm nhanh.
- Tìm kiếm `SHOULD` hỗ trợ các trường liên quan đến nhiệm vụ như ghi chú, danh mục, tài khoản, người nhận, số tiền và ngày.
- Bộ lọc đang áp dụng `MUST` hiển thị gần bảng và có thể gỡ mà không mở modal.
- Thay đổi bộ lọc `SHOULD` cập nhật kết quả ngay hoặc hiển thị loading rõ ràng.

### 2. Giữ ngữ cảnh khi cuộn

- Bảng lớn `SHOULD` giữ header cột khi cuộn dọc.
- Khi cuộn ngang, `SHOULD` giữ cột định danh chính như ngày giao dịch, dòng file hoặc tài khoản.
- Vùng cố định và vùng cuộn `MUST` có đường phân tách nhẹ.

### 3. Bố cục cột

- Text `SHOULD` căn trái.
- Tiền, số lượng và phần trăm `SHOULD` căn phải và dùng tabular numerals khi có.
- Ngày giờ `SHOULD` dùng định dạng và căn chỉnh nhất quán trong cùng bảng.
- Header `MUST` khác biệt rõ với cell bằng weight, chiều cao, nền hoặc border.
- Giá trị quan trọng `MUST NOT` chỉ xuất hiện khi hover.

### 4. Chiều rộng và khả năng hiển thị

- Nội dung dài `SHOULD` quy định rõ cách truncate, wrap hoặc resize.
- Bảng vận hành có nội dung biến đổi nên hỗ trợ resize cột.
- Chỉ cho phép tùy chỉnh cột khi có nhiều cột tùy chọn hoặc nhiều workflow khác nhau.
- Saved view `SHOULD` nhớ cột hiển thị, sort, filter và số dòng mỗi trang.

### 5. Sắp xếp

- Cột có thể sort `MUST` hiển thị chiều sort hiện tại và truy cập được bằng bàn phím.
- Sort mặc định `SHOULD` phù hợp nhiệm vụ:
  - lịch sử giao dịch: mới nhất trước;
  - review import: thứ tự file hoặc confidence cao nhất trước;
  - ngân sách: mức rủi ro hoặc tỷ lệ đã chi trước khi mục tiêu là giám sát.
- Không reset sort và filter sau cập nhật inline nhỏ nếu dữ liệu không thay đổi vị trí có ý nghĩa.

### 6. Thao tác hàng loạt

- Bulk action `MUST` chỉ xuất hiện sau khi chọn hoặc trong toolbar phụ rõ ràng.
- Hành động phá hủy `MUST` yêu cầu xác nhận và nêu số dòng bị ảnh hưởng.
- Tác vụ dài `SHOULD` hiển thị tiến độ; tác vụ có thể hoàn tác `SHOULD` cung cấp undo theo notification policy.
- Selection `MUST` dễ hiểu khi phân trang, lọc và sort.

### 7. Chỉnh sửa inline

- Chỉ dùng cho sửa nhanh, rủi ro thấp như danh mục, ghi chú, trạng thái hoặc mapping import.
- Thay đổi rủi ro cao như số tiền, cấu trúc transfer hoặc định danh giao dịch `SHOULD` dùng form tập trung hoặc bước xác nhận.
- Validation `MUST` nằm gần cell hoặc row đang sửa.
- Save/cancel hoặc commit-on-blur `SHOULD` rõ ràng và có khả năng phục hồi đáng tin cậy.

### 8. Export

- Bảng phục vụ review hoặc báo cáo `SHOULD` hỗ trợ export khi có nhu cầu hợp lý.
- Export `MUST` nói rõ phạm vi: dòng đã chọn, dòng đã lọc, trang hiện tại hay toàn bộ kết quả.
- Mặc định `SHOULD` giữ filter và cột đang hiển thị.
- Export lớn `SHOULD` có tiến độ hoặc thông báo hoàn tất bất đồng bộ.

### 9. Loading, empty và error

- Loading `SHOULD` dùng skeleton row khớp cấu trúc cột cuối cùng.
- Không dùng spinner toàn trang khi chỉ body của bảng đang tải.
- Empty state `SHOULD` phân biệt không có dữ liệu với không có kết quả do filter.
- Lỗi cục bộ `SHOULD` gắn với vùng bảng và cung cấp retry khi có thể.

### 10. Phân trang và tải vô hạn

- Dùng phân trang khi cần tổng số, selection ổn định, export hoặc điều hướng chính xác.
- Chỉ dùng load-more/infinite loading cho feed duyệt nội dung, nơi vị trí và tổng số ít quan trọng.
- Control phân trang `MUST` hiển thị phạm vi hiện tại, tổng số khi biết và số dòng mỗi trang khi hữu ích.
- Tránh từ ngữ kiểu admin như `page size` trên màn hình consumer.

### 11. Dòng dữ liệu phức tạp

- Dùng row hai dòng hoặc expandable detail thay vì thêm nhiều cột ít giá trị.
- Nội dung chính `MUST` scan được mà không mở chi tiết.
- Nội dung mở rộng `SHOULD` tránh card lồng nhau nếu không đại diện cho sub-record riêng.

### 12. Accessibility và mobile

- Control `MUST` truy cập được bằng bàn phím.
- Sort, selection và row action `MUST` có label hoặc accessible text.
- Trên màn hình hẹp, bảng `SHOULD` chuyển thành list/card-row khi so sánh ngang không thiết yếu.
- Nếu bắt buộc cuộn ngang trên mobile, phải có dấu hiệu rõ và giữ cột chính khi khả thi.

## Mặc định cho Kakeibo

- `transactions`: ưu tiên feed/list; chỉ dùng bảng cho review nâng cao, import, đối soát hoặc export.
- `budgets`: có thể dùng bảng hoặc compact row khi so sánh danh mục, ngân sách, đã chi, còn lại và trạng thái.
- `accounts`: ưu tiên row/card; chỉ dùng bảng khi so sánh đa tiền tệ là nhiệm vụ chính.
- Receipt OCR và import PDF/CSV: phù hợp với bảng vận hành; ưu tiên sửa category/status inline, confidence, validation và bulk confirm.
- `reports`: hỗ trợ export, căn số rõ và giữ filter hiện tại.

## Anti-pattern

- Biến mọi màn hình lịch sử thành spreadsheet dày đặc.
- Thanh tìm kiếm/lọc lấn át nội dung bảng.
- Số tiền căn trái trong cột có độ rộng khác nhau.
- Row action chỉ dùng được khi hover.
- Bulk delete luôn hiển thị như hành động chính.
- Empty state trông như lỗi hệ thống.
- Export âm thầm bỏ qua filter hoặc xuất nhiều dòng hơn người dùng dự kiến.
- Inline edit lưu âm thầm mà không validation, feedback hoặc recovery.

## Checklist review

- Bảng có thực sự phù hợp hơn feed/list không?
- Search và filter có nhanh, dễ thấy và dễ gỡ không?
- Header và cột chính có giữ ngữ cảnh khi cuộn không?
- Text, tiền, ngày và trạng thái có dễ scan không?
- Selection có rõ khi sort, filter và phân trang không?
- Bulk action phá hủy có xác nhận và khả năng phục hồi không?
- Inline edit có giới hạn ở field rủi ro thấp và có validation không?
- Export có đúng phạm vi người dùng mong đợi không?
- Loading, empty và error có giữ cấu trúc bảng không?
- Mobile có dùng được mà không phụ thuộc hover không?
