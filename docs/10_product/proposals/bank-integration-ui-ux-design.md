# Thiết kế UI/UX: nhập sao kê ngân hàng

> **Trạng thái:** Đã triển khai trên nhánh `feat/frontend-bank-redesign`, PR #127.
> **Phạm vi:** Hub `/banks`, import `/banks/mufg/import`, rules `/banks/mufg/rules`.

## Phạm vi sản phẩm

Hiện chỉ hỗ trợ nhập CSV MUFG Direct vào tài khoản MUFG / JPY. Việc đăng ký tài khoản không tạo kết nối trực tiếp tới ngân hàng. Số dư hiển thị là số dư trong sổ chi tiêu, không phải số dư được đồng bộ thời gian thực.

Điều hướng giữ mục `銀行連携` trỏ tới `/banks`; `/banks/mufg` dùng lại cùng màn hình để giữ tương thích. Tiêu đề và điều hướng quay lại nằm trong header AppShell.

## Các vấn đề phát hiện khi review PR #127

| Vấn đề | Ảnh hưởng | Cách sửa |
| --- | --- | --- |
| Badge `連携中` và thẻ trạng thái kết nối khi API chỉ trả readiness cho CSV | Gây hiểu nhầm tài khoản đang đồng bộ trực tiếp | Bỏ trạng thái kết nối, giải thích rõ nhập CSV thủ công |
| Ba thẻ thống kê lặp thông tin tài khoản; tổng số dư gắn đơn vị của tài khoản đầu | Chiếm diện tích trước nội dung chính và tạo giả định cộng tiền tệ | Bỏ hàng KPI; số tài khoản nằm cạnh tiêu đề, số dư nằm tại từng tài khoản |
| Nhiều nút xanh primary trên cùng màn hình | Hành động chính cạnh tranh nhau | Primary import ở AppShell; thao tác từng tài khoản dùng secondary/ghost |
| Card lồng vùng số dư, lặp tên ngân hàng và badge MUFG | Tăng nhiễu thị giác | Danh sách tài khoản chia bằng đường phân cách, số dư căn phải trên desktop |
| Tên tài khoản dài, heading/action không wrap; nhiều chữ 10–12px | Khó đọc và dễ tràn trên điện thoại | Cho phép xuống dòng, metadata 14px, thao tác hub tối thiểu cao 44px |
| Import và rules lặp tiêu đề với AppShell | Mất diện tích và tạo hai cấp tiêu đề giống nhau | Chỉ giữ mô tả tác vụ trong nội dung |
| Tải setup thất bại nhưng import báo chưa có tài khoản | Hướng người dùng tạo tài khoản không cần thiết | Tách lỗi tải khỏi empty state và cung cấp nút thử lại |
| Chọn file xong vẫn ghi “chọn file”; file nhỏ hiển thị 0 KB | Phản hồi thiếu rõ ràng | Đổi nhãn thành “đổi file”, hiển thị ít nhất 1 KB và trạng thái “đã chọn” |
| Preview thiếu đường quay lại chỉnh file/tài khoản | Phải rời trang hoặc tải lại | Thêm nút quay lại, giữ file và tài khoản, xóa preview cùng chỉnh sửa cũ |
| Trang thành công dẫn tới toàn bộ giao dịch | Mất ngữ cảnh tài khoản vừa nhập | Giữ `accountId` trên liên kết tới lịch sử |
| Dòng trùng bị giảm opacity cả nội dung | Giảm khả năng đọc khi đối chiếu | Giữ badge trùng và nền phân biệt, bỏ giảm opacity |

## Bố cục sau sửa

- Hub: giải thích nhập thủ công → danh sách tài khoản → liên kết tự động phân loại.
- Mỗi tài khoản: tên và ngân hàng/tiền tệ → số dư sổ chi tiêu → nhập sao kê / lịch sử giao dịch.
- Empty state: một CTA tạo tài khoản MUFG có sẵn provider, loại tài khoản và JPY.
- Import: chỉ báo hai bước → chọn CSV và cấu hình → preview có tên file/tài khoản → đăng ký → kết quả.
- Preview giữ bảng trên desktop vì cần đối chiếu, sửa và chọn hàng loạt; điện thoại dùng card theo data-table-policy.
- Rules: một mô tả tác vụ cùng nút thêm rule; giữ logic phân loại/vận chuyển dữ liệu hiện có.

## Nguyên tắc thị giác và accessibility

Dùng UI/UX Pro Max để kiểm tra phân cấp, trạng thái, focus, kích thước vùng bấm và responsive. Giữ bộ màu forest/neutral, font và token hiện có của Kakeibo; không áp bảng màu hoặc font mới từ kết quả gợi ý tự động.

Nhãn điều hướng desktop giữ 14px. Hub không dùng trạng thái xanh nếu không có dữ liệu kết nối thật. Link thao tác từng tài khoản có accessible name chứa tên tài khoản. Loading có thông báo cho screen reader và tôn trọng reduced motion. Vùng nhập file có tên truy cập; nút xóa file có vùng bấm 44px.

## Kiểm chứng và giới hạn

- Vitest: điều hướng theo tài khoản, readiness không giả lập trạng thái kết nối, empty state, lỗi setup, chọn file, preview, quay lại sửa file và các hành vi import/rules đã có.
- Type-check và production build theo script frontend.
- Kiểm tra thị giác bằng component thật với API giả lập; không thay thế kiểm thử kết nối backend/ngân hàng thật.
- Hỗ trợ ngân hàng khác và đồng bộ qua API là phạm vi tương lai, chưa có trong thay đổi này.

### Ảnh review

Ảnh chụp component thật trong harness độc lập, dùng dữ liệu giả lập và header tối giản; không phải ảnh toàn bộ AppShell đang kết nối backend. Đã kiểm tra hub/import/rules tại 375×812, 812×375 và 1440×1000; dark mode tại 375×812, không tràn ngang.

| Hub trước | Hub sau |
| --- | --- |
| ![Hub trước review](assets/bank-integration-review/hub-before.png) | ![Hub sau review](assets/bank-integration-review/hub-after.png) |

| Hub trên điện thoại, dark mode | Import trên điện thoại |
| --- | --- |
| ![Hub dark mode](assets/bank-integration-review/hub-mobile-dark.png) | ![Import mobile](assets/bank-integration-review/import-mobile.png) |

Lần kiểm tra 2026-09-05: 910 test pass, 7 skipped; `npm run lint` pass; `npm run build -- --webpack` pass. Dùng Webpack do Turbopack không chấp nhận symlink `node_modules` trỏ ra ngoài worktree. Môi trường kiểm tra dùng Node 22.23.2, khác Node 24 khai báo trong project; CI vẫn cần xác nhận trên runtime chuẩn.
