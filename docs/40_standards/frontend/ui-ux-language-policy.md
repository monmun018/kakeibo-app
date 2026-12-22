# Quy Tắc Ngôn Ngữ Thiết Kế UI/UX Frontend

## Mục đích

- Xác định ngôn ngữ UI mặc định cho frontend.
- Giữ màn hình nhất quán khi nhiều kỹ sư hoặc AI agent triển khai ở các thời điểm khác nhau.
- Ngăn component dùng chung đẩy sản phẩm sang phong cách giao diện không phù hợp.

## Trạng thái

Đây là nguồn chuẩn cho ngôn ngữ hình ảnh và hierarchy cấp màn hình. Spec riêng của feature có thể bổ sung chi tiết nhưng `MUST NOT` mâu thuẫn với policy này nếu chưa được product team phê duyệt ngoại lệ.

## Đối tượng

- Kỹ sư frontend.
- Designer.
- AI coding agent làm việc trong repository.

## Tài liệu liên quan

- [Thành phần UI dùng chung và đa ngôn ngữ (i18n)](shared-ui-and-i18n-policy.md)
- [Thông báo và phản hồi](notification-policy.md)
- [Bảng dữ liệu](data-table-policy.md)
- [Kiến trúc boundary, BFF và kiểm thử frontend](architecture-and-verification-policy.md)
- [Frontend & BFF — Hệ thống màu](../../../knowledge/architecture/frontend-and-bff.md)

## Thuật ngữ chuẩn tắc

- `MUST`: hành vi mặc định bắt buộc.
- `SHOULD`: hành vi ưu tiên, chỉ bỏ qua khi có lý do rõ ràng.
- `MUST NOT`: mặc định không được phép.

## Định hướng thiết kế

Màn hình sản phẩm hướng người dùng mặc định theo hướng:

- `consumer finance UI`;
- `feed-first`;
- hierarchy thông tin rõ;
- giao diện yên tĩnh;
- tập trung vào nhiệm vụ.

Không mặc định theo hướng:

- admin dashboard;
- CRUD dùng bảng làm trung tâm;
- component showcase;
- giao diện marketing nhiều hiệu ứng.

## Thứ tự ra quyết định

Khi thiết kế hoặc thay đổi màn hình, trả lời theo thứ tự:

1. Đây là loại màn hình nào?
2. Nhiệm vụ chính của người dùng là gì?
3. Điểm tập trung duy nhất là gì?
4. Người dùng cần đọc hierarchy theo thứ tự nào?
5. Layout nào hỗ trợ hierarchy đó tốt nhất?
6. Component hiện có nào phù hợp?
7. Visual token nào cần dùng?

Nếu component xung đột với mục đích màn hình, mục đích màn hình được ưu tiên.

## Chế độ màn hình

### Consumer

Dùng cho `dashboard`, `transactions`, `calendar`, `accounts`, `categories`, `budgets`, `profile` và `settings`.

Đặc điểm mặc định:

- bình tĩnh và trực tiếp;
- ít nhiễu hình ảnh;
- chỉ giữ interaction chrome cần thiết;
- copy gần với nhiệm vụ thực tế của người dùng.

### Operational

Chỉ dùng cho review import/OCR, tool console, debug/inspection và workflow xử lý ngoại lệ. Có thể dùng control dày hơn, label trạng thái rõ hơn và section framing mạnh hơn.

Màn hình consumer `MUST NOT` vay mượn ngôn ngữ operational nếu nhiệm vụ không yêu cầu.

## Quy tắc cốt lõi

### 1. Một điểm tập trung chính

- Mỗi màn hình `MUST` có một focal point rõ ràng.
- Title, summary, filter, CTA và supporting card `MUST NOT` cạnh tranh ngang nhau.
- Ví dụ: dashboard tập trung vào trạng thái tiền chính; transactions tập trung vào danh sách; transactions/new tập trung vào nhập số tiền.

### 2. Giảm độ sâu container

- `SHOULD` tránh nhiều lớp container lồng nhau nếu không có vai trò ngữ nghĩa riêng.
- Một màn hình consumer thông thường nên giới hạn ở content region, control/section frame, grouped content và row/item.
- Tránh chuỗi page shell → header card → filter card → summary card → group card → item card.

### 3. Giới hạn cấp độ visual weight

- Màn hình `SHOULD` giữ tối đa ba cấp: primary, secondary và tertiary.
- Nếu nhiều block cùng dùng border mạnh, shadow mạnh, radius lớn và nền tint, hierarchy đã bị phá vỡ.

### 4. Search và filter chỉ hỗ trợ nội dung

- Search/filter `MUST` phục vụ nội dung chính, không cạnh tranh với nó.
- Quick search `SHOULD` nhẹ hơn field của enterprise form.
- Filter phụ `MUST NOT` nổi bật hơn CTA chính.

### 5. Màn hình lịch sử ưu tiên list rhythm

- `transactions`, `activity`, `timeline` và `history` `MUST` ưu tiên row/list.
- Group `SHOULD` được phân tách nhẹ theo ngày hoặc kỳ.
- Không mặc định mỗi item là một card riêng nếu độ phức tạp không yêu cầu.

### 6. Summary hỗ trợ nội dung chính

- Summary, count và total `SHOULD` nhẹ hơn nội dung chính.
- Số giao dịch, tổng thu và tổng chi là thông tin hỗ trợ scan, không phải widget độc lập ngang hàng.

### 7. Màu sắc là tín hiệu

- Semantic color `SHOULD` biểu đạt thu, chi, transfer, active hoặc selected.
- `MUST NOT` chồng gradient, tint, glow, blur và semantic color mạnh lên cùng một phần tử nếu không có lý do rõ.
- Dùng token từ tài liệu hệ thống màu; không tự tạo màu cấp màn hình nếu không cần.

### 8. Typography phải chặt chẽ

- Chỉ dùng một tập nhỏ role: title, section label, body/meta và key value.
- Tránh nhiều cỡ chữ gần giống nhau mà không có mục đích rõ.
- Màn hình consumer `SHOULD NOT` mặc định dùng đủ eyebrow + title + description.
- Label sidebar/navigation desktop mặc định `14px`; chỉ dùng `15px`–`16px` cho touch-first, accessibility hoặc script cần dễ đọc hơn. `18px+` chỉ dành cho heading/hero có chủ ý.

### 9. Khoảng trắng phải thể hiện thứ tự đọc

- Spacing `MUST` giải thích sequence và grouping, không chỉ để trang trí.
- Quan hệ title → search → chip → summary → content phải rõ.

### 10. Radius và shadow phải có vai trò

- Radius và shadow tuân theo thang **Kakeibo Calm + Soft-Rounded Brand** để giữ sự yên tĩnh nhưng vẫn rõ bản sắc thương hiệu:
  - `8px`: mục sub-nav cấp 2 (menu con bên trong `/settings`) và item bên trong popover/menu.
  - `12px`: control gọn trên toolbar/filter (`Button`, `SelectField size="sm"`, `SegmentedTabs`, `MonthNavigator`, `TextField size="sm"` — đồng nhất chiều cao `36px`).
  - `14px`: pill điều hướng chính thương hiệu ở sidebar (nền xanh mint dịu + viền mint mảnh + inset highlight) và form field chính (`TextField`, `SelectField size="md"`, `TextareaField` — chiều cao `44px`).
  - `18px`: card/panel chính và dialog.
- Điều hướng chuẩn 2 nền tảng:
  - **Desktop**: bố cục 2 vùng (sidebar trắng sạch ngăn cách bằng hairline `--color-border-subtle` + canvas trắng + top header `56px`).
  - **Mobile**: pattern iOS Master-Detail cho các màn hình phân tầng như `/settings` (màn hình con gộp nút Back tròn + tiêu đề căn giữa vào `ShellHeader`).
- Phần tử đã có border và surface riêng thường không cần shadow mạnh.

### 11. Hierarchy hành động

- Mỗi region `SHOULD` chỉ có một CTA chính.
- Hành động phụ `MUST` nhìn như hành động phụ.
- Hành động phá hủy `MUST NOT` chiếm ưu thế trước khi người dùng vào trạng thái sửa hoặc xác nhận.
- Hover-only action `MUST NOT` là cách duy nhất trên mobile.

### 12. Copy phải khớp mental model

- Màn hình người dùng `MUST NOT` trôi sang từ ngữ admin như `records`, `page size`, `prev / next` hoặc `edit row`.
- Khi màn hình hiển thị theo một locale (`en`, `ja` hoặc `vi`), copy trên cùng bề mặt `SHOULD` nhất quán theo đúng ngôn ngữ đó và đi qua hệ thống i18n theo [Quy tắc thành phần UI dùng chung và đa ngôn ngữ](shared-ui-and-i18n-policy.md).
- Dùng từ gần nhiệm vụ như `Lịch sử giao dịch`, `Tìm kiếm giao dịch`, `Hôm nay`, `Hôm qua`.

### 13. Component dùng chung không quyết định ngôn ngữ màn hình

- `PageHeader`, `Surface`, `TextField`, `TransactionRow` và `Button` là công cụ, không phải policy.
- `MUST NOT` dùng component mặc định nếu nó làm sai mental model của màn hình.
- Khi cần, tạo variant nhẹ hơn, composition riêng hoặc layout chuyên biệt.

### 14. UI tài chính phải đáng tin cậy

- `SHOULD` tạo cảm giác bình tĩnh, rõ ràng, ổn định và đáng tin.
- `SHOULD NOT` ồn ào, trang trí quá mức, quảng cáo mạnh hoặc giống backoffice chung chung.

## Pattern theo màn hình

### Dashboard

- `MUST` có một overview block chính.
- Trạng thái tiền chính `MUST` là giá trị rõ nhất.
- Supporting metric `SHOULD` nằm ở cấp phụ.

### Transactions và history

- `MUST` đọc như feed hoặc grouped list.
- Title row gọn; search có thể nằm trên dòng riêng; chip nhẹ; summary là strip mỏng.

### Form và giao dịch mới

- Field nhập chính `MUST` rõ ràng.
- Field hỗ trợ `SHOULD` giúp hoàn thành nhiệm vụ, không cạnh tranh với field chính.
- Rapid-entry `MUST NOT` giống enterprise form với nhiều input ngang hàng.

### Công cụ operational/review

- Có thể dùng control dày và label trạng thái rõ hơn.
- Vẫn `SHOULD` giữ hierarchy và tránh card/surface lồng quá mức.

## Hướng dẫn dùng component

- `PageHeader`: dùng khi cần title cấp trang, mô tả hỗ trợ và route framing; tránh ở list gọn nếu làm đầu trang giống hero/admin toolbar.
- `Surface`: chỉ dùng để tách region có ý nghĩa; spacing và divider thường đủ cho section đơn giản.
- `TextField`: dùng mặc định cho form/settings; quick search nên dùng composition nhẹ hơn nếu cần.
- `TransactionRow`: dùng khi row cần card treatment hoặc contract tái sử dụng; không ép feed dày vào card rhythm.
- `Button`: một CTA chính mỗi region; secondary và destructive phải ở cấp thị giác phù hợp.

## Trạng thái giao diện

### Loading

- `SHOULD` giữ cấu trúc màn hình khi có thể.
- Không biến cả trang thành spinner trống nếu chỉ một section đang tải.

### Empty

- `SHOULD` giải thích thiếu dữ liệu gì và bước tiếp theo.
- `MUST NOT` trông giống error.

### Error

- `SHOULD` giới hạn trong region bị ảnh hưởng.
- Một section lỗi không được làm sụp hierarchy của toàn trang.

### Notification

- Tuân theo [Thông báo và phản hồi](notification-policy.md) cho toast và inline feedback.

## Anti-pattern

- Card mạnh trên mọi block, group và item.
- Search trông như form chính thay vì quick query.
- Nhiều CTA cạnh tranh trong cùng control band.
- Summary widget lớn cạnh tranh với nội dung chính.
- Badge và label dày trong list chỉ đọc đơn giản.
- Trộn tiếng Anh và tiếng Việt trên cùng bề mặt chính mà không có lý do.
- Dùng component chung dù nó làm sai mental model.
- Từ ngữ phân trang khiến lịch sử consumer giống data table.

## Workflow cho AI agent

1. Phân loại màn hình là consumer hay operational.
2. Viết nhiệm vụ chính của người dùng trong một câu.
3. Xác định một điểm tập trung chính.
4. Chọn layout hỗ trợ điểm tập trung đó.
5. Kiểm tra component dùng chung có phù hợp không.
6. Thay hoặc chuyên biệt hóa component làm sai ngôn ngữ màn hình.
7. Kiểm tra độ sâu container, hierarchy, copy, mobile action và màu sắc.
8. Xác minh trên desktop và mobile.

## Checklist review

- Màn hình là consumer hay operational?
- Điểm tập trung chính có rõ trong 3 giây không?
- Có container lồng không cần thiết không?
- Search/filter có hỗ trợ thay vì lấn át nội dung không?
- Nội dung chính có đúng pattern feed, form hoặc overview không?
- Summary có ở cấp phụ rõ ràng không?
- Màu và motion có làm tín hiệu thay vì hiệu ứng không?
- Typography, radius và shadow có nhất quán không?
- Copy có khớp nhiệm vụ và ngôn ngữ người dùng không?
- Component dùng chung đang hỗ trợ hay làm méo màn hình?

## Kết luận

Frontend phải tối ưu cho `clarity`, `calm` và `hierarchy`. Design system phục vụ mục đích sản phẩm, không thay thế mục đích sản phẩm.
