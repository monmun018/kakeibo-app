# Frontend UI/UX Language Policy

## Purpose
- Giữ ngôn ngữ UI nhất quán trên toàn bộ frontend.
- Tránh việc mỗi màn hình tự "thiết kế lại product language" theo component có sẵn.
- Ưu tiên cảm giác của một ứng dụng tài chính cá nhân rõ ràng, bình tĩnh, đáng tin cậy hơn là một admin panel nhiều widget.

## Product Direction
- Với các màn người dùng cuối như `dashboard`, `transactions`, `calendar`, `accounts`, `budgets`, ưu tiên `consumer finance UI`.
- Chỉ dùng ngôn ngữ `admin / backoffice / data management` cho các màn thật sự mang tính vận hành như import review, OCR review, tool console, hay debug flows.

## Core Principle
- Screen intent quan trọng hơn component intent.
- Nếu một component generic làm lệch ngôn ngữ của màn hình, màn hình phải được quyền dùng layout riêng thay vì ép use case vào component đó.

## Default UI Language
- `Feed-first` thay vì `component-first`.
- `Information hierarchy` thay vì `widget hierarchy`.
- `Quiet UI` thay vì `decorated UI`.
- `Task-oriented` thay vì `admin-oriented`.

## Rules

### 1. Một màn hình chỉ nên có một trọng tâm chính
- Mỗi màn phải có một primary focus rõ ràng.
- Không để title, summary, filters, cards, CTA cùng cạnh tranh spotlight.
- Ví dụ:
  - `dashboard`: hero / main balance là trọng tâm.
  - `transactions`: transaction list là trọng tâm.
  - `new transaction`: amount entry là trọng tâm.

### 2. Tránh `container trong container`
- Không bọc một vùng nội dung qua nhiều lớp `surface/card/panel` nếu không có lý do phân cấp rõ ràng.
- Với màn list/history, ưu tiên cấu trúc:
  1. content region
  2. control strip
  3. grouped list block
  4. row item
- Không nên thành:
  1. page shell
  2. header card
  3. filter card
  4. summary card
  5. date section card
  6. transaction card
  7. row meta wrapper

### 3. Giới hạn số lớp visual hierarchy
- Một màn bình thường không nên có quá 3 lớp visual weight:
  - primary
  - secondary
  - tertiary
- Nếu mọi khối đều có border rõ, shadow rõ, radius lớn, màu nhấn, UI sẽ bị phẳng theo nghĩa xấu: khối nào cũng la lên.

### 4. Search và filter phải là công cụ nền
- Search bar trên các màn feed/list phải nhìn như công cụ tra cứu, không phải form input chính.
- Tránh label lớn, helper text, shadow dày, focus treatment quá nặng nếu use case chỉ là lọc nhanh.
- Filter nên là secondary action; không được có visual weight ngang CTA chính.

### 5. History screens phải dùng list rhythm, không dùng card rhythm
- Với `transactions`, `activity`, `history`, `timeline`:
  - item mặc định là row trong list/group
  - phân tách bằng divider mảnh hoặc spacing nhẹ
  - group theo ngày/tháng là semantic divider
- Không mặc định render mỗi item thành một card độc lập nếu không có tương tác phức tạp riêng cho item đó.

### 6. Summary phải nhẹ hơn nội dung chính
- Summary line hoặc metadata strip chỉ nên hỗ trợ đọc nhanh.
- Không nhốt summary vào một card nổi riêng nếu màn hình đang cần nhấn mạnh list/content bên dưới.
- Ví dụ tốt:
  - `45 giao dịch`
  - `+26.800.000đ`
  - `-20.488.000đ`
- Đây là metadata của list, không phải một widget riêng.

### 7. Màu sắc chỉ dùng như tín hiệu, không dùng như hiệu ứng mặc định
- Dùng màu semantic cho:
  - income
  - expense
  - transfer
  - selected / active
- Không dùng gradient, tint mạnh, blur, glow, và semantic color cùng lúc trên cùng một thành phần nếu không có lý do rõ.
- Accent color nên hỗ trợ định hướng, không được biến thành nguồn noise mới.

### 8. Typography phải ít mode hơn
- Mỗi màn chỉ nên có một số nhịp chữ ổn định:
  - title
  - section label
  - body/meta
  - key number
- Tránh quá nhiều cỡ chữ gần nhau nhưng không rõ vai trò.
- Tránh kết hợp đồng thời eyebrow + title + description trên các màn vốn chỉ cần title ngắn.

### 9. Whitespace là công cụ phân cấp, không phải khoảng thừa
- Khoảng trắng phải nói lên thứ tự đọc.
- Khoảng cách giữa:
  - title và search
  - search và chips
  - chips và summary
  - summary và group list
  phải đủ để tách tầng, nhưng không được tạo cảm giác vỡ flow.

### 10. Bo góc và shadow phải có vai trò
- Border radius không phải default để áp đều lên mọi thứ.
- Shadow không phải decoration mặc định.
- Quy tắc:
  - block chính: có thể radius lớn hơn
  - block phụ: radius vừa
  - row/list items: radius nhỏ hoặc không cần card hóa
- Nếu một thành phần đã có border rõ và màu nền khác biệt, thường không cần thêm shadow nặng.

### 11. Action hierarchy phải rõ
- Mỗi vùng chỉ nên có một primary CTA.
- Secondary actions phải nhìn đúng là secondary.
- Destructive actions không được xuất hiện như focal point thị giác nếu user chưa chủ động vào mode chỉnh sửa.
- Hover-only actions không được là con đường duy nhất để thao tác trên mobile.

### 12. Copy phải nhất quán với mental model của màn
- Màn cho người dùng cuối phải tránh trộn ngôn ngữ kiểu admin như:
  - `records`
  - `page size`
  - `prev / next`
  - `edit row`
- Nếu product language là tiếng Việt, ưu tiên giữ toàn màn tiếng Việt nhất quán.
- Copy phải gần với task thực của user:
  - `Lịch sử giao dịch`
  - `Tìm kiếm giao dịch`
  - `Hôm nay`
  - `Hôm qua`

### 13. Component generic không được áp đặt ngôn ngữ sai
- Các primitive như `PageHeader`, `Surface`, `TextField`, `TxItem` chỉ là công cụ.
- Không bắt buộc màn nào cũng phải dùng nguyên dạng mặc định của chúng.
- Nếu một primitive đang kéo màn về hướng:
  - enterprise
  - form-heavy
  - card-heavy
  thì cần tạo variant mới hoặc viết layout riêng cho use case đó.

### 14. Consumer screens phải ưu tiên cảm giác tin cậy
- Tài chính cá nhân cần cảm giác:
  - bình tĩnh
  - rõ ràng
  - ít khoe kỹ thuật
  - ít “marketing UI”
- Người dùng cần đọc và tin dữ liệu trước khi thấy giao diện “đẹp”.

## Screen-Specific Guidance

### Dashboard
- Chỉ một power block chính được phép thống trị.
- Main balance/net worth phải là anchor lớn nhất và sạch nhất.
- Secondary metrics phải cùng hệ với hero, không được nhìn như ba focal point tách rời.

### Transactions / History
- Title row phải gọn.
- Search ở hàng riêng, full-width khi cần.
- Chips lọc phải nhẹ.
- Summary là một strip mỏng.
- Giao dịch phải đọc như feed/list, không như grid card.

### Forms / New Transaction
- Amount hoặc field chính phải là focal point.
- Các field phụ, account/category pickers phải đóng vai trò hỗ trợ.
- Không biến form capture nhanh thành một enterprise form nhiều trường ngang cấp.

## Anti-Patterns
- Hero, summary, filters, và list đều cùng có card treatment mạnh.
- Mỗi row giao dịch là một card có shadow riêng.
- Search input trông như form enterprise thay vì quick query control.
- Dùng badge lớn, label lớn, và action buttons dày đặc trong list read-only.
- Lạm dụng eyebrow, description, helper text cho những màn chỉ cần title ngắn.
- Trộn tiếng Anh và tiếng Việt trong cùng một bề mặt chính.
- Dùng phân trang kiểu table admin cho màn vốn nên scroll/feed-first.

## Review Checklist
- Màn này là consumer screen hay admin screen?
- Primary focus của màn có rõ không?
- Có đang bị `container trong container` không?
- Search/filter đang là công cụ nền hay đang tranh spotlight?
- List/history đang đọc như feed hay như tập hợp card?
- Summary đang hỗ trợ nội dung hay đang biến thành widget riêng?
- Màu semantic có đang làm tín hiệu hay đang thành hiệu ứng?
- Có quá nhiều typography mode, radius mode, shadow mode không?
- Copy có đang nói đúng giọng của product không?
- Component generic nào đang ép màn đi lệch use case?

## Short Conclusion
- Frontend của hệ thống phải ưu tiên `clarity`, `calm`, và `hierarchy`.
- Khi có mâu thuẫn giữa generic design-system component và intent thực của màn hình, ưu tiên intent của màn hình.
