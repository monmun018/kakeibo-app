# Thiết kế tính năng CSV theo preset

## Trạng thái

Đề xuất v1 cho tính năng **CSV** trong Công cụ. PayPay là một adapter của tính năng này. [Báo cáo sự cố PayPay](../../30_operations/incident-reports/paypay-csv-import-2026-11-16.md) ghi lại dữ liệu và lỗi của luồng cũ.

## 1. Mục tiêu

- Hiển thị tên **CSV** trong Công cụ và dùng `/tools/csv` làm đường dẫn chính. Redirect `/tools/import-csv` để giữ các liên kết hiện có.
- Dùng chung luồng tải lên, nhận diện, xem trước, cấu hình, ghi Ledger và xem lịch sử. Mỗi định dạng đăng ký một preset với adapter có schema rõ ràng.
- V1 có preset `PAYPAY` cho lịch sử giao dịch tiếng Nhật hoặc tiếng Anh và preset `KAKEIBO_EXPORT` cho file do Kakeibo xuất.
- Bỏ `GENERIC` và màn hình ghép cột tự do. Chỉ mở phiên cho file khớp một preset đã đăng ký.
- Với PayPay, đọc đúng ngày, chiều tiền và đối tác, cho người dùng chọn tài khoản, tách các dòng lọc, trùng, lỗi và hỗ trợ nhập lại các khoảng ngày chồng lấn.

## 2. Ngoài phạm vi

- API PayPay, đồng bộ nền hoặc trang tích hợp PayPay riêng.
- Preset cho Merpay và các CSV ngân hàng/thẻ chưa có schema cùng fixture kiểm thử.
- Chuyển luồng MUFG Direct và sao kê PDF sang tính năng này. MUFG hiện có parser và lifecycle nguồn riêng. Có thể chia sẻ bộ đọc CSV theo nhu cầu khi bổ sung preset ngân hàng.
- Ghi nạp ví PayPay dưới dạng transfer, tách một khoản thanh toán kết hợp thành nhiều giao dịch theo nguồn tiền và chống trùng giữa PayPay với các nguồn khác.
- Quy đổi ngoại tệ, thay đổi quy trình xuất CSV hoặc khôi phục toàn bộ dữ liệu từ CSV. Với khoản chi PayPay ở nước ngoài, dùng cột tiền Yên do PayPay cung cấp.
- Dữ liệu tài chính cá nhân trong Git. Test fixture phải dùng dữ liệu tổng hợp.

## 3. Kiến trúc CSV và hợp đồng adapter

### 3.1. Trách nhiệm của phần lõi và adapter

| Thành phần | Trách nhiệm |
| --- | --- |
| `CsvDocumentReader` | Đọc cấu trúc CSV thành header và bản ghi logic có vị trí nguồn. Xử lý BOM, encoding, delimiter, dấu nháy, trường nhiều dòng và giới hạn upload. Không đoán ý nghĩa cột. |
| `CsvPresetRegistry` | Đăng ký adapter theo `(presetId, schemaVersion)`, cung cấp danh sách preset và chọn đúng adapter khi upload. Cặp ID và version phải duy nhất. |
| `CsvPresetAdapter` | Khai báo metadata và encoding/delimiter hỗ trợ, so khớp chữ ký header, xác thực tùy chọn riêng và chuẩn hóa dòng. Adapter khai báo chiều tiền, loại giao dịch, lý do lọc và khóa nguồn nếu có. |
| `CsvImportCommandService` | Quản lý session và file, kiểm tra quyền sở hữu, xác thực tài khoản/danh mục, gọi Ledger, kiểm soát transaction, thống kê kết quả và tạo error report. |

`CsvPresetAdapter` là interface trong `dataportability.csv.application`. Các adapter có thể dùng chung `CsvDocumentReader` và các kiểu dữ liệu dòng. Không cần lớp cha có trạng thái. Hợp đồng có bốn thao tác.

1. `descriptor()` trả ID, phiên bản schema, nhãn, cấu hình đầu vào được hỗ trợ và thông tin tùy chọn cho preset.
2. `match(header)` kiểm tra chữ ký và báo khớp, không khớp, hoặc header có dấu hiệu của preset nhưng thiếu hay lặp cột bắt buộc. Nhận diện dựa vào tên đầy đủ, sau khi chuẩn hóa theo schema. Tên file và đuôi file chỉ dùng để hiển thị hoặc kiểm tra đầu vào.
3. `validateOptions(options)` xác thực và chuẩn hóa các tùy chọn nghiệp vụ theo preset. Phần lõi kiểm tra quyền sở hữu và trạng thái tài khoản, danh mục khi đối chiếu các lựa chọn này.
4. `parse(row, options)` trả một trong ba kết quả `CANDIDATE`, `FILTERED` hoặc `INVALID`. Cả ba mang vị trí dòng nguồn. `CANDIDATE` có ngày, loại, số tiền dương, tiền tệ, tham chiếu tài khoản nguồn/đích, danh mục, đối tác và ghi chú khi có. Khóa chống trùng và provenance là tùy chọn theo preset. `FILTERED` và `INVALID` có mã lý do để dùng trong thống kê hoặc error report.

Adapter xử lý dữ liệu đầu vào và quy tắc nguồn, không query DB hay ghi Ledger. Phần lõi xử lý khóa chống trùng nếu adapter cung cấp, chọn cách gọi Ledger dựa trên loại giao dịch đã chuẩn hóa và sở hữu transaction. Các adapter cùng đi qua một service, controller và màn hình. Thêm preset bằng cách đăng ký adapter và fixture. Nếu preset cần tùy chọn riêng, frontend đăng ký phần cấu hình tương ứng trong cùng màn hình.

`PAYPAY` dùng `PayPayCsvAdapter`, `KAKEIBO_EXPORT` dùng `KakeiboExportCsvAdapter`. Hai adapter v1 đọc CSV UTF-8 phân cách bằng dấu phẩy, có hoặc không có BOM. Shift-JIS và tab là đặc tính đầu vào mà adapter tương lai có thể khai báo, mỗi lựa chọn cần fixture của định dạng đó.

### 3.2. Nhận diện, chọn preset và mở phiên

Người dùng có thể để hệ thống tự nhận diện hoặc chọn một preset trong danh sách. Lựa chọn này được gửi kèm lúc upload. Server luôn kiểm tra chữ ký trước khi tạo phiên.

| Kết quả | Hành vi |
| --- | --- |
| Một preset khớp hoặc preset đã chọn khớp | Tạo session, lưu `presetId` và `schemaVersion`, trả preset và preview. |
| Không có preset khớp | Trả HTTP 422 với `CSV_PRESET_UNSUPPORTED`. UI liệt kê định dạng được hỗ trợ. Nếu adapter có chẩn đoán header thiếu/lặp hoặc nhận ra dấu hiệu bản ngoài phạm vi, UI hiển thị hướng dẫn sửa file hoặc xuất đúng phiên bản. |
| Nhiều preset khớp khi tự động nhận diện | Trả HTTP 422 với `CSV_PRESET_AMBIGUOUS` và danh sách ứng viên để người dùng chọn rồi gửi lại file. |
| Preset được chọn không khớp file | Trả HTTP 422 với `CSV_PRESET_MISMATCH`, kèm cột cần kiểm tra nếu xác định được. |

PATCH và commit dùng đúng ID/version đã lưu trong session. PATCH chỉ đổi tùy chọn được adapter hỗ trợ. Chọn định dạng khác cần tải lại file để khởi tạo phiên mới. Duy trì khả năng đọc version đã lưu trong thời hạn các phiên chờ tương ứng. Preview và commit đi qua cùng bộ đọc và adapter, nên áp dụng cùng quy tắc về cột, kiểu dữ liệu và lỗi.

### 3.3. Chữ ký của adapter PayPay

`PayPayCsvAdapter` nhận hai bộ header của cùng preset `PAYPAY`. Mỗi bộ có bảy cột bắt buộc, mỗi cột xuất hiện đúng một lần. So khớp tên đầy đủ sau khi trim, dùng `Locale.ROOT` cho tên tiếng Anh. File có thể đổi thứ tự hoặc thêm cột. Hai bộ header dùng cùng adapter, mô hình dòng và chính sách nghiệp vụ.

| Header tiếng Nhật | Header tiếng Anh | Vai trò |
| --- | --- | --- |
| `取引日` | `Date & Time` | Ngày giờ nguồn |
| `出金金額（円）` | `Amount Outgoing (Yen)` | Số tiền ra JPY |
| `入金金額（円）` | `Amount Incoming (Yen)` | Số tiền vào JPY |
| `取引内容` | `Transaction Type` | Phân loại nguồn |
| `取引先` | `Business Name` | Đối tác |
| `取引方法` | `Method` | Phương thức để ghép tài khoản |
| `取引番号` | `Transaction ID` | ID nguồn để tạo khóa chống trùng |

Khi ít nhất sáu trong bảy tên của một bộ xuất hiện nhưng thiếu hoặc lặp cột bắt buộc, adapter trả chẩn đoán header cho bộ đó. Nếu cả hai bộ cùng xuất hiện trong một file, adapter báo header không hợp lệ và hướng dẫn dùng một bộ header. Server trả lỗi theo mục 3.2. Tên các trường tiếng Nhật đã được đối chiếu với file thực tế và [PayPay Help](https://paypay.ne.jp/help/c0447/).

## 4. Đọc và ghi dữ liệu PayPay

### 4.1. Ngày, số tiền và lỗi đọc dòng

Adapter đọc ngày giờ `uuuu/MM/dd HH:mm:ss` với `ResolverStyle.STRICT` cho cả hai bộ header. Giữ nguyên ngày giờ nguồn cho khóa chống trùng và lấy ngày theo lịch của timestamp đó khi ghi Ledger. Ngày giờ thiếu giây hoặc không hợp lệ là `invalid_date`. Cả ba file đã kiểm tra đều có giây.

Trong hai cột số tiền JPY, yêu cầu đúng một ô chứa số nguyên dương, ô còn lại trống hoặc là `-`. Cho phép dấu phẩy phân nhóm hợp lệ như `"5,283"`. Số âm, số 0, ký tự ngoài định dạng số, cả hai ô có tiền hoặc cả hai ô trống đều là `invalid_amount`. Chiều tiền phải khớp loại giao dịch. Chỉ dùng số tiền trong cột Yên.

ID nguồn là chuỗi đã trim và giữ nguyên số 0 đầu hoặc tiền tố. ID trống hoặc `-` là `missing_provider_transaction_id`. Loại chưa nhận diện là `unsupported_paypay_type`. Chuẩn hóa đối tác trống hoặc `-` thành `null`. Lỗi dữ liệu một dòng không dừng parser ở các dòng tiếp theo.

### 4.2. Phân loại giao dịch

| Loại tiếng Nhật | Loại tiếng Anh đã thấy | Token dùng chung | Chiều | Mặc định | Khi bật bao gồm biến động điểm |
| --- | --- | --- | --- | --- | --- |
| `支払い` | `Payment` | `PAYMENT` | Outgoing | `EXPENSE` | `EXPENSE` |
| `送った金額` | `Money Sent` | `MONEY_SENT` | Outgoing | `EXPENSE` | `EXPENSE` |
| `受け取った金額` | `Money Received` | `MONEY_RECEIVED` | Incoming | `INCOME` | `INCOME` |
| `返金` | `Refund` | `REFUND` | Incoming | `INCOME` | `INCOME` |
| `請求書払い` | Chưa thấy trong mẫu EN | `BILL_PAYMENT` | Outgoing | `EXPENSE` | `EXPENSE` |
| `チャージ` | `Top-Up` | `TOP_UP` | Incoming | `FILTERED` | `FILTERED` |
| `ポイント、残高の獲得` | `Points, Balance Earned` | `POINTS_EARNED` | Incoming | `FILTERED` | `INCOME` |
| Chưa thấy trong mẫu JP | `Invested` | `INVESTED` | Outgoing | `FILTERED` | `EXPENSE` |
| `ポイント、残高の取消` | `Points, Balance Removed` | `POINTS_REMOVED` | Outgoing | `FILTERED` | `EXPENSE` |
| `期間限定ポイントの期限切れ` | Chưa thấy trong mẫu EN | `POINTS_EXPIRED` | Outgoing | `FILTERED` | `EXPENSE` |

`Refund` tăng tổng thu nhập trong mô hình báo cáo hiện tại. V1 lọc mọi khoản nạp ví. `includePointTransactions` mặc định là `false`. Nếu bật, các dòng nhận, đầu tư, thu hồi hoặc hết hạn điểm trong bảng sẽ đi vào tổng thu hoặc chi JPY. Thanh toán hoá đơn là chi tiêu. Thanh toán bằng điểm hoặc kết hợp điểm với nguồn khác vẫn được phân loại theo loại thanh toán, vì tùy chọn điểm chỉ áp dụng cho các biến động điểm trong bảng. PayPay xác nhận lịch sử tải xuống có thể chứa thanh toán hóa đơn và điểm có thời hạn đã hết hạn. [Thông báo xuất lịch sử giao dịch của PayPay](https://about.paypay.ne.jp/pr/20250206/01/)

### 4.3. Chọn tài khoản

- **Một tài khoản (`SINGLE_ACCOUNT`).** Yêu cầu người dùng chọn `targetAccountId` là tài khoản JPY đang hoạt động và thuộc chính họ. Tất cả các dòng được ghi đi vào tài khoản đã chọn. Tuyệt đối tránh fallback lấy tài khoản đầu tiên.
- **Ghép theo phương thức (`BY_METHOD`).** UI liệt kê các phương thức từ toàn bộ file sau khi áp dụng bộ lọc loại giao dịch. Người dùng chọn tài khoản JPY đang hoạt động cho từng phương thức qua `methodAccountIds`, với khóa là mã phương thức do adapter xác định. Mã này dùng để ghép tài khoản. Có thể gợi ý tài khoản trùng tên duy nhất sau chuẩn hóa. Nếu bật `AUTO_CREATE`, phương thức đã nhận diện mà chưa được ghép có thể tạo tài khoản lúc commit. `PayPay残高` / `PayPay Balance` và `PayPayポイント` / `PayPay Point` dùng `EWALLET` và provider `PAYPAY`. `クレジット` / `Credit` và `PayPayカード` / `PayPay Card` với nhãn thẻ đi kèm dùng `CARD` và không gán provider `PAYPAY`, vì provider này chỉ hỗ trợ `EWALLET`. Giữ phần định danh thẻ được PayPay cung cấp để phân biệt tài khoản. Phương thức trống, `-` hoặc chưa nhận diện cần được ghép tường minh hoặc dùng chế độ một tài khoản.

Với một dòng kết hợp nhiều nguồn, ví dụ `PayPayポイント (100円), PayPay残高 (900円)`, bộ đọc giữ toàn bộ nội dung trong một ô. Adapter nhóm theo bộ phương thức, bỏ số tiền từng phần khỏi khóa dùng để ghép tài khoản. Preview hiển thị tổng JPY đã ghi trong cột tiền và thành phần nguồn. Ở chế độ `BY_METHOD`, nhóm kết hợp cần được ghép tường minh vào một tài khoản và không tham gia `AUTO_CREATE`. UI nói rõ toàn bộ số tiền của dòng sẽ ghi vào tài khoản được chọn. Ở chế độ một tài khoản, dùng tài khoản đã chọn cho toàn bộ dòng.

PATCH cấu hình kiểm tra phương thức và tài khoản trên toàn file và trả lỗi có thể sửa tại Step 2 nếu thiếu lựa chọn, tài khoản không hợp lệ hoặc có phương thức chưa ghép và không đủ điều kiện tự tạo. Hiển thị danh sách thiếu kể cả khi người dùng đã có các tài khoản khác. Backend kiểm tra lại ở commit vì tài khoản hoặc kết quả chống trùng có thể thay đổi sau PATCH. Lỗi cấu hình đã biết trả HTTP 400 trước khi ghi và giữ phiên để người dùng sửa. Các dòng lỗi parse vào error report và không tham gia kiểm tra tài khoản. Dòng bị lọc hoặc đã trùng không được làm phát sinh tài khoản mới.

### 4.4. Ghi Ledger và lưu nguồn PayPay

Ghi các dòng PayPay hợp lệ bằng `TransactionCommands.recordImportedTransaction` với `Money` theo JPY và `counterpartyName` lấy từ `Business Name`. Ghi `TransactionSource` với `sourceType = "csv_import"`, `provider = "paypay"`, `providerTransactionId` và `dedupeKey`. `note` để trống trong preset PayPay v1.

Để `TransactionSource.importSessionId = null` cho PayPay CSV. Khóa ngoại hiện tại trỏ đến `transaction_import_sessions` theo migration V31, còn session của tính năng này thuộc `csv_import_sessions`. History và kết quả commit tiếp tục gắn với CSV session thông qua API của Data Portability.

### 4.5. Khóa chống trùng và transaction commit

Dùng `paypay-csv:v1:<sha256>` với SHA-256 trên mảng JSON UTF-8 chứa các giá trị đã chuẩn hóa.

1. ID nguồn dạng chuỗi.
2. Token loại giao dịch dùng chung giữa hai ngôn ngữ ở mục 4.2.
3. Ngày giờ nguồn chuẩn hóa theo `uuuu-MM-dd'T'HH:mm:ss`.
4. Chiều tiền và số nguyên JPY đã bỏ dấu phân nhóm.

Dùng cùng khóa cho `RecordImportedTransactionCommand.idempotencyKey` và `TransactionSource.dedupeKey`. Phương thức, đối tác, tên file, số dòng, session và tài khoản đích không tham gia khóa. Bỏ nhãn `取引方法` / `Method` khỏi khóa vì cách ghi phương thức có thể khác theo ngôn ngữ. Các thành phần dùng trong khóa không trùng trong ba mẫu đang có. Hai mẫu cùng tên kỳ 2025 có số dòng khác nhau và không có ID giao nhau, nên chưa xác nhận được các thành phần này giữ nguyên khi xuất cùng giao dịch ở cả hai ngôn ngữ. Kiểm thử một cặp tổng hợp có cùng giao dịch ở mục 7 và đối chiếu với cặp xuất thực tế nếu có.

Nếu một file có nhiều dòng cùng khóa nhưng phương thức nguồn chuẩn hóa khác nhau, báo lỗi `ambiguous_paypay_row_identity` cho nhóm đó trước khi ghi. Các dòng lặp giống hệt vẫn đi qua quy trình chống trùng bên dưới.

Tuần tự hóa các commit PayPay của cùng một người dùng bằng khóa transaction PostgreSQL `pg_advisory_xact_lock` với namespace riêng cho PayPay CSV. Lấy khóa trước khi đọc lại trạng thái phiên và tra khóa chống trùng. PATCH và commit khóa bản ghi session khi đổi trạng thái để cấu hình dùng cho commit là nhất quán. Quy trình chạy trong một transaction với isolation `READ COMMITTED`.

1. Parse và xác định từng dòng lỗi hoặc bị lọc theo mục 4.1 và 4.2.
2. Với các dòng còn lại, dùng `ImportedTransactionDuplicateChecker.hasIdempotencyKey(userId, key)`. Dòng đã được chấp nhận tính vào `duplicateCount`. Khi gặp cùng khóa trong một file, chỉ chấp nhận một bản ghi và tính các lần lặp tiếp theo là trùng khi bản đầu được ghi thành công.
3. Kiểm tra cấu hình và giải quyết tài khoản cho các dòng còn cần ghi. Chỉ tạo tài khoản sau khi kiểm tra xong cấu hình.
4. Ghi các dòng mới và đếm `importedCount` từ các lần ghi mới. Chỉ các dòng lỗi dữ liệu vào error report. Lỗi ghi Ledger bất ngờ làm rollback toàn bộ commit, bao gồm tài khoản vừa tạo và trạng thái phiên. Nếu không tạo được error report, giữ số dòng lỗi và trả `errorReportAvailable = false` như luồng hiện tại.

Kiểm tra tồn tại và ghi nằm trong cùng phạm vi khóa. Unique index Ledger theo `(user_id, idempotency_key)` vẫn là ràng buộc cuối. UUID trả về từ `recordImportedTransaction` không cho biết dòng mới hay trùng. Query trên `TransactionSource.dedupeKey` hiện cũng không đảm bảo tính duy nhất. Cơ chế này chỉ áp dụng cho namespace khóa PayPay CSV. Giao dịch đã xóa mềm vẫn được coi là đã chấp nhận theo hành vi truy vấn idempotency hiện tại.

## 5. Adapter Kakeibo Export

`KakeiboExportCsvAdapter` nhận header hiện do `CsvTransactionWriter` tạo. So khớp theo tên cột và cho phép đổi thứ tự.

```text
txn_date,type,amount,currency,account_name,to_account_name,category_name,counterparty,note,posting_status,origin_kind,origin_account_name,origin_transfer_direction,excluded_from_reporting
```

- Hỗ trợ các dòng đã ghi sổ (`posted`) thuộc ba loại `income`, `expense` và `transfer`. Dùng ngày ISO, tiền tệ của dòng và số tiền dương như file export. Hiển thị lỗi nếu tài khoản được ghép không cùng tiền tệ. Với transfer, yêu cầu hai tài khoản khác nhau và cùng tiền tệ.
- Ghép tên tài khoản nguồn, tài khoản đích và danh mục theo cột cố định. Người dùng giải quyết tham chiếu thiếu hoặc trùng tên trước khi ghi. Giữ `note` theo nội dung export. Với thu và chi, ghi `counterparty` nếu có. Không tự suy diễn để bỏ tiền tố escape của spreadsheet.
- Dòng có trạng thái khác `posted` hoặc metadata hệ thống như `origin_kind` có giá trị hay `excluded_from_reporting=true` được báo lỗi theo dòng, để tránh biến dữ liệu hệ thống thành giao dịch thu chi thông thường.
- File export chưa có ID giao dịch nguồn. Adapter không tạo khóa dedupe từ ngày hoặc nội dung. UI báo rằng nhập lại cùng file có thể ghi lặp.

## 6. API, dữ liệu và UX

### 6.1. Database migration và phiên cũ

Chọn số Flyway kế tiếp trên nhánh triển khai. `V47` đã có trong worktree. Thêm vào `csv_import_sessions`:

- `preset_id VARCHAR(32)` và `preset_schema_version INTEGER`. Hai giá trị bắt buộc có với session mới và cùng để `NULL` với session lịch sử chưa có preset. Không đặt default tự gán loại file.
- `preset_options_json JSONB NOT NULL DEFAULT '{}'::jsonb` cho cấu hình riêng của adapter.
- `filtered_count INTEGER NOT NULL DEFAULT 0` và `duplicate_count INTEGER NOT NULL DEFAULT 0`.

Session cũ đã commit tiếp tục xuất hiện trong lịch sử, kể cả error report còn hạn. Session cũ đang chờ trả HTTP 409 với `CSV_SESSION_REUPLOAD_REQUIRED` khi PATCH hoặc commit. UI hướng dẫn tải lại file để nhận diện preset. Không gán adapter hồi tố cho dữ liệu lịch sử hoặc tiếp tục xử lý session cũ bằng parser tổng quát. Giữ ngữ nghĩa các trường đếm cũ, gồm `skippedCount` trong history.

### 6.2. API contract

Giữ base path `/import/csv` và đường dẫn lịch sử, error report hiện có.

| API | Thay đổi |
| --- | --- |
| `GET /import/csv/presets` | Trả preset đang nhận upload, gồm ID, nhãn và mô tả file để UI hiển thị trước khi chọn file. |
| `POST /import/csv/upload` | Nhận file kèm `presetId` tùy chọn. Khi thành công trả `presetId`, `schemaVersion`, preview và thông tin cần cấu hình theo adapter. Với `PAYPAY`, thông tin gồm các `Method` quan sát được trong toàn file kèm loại giao dịch để UI áp dụng bộ lọc. Dùng phản hồi ở mục 3.2 nếu không nhận diện được. |
| `PATCH /import/csv/sessions/{id}` | Xác thực `presetOptions` theo adapter của phiên. Với `PAYPAY`, cấu hình `accountMode` (`SINGLE_ACCOUNT` hoặc `BY_METHOD`), `targetAccountId` hoặc `methodAccountIds` tương ứng, `unmatchedStrategy` mặc định `STRICT` và `includePointTransactions` mặc định `false`. `AUTO_CREATE` chỉ áp dụng ở chế độ `BY_METHOD`. Với `KAKEIBO_EXPORT`, cấu hình ghép tài khoản và danh mục đã có trong file. Trả HTTP 400 nếu cấu hình không hợp lệ. |
| `POST /import/csv/sessions/{id}/commit` | Giữ `importedCount`, `errorCount` và `errorReportAvailable`. Bổ sung `filteredCount` và `duplicateCount`. |
| Chi tiết và lịch sử session | Trả preset nếu có, `filteredCount` và `duplicateCount`. Giữ `committedCount` và `errorRows`. |

Với commit thành công, số dòng dữ liệu đã xử lý bằng `importedCount + errorCount + filteredCount + duplicateCount`. Số dòng ước tính ở upload có thể khác nếu file có dòng trống.

### 6.3. Frontend

- Thẻ Công cụ, tiêu đề và breadcrumb hiển thị **CSV**. Màn hình dùng cùng các bước chọn file, xem trước và cấu hình, xác nhận và lịch sử.
- Trước upload, hiển thị các định dạng hỗ trợ và ô chọn preset hoặc tự động nhận diện. Khi file lỗi định dạng, giữ ở bước tải lên và đưa hướng dẫn từ server. Sau nhận diện, hiển thị preset và cột đã đọc. Các trường có thể sửa là tài khoản, danh mục và tùy chọn nghiệp vụ của preset.
- Với PayPay, mặc định tắt tùy chọn bao gồm biến động điểm, nêu nạp ví sẽ được bỏ qua và hiển thị hai chế độ chọn tài khoản. Với Kakeibo Export, hiển thị các tài khoản và danh mục cần ghép theo dữ liệu của file.
- Khi lỗi kiểm tra tài khoản hoặc danh mục, giữ ở bước cấu hình và chỉ rõ tên cần sửa. Kết quả và history hiển thị dòng ghi mới, lọc, trùng và lỗi. Chỉ đưa link error report nếu có báo cáo.

## 7. Kiểm thử và tiêu chí nghiệm thu

1. **Hợp đồng CSV.** Kiểm tra cấu trúc CSV với BOM, CRLF, LF, dấu nháy và trường nhiều dòng. Kiểm tra một kết quả khớp, không khớp, nhiều kết quả khớp, chọn sai preset, thiếu hoặc lặp cột và không mở phiên khi không nhận diện được. File CSV tự đặt cột như `Date,Amount,Credit Card` phải bị từ chối.
2. **Adapter PayPay.** Tạo fixture tổng hợp cho hai bộ header và đủ mười token trong bảng. Kiểm tra thanh toán hóa đơn, điểm hết hạn, nguồn kết hợp trong một ô có dấu phẩy và một ID dùng cho bốn dòng có khóa khác nhau. Hai fixture đặt một số giao dịch giống nhau ở hai ngôn ngữ để kiểm tra khóa và bộ đếm trùng, kể cả khi `Method` và tên đối tác thay đổi. Kiểm tra ID thiếu, loại chưa biết, hai cột có tiền, sai chiều và ngày không hợp lệ.
3. **Adapter Kakeibo Export.** Dùng file sinh từ `CsvTransactionWriter` để kiểm tra schema thực. Kiểm tra ghi thu, chi, transfer, giữ nội dung đối tác/ghi chú và tiền tệ, cùng các lỗi tài khoản không hợp lệ hoặc dòng hệ thống bị loại.
4. **Backend integration với PostgreSQL.** Kiểm tra ghi Ledger và provenance qua commit PayPay, upload lại hoặc chồng lấn, trùng khóa giữa hai người dùng, hai session commit đồng thời cùng người dùng với tài khoản đích khác nhau và không tạo tài khoản cho dòng trùng hoặc lọc. Kiểm tra rollback khi lỗi ghi Ledger, báo cáo chỉ chứa dòng lỗi và session cũ đã commit vẫn đọc được. Khi commit phiên cũ đang chờ, trả mã yêu cầu tải lại.
5. **Frontend.** Kiểm tra tên **CSV** và redirect link cũ, chọn/nhận diện preset, lỗi file ngoài phạm vi, cấu hình theo preset, lỗi thiếu tài khoản và bốn bộ đếm ở kết quả và lịch sử.
6. **Đối chiếu PayPay local.** Với fixture 897 dòng, cấu hình mặc định, tài khoản hợp lệ và Ledger chưa có dữ liệu của file, lần đầu ghi **401**, lọc **496** gồm **480** dòng biến động điểm và **16** dòng nạp ví, trùng **0**, lỗi **0**. Lần nhập lại ghi **0**, lọc **496**, trùng **401**, lỗi **0**. Với mẫu JP 1.137 dòng, cùng điều kiện, lần đầu ghi **613**, lọc **524** gồm **463** dòng biến động điểm và **61** dòng nạp ví. Lần nhập lại ghi **0**, lọc **524**, trùng **613**, lỗi **0**. Khi bật bao gồm điểm trong lần sau, chỉ các dòng điểm đủ điều kiện được ghi mới.

Trước khi mở PR, chạy `./gradlew check` trong `backend` và `npm run typecheck`, `npm run lint`, `npm test` trong `frontend`. Kiểm tra diff để chắc chắn fixture chỉ chứa dữ liệu tổng hợp.
