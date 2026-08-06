# Quy Tắc Thông Báo Frontend

## Mục đích

- Giữ phản hồi hệ thống nhất quán trên frontend.
- Tránh báo cùng một hành động bằng cả toast, banner và trạng thái cục bộ.

## Quy tắc mặc định

- Dùng `NotificationProvider` / `useNotification()` cho phản hồi `success` và `info` có tính tạm thời.
- Không hiển thị banner thành công inline nếu toast đã xác nhận cùng hành động.

## Giữ thông báo inline khi

- Lỗi validation chặn việc gửi form hiện tại.
- Lỗi tải hoặc lưu thuộc về một section cụ thể.
- Trạng thái phục hồi phải gắn với bề mặt hiện tại, ví dụ thao tác `undo`.

## Dùng toast cho

- Các hành động tạo, cập nhật, xóa, xếp hàng, gửi, khôi phục hoặc import thành công.
- Thông tin không cần cố định trong một section.

## Dùng thông báo inline cho

- Lỗi validation ở field hoặc form.
- Lỗi tải dữ liệu cục bộ của section.
- Cảnh báo lâu dài hoặc control phục hồi mà người dùng cần thao tác tại chỗ.

## Hướng dẫn triển khai

- Ưu tiên `notification.success(...)`, `notification.info(...)` và `notification.error(...)` thay cho state `status` cục bộ đối với phản hồi tạm thời.
- Nếu trang vẫn cần state `error`, giới hạn nó trong form hoặc content block bị ảnh hưởng.
- Không hiển thị đồng thời toast và thông báo thành công inline cho cùng một hành động.

## Checklist review

- Phản hồi có thể biến mất an toàn sau khi người dùng đọc không? Dùng toast.
- Phản hồi giải thích vì sao form hoặc section không thể tiếp tục không? Giữ inline.
- Một hành động có đang được báo ở hai nơi không? Chỉ giữ cách phù hợp với policy này.
