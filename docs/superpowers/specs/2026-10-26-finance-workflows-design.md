# Thiết kế đề xuất: thẻ, vay/cho vay và đối soát

Ngày: 26/10/2026. Trạng thái: **đã được người dùng cho phép triển khai; môi trường thử nghiệm chấp nhận thay đổi lớn**.

Theo dõi: [issue tổng #175](https://github.com/monmun018/kakeibo-app/issues/175), [thẻ #176](https://github.com/monmun018/kakeibo-app/issues/176), [vay/cho vay #177](https://github.com/monmun018/kakeibo-app/issues/177), [đối soát #178](https://github.com/monmun018/kakeibo-app/issues/178).

## 1. Kết quả cần đạt

Ba chức năng phải giúp người dùng phân biệt tiền đang có, nghĩa vụ phải trả, khoản phải thu, thu nhập kiếm được và chi tiêu. Mọi thao tác có chuyển tiền phải ghi nhận vào cùng ledger và cập nhật số dư trong một transaction database.

Mua hàng bằng thẻ chỉ tính chi tiêu một lần. Nhận tiền vay không làm tăng thu nhập kiếm được. Trả gốc không làm tăng tiêu dùng. Nộp/rút giữa hai tài khoản đang theo dõi là transfer. Chênh lệch đối soát được thấy riêng, có lý do và lịch sử.

MVP phục vụ một người dùng, một currency trên mỗi thẻ/khoản vay và các tài khoản tham gia phải cùng currency. Không tính lãi tự động hoặc giải quyết chuyển đổi ngoại tệ trong một khoản vay. Người dùng nhập phí/lãi thực tế khi thanh toán.

## 2. Hiện trạng đã kiểm tra

- Có account `cash`, `bank`, `card`, `ewallet`; có transfer hai tài khoản cùng currency và các ràng buộc ownership/archive.
- Domain `TransactionType` có `OPENING_BALANCE` và `ADJUSTMENT`, nhưng API mapper chưa cho đọc đầy đủ hai loại này; query reporting còn có nhánh gom loại khác vào income. Không được chỉ kích hoạt enum và coi đã hoàn tất đối soát.
- `AccountCommandService.adjustBalance` hiện tạo income/expense cho khoản chênh. Frontend Accounts chưa có hàm gọi API đối soát riêng.
- Reporting có monthly snapshots, calendar, cashflow và net worth; budget dùng các khoản expense. Các đường này cần cùng một quy tắc phân loại nghiệp vụ.
- Có export/backup/restore và account deletion/archive; các đối tượng mới cần đi qua những đường này.
- Primary checkout có thay đổi nginx không thuộc công việc. Implementation phải dùng worktree riêng và giữ nguyên thay đổi đó.

Baseline nghiên cứu: local `f2470cc2a78a76524051793c9a0a157ee6d1cedf`; revision production đã đối chiếu `5d54e8a8aa9990887684714fbfa87f4d8abf159f`. Cần refresh remote trước khi bắt đầu implementation.

## 3. Phương án

### A. Mở rộng ledger hiện có — đề xuất

Dùng ledger làm nguồn chuyển tiền duy nhất; thêm thông tin mục đích nghiệp vụ và các đối tượng thẻ/khoản vay/mốc đối soát. Giữ nguyên giao dịch cũ ở mục đích mặc định. Phân loại báo cáo theo quy tắc tập trung thay vì suy luận từ ghi chú.

Ưu điểm: kế thừa balance/concurrency/idempotency hiện có, giới hạn phạm vi migration, không duy trì hai sổ tiền. Cần cập nhật nhất quán các luồng đọc, báo cáo, portability và account deletion.

### B. Sổ riêng cho thẻ và vay

Tách nhanh giao diện nhưng phải đồng bộ thêm một nguồn số dư với ledger hiện tại; dễ lệch khi sửa/xóa/restore. Không đề xuất vì các chức năng này đều tác động tiền trong tài khoản hiện có.

### C. Viết lại toàn bộ thành kế toán kép tổng quát

Mô hình dài hạn mạnh nhưng kéo theo thay đổi rộng toàn bộ giao dịch, import, backup và báo cáo. Phạm vi lớn hơn ba chức năng cần giao. Không đề xuất cho đợt này.

**Quyết định kiến nghị để duyệt: phương án A.** Đây là đề xuất kỹ thuật của Codex, chưa coi là lựa chọn đã được người dùng duyệt.

## 4. Quy tắc tiền và báo cáo dùng chung

Giữ một số tiền và một currency trên giao dịch; transfer có đúng hai account cùng chủ/cùng currency. Mục đích nghiệp vụ là enum ổn định, không phải tập cờ tùy ý do client gửi. Service nghiệp vụ quyết định mục đích và tạo các liên kết liên quan.

| Hoạt động | Tác động tiền/giá trị | Thu nhập kiếm được/chi tiêu |
|---|---|---|
| Mua hàng bằng thẻ | Số dư thẻ giảm; nghĩa vụ trả tăng | Tính expense một lần |
| Trả gốc thẻ | Tài khoản nguồn giảm; số dư thẻ tăng | Transfer; không thêm expense |
| Nhận tiền vay | Tiền tài khoản nhận tăng; gốc phải trả tăng | Không tính income kiếm được |
| Trả gốc vay | Tiền giảm; gốc phải trả giảm | Không tính expense tiêu dùng |
| Cho vay | Tiền giảm; gốc phải thu tăng | Không tính expense tiêu dùng |
| Thu hồi gốc cho vay | Tiền tăng; gốc phải thu giảm | Không tính income kiếm được |
| Lãi/phí đã trả | Tiền giảm | Expense có category |
| Lãi được nhận | Tiền tăng | Income có category |
| Nộp/rút giữa hai account | Nguồn giảm, đích tăng | Transfer |
| Điều chỉnh đối soát | Số dư thay đổi đúng chênh lệch | Hiển thị riêng, không vào earned income/consumption/budget |

Ledger vẫn lưu mọi biến động để audit. Phần gốc vay có thể dùng hướng income/expense ở tầng chuyển tiền với mục đích riêng, nhưng API/UI phải trình bày là giải ngân/trả gốc và reporting không cộng nhầm vào earned income/consumption. Tất cả bộ lọc monthly/calendar/budget/cashflow cần dùng cùng quy tắc.

`cashflow-range` đang phục vụ biểu đồ thu chi hiện tại: giữ hợp đồng của biểu đồ theo báo cáo thu nhập/tiêu dùng; không âm thầm đổi nó thành dòng tiền ngân hàng. Thông tin biến động tiền do vay/trả gốc/điều chỉnh được thấy trong lịch sử tài khoản và phần nghiệp vụ tương ứng. Phân tích tiền khả dụng/dự báo đầy đủ thuộc backlog #181.

Tổng tài sản tính số dư các tài khoản một lần, trừ gốc vay chưa trả, cộng gốc cho vay chưa thu. Tài khoản thẻ có số dư âm được cộng như giá trị âm, không trừ dư nợ thẻ lần hai. Không tự coi mọi account tên “Nợ” hoặc mọi account loại `card` cũ là khoản vay/thẻ tín dụng đã chuẩn hóa.

## 5. Thẻ và thanh toán thẻ

Một hồ sơ tín dụng gắn với một account `card`, có ngày chốt và ngày đến hạn. Bật hồ sơ cho dữ liệu cũ là thao tác tường minh: hiển thị số dư/ảnh hưởng trước khi xác nhận, không tự suy luận từ tên Merpay hay loại tài khoản.

- Người dùng khai báo dư nợ đầu kỳ bằng số dương; hệ thống lưu vào vị thế thẻ bằng số âm, không tạo thu nhập/chi tiêu mới. Với thẻ mới, chỉ được khai báo baseline trước khi có giao dịch.
- Ngày 29–31 được chặn về ngày cuối tháng nếu tháng thiếu ngày. Ngày đến hạn là lần xuất hiện đầu tiên của ngày được cấu hình sau ngày chốt; không được bằng hoặc trước ngày chốt.
- MVP hỗ trợ **chốt kỳ thủ công** theo lịch cấu hình. Kỳ đã chốt có danh sách giao dịch posted được tính và tổng tiền; thao tác chốt có khóa/idempotency để không tạo trùng kỳ.
- Pending hiện có được hiển thị riêng và không được coi là giao dịch đã ghi sổ trong kỳ đã chốt. Việc ghép authorization/settlement tự động thuộc #179; không thay đổi toàn bộ ngữ nghĩa pending cũ trong đợt này.
- Trả gốc chọn tài khoản nguồn và kỳ cần thanh toán; cho trả một phần. Khoản vượt số tiền của kỳ trở thành tiền trả trước/credit trên thẻ, không tạo chi phí âm. Phần phân bổ cho kỳ không được vượt số còn phải trả của kỳ.
- Phí/lãi nhập riêng và ghi thành expense từ tài khoản trả được người dùng chọn, có category phù hợp. Nếu có gốc và phí, toàn bộ thao tác thành công hoặc rollback cùng nhau.
- Giao dịch mua bị sửa/xóa/backdate sau khi chốt làm kỳ bị đánh dấu cần đối soát lại; không âm thầm sửa kỳ đã chốt. Trước khi sửa phải preview các kỳ bị ảnh hưởng và yêu cầu người dùng xác nhận mở lại kỳ.
- Có thể sửa giao dịch mua thường theo luật hiện tại; thanh toán đã liên kết được sửa/hủy trong luồng thẻ để đồng bộ allocation và ledger.

Phần bổ sung chính: hồ sơ thẻ, kỳ sao kê có version, thành viên kỳ, liên kết phân bổ thanh toán và operation audit. Không tích hợp ngân hàng thật hoặc tạo parser CSV mới trong #176; #117 đang theo dõi parser MUFG riêng.

### Quy tắc kỳ đầu, trả trước và mở lại kỳ

Các lựa chọn dưới đây là quyết định kiến nghị của Codex sau lượt kiểm tra độc lập, cần duyệt cùng thiết kế:

- Với account cũ, ngày bắt đầu theo dõi hồ sơ là ngày hiện tại. Số dư posted trước ngày đó được chụp thành vị thế chuyển sang tại preview; giao dịch từ ngày đó trở đi vào kỳ đầu theo ngày chốt. Lịch sử cũ không đồng thời xuất hiện thành giao dịch mua của kỳ đầu. Vị thế chuyển sang dương theo nghĩa còn nợ tạo dòng dư nợ chuyển sang của kỳ đầu; vị thế có credit tạo credit đầu kỳ, không tạo ledger transfer giả.
- Bật hồ sơ chỉ thay đổi cách theo dõi; không cộng thêm số tiền chuyển sang vào số dư account. UI nêu rõ đây là số theo sổ, cần đối chiếu với sao kê thật. Account loại khác muốn dùng làm thẻ phải đổi loại qua preview ownership/provider/usage đầy đủ; không đổi tự động.
- Nợ còn lại của kỳ cũ giữ nguyên ở kỳ cũ, không sao chép vào số phải trả của kỳ mới. Tổng nghĩa vụ được tính từ các kỳ còn nợ cộng vị thế chưa chốt; không cộng số dư account và dư nợ sao kê lần hai.
- Phần trả dư là credit chưa phân bổ, có liên kết tới khoản tiền đã trả. Khi chốt kỳ hoặc ghi thêm khoản trả, phân bổ credit cho các kỳ đã chốt còn nợ theo hạn trả rồi ngày chốt, cũ nhất trước. Việc phân bổ credit không tạo thêm biến động tiền; phần chưa dùng tiếp tục hiển thị riêng.
- Khi mở lại kỳ đã thanh toán, preview phải cho thấy các allocation thay đổi. Khoản đã phân bổ vượt tổng kỳ mới được giải phóng về credit và phân bổ lại theo cùng thứ tự; commit chỉ sau xác nhận preview hiện hành. Không sửa/xóa khoản tiền ngân hàng thực chỉ vì allocation đổi. Nếu thay đổi làm vị thế kỳ đầu thay đổi, hồ sơ cũng chuyển sang cần đối soát lại.

## 6. Vay và cho vay

Khoản vay là đối tượng riêng với hướng vay/cho vay, người đối ứng, currency, ngày bắt đầu, hạn trả tùy chọn, gốc đầu kỳ, trạng thái và version. Nó không giả làm tài khoản tiền mặt. Người đối ứng thuộc dữ liệu của chính user, không yêu cầu tài khoản đăng nhập/chia sẻ.

Tách hai cách bắt đầu:

1. **Khoản mới, có chuyển tiền ngay:** người dùng chọn account nhận/chi; service ghi ledger và event giải ngân cùng transaction.
2. **Khoản đã tồn tại trước khi theo dõi:** nhập gốc còn lại và mốc bắt đầu; không tạo lại dòng tiền đã xảy ra. Xem rõ thay đổi phải thu/phải trả trước khi xác nhận.

Mỗi lần trả gồm gốc và lãi/phí tùy chọn. Gốc phải dương và không vượt dư nợ; các thành phần còn lại không âm và tổng phải dương. MVP từ chối trả vượt gốc khoản vay, khác với thẻ có thể có credit. Với khoản cho vay, phần lãi nhận là income thông thường; không tự tính APR, lịch khấu hao hoặc phạt trả chậm.

Gốc còn lại được tính từ baseline và các event còn hiệu lực; không cho client sửa trực tiếp số còn nợ. Khóa khoản vay và account theo thứ tự cố định; kiểm tra expectedVersion và idempotency. Hai lần trả đồng thời không được làm gốc âm.

Sửa/hủy giải ngân hoặc thanh toán phải giữ chuỗi hợp lệ: nếu làm lần trả sau vượt gốc thì từ chối, nêu giao dịch phụ thuộc. Không xóa cứng lịch sử. Chỉ archive khoản đã tất toán; cho mở lại qua thao tác có audit nếu cần đảo một lần trả.

Phần bổ sung chính: khoản vay, event gốc và liên kết transaction/operation. Phí/lãi dùng ledger/category hiện có. Chưa chuyển các dòng trong account “Nợ” cũ sang mô hình mới khi chưa có lựa chọn tường minh của người dùng.

## 7. Nộp/rút và đối soát

Nộp/rút là lối vào thuận tiện cho transfer hiện có, nguồn/đích luôn hiển thị. Nếu nguồn nằm ngoài hệ thống, người dùng cần khai báo account hoặc chọn luồng số dư đầu kỳ/đối soát phù hợp; không mặc định biến tiền nộp vào thành thu nhập.

MVP đối soát **số dư hiện tại** của tài khoản tiền; không cho backdate mốc trong lần phát hành đầu. Preview có thời điểm server, số dư posted theo ledger, pending hiển thị riêng, số dư thực tế nhập và chênh lệch. Đối soát khoản phải trả thẻ dùng luồng kỳ sao kê, không trộn vào đối soát tiền mặt/ngân hàng.

- Số dư posted hiện tại là starting balance cộng biến động posted còn hiệu lực có ngày giao dịch đến ngày hiện tại. Pending và giao dịch tương lai được liệt kê riêng. Số dư book hiện hành vẫn tuân theo ledger; UI nêu rõ phần chênh do pending/future.
- Commit khóa account, kiểm tra revision và tính lại giá trị trước khi áp dụng. Bất kỳ mutation ảnh hưởng preview nào đều khiến preview cũ bị từ chối để người dùng tải lại.
- Chênh lệch bằng 0: lưu mốc đã đối soát, không tạo giao dịch tiền bằng 0.
- Chênh lệch khác 0: lý do bắt buộc; ghi adjustment có liên kết mốc và audit. Cần hoàn thiện xuyên suốt hỗ trợ ADJUSTMENT trước khi dùng, bao gồm mapper, query aggregation, snapshots và portability.
- Account có posted balance kỳ vọng 10.000, thực tế 9.000: tạo delta −1.000. Nếu còn pending −500 thì book balance sau điều chỉnh là 8.500, trong khi posted đã đối soát là 9.000; không điều chỉnh thêm lần hai vì pending.
- Đổi baseline chỉ cho account mới chưa có giao dịch. Với account có lịch sử, dùng operation điều chỉnh; không ghi đè số dư trực tiếp.
- Sửa/xóa/backdate bản ghi ảnh hưởng mốc đã đối soát làm mốc đó cần kiểm tra lại. Hủy adjustment phải đảo cùng mốc; không sửa ngầm bản ghi đã xác nhận.

Phần bổ sung chính: phiên preview, mốc đối soát/version, liên kết adjustment và lịch sử audit; thao tác nộp/rút tái sử dụng transfer.

## 8. Ranh giới hệ thống và khả năng phục hồi

- Ledger sở hữu tiền, balance impact và phân loại kinh tế. Services thẻ/vay/đối soát gọi port/command; không tự sửa entity số dư qua đường tắt.
- Cùng một operation tạo gốc/phí/liên kết/audit phải atomic. Idempotency key + request hash: cùng key/cùng payload trả lại kết quả cũ; khác payload trả conflict.
- Mọi command kiểm tra ownership, archived account, currency và expectedVersion khi chỉnh dữ liệu hiện có. Thứ tự khóa account/loan/statement cố định; không giữ khóa database trong lúc gọi dịch vụ ngoài.
- Account có khoản vay hoặc sao kê liên kết không được xóa bằng cascade làm mất lịch sử. Deletion preview phải đếm dependency mới, nêu cách đóng/đảo trước; archive không cho nhận biến động mới.
- Backup có version mới và đủ profile, baseline, events, statements, allocations, reconciliation/audit và ledger purposes. Restore bản mới phải kiểm tra tham chiếu và dựng lại số dư/báo cáo; backup cũ vẫn đọc được với defaults, không tự tạo khoản vay.
- UI dùng form tập trung cho hành động thay đổi tiền; validation tại trường, trạng thái lưu/tải rõ, lỗi giữ dữ liệu để retry. Không lộ enum/mã kỹ thuật trong luồng sản phẩm. Các locale hiện có cần đủ nhãn và fallback theo quy tắc repo.
- Import email/PDF/CSV và receipt hiện có mặc định giữ ý nghĩa cũ. Việc nhập giao dịch vào account có credit profile phải được ghi nhận vào kỳ đúng quy tắc; không tự gộp pending/posted.

## 9. Dữ liệu cũ và rollout

Migration chỉ thêm schema/default và cập nhật khả năng đọc/ghi, không đoán nghiệp vụ từ ghi chú, không tự chuyển account Merpay/Nợ và không tự sửa giao dịch production.

Việc nhận một account thẻ cũ vào theo dõi cần preview có version và xác nhận tại ứng dụng. Việc phân loại lại các khoản vay/giao dịch cũ chưa đủ thông tin nhận tiền phải có preview riêng, cho người dùng chọn rõ cách chuyển đổi; không dùng một script suy luận hàng loạt. Chức năng mới phải dùng được cho khoản mới và baseline được khai báo trước khi xử lý lịch sử cũ.

### Phạm vi công cụ xử lý lịch sử trong MVP

MVP **bao gồm chuyển đổi thủ công từng giao dịch đã chọn**, với preview và xác nhận, cho bốn trường hợp: expense thành trả gốc thẻ (chọn thẻ đích), income/expense thành gốc vay/cho vay (chọn khoản vay và chiều phù hợp), income/expense thành transfer nộp/rút (chọn tài khoản còn thiếu), và income/expense thành adjustment có lý do. Không có quét ghi chú hoặc auto-convert hàng loạt.

Chuyển đổi giữ nguyên transaction identity, ngày, số tiền, ghi chú và provenance có thể giữ hợp lệ; preview nêu rõ thay đổi balance impact, category, báo cáo, khoản vay/kỳ sao kê và các mốc bị ảnh hưởng. Event vay liên kết giao dịch gốc không tạo thêm dòng tiền; nếu vừa khai báo baseline vừa liên kết lịch sử, preview phải chỉ rõ gốc nào được baseline bao phủ và từ chối tính hai lần. Chỉ chấp nhận giao dịch regular còn hiệu lực, chưa thuộc operation có liên kết; phải đi qua các luật source lock hiện có. Giao dịch import khóa trường phải được mở khóa theo cơ chế hỗ trợ hiện tại hoặc bị từ chối rõ ràng, không bỏ qua khóa nguồn.

Mọi chuyển đổi có request hash/idempotency, expectedVersion, account ownership/currency/archive và audit trước/sau. Nếu đổi type/category/source shape không thể giữ provenance hợp lệ thì từ chối, không âm thầm xóa nguồn. Cơ chế hoàn tác là operation có preview áp lại trạng thái trước và chỉ cho khi không phá các allocation/event phụ thuộc về sau. Chưa chạy bất kỳ chuyển đổi nào lên dữ liệu thật trong giai đoạn thiết kế.

PR phải ghi rõ ảnh hưởng API, Flyway, backup format và số liệu báo cáo. Chạy test, review và CI trước; merge/deploy và chuyển đổi dữ liệu thật là các mốc riêng, không được coi đã thực hiện khi code mới chỉ hoàn tất.

## 10. Kiểm chứng bắt buộc

- Bảng nghiệp vụ ở mục 4 được kiểm bằng domain và service integration; khoản vay/trả gốc/adjustment không rơi vào earned income, consumption hoặc budget.
- Số dư account, gốc vay, allocation sao kê và snapshot khớp sau tạo/sửa/hủy; tính lại từ nguồn cho cùng kết quả.
- Duplicate request, stale version, hai lần thanh toán đồng thời, currency khác, account khác user và account archive.
- Kỳ chốt tháng 2 và ngày 29–31; thanh toán một phần, trả dư thẻ, khoản vay trả vượt gốc, phí/lãi cùng operation rollback.
- Đối soát delta 0/âm/dương, có pending, có giao dịch tương lai; mutation sau preview và backdate sau mốc.
- Backup/restore bản cũ và mới; account deletion preview và archive; import/receipt vào tài khoản thẻ.
- Frontend: form tạo/cấu hình, partial payment, server conflict, retry cùng payload, cancel/reload và xác nhận không bắn hai lần.
- Các lệnh kiểm chứng sẽ được xác định cụ thể trong implementation plan: focused backend/frontend trước, sau đó backend test/build/format và frontend typecheck/test/build phù hợp.

## 11. Thứ tự thực hiện sau khi duyệt

Ba phần dùng chung ledger/reporting nên triển khai nối tiếp trong worktree riêng: (1) nền tảng phân loại và đối soát #178, (2) thẻ #176, (3) vay/cho vay #177. Mỗi phần có test, review và PR riêng theo dependency; issue tổng ghi rõ phần đã giao và phần còn lại.

Đề xuất Codex trực tiếp triển khai theo kế hoạch chi tiết, vì các thay đổi tiền, báo cáo và restore phụ thuộc sát nhau. Review độc lập tại các mốc cần thiết; không giao worker tự quyết mô hình tài chính.

## 12. Bốn mục backlog đã lưu

1. [#179 — pending → posted, hủy và hoàn tiền](https://github.com/monmun018/kakeibo-app/issues/179).
2. [#180 — chia khoản chi, tiền gửi hộ và chuyển quốc tế](https://github.com/monmun018/kakeibo-app/issues/180).
3. [#181 — khoản định kỳ, ngân sách và tiền còn có thể chi](https://github.com/monmun018/kakeibo-app/issues/181).
4. [#182 — hoàn tất OCR và liên kết chứng từ](https://github.com/monmun018/kakeibo-app/issues/182).

Mỗi issue có phạm vi, acceptance criteria và dependency, được liên kết trong #175 và Kakeibo Project. Chúng giữ trạng thái Backlog, không bị đóng khi ba chức năng hiện tại hoàn tất.
