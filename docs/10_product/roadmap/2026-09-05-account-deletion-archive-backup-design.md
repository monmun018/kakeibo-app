# Thiết kế xoá ví, lưu trữ ví và sao lưu trước khi xoá

- Ngày: 2026-09-05.
- Trạng thái: đề xuất thiết kế để review và bàn giao AGY; chưa triển khai tính năng.
- Branch bàn giao: `feat/accounts-safe-deletion`, tạo từ `origin/master` tại `4664cf057`.
- Phạm vi tài liệu: quyết định nghiệp vụ, UX, mô hình dữ liệu đề xuất, hợp đồng hành vi và tiêu chí nghiệm thu. AGY tự lập chi tiết code/test từ thiết kế này.
- “Account” trong tài liệu là **ví/tài khoản tài chính**, không phải tài khoản đăng nhập.

## 1. Mục tiêu và phương án đề xuất

Khi người dùng chọn xoá một ví, giúp họ hiểu dữ liệu nào mất, có thể sao lưu trước, và chủ động quyết định ảnh hưởng tới các ví còn lại.

| Phương án | Kết quả | Đánh đổi |
| --- | --- | --- |
| **Archive ví — khuyến nghị đầu tiên** | Ẩn khỏi ví đang dùng, giữ giao dịch và liên kết transfer, có thể mở lại | Dữ liệu vẫn tồn tại; không phải xoá |
| **Xoá ví, giữ giao dịch đối ứng — khuyến nghị trong nhánh xoá** | Xoá giao dịch riêng của ví; transfer thành thu/chi tại ví còn lại, có nguồn gốc rõ ràng | Cần metadata để bảo toàn bản chất chuyển tiền trong báo cáo |
| **Xoá ví và toàn bộ giao dịch liên quan** | Xoá cả transfer, kể cả ảnh hưởng của chúng ở ví đối ứng | Số dư và lịch sử các ví khác thay đổi |

Export là hành động độc lập và cũng là bước tuỳ chọn trước khi xoá. Export xong không tự động xoá. Người dùng vẫn có thể quay lại Archive hoặc đóng hộp thoại.

Đề xuất mặc định: Archive để ngừng sử dụng; nếu thực sự xoá thì giữ phần đối ứng. Không tự động biến mọi transfer thành thu nhập: chiều tiền quyết định **thu nhập hoặc chi tiêu**.

## 2. Hiện trạng đã đối chiếu với repository

| Khu vực | Hành vi hiện tại / điểm bắt đầu cho AGY |
| --- | --- |
| UI ví | `frontend/src/features/accounts/AccountsScreen.tsx` dùng `confirm()` rồi gọi API xoá; route accounts chỉ render screen |
| API | `AccountController`: `POST /accounts/{id}/delete` chưa nhận lựa chọn xử lý |
| Account | `AccountCommandService.delete` purge giao dịch soft-deleted, chặn nếu còn giao dịch active, ghi yêu cầu dọn source rồi xoá ví |
| Transfer | Một record `transactions`, `type=transfer`, `account_id` là ví gửi, `to_account_id` là ví nhận; không phải hai record transfer độc lập |
| Xoá giao dịch | `TransactionCommandService.deleteEntry` đang soft-delete, đảo ảnh hưởng số dư và ghi sự kiện outbox |
| Export/backup | Đã có `/export/transactions`, `/export/backup`, job/status/download; backup JSON ZIP có accounts, categories, transactions active, budgets và metadata nguồn |
| Dữ liệu nguồn | V31 cascade import sessions; V40 có `account_source_cleanups` để retry dọn source sau commit |
| Archive | `WalletAccount`/`AccountEntity` chưa có trạng thái archive |

Không dùng `WalletAccountApplicationService` hay `CanonicalTransactionApplicationService` của checkout master cũ làm điểm triển khai. Không coi [RFC hard-delete giao dịch](../../20_engineering/rfc_transactions_hard_delete_proposal.md) là tính năng đã chạy: nhánh này chỉ mở rộng hard-delete trong phạm vi xoá ví, không chuyển toàn bộ sản phẩm sang hard-delete.

## 3. Luồng UX

```mermaid
flowchart TD
    A[Menu ví: Xoá hoặc lưu trữ] --> B[Tải thông tin ảnh hưởng]
    B --> C[Archive ví]
    B --> D[Xuất dữ liệu]
    B --> E[Xoá vĩnh viễn]
    C --> F[Xác nhận lưu trữ]
    D --> G[Tạo file và tải xuống]
    G --> B
    E --> H[Chọn cách xử lý transfer]
    H --> I[Sao lưu hoặc chọn bỏ qua]
    I --> J[Xem ảnh hưởng và xác nhận cuối]
    J --> K[Thực hiện và cập nhật các màn hình]
```

### 3.1. Hộp thoại lựa chọn

Tiêu đề: **“Bạn muốn làm gì với ví «Tên ví»?”**

Hiển thị tên, loại tiền, số dư hiện tại, số giao dịch thu/chi, số lần chuyển tiền đến/đi và số ví khác bị ảnh hưởng. Một transfer được đếm một lần. Dữ liệu đang tải hoặc tải lỗi thì không cho tiếp tục xoá; lỗi nằm trong hộp thoại, có nút thử lại.

Ba lựa chọn dạng thẻ/list:

- **Lưu trữ ví — Khuyến nghị**: “Ngừng dùng ví nhưng vẫn giữ lịch sử. Bạn có thể mở lại bất cứ lúc nào.”
- **Xuất dữ liệu**: “Tải giao dịch hoặc bản sao lưu trước khi thay đổi ví.”
- **Xoá vĩnh viễn**: “Xoá ví và chọn cách xử lý giao dịch liên quan. Thao tác này không có nút hoàn tác.”

Ví archived có menu “Mở lại ví”, “Xuất dữ liệu”, “Xoá vĩnh viễn”. Ví rỗng bỏ qua bước transfer nhưng vẫn cảnh báo nếu số dư ban đầu khác 0 hoặc có dữ liệu nhập liên quan.

### 3.2. Archive và mở lại

- Tab/bộ lọc ví: **Đang dùng** (mặc định), **Đã lưu trữ**, **Tất cả**. Ví archived có badge và mở được lịch sử ở chế độ xem.
- Không xuất hiện trong picker tạo giao dịch, chuyển tiền, import, xác nhận OCR/mail, điều chỉnh số dư. Backend phải chặn trực tiếp các lệnh này, kể cả job nền và màn hình mở từ trước.
- Giao dịch chạm ví archived không cho người dùng sửa/xoá cho tới khi mở lại ví; bao gồm transfer nhìn từ ví đang dùng. Hiển thị lý do và đường dẫn tới ví archived.
- Archive không đổi `current_balance`, không tạo giao dịch cân bằng và không đổi lịch sử thu/chi/budget/report. Cho phép archive số dư dương hoặc âm; nhắc số dư đó sẽ rời tổng **“Số dư ví đang dùng”**.
- Tổng tài sản bao gồm mọi ví chưa xoá, kể cả archived. Nếu UI chỉ có tổng ví đang dùng, phải dùng đúng nhãn này; không gọi đó là tổng tài sản. Không cộng trực tiếp các loại tiền khác nhau.
- Picker chỉ lấy ví active; bộ lọc lịch sử và tra tên ví phải lấy cả archived để không mất tên/liên kết cũ.
- Cấu hình import tự động trỏ tới ví archived chuyển sang cần chọn ví khác, không tự fallback sang ví bất kỳ. Mở lại ví không tự khởi chạy những job đã bị chặn.
- Ngoại lệ có chủ ý: thao tác xoá một ví khác có thể chuyển đổi/xoá transfer liên quan tới ví archived nếu người dùng đã xem và xác nhận ảnh hưởng ở preview. Phải cập nhật số dư ví archived tương ứng.
- Sau thành công dùng `useNotification()`; Archive có thể kèm “Mở lại”. Không đưa “Hoàn tác” cho xoá vĩnh viễn.

### 3.3. Chọn xử lý transfer

Hai radio, mặc định **Giữ giao dịch ở ví còn lại**:

1. **Giữ giao dịch ở ví còn lại**: “Chuyển thành thu/chi có ghi chú nguồn gốc. Số dư các ví còn lại không đổi. Các khoản này không tính vào thống kê thu/chi mặc định.”
2. **Xoá cả giao dịch chuyển tiền**: “Giao dịch chuyển tiền sẽ biến mất ở cả hai ví. Số dư các ví còn lại sẽ được tính lại.”

Dưới lựa chọn là danh sách ví đối ứng với số transfer, số dư trước → sau, chênh lệch và loại tiền. Có thể mở chi tiết những giao dịch bị tác động. Nếu không có transfer thì ẩn lựa chọn và gửi policy `NONE`.

### 3.4. Sao lưu trước khi xoá

- Gợi ý **Sao lưu sổ thu chi (JSON ZIP)** bằng flow backup có sẵn: toàn bộ ví, danh mục, giao dịch active và ngân sách để giữ đủ liên kết transfer. Nói rõ đây là backup toàn bộ sổ, không chỉ ví đang xoá.
- Lựa chọn phụ **Xuất giao dịch ví này (CSV/XLSX)**: toàn bộ thời gian, cả transfer đến và đi, không kế thừa bộ lọc ngày/loại từ màn hình trước. Đây là bản để đọc/đối chiếu, không thay thế backup khôi phục đầy đủ.
- Backup hiện không chứa binary ảnh OCR/PDF/CSV gốc, lịch sử import đầy đủ hay giao dịch đã soft-delete. UI phải ghi phạm vi này; không hứa khôi phục file nguồn hoặc toàn bộ lịch sử vận hành. Cho tải file nguồn qua chức năng hiện hữu nếu có.
- Trạng thái: chưa xuất → đang tạo → sẵn sàng tải → đã kích hoạt tải xuống; lỗi/hết hạn có “Tạo lại”. Không hiển thị “Đã lưu an toàn” chỉ vì job thành công: ứng dụng không biết người dùng đã lưu file vào đĩa hay chưa.
- Nếu chọn backup trước xoá: chỉ mở nút xoá sau khi job thành công, file chưa hết hạn, đã kích hoạt tải xuống và người dùng tick **“Tôi đã lưu bản sao lưu”**. Backend kiểm tra quyền sở hữu, loại/phạm vi job và snapshot; checkbox là xác nhận của người dùng, không phải bằng chứng kỹ thuật về lưu file.
- Có lựa chọn rõ ràng **“Tiếp tục không sao lưu”**. Export lỗi không được tự đổi sang bỏ qua. CSV đơn lẻ không thoả điều kiện “đã sao lưu”; người dùng có thể xuất CSV rồi chủ động chọn tiếp tục không backup.
- Backup phải lấy snapshot nhất quán. Nếu dữ liệu cần xoá/chuyển đổi thay đổi sau snapshot, yêu cầu backup mới hoặc chủ động chọn bỏ qua; không dùng bản cũ rồi báo đã bảo vệ dữ liệu mới.

### 3.5. Xác nhận cuối và kết quả

Tiêu đề **“Xoá vĩnh viễn ví «Tên ví»?”**, tóm tắt:

- N giao dịch riêng bị xoá, M transfer bị xoá hoặc chuyển đổi, K ví đối ứng bị ảnh hưởng.
- Số dư ví bị xoá sẽ rời tổng tài sản; có hiển thị phần số dư ban đầu. Xoá không đồng nghĩa chuyển số dư đó sang ví khác.
- Dữ liệu import/file nguồn bị dọn; tách số record soft-deleted được purge khỏi N giao dịch active.
- Trạng thái backup và ảnh hưởng số dư/báo cáo theo policy đã chọn.

Người dùng nhập tên ví để xác nhận (so sánh đúng tên sau khi bỏ khoảng trắng hai đầu), rồi bấm **“Xoá vĩnh viễn”**. Không chọn sẵn nút phá huỷ khi nhấn Enter; hỗ trợ focus trap, bàn phím và nhãn screen reader. Mobile dùng sheet/dialog cuộn được, nút cuối luôn tiếp cận được.

Trong khi gửi, khoá submit lặp. Thành công: đóng hộp thoại, refresh ví/giao dịch/dashboard/report/budget liên quan và hiện notification. Report xử lý bất đồng bộ thì hiển thị trạng thái cập nhật cho tới khi dữ liệu mới sẵn sàng. Lỗi giữ nguyên lựa chọn; lỗi snapshot cũ bắt tải preview lại. Mất mạng sau submit phải tra kết quả theo operation id trước khi cho thử lại.

## 4. Quy tắc giao dịch và số dư

Gọi A là ví xoá, B là ví còn lại, x > 0 là số tiền transfer cùng loại tiền.

| Giao dịch ban đầu | Giữ giao dịch đối ứng | Xoá cả transfer |
| --- | --- | --- |
| A → B, x | Chuyển record thành `income` ở B; B giữ nguyên số dư | Xoá record; số dư B giảm x |
| B → A, x | Chuyển record thành `expense` ở B; B giữ nguyên số dư | Xoá record; số dư B tăng x |
| Thu/chi riêng ở A | Xoá vĩnh viễn | Xoá vĩnh viễn |
| Record đã soft-delete có liên kết A | Purge, không chuyển thành active | Purge, không đảo số dư lần nữa |

Ví dụ B có số dư 5.000.000đ, từng nhận A → B 1.000.000đ và gửi B → A 300.000đ. Giữ đối ứng: B vẫn 5.000.000đ. Xoá cả transfer: B còn 4.300.000đ. Hai khoản chuyển đổi không tạo thêm 1.000.000đ thu nhập hay 300.000đ chi tiêu trong báo cáo mặc định.

Quy tắc chuyển đổi:

- Giữ ID transaction, ngày giao dịch, amount, currency, `created_at`, ghi chú người dùng và metadata nguồn còn hợp lệ. Đổi `account_id` sang B khi cần, đặt `to_account_id=null`, `category_id=null`, cập nhật `updated_at`.
- Không tạo hai transaction mới, không cộng/trừ thêm tiền tại B. Tính ảnh hưởng từ trạng thái cũ sang mới qua domain balance impact; đảm bảo phép tính lại cho ra cùng số dư B.
- Hiển thị dòng nguồn gốc riêng: **“Chuyển từ ví «A» (đã xoá)”** với income hoặc **“Chuyển tới ví «A» (đã xoá)”** với expense. Không ghi đè hay nối vào note vốn có giới hạn độ dài.
- Lưu snapshot tên ví tại thời điểm xoá và UUID gốc để phân biệt tên trùng; không dùng FK tới ví đã xoá. UUID chỉ dùng nội bộ/export, không cần đưa vào câu chữ UI.
- Record có `origin_kind=account_deletion_transfer` vẫn tham gia tính số dư, đối soát và lịch sử. Mặc định không tham gia income/expense totals, budget spending, savings rate hay category spending; transfer count chỉ tính transfer còn nguyên, không tính record chuyển đổi.
- Lọc lịch sử theo income/expense vẫn thấy record tương ứng kèm badge **“Chuyển tiền từ ví đã xoá”**; người dùng hiểu vì sao tổng thu/chi nhỏ hơn tổng các dòng tiền trong danh sách. Có tổng/nhóm riêng “Chuyển tiền từ/đến ví đã xoá” trong phần đối soát.
- Metadata nguồn gốc là bất biến qua sửa note/ngày/số tiền hoặc export/restore. Không cho đổi account/type/category của record này trong MVP; UI giải thích giới hạn. Sửa amount vẫn cập nhật số dư, và vẫn bị loại khỏi thống kê thu/chi.
- Xoá B về sau thì record này được xoá như giao dịch riêng của B, không tạo tiếp một giao dịch đối ứng ảo.
- Transfer khác tiền tệ hoặc dữ liệu thiếu đầu đối ứng nằm ngoài mô hình hiện tại: preview báo dữ liệu cần sửa, chặn xoá thay vì tự đoán tỷ giá/chiều tiền. Archive vẫn là lựa chọn bảo toàn dữ liệu nếu có thể thực hiện độc lập.

## 5. Thiết kế dữ liệu đề xuất

Tên trường dưới đây là định hướng hợp đồng; AGY chốt kiểu SQL/mapping cụ thể và dùng migration Flyway mới, không sửa migration đã chạy. Migration mới nhất tại thời điểm thiết kế là V40; chọn số tiếp theo còn trống lúc triển khai.

### 5.1. Archive ví

Thêm `accounts.archived_at TIMESTAMPTZ NULL`. `NULL` là active, có giá trị là archived. Mở lại đặt `NULL`; không cần vừa có boolean vừa có timestamp. Giữ FK từ transaction tới accounts như hiện tại. Thêm index theo `user_id` và trạng thái archive khi phục vụ list/picker.

API response có `archivedAt`; list hỗ trợ `status=active|archived|all`. Để giữ tương thích với caller đang dùng list để resolve lịch sử, mặc định API trả `all`; màn quản lý ví/picker chủ động truyền `active`.

### 5.2. Nguồn gốc transaction chuyển đổi

Thêm nhóm cột trên `transactions` (tách khỏi metadata OCR/import, vì manual transfer cũng cần):

| Trường đề xuất | Ý nghĩa |
| --- | --- |
| `origin_kind` | `regular` mặc định hoặc `account_deletion_transfer` |
| `origin_account_id` | UUID ví bị xoá, nullable, **không FK** |
| `origin_account_name` | Snapshot tên ví, nullable |
| `origin_transfer_direction` | `in` hoặc `out` nhìn từ ví còn lại |
| `origin_operation_id` | UUID thao tác xoá tạo ra chuyển đổi, không FK bắt buộc |
| `origin_converted_at` | Timestamp chuyển đổi |

Constraint: origin chuyển đổi phải có đầy đủ metadata, `to_account_id IS NULL`, `category_id IS NULL`; `in` ứng với income và `out` ứng với expense. Record thường không có nhóm metadata chuyển đổi. Không thêm cờ reporting có thể lệch nhau: suy ra việc loại khỏi thu/chi từ `origin_kind`.

Giữ `transactions.account_id` NOT NULL và FK bảo vệ; không đổi mọi FK thành cascade để xoá nhanh. Thu/chi và transfer active vẫn phải giữ invariant hiện tại. Backfill toàn bộ record hiện hữu thành `regular`, không tự suy đoán nguồn gốc từ note.

### 5.3. Kết quả xoá, chống lặp và snapshot

Thêm `account_deletion_operations`: `id`, `user_id`, `account_id` (UUID không FK), `idempotency_key`, `request_hash`, `preview_revision`, `transfer_policy`, `backup_job_id` (nullable, không phụ thuộc vòng đời file), `backup_acknowledged_at` hoặc `backup_skipped_at`, các count kết quả, `completed_at`.

- Unique `(user_id, idempotency_key)`. Cùng key và cùng request trả kết quả cũ dù account đã bị xoá; cùng key khác nội dung trả conflict.
- Ghi result cùng transaction DB với thay đổi ledger; thất bại rollback cả result. Không lưu toàn bộ giao dịch/ghi chú bị xoá vào bảng này như một backup ngầm.
- Preview trả revision đại diện toàn bộ tập dữ liệu ảnh hưởng: account A, giao dịch active/deleted chạm A, ví đối ứng và số dư, cấu hình/import phụ thuộc. Revision phải phát hiện insert mới, edit, delete, rename và archive; không chỉ dựa vào count hoặc timestamp của A.
- Có thể dùng digest dữ liệu chuẩn hoá hoặc version được duy trì đầy đủ. AGY chọn cách làm, nhưng phải có test phantom insert và cạnh tranh. Revision gắn user/account/policy, do server tạo và kiểm tra.
- Backup dùng snapshot DB nhất quán (`REPEATABLE_READ`) cho toàn bộ payload. Khi xoá, backend đọc ZIP đã tạo và so dữ liệu ví A cùng giao dịch liên quan với dữ liệu hiện tại; không chỉ so timestamp hoặc tin checkbox/job ID của client.
- Không bắt file backup thay đổi khi một ví hoàn toàn không liên quan thay đổi. Khi số dư B đổi nhưng transfer chạm A không đổi, vẫn tải lại preview để xác nhận số dư mới; backup chỉ phải tạo lại nếu dữ liệu trong phạm vi sẽ mất/chuyển đổi không còn khớp.

### 5.4. FK, import và file nguồn

| Quan hệ hiện tại | Xử lý khi xoá vĩnh viễn |
| --- | --- |
| `transactions.account_id` / `to_account_id` → accounts | Chuyển đổi/purge có chủ đích trước khi xoá A; không để dangling reference |
| `transaction_source_metadata.transaction_id` | Cascade theo transaction bị purge; giữ metadata của transaction chuyển đổi còn sống |
| `transaction_import_sessions.account_id` | Tận dụng cascade V31; đếm trong preview; ghi yêu cầu dọn file trước khi mất tham chiếu |
| `transaction_source_metadata.import_session_id` | SET NULL theo V31 khi session biến mất; giữ snapshot nguồn cần cho giao dịch đối ứng |
| `csv_import_sessions.target_account_id` | Đề xuất migration `ON DELETE SET NULL`; session chưa commit chuyển sang cần chọn ví lại, snapshot JSON cũ phải được validate lại khi commit |
| `mail_import_candidates.account_id`, connections.default_account_id | SET NULL hiện có; yêu cầu chọn ví khác, không auto fallback hoặc auto-confirm |
| `bank_import_rules.source_account_id` | Cascade hiện có; preview nêu số rule bị xoá |
| `bank_import_rules.suggested_target_account_id` | SET NULL hiện có; rule transfer thiếu đích bị disable/cần cấu hình lại, không tự match ví mới |
| `receipt_sessions.confirmed_transaction_id`, `receipt_confirm_requests.transaction_id` | Hiện có FK chặn hard-delete; đề xuất SET NULL và bảo toàn trạng thái “giao dịch đã bị xoá”, không tự cho confirm lại chỉ vì ID null |
| Mail candidate active/last transaction IDs | SET NULL hiện có; consumer delete giữ trạng thái nghiệp vụ phù hợp, không tự tạo lại giao dịch |
| `transaction_commands.result_transaction_id` | Giữ receipt chống lặp theo semantics hiện tại dù transaction đã purge; retry không tạo lại giao dịch/transfer bị xoá |

Mọi đường confirm/retry import/OCR/mail phải đọc lại account tồn tại/active và trạng thái giao dịch nguồn. Không dựa vào preview hoặc cache cũ. Khi triển khai phải rà cả UUID nằm trong JSON ngoài FK vật lý.

Tận dụng `account_source_cleanups` và cơ chế retry sau commit. Chỉ dọn raw source không còn được transaction sống sử dụng, bao gồm transaction đối ứng đã chuyển đổi; không xoá file của ví B theo prefix/tên ví A. Cleanup thất bại không báo ledger xoá thất bại hay chạy lại balance effects; hiển thị trạng thái xử lý file riêng khi cần. Archive không kích hoạt purge/cleanup.

### 5.5. Backup, restore và báo cáo

- Tăng schema version backup để lưu `archived_at` và metadata origin; reader vẫn đọc version cũ bằng default active/regular. Unknown version phải bị từ chối rõ ràng.
- CSV/XLSX bổ sung origin, tên ví gốc, direction và thông tin loại khỏi báo cáo. Backup trước xoá chứa nguyên transfer; backup sau xoá chứa record chuyển đổi và origin, không dựng lại ví đã xoá từ snapshot tên.
- Restore phải round-trip origin/archive và kiểm tra FK/type invariant; không biến khoản chuyển đổi thành thu/chi thông thường. Dùng cơ chế restore hiện hữu, không hứa “khôi phục riêng ví vừa xoá” hoặc merge an toàn chỉ từ CSV.
- Sau purge/chuyển đổi, invalidate/rebuild mọi tháng bị ảnh hưởng, kể cả tháng cũ, cho dashboard, báo cáo và ngân sách. Không chỉ cập nhật tháng hiện tại.
- Giữ outbox/budget impact semantics hiện có; đường bulk cần đủ dữ kiện trước purge để consumer không phải đọc transaction đã mất. Nếu event hiện tại không đủ tháng/category/currency, bổ sung contract version phù hợp.
- Archive không thay đổi report/budget lịch sử; chỉ refresh trạng thái ví và tổng ví active. Xoá ví làm mất thu/chi riêng của A theo chủ ý người dùng. Loại origin khỏi reporting phải thống nhất ở query trực tiếp, snapshot và consumer.

## 6. Hợp đồng hành vi API và tính nhất quán

Đường dẫn mới là đề xuất, theo style POST mutation hiện tại:

| API | Hành vi |
| --- | --- |
| `GET /accounts/{id}/deletion-preview` | Quyền sở hữu; count active/deleted/import/rule; affected wallets trước/sau cho từng policy; preview revision và blocker |
| `POST /accounts/{id}/archive` / `/unarchive` | Idempotent theo trạng thái; trả account mới; không sửa giao dịch |
| `POST /accounts/{id}/delete` | Request có policy `PRESERVE_COUNTERPART`, `DELETE_RELATED` hoặc `NONE`, revision, idempotency key, tên xác nhận và lựa chọn backup |
| `GET /accounts/deletion-operations/{operationId}` | Chỉ chủ sở hữu; trả kết quả để khôi phục UI khi timeout |
| Export endpoints hiện hữu | Tái sử dụng job/status/download; bổ sung context snapshot cho flow xoá, không xây export engine thứ hai |

Client tạo operation UUID trước khi submit và gửi cùng request. Delete trả kết quả gồm operationId, deletedAccountId, counts và IDs ví ảnh hưởng. Nếu request cũ không có body: giữ hành vi chỉ xoá ví không có giao dịch active, tuyệt đối không diễn giải thành cascade toàn bộ; áp dụng đầy đủ ownership, dependency cleanup và bảo vệ số dư ban đầu ở UI mới.

Một thao tác xoá chạy trong **một DB transaction**:

1. Xác thực user, kiểm tra kết quả idempotency đã có trước khi require account tồn tại.
2. Khoá các ví bị ảnh hưởng theo thứ tự UUID ổn định; xác định lại tập transaction/dependency và so revision. Mọi đường ghi khác phải tuân thủ cùng quy tắc khoá/kiểm tra trạng thái, hoặc dùng cơ chế serializable tương đương; chỉ khoá trong delete chưa đủ chống insert mới.
3. Kiểm tra policy, tên xác nhận, snapshot backup/phạm vi/TTL khi người dùng chọn backup. Conflict không tạo side effect và yêu cầu preview lại.
4. Chuyển đổi transfer hoặc xoá qua logic domain để ghi đúng balance/report/budget effects. Purge record đã soft-delete không đảo số dư lần nữa.
5. Gỡ phụ thuộc, ghi outbox và cleanup intent; purge transaction cần mất rồi xoá A; ghi kết quả operation.
6. Rebuild snapshot báo cáo trong transaction trước commit; lỗi rebuild rollback toàn bộ thao tác. Sau commit, xử lý file nguồn qua cleanup intent có retry và chống lặp. Không tạo export hoặc chờ người dùng tải file trong transaction này.

404 cho ví/operation không thuộc user hoặc không tồn tại; 409 cho revision cũ, ví archived khi ghi, policy xung đột hoặc idempotency khác nội dung; lỗi export hiển thị tại bước backup. Không trả số liệu ví người khác. Tên/mã lỗi chi tiết do AGY thống nhất với error contract/i18n hiện có.

## 7. Phạm vi bàn giao và thứ tự triển khai

Đây là thiết kế sản phẩm có phần DB để AGY triển khai, không phải plan code từng method. Không cần tạo UI mới ngoài flow ví, các picker và bề mặt report/export liên quan.

1. **Archive**: migration, account contract/guards trên mọi đường ghi, tab/picker/history, mở lại; verify lịch sử và số dư không đổi.
2. **Preview và backup**: phép đếm/ảnh hưởng, revision, tích hợp export có sẵn, snapshot nhất quán và trạng thái download/lỗi.
3. **Xoá có policy**: origin metadata, operation receipt, FK/source cleanup, balance effects, concurrency và outbox.
4. **Report và portability**: thống nhất loại origin khỏi thu/chi/budget, snapshot rebuild, export/restore schema; phải xong cùng lúc trước khi bật preserve policy.
5. **UX cuối và nghiệm thu**: dialog/sheet, xác nhận, timeout/retry, i18n, accessibility và refresh cache.

Điểm bắt đầu: `features/accounts`, `features/export`; backend `contexts/ledger/account`, `contexts/ledger/transaction`, `contexts/reporting`, `contexts/ledger/budget`, `contexts/dataportability`, và các adapter import/OCR/mail liên quan. Không mở rộng thành rewrite transaction hoặc tính năng chuyển đổi ngoại tệ.

## 8. Tiêu chí nghiệm thu

| Ca kiểm thử | Kết quả bắt buộc |
| --- | --- |
| Archive ví có số dư khác 0/âm | Giữ số dư và lịch sử; rời tổng active; tổng tài sản không đổi; mở lại được |
| Picker cũ hoặc job nền ghi vào ví archived | Backend từ chối; không tạo giao dịch; nêu cách phục hồi |
| Transfer A → B và B → A, preserve | Đúng income/expense, tên gốc và note; cùng ID; B không đổi số dư khi tính lại |
| Hai chiều transfer, delete related | B đổi đúng dấu; ví không liên quan không đổi |
| Ví rỗng nhưng có starting balance | Cảnh báo số dư bị loại; không tự chuyển tiền qua ví khác |
| Có record soft-deleted | Purge, không hồi sinh/chuyển đổi và không đảo số dư lần hai |
| Note tối đa độ dài, tên ví trùng/đổi tên, ký tự Unicode | Không mất note; snapshot đúng thời điểm; xác nhận và export đúng |
| Giao dịch đối ứng thuộc ví archived | Preview có badge/trạng thái; thao tác hệ thống cập nhật đúng sau xác nhận |
| Xoá tiếp ví B sau khi đã preserve từ A | Record được xoá, không sinh transfer/thu chi ảo |
| Thu/chi, budget, savings rate, snapshot tháng cũ | Origin bị loại nhất quán; ordinary transactions vẫn tính đúng |
| Backup tải lỗi/hết hạn hoặc chỉ xuất CSV | Không tự xoá, không tự bỏ qua backup; có retry hoặc lựa chọn bỏ qua rõ ràng |
| Backup trước xoá và backup sau chuyển đổi → restore | Giữ transfer nguyên bản hoặc origin tương ứng; archive round-trip; schema cũ đọc được |
| Import session, CSV target, rule, receipt FK, mail candidate | Không lỗi FK; không tự tạo lại giao dịch; file còn được tham chiếu không bị xoá |
| Retry cùng idempotency key / timeout sau commit | Cùng kết quả, không đảo số dư/ghi event hai lần |
| Thay đổi dữ liệu/insert transfer trong lúc preview/export/delete | Snapshot cũ bị từ chối hoặc lệnh ghi bị chặn; không có transfer mồ côi |
| Hai ví cùng bị xoá đồng thời | Không deadlock vô hạn, không mất cập nhật; một thao tác retry/conflict có kiểm soát |
| Lỗi DB giữa quy trình | Rollback ledger, số dư, operation và outbox; chưa dọn file |
| Cleanup consumer lỗi hoặc nhận lặp; report rebuild lỗi | Cleanup retry an toàn; report lỗi rollback thao tác xoá, không commit báo cáo cũ |
| User khác gọi preview/delete/export/operation | Không đọc hoặc thay đổi dữ liệu của chủ ví |
| Bàn phím/mobile, dialog load/save lỗi | Focus/nút hoạt động; inline error gắn đúng vùng; success dùng notification |

Khi AGY triển khai: thêm regression tests trước mutation fixes; backend integration test với PostgreSQL cho FK/locking/rollback và event; frontend Vitest cho flow/guards. Chạy `./gradlew spotlessCheck`, `./gradlew test`, `npm run lint`, `npm test` và build phù hợp thay đổi; có ảnh UI trong PR. Kết quả kiểm thử của bản triển khai được ghi trong PR #132.


## 9. Quyết định sau code review PR #132 (2026-09-06)

- **Archive và lịch sử:** giao dịch của ví archived vẫn hiện trong list/calendar và vẫn tính báo cáo lịch sử. Bộ lọc ví giữ ví archived; picker tạo giao dịch chỉ dùng ví active. Tab active/archived/all trên trang quản lý ví không tự lọc mất lịch sử giao dịch.
- **Concurrency:** V42 thêm optimistic version cho account/transaction cùng constraint origin. Xoá khoá các ví liên quan theo UUID; ghi từ snapshot cũ bị rollback/conflict. Preview bao gồm trạng thái ví đối ứng, giao dịch và dependency, kể cả thay đổi không tăng số lượng.
- **Backup:** kiểm tra owner, format, scope, status, TTL và nội dung snapshot ZIP. Nội dung gồm sổ giao dịch đang tồn tại, không gồm tệp nguồn/đính kèm hoặc record đã soft-delete. UI chỉ cho xác nhận sau khi bắt đầu tải thành công; người dùng tự xác nhận tệp đã lưu hoặc chủ động bỏ qua.
- **Retry:** giữ nguyên operation ID, idempotency key và payload khi kết quả chưa rõ; tra receipt trước khi gửi lại. Receipt chỉ được insert; UUID trùng không được ghi đè dữ liệu hoặc chủ sở hữu.
- **Transfer:** note/ngày/số tiền có thể sửa qua domain nhưng phải giữ origin; không cho chuyển ví, loại, category hoặc currency. UI hiện tại giữ chế độ chỉ đọc cho record chuyển đổi. List/calendar vẫn hiển thị record, tổng thu/chi và ngân sách loại origin chuyển đổi.
- **Reporting và cleanup:** rebuild snapshot trong transaction, lỗi thì rollback. Bulk deletion ghi đủ budget/deletion events trước purge. Mail candidate chuyển sang trạng thái phục hồi trước khi FK bị gỡ; file nguồn còn tham chiếu được giữ và namespace nguồn được lên lịch dọn lại khi ví còn lại bị xoá.
- **Vận hành:** V41 và V42 phải đi cùng phiên bản ứng dụng này. Rebuild đồng bộ làm tăng thời gian xoá ví có lịch sử nhiều tháng. Revert code không phục hồi dữ liệu đã xoá; phiên bản cũ chưa hiểu origin có thể tính sai báo cáo, nên không rollback ứng dụng độc lập sau khi đã sử dụng preserve transfer.
