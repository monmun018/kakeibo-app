# Workflow Nhập Giao Dịch Từ Email (Mail Import)

## Mục đích

Mô tả luồng nghiệp vụ, trải nghiệm người dùng (UX) và các quy tắc hoạt động cho tính năng **Nhập từ email (Mail Import)** trong Kakeibo.

## Phạm vi

- Bao phủ luồng hướng người dùng: Thiết lập chuyển tiếp email (Forwarding setup), Quản lý địa chỉ chuyển tiếp (Alias management), Khởi tạo lần nhập (Run creation), và Duyệt hàng đợi gợi ý giao dịch (Candidate review queue).
- Chi tiết kỹ thuật backend/worker được lưu tại [mail-import-mvp.md](../../20_engineering/mail-import-mvp.md).

## Mục tiêu trải nghiệm (UX Principles)

1. **Candidate-First Layout**: Màn hình chính `/tools/mail-import` tập trung tối đa vào công việc duyệt và ghi nhận giao dịch vào sổ cái (`MailCandidateQueue`), không bị choán chỗ bởi khối cài đặt cồng kềnh.
2. **At-a-Glance Status**: Thanh trạng thái kết nối tinh gọn hiển thị ngay lập tức tình trạng kết nối (`Đang hoạt động`, `Chờ xác minh`, `Chưa cấu hình`), địa chỉ email chuyển tiếp rút gọn và các nút thao tác nhanh (Copy, Bắt đầu nhập).
3. **Dedicated Settings Dialog**: Toàn bộ luồng hướng dẫn thiết lập Gmail, xác minh chuyển tiếp Google và đổi alias được đóng gói trong một hộp thoại cấu hình riêng biệt (`MailImportSettingsDialog`).
4. **Tránh nhầm lẫn thao tác**: Địa chỉ email chuyển tiếp được hiển thị dưới dạng khung input read-only kèm nút **Sao chép (Copy)** 1-chạm (thay vì nút "Tạo địa chỉ" gây hiểu nhầm). Tính năng đổi địa chỉ mới (**Rotate Alias**) được tách thành hành động riêng có xác nhận an toàn.

---

## Luồng người dùng (User Flows)

### 1. Thiết lập chuyển tiếp lần đầu (Onboarding Flow)

```mermaid
graph TD
    A["1. Mở 'Cài đặt kết nối'"] --> B["2. Copy địa chỉ chuyển tiếp read-only"]
    B --> C["3. Dán vào Cài đặt chuyển tiếp Gmail (Forwarding & POP/IMAP)"]
    C --> D["4. Bấm 'Kiểm tra xác minh' (Check verification)"]
    D -->|Google đã gửi mail| E["5. Bấm 'Mở xác minh Google' (Open verification) và Confirm"]
    E --> F["6. Bấm 'Hoàn tất thiết lập' (Finish setup)"]
    F --> G["7. Trạng thái chuyển sang 'Đang hoạt động' (Active) -> Sẵn sàng nhập"]
```

1. **Hiển thị địa chỉ**: Người dùng truy cập trang, hệ thống tự động phát hành địa chỉ chuyển tiếp duy nhất dạng `<mailbox>+<alias>@<domain>`.
2. **Cấu hình trên Gmail**: Người dùng bấm nút **Sao chép**, mở Gmail và dán vào mục *Cài đặt > Chuyển tiếp và POP/IMAP > Thêm địa chỉ chuyển tiếp*.
3. **Kiểm tra email xác nhận**: Bấm nút **"Kiểm tra xác minh"**. Hệ thống quét hòm thư tìm email xác nhận của Google.
4. **Mở duyệt xác minh**: Khi tìm thấy email, nút chuyển sang **"Mở xác minh Google"**. Người dùng nhấn vào để duyệt uỷ quyền trên trang của Google qua BFF proxy an toàn.
5. **Hoàn tất thiết lập**: Người dùng tạo bộ lọc (filter) trên Gmail để tự động chuyển tiếp email hoá đơn/giao dịch, sau đó bấm **"Hoàn tất thiết lập"**.

---

### 2. Đổi địa chỉ mới (Rotate Alias)

Khi người dùng muốn huỷ địa chỉ cũ (ví dụ do lộ email hoặc muốn làm mới bộ lọc):

1. Trong hộp thoại *Cài đặt kết nối*, bấm nút **"Đổi địa chỉ mới"**.
2. Hệ thống hiển thị hộp thoại xác nhận cảnh báo: *"Địa chỉ cũ sẽ bị vô hiệu hoá. Bạn sẽ cần cập nhật lại địa chỉ mới vào mục Cài đặt chuyển tiếp của Gmail."*
3. Khi người dùng xác nhận, backend gọi `POST /mail-import/connection/rotate`, thu hồi alias cũ và phát hành alias mới an toàn.

---

### 3. Khởi tạo lần nhập (Start Run) & Duyệt giao dịch (Review Candidates)

1. **Bắt đầu nhập**: Từ thanh điều khiển trên màn hình chính, người dùng chọn khoảng thời gian (`2 tuần`, `1 tháng`, `3 tháng`) và bấm **"Bắt đầu nhập"**.
2. **Tiến độ nhập**: Hệ thống hiển thị tiến trình quét email theo thời gian thực (Queued $\rightarrow$ Running $\rightarrow$ Succeeded/Partial).
3. **Duyệt hàng đợi**:
   - Giao dịch được bóc tách từ email sẽ xuất hiện trong danh sách **Chờ duyệt (Pending)**.
   - Người dùng có thể:
     - **Chỉnh sửa / Xác nhận (Confirm)**: Ghi giao dịch vào Sổ cái (Ledger) với tài khoản JPY và danh mục chi tiêu đã chọn.
     - **Để sau (Defer)**: Tạm thời hoãn lại.
     - **Bỏ vĩnh viễn (Discard)**: Huỷ bỏ gợi ý với hộp thoại xác nhận.
     - **Thao tác hàng loạt (Bulk Confirm / Defer / Discard)**.

---

## Tài liệu liên quan

- [mail-import-mvp.md](../../20_engineering/mail-import-mvp.md) - Tài liệu kiến trúc backend & ranh giới hệ thống Mail Import.
- [navigation-and-core-ux.md](navigation-and-core-ux.md) - Tiêu chuẩn điều hướng và bố cục màn hình công cụ.
