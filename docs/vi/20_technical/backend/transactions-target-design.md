# Thiết Kế Transactions Sau Khi Hoàn Thiện

## Mục đích

- Mô tả trạng thái đích của backend `transactions` sau khi refactor hoàn tất.
- Giải thích hệ thống sẽ hoạt động như thế nào theo góc nhìn sản phẩm, domain, lưu trữ dữ liệu, và API.
- Ghi lại rõ thiết kế đích để đội ngũ có thể triển khai nhất quán, thay vì chỉ bám vào migration plan.

## Phạm vi

- Mô hình dữ liệu và domain cho transaction
- Cách ghi dữ liệu cho manual entry, import, và receipt OCR
- Cách tính balance
- Cách xử lý transfer
- Cách lưu source metadata, dedupe, và re-import
- Cách đọc dữ liệu cho UI, reporting, và budgeting

## Không nằm trong phạm vi

- Kế hoạch rollout từng phase
- Chi tiết schema migration SQL
- Chi tiết UI/UX cuối cùng cho từng màn hình
- Tích hợp bank sync thực tế

## Tóm tắt ngắn

- Toàn bộ nghiệp vụ tài chính dùng một nguồn sự thật duy nhất là `transactions`.
- Manual entry, PDF import, và receipt confirm đều gọi chung một transaction application service.
- Transfer là một transaction duy nhất có `account_id` và `to_account_id`, không còn cặp `TRANSFER_OUT` / `TRANSFER_IN`.
- Số dư account được cache trên account để đọc nhanh, nhưng luôn xuất phát từ canonical transactions.
- Metadata nguồn vào như `pdf`, `receipt`, `csv`, `bank_sync`, và khi cần cả `manual`, được lưu riêng để phục vụ dedupe, upsert, conflict, và re-import.
- Reporting và budgeting đọc từ canonical transactions, cộng thêm split rows hoặc snapshot khi thật sự cần tối ưu.

---

## 1. Tư duy thiết kế

### 1.1. Hệ thống này là gì

Đây là backend cho một ứng dụng quản lý chi tiêu cá nhân theo kiểu SaaS consumer product, không phải sổ cái kế toán ngân hàng.

Điều đó kéo theo các nguyên tắc:

- Transaction phải gần với thứ user nhìn thấy trên UI.
- User có thể sửa transaction bình thường.
- Import và receipt không được tạo ra một mô hình dữ liệu tách biệt khỏi manual entry.
- Hệ thống cần dễ giải thích, dễ debug, dễ thêm tính năng sản phẩm.

### 1.2. Điều gì là nguồn sự thật

Nguồn sự thật duy nhất cho dữ liệu tài chính là:

- `transactions`

Các thứ khác chỉ là:

- cache để đọc nhanh
- metadata để giải thích nguồn dữ liệu
- snapshot để tối ưu reporting

Không được tồn tại hai financial write model dài hạn cho cùng một hành vi sản phẩm.

---

## 2. Mô hình domain đích

## 2.1. Account

Account là nơi giữ tiền hoặc ghi nhận biến động tiền của user.

Ví dụ:

- tiền mặt
- tài khoản ngân hàng
- ví điện tử
- thẻ

### Trường chính

- `id`
- `user_id`
- `name`
- `type`
- `currency`
- `icon`
- `color`
- `starting_balance`
- `starting_balance_at`
- `current_balance`
- `is_archived`
- `created_at`
- `updated_at`

### Vai trò trong hệ thống

- Là container tài chính để transaction đi qua.
- Là nơi giữ `current_balance` như một cache đọc nhanh.
- Không phải nơi giữ lịch sử biến động chi tiết. Lịch sử biến động nằm ở `transactions`.

### Ghi chú về opening balance

- `starting_balance` không phải lúc nào cũng bắt buộc nhập.
- Giá trị mặc định hợp lý là `0`.
- Field này vẫn nên tồn tại vì nó giải quyết bài toán onboarding một account đã có sẵn tiền tại thời điểm user bắt đầu dùng app.
- Nếu không có field này, hệ thống thường phải tạo một transaction giả chỉ để biểu diễn số dư ban đầu, làm bẩn transaction history và gây khó hiểu cho user.
- `starting_balance_at` là ngày hiệu lực của baseline tài chính này, không phải ngày tạo record.
- `created_at` chỉ trả lời câu hỏi "record account được tạo lúc nào".
- `starting_balance_at` trả lời câu hỏi "số dư khởi tạo này có hiệu lực từ ngày nào".
- Hai khái niệm này khác nhau và không nên gộp.

## 2.2. Transaction

Transaction là bản ghi tiền tệ canonical, cũng là bản ghi mà user hiểu và thao tác trực tiếp.

### Trường chính

- `id`
- `user_id`
- `type`
  - `expense`
  - `income`
  - `transfer`
  - tùy chọn `adjustment_system`
- `account_id`
- `to_account_id` cho transfer
- `amount`
- `currency`
- `txn_date`
- `counterparty_name`
- `note`
- `category_id`
- `posting_status`
  - `posted`
  - `pending`
- `source_metadata_id` tùy chọn
- `is_user_edited`
- `deleted_at`
- `created_at`
- `updated_at`

### Giải thích các field dễ gây nhầm

- `counterparty_name` là tên đối tác giao dịch mà user nhìn thấy trên UI.
- Với expense, đây có thể là tên cửa hàng hoặc merchant.
- Với income, đây có thể là người chuyển tiền hoặc nguồn tiền.
- Với một số import source, đây là tên lấy từ statement hoặc OCR sau khi normalize.
- Dùng `counterparty_name` rõ hơn việc vừa có `merchant_name` vừa có `payee`, vì hệ thống này không chỉ xử lý chi tiêu ở cửa hàng.

### Trạng thái transaction

- `posting_status = posted`
  - transaction đã được xác nhận là giao dịch thật và đang có hiệu lực nghiệp vụ bình thường
- `posting_status = pending`
  - transaction đã tồn tại ở dạng user-visible nhưng vẫn có thể thay đổi hoặc biến mất khi upstream xác nhận lại
  - ví dụ điển hình là giao dịch thẻ đang chờ settle hoặc dòng bank sync đang ở trạng thái pending
- `pending` không dùng cho OCR draft hoặc import preview
  - draft và preview chưa phải canonical transaction nên không nên ghi vào `transactions`
- `ignored` không nên là transaction status
  - nếu user bỏ qua một dòng import hoặc một candidate trước khi tạo transaction, đó là trạng thái của source ingest hoặc import review, không phải trạng thái của financial record canonical
- `deleted` cũng không nên là posting status
  - xóa là lifecycle concern, nên biểu diễn bằng `deleted_at` thay vì trộn vào cùng posting status

### Quy tắc cốt lõi

- Một transaction là một record user có thể nhìn thấy.
- `amount` luôn là số dương để giảm độ rối trong logic sản phẩm.
- Ảnh hưởng đến balance được suy ra từ `type` và vai trò của account trong transaction.
- Transaction có thể sửa được trong các workflow bình thường.
- Xóa mặc định là soft delete thông qua `deleted_at`.

## 2.3. Transaction Source Metadata

Đây là nơi lưu nguồn gốc của transaction.

### Mục đích

- biết transaction đến từ đâu
- dedupe khi import
- hỗ trợ re-import
- hỗ trợ conflict resolution
- chuẩn bị cho bank sync tương lai

### Trường chính

- `transaction_id`
- `source_type`
  - `manual`
  - `pdf`
  - `receipt`
  - `csv`
  - `bank_sync`
- `provider`
- `provider_account_ref`
- `provider_transaction_id`
- `provider_pending_id`
- `import_session_id`
- `source_file_hash`
- `source_row_hash`
- `dedupe_key`
- `raw_payload_json`
- `first_seen_at`
- `last_seen_at`

### Ý nghĩa

- `transactions` lưu business record.
- `transaction_source_metadata` giải thích record đó được sinh ra từ đâu và map lại với upstream identity như thế nào.

### Quan hệ với transaction

- Quan hệ đúng nên là `transaction` 1 - 0..1 `transaction_source_metadata`.
- Không phải transaction nào cũng bắt buộc có metadata row riêng.
- Manual transaction đơn giản có thể không cần source metadata nếu sản phẩm không cần truy vết sâu.
- Các transaction đến từ import, OCR, CSV, hoặc bank sync thì gần như chắc chắn cần metadata này.

### Tại sao không nhét tất cả vào bảng `transactions`

- Các field như `provider_transaction_id`, `source_row_hash`, `raw_payload_json`, `last_seen_at` có lifecycle khác với business fields của transaction.
- Nếu nhét tất cả vào `transactions`, bảng canonical sẽ bị phình to, nhiều cột sparse, và khó giữ ranh giới domain rõ ràng.
- `transactions` nên trả lời câu hỏi "giao dịch tài chính này là gì".
- `transaction_source_metadata` nên trả lời câu hỏi "giao dịch này đến từ đâu, map với upstream như thế nào, và hệ thống dedupe/re-import nó ra sao".
- Tách sidecar table giúp import/sync logic tiến hóa mà không làm bẩn core financial model.

## 2.4. Transfer

Transfer không phải hai transaction tách biệt.

### Mô hình đúng

- một transaction duy nhất
- `type = transfer`
- `account_id` là account nguồn
- `to_account_id` là account đích

### Balance effect

- trừ tiền ở `account_id`
- cộng tiền ở `to_account_id`

### Lợi ích

- API đơn giản hơn
- UI đơn giản hơn
- không cần reconstruct transfer pair từ storage
- giảm rủi ro lệch dữ liệu giữa hai posting

## 2.5. Split Transaction

Split transaction là tính năng tùy chọn nhưng nên được thiết kế sẵn.

### Mô hình

- transaction cha giữ account movement
- split rows giữ category allocation

### Khi nào cần split

- một giao dịch thực tế duy nhất nhưng cần phân bổ vào nhiều category
- ví dụ:
  - đi siêu thị một lần nhưng gồm đồ ăn, đồ gia dụng, đồ cho thú cưng
  - một khoản thu nhập cần chia vào nhiều mục đích theo dõi

### Tư duy đúng

- Split transaction không phải nhiều giao dịch độc lập.
- Nó là một financial event duy nhất.
- Account balance chỉ được tác động một lần bởi parent transaction.
- Phần split chỉ dùng để phân bổ cho reporting, budgeting, và analytics theo category.

### Cấu trúc dữ liệu đề xuất

Parent transaction:

- giữ:
  - `account_id`
  - `type`
  - `amount`
  - `currency`
  - `txn_date`
  - `counterparty_name`
  - `note`
- không nên vừa là account movement vừa là category allocation chi tiết

Split rows:

- `id`
- `transaction_id`
- `category_id`
- `amount`
- `note`
- `sort_order`

### Invariants bắt buộc

- tổng `split.amount` phải bằng `transaction.amount`
- split rows không được tự tạo balance effect riêng
- mọi split row phải thuộc cùng một parent transaction
- nếu transaction có split rows thì category reporting phải đọc từ split rows
- khi transaction đã có split rows, `category_id` của parent transaction không nên tiếp tục được dùng như category nguồn cho báo cáo

### Lý do không lưu mỗi split thành một transaction riêng

- user chỉ thực hiện một giao dịch thật
- account chỉ biến động một lần
- nếu lưu thành nhiều transaction, reporting và balance sẽ dễ bị double count
- import, dedupe, edit history, và UI đều phức tạp hơn không cần thiết

### Cách tạo split transaction

1. tạo parent transaction với tổng `amount`
2. tạo các split rows con
3. validate tổng split bằng tổng parent
4. update balance account đúng một lần theo parent transaction

### Cách sửa split transaction

- cho phép sửa:
  - field của parent transaction
  - danh sách split rows
  - amount của từng split
- nếu tổng amount của parent đổi thì split composition cũng phải được validate lại
- không chấp nhận trạng thái parent amount và split total lệch nhau

### Cách xóa split transaction

- xóa parent transaction theo cơ chế delete chuẩn của hệ thống
- split rows đi theo parent transaction và không còn hiệu lực reporting
- balance rollback theo parent transaction, không rollback từng split như các financial event riêng

### Cách đọc cho UI

- transaction list vẫn hiển thị một parent transaction
- UI có thể expand để xem breakdown theo split rows
- user phải cảm nhận đây là một giao dịch, không phải nhiều giao dịch nhỏ

### Cách đọc cho reporting và budgeting

- nếu transaction không có split rows:
  - dùng `category_id` của parent transaction
- nếu transaction có split rows:
  - dùng split rows làm nguồn duy nhất cho category totals

### Tương tác với import và receipt

- import hoặc OCR không nên bắt buộc sinh split ngay từ đầu
- flow hợp lý hơn là:
  - tạo parent transaction trước
  - cho user split lại nếu cần
- split thường là quyết định phân loại của user, không phải raw fact từ upstream

### Khi có split

- reporting theo category đọc từ split rows
- nếu không có split thì đọc từ `category_id` của parent transaction

---

## 3. Write model đích

## 3.1. Một transaction service duy nhất

Mọi financial write đi qua cùng một application service.

Ví dụ:

- tạo transaction thủ công
- sửa transaction
- xóa transaction
- xác nhận receipt OCR
- commit import PDF
- sau này là CSV import hoặc bank sync

### Service này chịu trách nhiệm

- validate ownership
- validate direction của category
- validate currency
- xác định effect lên balance
- persist canonical transaction
- persist source metadata nếu có
- update `accounts.current_balance`
- lưu trạng thái soft delete hoặc conflict metadata khi cần

## 3.2. Manual entry

Manual entry là trường hợp đơn giản nhất:

- user gửi request tạo transaction
- service validate dữ liệu
- ghi vào `transactions`
- thông thường không cần tạo `transaction_source_metadata`
- nếu sản phẩm muốn truy vết nguồn tạo transaction một cách đồng nhất, có thể tạo metadata tối thiểu với `source_type = manual`
- update balance của account

## 3.3. Import PDF

Import PDF vẫn giữ flow `preview -> confirm`, nhưng phần `confirm` phải dùng chung transaction service.

Flow:

1. parse file
2. normalize dữ liệu
3. cho user preview
4. dedupe/match
5. apply qua transaction service

Không được ghi thẳng vào finance table bằng một path riêng.

### Preview data nên nằm ở đâu

- Dữ liệu parse từ PDF trước khi user confirm không nên ghi vào `transactions`.
- Nó cũng không nên được tạo thành "temp transaction" trong canonical transaction table.
- Lý do:
  - preview record chưa phải financial fact được chấp nhận
  - user có thể hủy, sửa mapping, bỏ qua dòng, hoặc upload lại file khác
  - nếu đưa vào `transactions`, canonical table sẽ bị lẫn giữa:
    - giao dịch thật
    - dữ liệu nháp để review

### Thiết kế đúng cho preview

- Dùng import session hoặc staging table riêng cho preview data.
- Các record preview nên sống trong import domain, không sống trong transaction domain.
- Chỉ đến bước `confirm/apply` mới tạo canonical transactions thật.

### Quy tắc chốt

- `transactions` chỉ chứa record đã được hệ thống xem là giao dịch canonical
- preview/import draft phải nằm ngoài `transactions`
- vì vậy không cần hard delete canonical transaction chỉ để dọn preview data

## 3.4. Receipt OCR confirm

Receipt OCR confirm cũng giống import commit:

- draft OCR chỉ là dữ liệu tạm
- khi user confirm thì transaction phải được tạo qua transaction service
- source metadata gắn `source_type = receipt`

## 3.5. Update và delete

### Update

- update trực tiếp canonical transaction
- recalculate balance delta cho account bị ảnh hưởng
- nếu là transfer thì recalculate cả source và destination

### Delete

- mặc định soft delete
- set `deleted_at`
- balance được điều chỉnh lại như khi transaction không còn hiệu lực

### Tại sao mặc định không hard delete

- transaction là business record user đã từng tạo hoặc đã từng được import vào hệ thống
- soft delete an toàn hơn cho:
  - audit nội bộ
  - undo
  - re-import conflict handling
  - điều tra duplicate hoặc mapping sai
- hard delete dễ làm mất dấu vết vì sao balance hoặc reporting đã từng thay đổi
- hard delete chỉ nên dành cho:
  - maintenance task
  - dữ liệu nháp chưa từng trở thành canonical transaction
  - privacy workflow được thiết kế riêng

---

## 4. Read model đích

## 4.1. UI thông thường

Các màn hình thông thường nên đọc trực tiếp từ canonical data:

- transaction list
- transaction detail
- calendar day/month
- account detail

### Nguồn đọc

- `transactions`
- `accounts.current_balance`
- `transaction_splits` nếu có
- `transaction_source_metadata` khi cần provenance

## 4.2. Reporting và budgeting

Reporting không cần projection bắt buộc cho mọi thao tác.

Có thể dùng:

- aggregate SQL trực tiếp trên `transactions`
- joins với `transaction_splits`
- snapshot theo tháng nếu query thực sự nặng

Nguyên tắc là:

- tối ưu khi cần
- không thiết kế phức tạp trước khi có bằng chứng hiệu năng

### Khi volume tăng lớn thì scale như thế nào

- Với app quản lý tài chính cá nhân, phần lớn query là user-scoped, không phải aggregate toàn bộ dữ liệu của hệ thống.
- Query thông thường sẽ luôn có filter mạnh như:
  - `user_id`
  - khoảng thời gian
  - account
  - category
- Vì vậy, vấn đề thực tế đầu tiên không phải là projection toàn cục, mà là:
  - schema rõ ràng
  - index đúng
  - balance cache đúng
  - reporting snapshot đúng chỗ

### Chiến lược scale hợp lý

Giai đoạn đầu:

- transaction list, detail, calendar đọc trực tiếp từ canonical tables
- aggregate reporting dùng SQL trực tiếp trên dữ liệu theo user và theo khoảng thời gian
- balance online đọc từ `accounts.current_balance`

Khi volume tăng:

- thêm monthly summary tables hoặc reporting snapshots cho các màn hình nặng
- materialize aggregate theo user và theo tháng, không rebuild toàn hệ thống
- có thể dùng async jobs cho reporting snapshot mà không ép toàn bộ write path phụ thuộc projection/outbox

Khi volume rất lớn:

- xem xét partition theo thời gian hoặc chiến lược archive/history store nếu profiling chứng minh là cần
- giữ canonical transaction model ổn định
- chỉ tối ưu các read path thực sự nóng

### Cách xử lý balance khi số lượng transactions rất lớn

- Không tính lại full balance bằng cách scan toàn bộ lịch sử sau mỗi mutation.
- Balance online phải được cập nhật transactionally theo delta ở thời điểm write.
- `account_balance_history` hoặc monthly snapshots chỉ là lớp tối ưu thêm cho biểu đồ và historical reporting.
- Nghĩa là:
  - `current_balance` phục vụ đọc nhanh hiện tại
  - `transactions` là canonical source để rebuild hoặc audit khi cần
  - snapshot/history phục vụ workload phân tích nặng

### Điều không nên làm

- không full-scan `transactions` của user sau mỗi lần create/update/delete
- không build projection phức tạp cho mọi màn hình ngay từ đầu
- không dùng nỗi lo "hàng chục triệu record" để đẩy hệ thống vào complexity quá sớm

### Kết luận thiết kế

- Projection là optional optimization cho reporting nặng, không phải mặc định của kiến trúc cốt lõi.
- Balance không được phụ thuộc vào aggregate query toàn bảng sau mỗi mutation.

## 4.3. Balance

Balance dùng hybrid approach:

- canonical source là `transactions`
- account giữ `current_balance` để đọc nhanh
- tùy chọn có `account_balance_history` cho biểu đồ hoặc historical reporting

Không cần rebuild full projection sau mỗi mutation bình thường.

### Balance khác gì với Account

- `Account` là thực thể nghiệp vụ đại diện cho ví hoặc nguồn tiền.
- `Balance` là trạng thái tiền của account tại một thời điểm.
- Nói ngắn:
  - account là identity + metadata của ví
  - balance là trạng thái tài chính của ví

### Quan hệ giữa hai khái niệm

- balance trong thiết kế này không phải aggregate độc lập
- `current_balance` là field/cache nằm trên account
- `account_balance_history` là dữ liệu phụ trợ cho charting hoặc historical reporting

### Tại sao vẫn cần tách section riêng

- account section nói về bản thân ví: tên, loại, currency, onboarding baseline
- balance section nói về:
  - consistency model
  - cách update theo delta
  - cách rebuild
  - cách scale khi dữ liệu lớn

---

## 5. Quy tắc nghiệp vụ chính

## 5.1. Expense

- làm giảm balance của `account_id`
- thường có `category_id`
- không có `to_account_id`

## 5.2. Income

- làm tăng balance của `account_id`
- có thể có category kiểu income
- không có `to_account_id`

## 5.3. Transfer

- không được tính vào income/expense reporting
- phải cùng `user_id`
- currency phải hợp lệ theo rule của hệ thống

## 5.4. Pending / deleted / ignored source rows

- `pending` là canonical transaction đã được lưu nhưng chưa settled hoàn toàn từ upstream
- `deleted` là transaction bị soft delete và không còn hiệu lực nghiệp vụ
- `ignored` không phải transaction state
- `ignored` nên thuộc ingest flow hoặc import review flow, nơi user quyết định không tạo transaction từ một source row cụ thể

## 5.5. Idempotency và dedupe

Phải tách 2 khái niệm:

- command idempotency cho retry HTTP
- source dedupe cho import/sync

Hai vấn đề này liên quan nhưng không giống nhau.

### Command idempotency

- dùng để tránh tạo trùng khi client retry cùng request

### Source dedupe

- dùng để tránh tạo trùng cùng một giao dịch từ PDF/receipt/csv/bank sync
- dựa trên metadata như `provider_transaction_id`, `dedupe_key`, `source_row_hash`

---

## 6. API shape đích

API không nên lộ entry semantics nữa.

## 6.1. Identity

- public identity là `transactionId`
- không dùng `entryId` như identity chính

## 6.2. Transfer payload

Transfer nên có shape trực tiếp như sau:

```json
{
  "type": "transfer",
  "accountId": "source-account-id",
  "toAccountId": "destination-account-id",
  "amount": 500000,
  "currency": "JPY",
  "txnDate": "2026-04-09",
  "note": "move to savings"
}
```

## 6.3. Response shape

Response nên trả về transaction-shaped object:

- `transactionId`
- `type`
- `accountId`
- `toAccountId`
- `amount`
- `currency`
- `postingStatus`
- `categoryId`
- `source`
- `createdAt`
- `updatedAt`

---

## 7. Những thứ nên loại khỏi core

Những thứ này có thể tồn tại như implementation detail hoặc tối ưu phụ, nhưng không được định nghĩa mô hình sản phẩm:

- paired persisted transfer postings
- `TRANSFER_IN` / `TRANSFER_OUT` là public model chính
- entry-shaped API contract
- projection rebuild bắt buộc cho read thông thường
- outbox/event pipeline bắt buộc để giữ local reads luôn mới trong cùng một monolith

---

## 8. Hình dung luồng hoàn chỉnh

## 8.1. Manual transaction

```mermaid
flowchart LR
  UI[Manual UI] --> TS[Transaction Service]
  TS --> TX[(transactions)]
  TS --> SRC[(transaction_source_metadata)]
  TS --> ACC[(accounts.current_balance)]
```

## 8.2. Import / receipt

```mermaid
flowchart LR
  IMP[Import or Receipt Confirm] --> TS[Transaction Service]
  TS --> TX[(transactions)]
  TS --> SRC[(transaction_source_metadata)]
  TS --> ACC[(accounts.current_balance)]
```

Ý chính là manual, import, và receipt phải hội tụ vào cùng một write path.

---

## 9. Tài liệu này muốn chốt điều gì

Sau khi hoàn thiện, module `transactions` nên được hiểu theo cách sau:

- nó là core financial model của sản phẩm
- nó transaction-centric, không ledger-centric
- nó mutable theo nhu cầu sản phẩm consumer
- nó nhận dữ liệu từ mọi kênh nhập liệu qua cùng một service
- nó lưu provenance rõ ràng
- nó cập nhật balance theo cách đơn giản, giải thích được, và dễ test

Nếu một flow tài chính mới xuất hiện trong tương lai, câu hỏi đầu tiên phải là:

- flow này có đi qua canonical transaction service hay không

Nếu câu trả lời là không, thiết kế đó nhiều khả năng đang đi sai hướng.

## Tài liệu liên quan

- [ledger-and-transactions-design.md](../ledger-and-transactions-design.md)
- [receipt-and-imports-technical-debt.md](../receipt-and-imports-technical-debt.md)
- [option-a-market-aligned-transaction-architecture-plan.md](/Users/quymao/dev/kakeibo-app/docs/en/20_technical/backend/option-a-market-aligned-transaction-architecture-plan.md)
