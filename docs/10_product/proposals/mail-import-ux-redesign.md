# Thiết kế UX/UI: Kakeibo Smart Mail Sync

> Trạng thái: Đề xuất thiết kế, chưa triển khai code
>
> Phạm vi: `/tools`, `/tools/mail-import`, hàng đợi candidate, lịch sử các lần nhập

## 1. Tóm tắt quyết định

Mail Import nên là một màn hình operational/review tập trung vào việc biến email thành giao dịch đáng tin cậy, nhưng vẫn giữ ngôn ngữ hình ảnh consumer finance của Kakeibo.

Thiết kế chọn các hướng sau:

- Đưa hàng đợi giao dịch chờ duyệt thành focal point của `/tools/mail-import`.
- Giữ onboarding chuyển tiếp email trong `MailImportSettingsDialog`; chỉ hiển thị một status strip gọn trên màn hình chính khi kết nối đã sẵn sàng.
- Đưa khoảng thời gian và **Đồng bộ ngay** vào cùng một command strip, cạnh trạng thái lần nhập gần nhất.
- Dùng dense list/row trên desktop và card-row trên mobile. Không thay bảng bằng một tập card nặng ở mọi kích thước, vì review import là một workflow operational và vẫn cần scan, chọn nhiều dòng và bulk action.
- Candidate phải được chuẩn hóa qua cùng một review contract trước khi trở thành Ledger transaction. Cho phép chỉnh nhanh category/account ở candidate đang chờ duyệt, nhưng thao tác **Xác nhận** phải gửi snapshot field mới nhất vào một boundary atomic; các field rủi ro hơn vẫn dùng dialog chi tiết.
- Chỉ hiển thị số liệu lịch sử mà API có thể chứng minh. Tổng số giao dịch, tổng chi và chi tiết theo batch cần một read model/API bổ sung, không được suy đoán từ thời gian hoặc danh sách hiện tại.
- Chưa đưa tự động xác nhận theo merchant vào MVP. Đây là một capability mới cần rule model, quyền kiểm soát và audit trail riêng.

Mục tiêu là giảm quãng đường thao tác giữa **đồng bộ → đọc candidate → chỉnh field cần thiết → xác nhận**, không phải làm cho màn hình giống một dashboard nhiều widget.

## 2. Căn cứ và phạm vi hiện tại

### 2.1. Hiện trạng trong Kakeibo

Các điểm sau đã được kiểm tra trong checkout hiện tại:

- `/tools/mail-import` ghép `MailImportOnboarding` và `MailCandidateQueue` trên cùng một trang.
- Khi chưa sẵn sàng, onboarding hiển thị địa chỉ forwarding, hướng dẫn Gmail, kiểm tra xác minh và rotate alias. Khi đã sẵn sàng, onboarding chuyển thành status strip, command block và settings dialog.
- `MailCandidateQueue` hiện có bốn trạng thái `PENDING_REVIEW`, `DEFERRED`, `CONFIRMED`, `DISCARDED`, phân trang bằng cursor, sort theo ngày và bulk confirm/defer/discard tối đa 50 candidate.
- Desktop hiện dùng bảng năm cột; mobile dùng card tối giản chỉ có checkbox, merchant, ngày và số tiền. Row chưa có action confirm/defer trực tiếp.
- `MailCandidateReviewDialog` là nơi chỉnh amount, ngày, merchant, account, category và note trước khi confirm. Account phải phù hợp với currency JPY; category là category chi tiêu.
- `MailImportSettingsDialog` đã tồn tại và phù hợp để chứa onboarding/configuration, nên không cần dựng lại một setup wizard mới trên trang chính.
- `/tools` hiện dùng `EntryCard` chung. Card Mail Import đã có link vào trang chính và link history, nhưng checkout hiện tại chưa có route history tương ứng để chứng minh link đó hoạt động end-to-end.

### 2.2. Contract hiện tại giới hạn UI

`CandidateResponse` hiện chỉ có:

- `id`, `status`, `version`;
- `amount`, `transactionDate`, `merchant`;
- `accountId`, `categoryId`, `note`.

`RunResponse` hiện chỉ có:

- `id`, `range`, `status`, `attemptCount`;
- `createdAt`, `updatedAt`.

Hiện chưa có trong read contract:

- confidence score;
- subject/sender/snippet hoặc link đến email nguồn;
- candidate thuộc run nào;
- số message/candidate theo run;
- số confirmed/deferred/discarded theo run;
- tổng tiền theo currency;
- pending count dạng aggregate dùng cho `/tools`;
- search text hoặc filter merchant/category/account cho queue.

Các thông tin trên có thể là hướng phát triển, nhưng thiết kế hiện tại không được trình bày chúng như dữ liệu đã có.

### 2.3. Khoảng trống hiện tại: chuẩn hóa candidate trước khi tạo transaction

Đây là blocker nghiệp vụ cần xử lý trước khi tối ưu quick action:

- HTTP `PATCH /mail-import/candidates/{candidateId}` hiện nhận `CandidateReviewRequest` gồm `amount`, `transactionDate`, `merchant`, `accountId`, `categoryId`, `note` và `expectedVersion`.
- HTTP `POST /mail-import/candidates/{candidateId}/confirm` hiện chỉ nhận `expectedVersion`. UI vì vậy phải gọi `PATCH` trước rồi mới gọi `POST /confirm` nếu người dùng vừa chỉnh dữ liệu.
- Backend application service đã có boundary `confirm(userId, candidateId, expectedVersion, CandidateReviewUpdate)`. Boundary này validate review, tạo Ledger transaction và chuyển candidate sang `CONFIRMED` trong cùng transaction; controller hiện chưa expose overload này.

Thiết kế chuẩn đề xuất:

1. Mở rộng request của `POST /confirm` để nhận snapshot review fields, hoặc tạo `ConfirmCandidateRequest` riêng có cùng field contract. Không dùng hai request rời nhau cho thao tác Xác nhận trong dialog.
2. Backend lock candidate, kiểm tra ownership/version/status, validate amount/date/merchant/account/category, tạo transaction canonical rồi mới persist `CONFIRMED`. Nếu bước nào thất bại, candidate không được chuyển trạng thái và không được tạo transaction một phần.
3. Giữ `PATCH` cho nút `Lưu thay đổi` khi candidate vẫn ở trạng thái review. Quick select account/category có thể patch ngay hoặc giữ local cho đến khi bấm Xác nhận; cả hai cách đều phải dùng version mới nhất.
4. Giữ invariant hiện tại: Mail Import tạo `EXPENSE`, currency `JPY`, posting status lấy từ candidate, account phải cùng currency, category nếu có phải là expense category, và idempotency key theo candidate/confirmation generation.
5. Bulk confirm chỉ được dùng persisted review values. Nếu candidate chưa đủ dữ liệu hoặc version conflict, outcome phải là `FAILED`/`VERSION_CONFLICT` riêng cho candidate; không báo thành công toàn bộ batch.

Như vậy, “candidate chuẩn mới có thể xác nhận thành transaction” không chỉ là đổi UI. Đây là thay đổi API/application boundary bắt buộc, kèm regression test cho atomicity, validation, duplicate confirm và optimistic locking.

### 2.4. Tham khảo prototype

Prototype tại `/Users/quymao/antigravity/Kakeibo-Smart-Mail-Sync` cung cấp các ý tưởng hữu ích:

- status và last-sync ở đầu trang;
- tab có counter;
- forwarding address dạng compact banner;
- transaction card với quick action;
- history dạng list có summary;
- mobile preview.

Prototype cũng có các field mock như `confidenceScore`, currency conversion và auto-rule. Đây là dữ liệu demo, không phải contract Kakeibo hiện tại.

## 3. Phản biện các đề xuất ban đầu

| Đề xuất | Quyết định | Lý do và giới hạn |
| --- | --- | --- |
| Thu gọn toàn bộ setup vào icon settings | **Chấp nhận có điều kiện** | Với connection `ACTIVE`/`SETUP_READY`, chỉ cần status strip + settings dialog. Với người chưa cấu hình, onboarding phải còn đủ nội dung và CTA; không được giấu bước bắt buộc sau một icon. |
| Đưa Đồng bộ ngay lên thanh công cụ | **Chấp nhận** | Đây là hành động chính của trang. Range selector đứng cạnh CTA; trạng thái run hiển thị dưới command strip và không làm mất queue. |
| Thay bảng bằng transaction card hoàn toàn | **Điều chỉnh** | Review import được phép dùng bảng dày trên desktop. Chọn list-row có responsive variant: row dễ scan trên desktop, card-row trên mobile. Tránh nhiều Surface/card lồng nhau và tránh mất cột trạng thái khi bulk review. |
| Confirm/Discard trực tiếp trên từng card | **Chấp nhận** | Confirm và Để sau là quick actions; Bỏ vĩnh viễn là destructive action, cần xác nhận và không nên có visual weight ngang Confirm. Action phải luôn nhìn thấy trên mobile, không phụ thuộc hover. |
| Chọn category/account trực tiếp trên card | **Chấp nhận có điều kiện** | Chỉ áp dụng cho mapping review nhanh với option đã tải và validation rõ. Amount, ngày, merchant và note vẫn mở detail vì có rủi ro và cần form tập trung. Không cho confirm nếu account/currency không hợp lệ. |
| Tự động xác nhận merchant quen thuộc | **Hoãn** | Cần rule persistence, phạm vi áp dụng, cách tắt, audit và UX undo. Không tạo toggle giả chỉ dựa trên prototype state. Giai đoạn đầu chỉ có thể hiển thị gợi ý, nếu backend cung cấp evidence. |
| Tự động đổi tỷ giá | **Không đưa vào MVP** | Schema candidate hiện cố định `currency='JPY'` và domain đã có quy tắc account JPY. Không tự tính tỷ giá trong UI khi chưa có nguồn tỷ giá, thời điểm áp dụng và quy tắc làm tròn được xác định. |
| Lịch sử hiển thị tổng số giao dịch và tổng tiền | **Chấp nhận theo phase** | Đây là UX tốt, nhưng phải bổ sung read model có quan hệ run → message/candidate. Không suy ra batch từ `createdAt` hoặc gom candidate theo khoảng thời gian. |
| Empty state dùng illustration | **Điều chỉnh** | Dùng empty state nhẹ theo design system với câu trạng thái và CTA. Chỉ dùng illustration nếu đã có asset phù hợp; không để hình minh họa cạnh tranh với công việc review. |

## 4. Mục tiêu trải nghiệm

### Người dùng chính

Người dùng đã kết nối Gmail, thỉnh thoảng mở Kakeibo để:

1. biết có email nào mới cần xử lý;
2. chạy một lần nhập trong một khoảng thời gian rõ ràng;
3. kiểm tra candidate có đúng số tiền, merchant, account và category không;
4. xác nhận nhanh hoặc để lại xử lý sau;
5. truy lại một lần nhập khi cần kiểm tra.

### Nguyên tắc

- **Candidate-first:** danh sách chờ duyệt là nội dung chính, setup là supporting state.
- **Trust before speed:** không dùng AI badge, confidence hoặc tỷ giá nếu hệ thống chưa cung cấp evidence.
- **One primary action per region:** `Đồng bộ ngay` là CTA của command strip; `Xác nhận` là CTA của candidate; bulk bar chỉ xuất hiện sau khi chọn.
- **Local feedback:** lỗi loading/search/review gắn với region bị ảnh hưởng; thành công dùng notification.
- **No hidden action:** thao tác trên mobile không phụ thuộc hover hoặc kéo ngang bảng.
- **Preserve context:** sau khi confirm/defer/discard, giữ tab và vị trí review khi có thể; khi version conflict, không âm thầm ghi đè dữ liệu.

## 5. Kiến trúc thông tin và route

```text
Tools
├── Import statement
├── Receipt OCR
├── Mail Import
│   ├── Review queue       /tools/mail-import
│   ├── Candidate detail   /tools/mail-import/candidates/:candidateId
│   ├── Import history     /tools/mail-import/history
│   └── Run detail         /tools/mail-import/history/:runId
├── Import CSV
└── Export / Backup
```

### `/tools`

Card Mail Import vẫn dùng `EntryCard` và visual language hiện tại. Khi có aggregate pending count:

- hiển thị một badge nhỏ `N chờ duyệt` gần title hoặc status;
- CTA đổi thành `Duyệt ngay (N)` khi `N > 0`;
- khi `N = 0`, dùng copy trung tính như `Không có giao dịch chờ duyệt`;
- không dùng animation/ping liên tục để tạo áp lực.

Nếu endpoint aggregate chưa sẵn sàng, card không được gọi count từ nhiều trang candidate hoặc hiển thị số stale không có timestamp. Có thể phát hành card trước, rồi bật badge khi read contract đã có.

### `/tools/mail-import`

Trang có bốn vùng theo thứ tự đọc:

1. page header và connection status;
2. command strip cho range và sync;
3. candidate tabs/filter;
4. review queue.

Settings chỉ là secondary action của connection status. Run progress nằm ngay dưới command strip khi có run đang hoạt động, sau đó tự rút gọn thành last-run summary.

## 6. Thiết kế màn hình chính

### 6.1. Header và status

```text
Nhập từ email                         [Đang hoạt động] [Cài đặt]
Nhập các email hóa đơn chuyển tiếp để duyệt trước khi ghi vào sổ cái.
Lần nhập gần nhất: Hôm nay, 10:00 · 2 giao dịch mới
```

- Dùng `PageHeader`/heading hiện có, không thêm một hero card lớn.
- Status connection dùng `Badge` semantic hiện có.
- `Lần nhập gần nhất` chỉ hiển thị khi đã tải được run; không hiển thị `Vừa xong` giả khi chưa có dữ liệu.
- `Cài đặt` mở `MailImportSettingsDialog`.
- Khi connection chưa sẵn sàng, thay phần status bằng một compact onboarding prompt có CTA `Mở hướng dẫn kết nối`; nội dung hướng dẫn đầy đủ vẫn ở dialog hoặc inline theo trạng thái.

### 6.2. Command strip

```text
[Khoảng thời gian: 2 tuần gần đây ▾]          [Đồng bộ ngay]
```

- Giữ đúng ba range backend hỗ trợ: `2w`, `1m`, `3m`.
- `Đồng bộ ngay` tạo hoặc reuse run qua API hiện tại.
- Khi run `QUEUED`/`RUNNING`, disable tạo run mới, giữ lại label `Đang đồng bộ` và hiển thị progress/status panel.
- Khi `SUCCEEDED`/`PARTIAL`, refresh candidate queue và hiển thị notification. `PARTIAL` phải nói rõ vẫn có thể review candidate đã tạo.
- Khi lỗi retryable/permanent/timed out, lỗi nằm trong run panel với retry hoặc hướng dẫn phù hợp; không làm biến mất queue cũ.

### 6.3. Candidate tabs và controls

```text
[Chờ duyệt 5] [Để sau 2] [Đã xác nhận] [Đã bỏ]

                                                   Sắp xếp: Mới nhất ▾
```

- `Chờ duyệt` là tab mặc định và là focal point.
- Counters chỉ hiển thị khi response tương ứng đã tải; không cần gọi bốn endpoint để làm đẹp header. Phase sau có thể thêm aggregate status counts.
- Sort hiện tại giữ `Mới nhất`/`Cũ nhất`, đúng contract hiện có.
- Search/filter merchant/category/account chỉ bật sau khi API hỗ trợ server-side query. Không lọc client một page 50 dòng rồi gọi đó là search toàn queue.
- Khi đã chọn ít nhất một candidate, xuất hiện bulk bar ngay trên queue:

```text
Đã chọn 3                                      [Xác nhận] [Để sau] [Bỏ]
```

- Bulk `Bỏ` mở confirm dialog có số lượng candidate.
- Bulk partial success hiển thị danh sách outcome có thể retry; không báo một câu `thành công` nếu có conflict/failure.

### 6.4. Review row desktop

```text
[□]  21/08/2026       Welcia Minamitama         ¥890
                      Mua sắm · JCB Gold        [Để sau] [Xác nhận]
                      [Danh mục ▾] [Tài khoản ▾]                         [Chi tiết →]
```

Anatomy:

- checkbox ở đầu row, có accessible label chứa merchant;
- merchant là primary text, ngày là meta text;
- amount căn phải, dùng tabular numerals và hiển thị currency rõ;
- category/account là quick mapping controls, không phải text trang trí;
- Confirm là action chính; Defer là secondary; Discard nằm trong menu/secondary destructive action;
- `Chi tiết` mở route hiện có để sửa amount, date, merchant, note và xem validation;
- row action không chỉ xuất hiện khi hover.

Không hiển thị confidence, email subject hoặc original currency cho đến khi API trả các field đó. Nếu tương lai có confidence, nó phải là một signal nhỏ như `Cần kiểm tra` và giải thích được, không phải điểm số trang trí.

### 6.5. Mobile card-row

```text
┌──────────────────────────────────────┐
│ [□] Welcia Minamitama       ¥890     │
│     21/08/2026 · JCB Gold            │
│     [Mua sắm ▾]                      │
│     [Để sau]       [Xác nhận]        │
│     Xem chi tiết                     │
└──────────────────────────────────────┘
```

- Card chỉ là responsive composition của cùng một candidate row, không phải data model khác.
- Không dùng card lồng card, không giấu action trong swipe-only gesture.
- Amount và merchant phải nhìn thấy ngay; category/account có thể xuống dòng.
- Detail link và action có target tối thiểu đủ cho touch, có accessible name.
- Khi loading một page, giữ skeleton có cấu trúc row/card tương ứng; không thay cả trang bằng spinner.

## 7. Luồng người dùng

### 7.1. Lần đầu kết nối

```text
Mở Mail Import
  → connection chưa sẵn sàng
  → Mở hướng dẫn kết nối
  → Copy forwarding address
  → cấu hình Gmail
  → Kiểm tra xác minh
  → nếu Google đã gửi mail: mở/hoàn tất xác minh
  → Hoàn tất setup
  → connection ACTIVE/SETUP_READY
  → trở về queue
```

Quy tắc:

- trạng thái `ADDRESS_ISSUED`, `PENDING_VERIFICATION`, `VERIFICATION_READY`, `VERIFICATION_OPENED` phải có copy/action tương ứng;
- không gọi `redirect()` hoặc điều hướng ra ngoài trong khi chỉ đang đọc trạng thái connection;
- rotate alias là destructive-ish configuration action, luôn có confirm và giải thích cần cập nhật lại Gmail;
- copy thành công dùng notification; lỗi copy gắn trong dialog.

### 7.2. Đồng bộ và review

```text
Chọn range
  → Đồng bộ ngay
  → QUEUED/RUNNING
  → SUCCEEDED/PARTIAL hoặc lỗi
  → refresh pending candidates
  → chỉnh nhanh field cần thiết
  → Xác nhận / Để sau / Bỏ
```

- Nếu run được reuse, UI nói rõ `Đang dùng lần nhập đang xử lý` thay vì tạo cảm giác đã tạo hai run.
- Khi candidate biến mất khỏi tab sau action, notification xác nhận action và focus quay về candidate kế tiếp nếu có.
- Nếu optimistic version conflict, mở inline error: `Dữ liệu này đã thay đổi ở nơi khác. Tải lại trước khi xác nhận.` Không tự ghi đè.
- Xác nhận phải gửi snapshot review mới nhất vào endpoint atomic; không coi `PATCH` thành công riêng lẻ là bằng chứng transaction đã được tạo.
- Confirm chỉ được gửi khi amount/account/category vượt qua validation hiện có. Backend vẫn là authority cuối cùng.

### 7.3. Empty và error

| Tình huống | Hiển thị |
| --- | --- |
| Chưa có candidate | `Bạn đã duyệt hết giao dịch.` + `Đồng bộ lại` |
| Không có kết quả do filter/search | `Không tìm thấy giao dịch phù hợp.` + `Xóa bộ lọc` |
| Connection chưa sẵn sàng | Prompt setup có CTA mở settings |
| Queue load lỗi | Error state tại queue + `Thử lại`, giữ header/status |
| Run partial | Run panel nêu số bước/candidate đã tạo nếu API có, cho phép review queue |
| Candidate detail lỗi | Error state tại detail + quay lại queue, không mất context tab |

## 8. Lịch sử nhập

### 8.1. Mục đích

History trả lời ba câu hỏi: lần nhập nào, đã chạy khoảng nào, kết quả ra sao. Nó không phải dashboard phân tích chi tiêu.

### 8.2. Danh sách

Dùng list rhythm giống quy tắc history của Kakeibo:

```text
Lịch sử nhập từ email                         [Quay lại hàng đợi]

Hôm nay, 10:00 · 2 tuần gần đây              [Đang xử lý]
Đang quét email...

Hôm qua, 18:30 · 1 tháng gần đây             [Một phần]
12 candidate · 8 đã xác nhận · 3 để sau      [Xem chi tiết →]
```

- Format datetime theo locale hiện tại, ưu tiên `Hôm nay, HH:mm`, sau đó `dd/MM/yyyy HH:mm`.
- Status dùng label người dùng hiểu: `Đang chờ`, `Đang chạy`, `Hoàn tất`, `Hoàn tất một phần`, `Thử lại`, `Không hoàn tất`, `Quá thời gian`.
- Dòng lịch sử có thể click hoặc focus bằng keyboard để mở run detail.
- Search history chỉ thêm khi có đủ dữ liệu và nhu cầu thực tế; không thêm search chỉ vì prototype có nó.

### 8.3. Run detail

Run detail nên hiển thị:

- range, thời gian bắt đầu/cập nhật và status;
- thông tin lỗi/failure class thân thiện nếu có;
- số message đã quét, số candidate tạo, confirmed/deferred/discarded;
- tổng tiền theo currency nếu summary được tính từ dữ liệu canonical;
- link `Xem candidate của lần nhập` với filter server-side theo `runId`.

Các summary này cần backend read model chính thức. Bắt buộc có quan hệ bền vững giữa run và message/candidate; không group theo timestamp gần nhau. Nếu chưa có, run detail phase 1 chỉ hiển thị status/range/time và không giả lập totals.

## 9. Yêu cầu dữ liệu/API cho các phase

### Phase 1A: chuẩn hóa candidate-to-transaction, bắt buộc

- mở rộng HTTP confirm để nhận review snapshot và nối vào overload application service đã có;
- giữ một transaction boundary cho validate candidate → tạo Ledger transaction → chuyển candidate `CONFIRMED`;
- kiểm thử account ownership/currency, category type, amount/date/merchant, duplicate confirm, version conflict và rollback khi Ledger create thất bại;
- cập nhật frontend API/dialog để Xác nhận dùng request mới nhất, không phụ thuộc vào state PATCH trước đó;
- giữ giới hạn bulk 50 và optimistic version trong mọi action.

### Phase 1B: UX review trong cùng một đợt

- giữ connection, verification, run create/status/history và candidate lifecycle hiện tại;
- dùng candidate fields hiện có để render bảng desktop và card-row mobile;
- tái sử dụng review form trong dialog kiểu Insert Transaction; account/category đổi trực tiếp ở row hoặc trong dialog;
- chuẩn hóa header theo `PageHeader`/`usePageHeader`, thu gọn setup và đưa command strip vào cùng hierarchy;
- thêm default account persisted server-side, chỉ áp dụng cho account hợp lệ cùng currency;
- thêm route history chỉ khi có thể gọi `GET /mail-import/runs` ổn định và hiển thị đúng các field hiện có;
- không thêm confidence, source email, conversion, auto-rule, pending aggregate hoặc run totals nếu chưa có read contract chính thức.

### Phase 2: phục vụ UX summary và card dashboard

Đề xuất read contracts, cần được backend/domain review riêng:

```text
MailImportPendingSummary
  pendingCount
  updatedAt

MailImportRunSummary
  runId
  messageCount
  candidateCount
  confirmedCount
  deferredCount
  discardedCount
  totalsByCurrency[]
```

Ngoài summary, queue cần cân nhắc:

- filter/search server-side;
- query `runId` để mở candidate theo đúng run;
- source metadata tối thiểu nếu UX cần giải thích candidate;
- confidence có định nghĩa và ngưỡng hành động rõ ràng.

Mọi mở rộng phải giữ ownership theo user, không làm lộ raw email hoặc provider credential.

### Phase 3: automation có kiểm soát

Chỉ thực hiện sau khi có:

- merchant/category/account matching rule model;
- trạng thái rule active/disabled;
- preview rule trước khi bật auto-confirm;
- audit trail cho candidate đã tự động xác nhận;
- cách hoàn tác và giới hạn phạm vi;
- UX giải thích vì sao candidate được tự động xử lý.

## 10. Visual language và accessibility

- Dùng token màu hiện tại: primary green cho CTA/active, semantic success cho confirmed, warning cho attention, error cho destructive/error. Không dùng gradient/ribbon `AI automation` như prototype làm điểm nhấn chính.
- Giữ typography hiện tại: title cấp trang từ `18px+`, meta/body nhỏ hơn; không dùng chữ in hoa toàn bộ cho status dài.
- Tối đa ba cấp visual weight: page/command, queue section, candidate row.
- Chỉ dùng `Surface` để tách region có ý nghĩa; candidate row không cần shadow mạnh.
- Số tiền căn phải trên desktop, dùng tabular numerals; ngày và merchant căn trái.
- Tab, checkbox, select, row action và dialog phải keyboard-accessible; tab active dùng `aria-selected` đúng với content.
- Destructive action phải có confirm và nói rõ số lượng bị ảnh hưởng.
- Loading cục bộ không làm mất queue cũ. Error cục bộ có retry.
- Success/info dùng `NotificationProvider`; inline chỉ dành cho validation, lỗi section hoặc recovery state.
- Không để action quan trọng chỉ hiển thị khi hover; mobile phải thao tác được bằng tap.

## 11. Tiêu chí chấp nhận thiết kế

Thiết kế được xem là phù hợp khi:

1. Người dùng đã setup có thể nhìn thấy queue trước khi bị thu hút bởi setup/configuration.
2. Người dùng có thể chọn range và bắt đầu/reuse một run từ một command strip duy nhất.
3. Trạng thái run không làm mất queue candidate hiện có và phân biệt rõ `PARTIAL` với `SUCCEEDED`.
4. Candidate có thể được confirm/defer từ row/card mà không cần di chuyển lên đầu trang; discard vẫn có confirm.
5. Mobile không phụ thuộc bảng ngang, hover hoặc swipe ẩn.
6. Amount, merchant, ngày, account và category hiển thị đúng theo contract; không có thông tin mock được trình bày như dữ liệu thật.
7. Version conflict, validation failure, load failure và bulk partial success có phản hồi riêng, không báo thành công giả.
8. History dùng list rhythm, format thời gian dễ đọc và chỉ hiển thị summary có nguồn dữ liệu chính thức.
9. Dashboard badge chỉ bật khi có aggregate count endpoint hoặc read source tương đương có timestamp.
10. Auto-confirm, exchange-rate conversion và confidence UI không nằm trong MVP nếu chưa có domain/API contract.

## 12. Phân rã triển khai đề xuất

Có thể triển khai trong **một branch/PR theo một phạm vi sản phẩm**, nhưng nên tách commit và kiểm thử theo dependency để không che khuất blocker candidate-to-transaction:

1. **Candidate contract first:** confirm review snapshot, atomic transaction bridge, API DTO/controller, backend tests.
2. **Reusable review surface:** tách form dùng chung cho detail/dialog, validation hiển thị rõ, account/category mapping và confirm flow.
3. **Queue interaction:** bảng desktop, card-row mobile, inline quick actions, selection/bulk feedback, giữ state và version conflict.
4. **Header/settings:** chuẩn hóa page header, compact command strip, forwarding setup, default account persistence và fallback khi account bị xóa/đổi currency.
5. **History foundation:** route/list/run detail dựa trên `RunResponse` hiện có; không thêm summary giả.
6. **Read-model extension:** pending aggregate, run summary và run-to-candidate query, có backend/API design riêng; chỉ làm nếu cần sau baseline.
7. **Automation discovery:** rule model và trust UX, chỉ sau khi có product decision.

Các work item 1–5 có thể nằm trong cùng PR nếu review size chấp nhận được; bắt buộc có regression coverage cho auth boundary, candidate lifecycle, atomic transaction creation, partial bulk result, reload recovery, default-account fallback và currency/account validation trước khi đưa vào production.

## 13. Tài liệu tham chiếu

- [Workflow Mail Import hiện tại](../workflows/mail-import.md)
- [Quy tắc bảng dữ liệu frontend](../../40_standards/frontend/data-table-policy.md)
- [Ngôn ngữ thiết kế UI/UX frontend](../../40_standards/frontend/ui-ux-language-policy.md)
- [Quy tắc thông báo frontend](../../40_standards/frontend/notification-policy.md)
- [Trang Mail Import](<../../../frontend/src/app/(protected)/tools/mail-import/page.tsx>)
- [Onboarding và command state](../../../frontend/src/features/mail-import/MailImportOnboarding.tsx)
- [Candidate queue](../../../frontend/src/features/mail-import/MailCandidateQueue.tsx)
- [Candidate review dialog](../../../frontend/src/features/mail-import/MailCandidateReviewDialog.tsx)
- [Mail Import API contract](../../../backend/src/main/java/kakeibo/api/contract/mailimport/MailImportDtos.java)
- Prototype tham khảo: `/Users/quymao/antigravity/Kakeibo-Smart-Mail-Sync`
