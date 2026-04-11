# Hệ Màu

## Mục đích
- Xác định hệ màu mặc định cho các bề mặt giao diện Kakeibo và các trạng thái ngữ nghĩa tài chính.

## Bảng màu cốt lõi
- `Primary / Brand`: `#2563EB`
- `Income`: `#22C55E`
- `Expense`: `#EF4444`
- `Background`: `#F8FAFC`
- `Card`: `#FFFFFF`
- `Text`: `#0F172A`

## Quy tắc sử dụng
- Dùng `Primary / Brand` cho CTA chính, trạng thái active, focus, link, và điều hướng đang được chọn.
- Dùng `Income` chỉ cho dòng tiền dương, danh mục thu, chênh lệch tăng, và các summary mang nghĩa tích cực về tài chính.
- Dùng `Expense` chỉ cho dòng tiền âm, danh mục chi, chỉ báo tài chính mang nghĩa giảm/thiếu hụt, và trạng thái deficit.
- Dùng `Background` làm nền trang mặc định.
- Dùng `Card` cho card, dialog, form nổi, và các surface nội dung được nâng cấp.
- Dùng `Text` cho heading chính, label, body text, và màu icon mặc định trên nền trung tính.

## Ghi chú triển khai
- Không dùng màu semantic làm nền lớn; ưu tiên tint nhẹ hoặc accent nhỏ.
- Ưu tiên border trung tính như `#E2E8F0` và màu chữ phụ như `#64748B` xung quanh palette cốt lõi.
- Gradient thương hiệu là tùy chọn. Nếu dùng, gradient vẫn phải bám quanh `#2563EB` thay vì thêm một hue thương hiệu thứ hai.
- Các màn hình frontend mới và mockup Pencil mới mặc định phải dùng palette này, trừ khi có ngoại lệ được ghi rõ theo từng màn hình.
