# Dashboard Actionable Overview Spec

## Mục đích
- Định nghĩa lại Dashboard của app 家計簿 như một bề mặt overview có thể hành động ngay, thay vì một trang analytics tóm tắt.
- Ưu tiên câu trả lời nhanh cho user phổ thông trước khi đi vào báo cáo chi tiết.
- Chỉ rõ phần nào triển khai được ngay với data/API hiện có và phần nào cần mở rộng domain hoặc API ở giai đoạn sau.

## Câu hỏi Dashboard phải trả lời trước
1. Còn bao nhiêu để tiêu?
2. Tháng này đang tốt hay xấu?
3. Sắp có gì cần xử lý?
4. Có giao dịch nào cần chú ý không?

## Nguyên tắc sản phẩm
- Dashboard là nơi scan nhanh và quyết định bước tiếp theo, không phải bản sao thu nhỏ của màn Transactions hay Reports.
- Mỗi block phải có một mục đích duy nhất và một hành động tiếp theo rõ ràng.
- Ít dữ liệu nhưng đúng câu hỏi quan trọng hơn nhiều widget.
- Ngôn ngữ hiển thị phải gần với hành vi đời thường của user, tránh jargon kế toán khi không cần thiết.
- Trên first screen, user phải hiểu tình trạng tháng hiện tại mà không cần đọc bảng dài hoặc mở thêm filter phức tạp.

## Information hierarchy v1

### 1. Tình trạng tiền hiện tại
- Hiển thị 4 KPI ở hàng đầu:
  - Tổng số dư tất cả account
  - Thu nhập tháng này
  - Chi tiêu tháng này
  - Còn lại hoặc chênh lệch ròng tháng này
- Mục đích:
  - Trả lời ngay câu hỏi “mình đang ổn không”.
  - Tạo nền cho các block bên dưới như budget và trend.
- Yêu cầu nội dung:
  - Mỗi KPI có label ngắn, value lớn, và một tín hiệu so sánh ngắn với kỳ trước.
  - KPI là scan-first, không cần nhồi nhiều breakdown.
- Drill-down chính:
  - KPI cards không cần tương tác sâu bắt buộc trong v1.
  - Nếu có drill-down, ưu tiên đi tới Reports hoặc Transactions theo filter tháng hiện tại.

### 2. Budget progress
- Hiển thị 3 đến 5 category chi tiêu lớn nhất tháng hiện tại.
- Mỗi row nên có:
  - Tên category
  - Đã dùng bao nhiêu
  - Ngân sách bao nhiêu
  - Thanh progress
  - Trạng thái ngắn: an toàn, sắp chạm ngưỡng, vượt ngân sách
- Mục đích:
  - Biến tổng chi tiêu thành quyết định cụ thể theo danh mục.
  - Giúp user thấy category nào cần giữ lại và category nào còn room.
- Hành vi ưu tiên:
  - Nêu bật category sắp vượt ngân sách trước.
  - Nếu chưa có budget, dùng empty state dẫn sang `/budgets`.
- Drill-down chính:
  - Click row dẫn sang `/budgets`.
  - Khi có filter transaction theo category khả dụng, row có thể dẫn sang Transactions đã lọc theo category.

### 3. Spending trend
- Hiển thị biểu đồ chi tiêu theo ngày trong tháng hiện tại.
- Phải có:
  - Trục thời gian theo ngày
  - Tổng chi hiện tại trong ngữ cảnh tháng
  - So sánh ngắn với tháng trước
  - Một insight một câu, ví dụ: “Bạn đang chi nhanh hơn tháng trước 18%.”
- Mục đích:
  - Trả lời câu hỏi “tháng này đang đi theo hướng nào”.
  - Tạo context xu hướng thay vì chỉ đưa con số tĩnh.
- Ràng buộc nội dung:
  - Chỉ một insight sentence.
  - Không biến block này thành report phân tích sâu.
- Drill-down chính:
  - Từ block này đi tới Reports hoặc Calendar khi cần xem chi tiết hơn theo ngày.

### 4. Upcoming / due soon
- V1 chỉ nên là một compact alert list cho các khoản sắp đến hạn hoặc nghĩa vụ sắp tới.
- Mỗi item, khi dữ liệu khả dụng, nên có:
  - Label ngắn
  - Số tiền
  - Due date hoặc khoảng thời gian
  - Mức độ khẩn cấp
  - Một action tiếp theo
- Mục đích:
  - Biến dashboard thành nơi phòng ngừa, không chỉ xem lại lịch sử.
- Ràng buộc v1:
  - Không được giả vờ có recurring hoặc due-soon data chính xác nếu backend chưa hỗ trợ.
  - Nếu chưa có nguồn dữ liệu chuẩn, block này phải thể hiện rõ là placeholder, empty state, hoặc “coming next”.
- Drill-down chính:
  - Khi chưa có feature recurring chính thức, CTA nên dẫn đến màn phù hợp nhất hiện có như `/transactions/new` hoặc `/budgets`, kèm copy giải thích.
  - Khi recurring/upcoming domain xuất hiện, block nên dẫn sang màn recurring hoặc planning riêng.

### 5. Recent activity / review
- Hiển thị tối đa 5 giao dịch gần nhất.
- Ưu tiên hiển thị các item cần review trước, ví dụ:
  - Giao dịch chưa gán category
  - Giao dịch note trống nhưng số tiền lớn
  - Các tín hiệu nhẹ về dữ liệu cần kiểm tra
- Mục đích:
  - Tạo một lối vào nhanh tới hành động user thường làm nhất sau khi mở app.
  - Giúp bắt lỗi phân loại hoặc nhập liệu gần thời điểm phát sinh.
- Ràng buộc nội dung:
  - Không quá 5 item trên dashboard.
  - Mỗi item chỉ giữ amount, date, category/account ngắn, và trạng thái review nếu có.
- Drill-down chính:
  - Click item đi tới flow xem/sửa transaction.
  - Empty state đi tới `/transactions/new`.

### 6. Optional widget zone
- Không thuộc core v1.
- Dành cho:
  - Goal progress
  - Net worth
  - Account allocation
- Mục đích:
  - Chuẩn bị chỗ cắm cho nhóm user cần theo dõi dài hạn, mà không làm loãng dashboard chính.
- Hành vi gợi ý:
  - Desktop: đặt ở cuối trang.
  - Mobile: để sau một vùng collapse kiểu “More progress”.

## Layout behavior

### Desktop
- Row 1: 4 KPI cards
- Row 2 trái: Spending trend
- Row 2 phải: Budget progress
- Row 3 trái: Upcoming / due soon
- Row 3 phải: Recent activity / review
- Cuối trang: optional widget zone cho goal, net worth, account allocation

### Mobile
- Một compact summary strip có thể sticky để giữ ngữ cảnh tháng hiện tại.
- KPI cards xếp dạng 2x2.
- Budget progress đứng trước spending trend vì quyết định chi tiêu cần gần top hơn report.
- Upcoming đặt trước recent activity để cảnh báo tới hạn không bị chìm.
- Optional widgets collapse mặc định.

## States và interaction rules

### Quy tắc chung
- Mỗi block chỉ có một primary action.
- Không dùng bảng dài ở first screen.
- Không block nào hiển thị quá 5 rows preview.
- Chỉ một insight sentence cho mỗi block.
- Warning phải ngắn, có thứ tự severity, và dẫn user tới một bước tiếp theo rõ ràng.

### Empty states
- Không có transaction:
  - Dashboard dẫn ngay sang `/transactions/new`.
  - Copy nên nhấn mạnh bắt đầu ghi nhận dữ liệu, không nói về analytics.
- Có transaction nhưng chưa có budget:
  - Budget block dẫn sang `/budgets`.
- Có budget nhưng chưa có recurring/upcoming data:
  - Upcoming block hiển thị trạng thái chưa bật hoặc chưa có dữ liệu.
- Có nhiều account nhưng activity thấp:
  - Money state vẫn phải đọc được rõ, không làm trống dashboard chỉ vì chart ít điểm.

### Error handling
- Lỗi phải được giới hạn theo section nếu có thể.
- Không để một block lỗi làm hỏng toàn trang.
- Empty state và error state đều phải có CTA khả dụng.

## V1 feasibility với hệ thống hiện tại

### API/data hiện có dùng được ngay
- `GET /accounts`
  - Dùng cho tổng số dư và phân bố account.
- `GET /reports/monthly-summary`
  - Dùng cho income, expense, net, category spending, so sánh kỳ trước.
- `GET /reports/calendar-month`
  - Dùng cho biểu đồ chi tiêu hằng ngày và nhịp chi tiêu trong tháng.
- `GET /budgets`
  - Dùng cho budget progress, remaining by category, và cảnh báo gần vượt.
- `GET /transactions`
  - Dùng cho recent activity và review queue mức cơ bản.

### V1 block mapping
- Tình trạng tiền hiện tại:
  - Làm được ngay.
- Budget progress:
  - Làm được ngay.
- Spending trend:
  - Làm được ngay.
- Recent activity / review:
  - Làm được bản cơ bản ngay.
  - Các rule review nâng cao nên bắt đầu bằng heuristic nhẹ ở frontend hoặc dashboard view model.
- Upcoming / due soon:
  - Chưa có nguồn recurring/due-soon chuẩn trong hệ thống hiện tại.
  - V1 chỉ nên giữ block với empty state có chủ đích hoặc gắn cờ “planned capability”.

## Khoảng trống v2 cần backend/domain mới
- recurring hoặc upcoming obligations
- due-soon bills và lịch tới hạn chuẩn hóa
- anomaly detection hoặc duplicate detection cho dashboard
- review queue mạnh hơn thay vì chỉ dựa trên heuristic nhẹ
- goal progress và net worth history

## Ghi chú về data contract
- `DashboardAnalyticsData` hiện tại còn quá hẹp cho mục tiêu dashboard mới.
- Shape hiện tại mới có:
  - `kpis`
  - `cashflow`
  - `categories`
  - `accounts`
- Shape này phù hợp cho một analytics summary nhưng chưa phản ánh các block mà UI cần render theo câu hỏi của user.

## Định hướng dashboard view model tương lai
- Nên chuyển từ chart-first primitives sang block-first view model.
- Gợi ý cấu trúc:
  - `moneyState`
  - `budgetProgress`
  - `spendingTrend`
  - `upcomingItems`
  - `reviewQueue`
  - `optionalWidgets`
- Ở mức behavior, mỗi block nên có tối thiểu:
  - `label`
  - `value`
  - `comparison` hoặc `status`
  - `urgency`
  - `primaryActionTarget`
- Không cần khóa schema backend chi tiết ở tài liệu này.
- Khi bắt đầu implementation, dashboard endpoint hoặc client aggregator có thể map data hiện có sang view model block-first.

## Acceptance criteria cho spec

### User-question checks
- User nhìn vào dashboard và hiểu “còn bao nhiêu để tiêu” trong khoảng 3 giây.
- User hiểu tháng này đang tốt hay xấu trong khoảng 5 giây.
- User thấy rõ nếu có mục sắp tới hạn cần xử lý.
- User thấy ít nhất một lối vào cho giao dịch cần review.
- User biết nên bấm sang màn nào tiếp theo mà không cần đoán.

### Responsive checks
- Desktop phải hiện đủ core blocks mà không tạo cảm giác đang đọc report dày đặc.
- Mobile phải giữ money state, budget, và alerts ở phần trên càng nhiều càng tốt.

### Data-state checks
- Không có transaction nào
- Có transaction nhưng chưa set budget
- Có budget nhưng chưa có recurring/upcoming data
- Có nhiều account nhưng hoạt động thấp
- Tháng có nhiều cảnh báo và áp lực chi tiêu

### Copy checks
- Label ưu tiên plain-language.
- Insight phải ngắn và định hướng hành động.
- Warning phải dẫn đến một action rõ ràng.

### Implementation checks khi bắt đầu build
- Mỗi block render độc lập được với partial data.
- Failure là section-scoped thay vì page-fatal.
- Empty states không được dead-end.

## Tác động tới dashboard hiện tại
- Dashboard hiện tại đang thiên về analytics summary với các phần:
  - KPI row
  - Daily cashflow chart
  - Category breakdown
  - Account balances
- Để đạt mục tiêu mới, hướng tái cấu trúc nên là:
  - giữ lại KPI row như top scan layer
  - chuyển category donut thành budget-progress-first block thay vì chart-first block
  - giữ trend chart nhưng thêm comparison và một insight sentence
  - thay account balances khỏi vùng chính bằng recent activity và upcoming
  - dời account allocation xuống optional widget zone

## Tài liệu liên quan
- [frontend-and-navigation.md](./frontend-and-navigation.md)
- [navigation-and-core-ux.md](../../10_business/workflows/navigation-and-core-ux.md)
- [roadmap-and-future-scope.md](../../10_business/use-cases/roadmap-and-future-scope.md)
