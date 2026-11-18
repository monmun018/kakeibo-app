# PR #141 — Đánh giá mức độ bám plan và định hướng hoàn thiện Receipt OCR

Ngày đánh giá: **09/09/2026**. Trạng thái: **đề xuất cho vòng triển khai tiếp theo, chưa phải nghiệm thu**.

## 1. Kết luận

**Ước lượng hoàn thành khoảng 45% so với trải nghiệm và các invariant của plan ban đầu.** Rubric bên dưới cho **44/100 điểm**, làm tròn để tránh tạo cảm giác chính xác giả. Khoảng hợp lý cho đánh giá bằng source và ảnh hiện có là **40–50%**; đây không phải tỷ lệ test pass, tỷ lệ dòng code hay số ngày công đã hoàn thành.

PR đã xây được nhiều phần nền: schema mới, domain/persistence, upload intent, worker, outbox, SSE, form autosave và test. Tuy nhiên, nhiều phần chưa nối vào màn hình người dùng đang sử dụng; một số yêu cầu cốt lõi còn bị vi phạm. Vì vậy chưa nên xem PR là gần hoàn thành chỉ vì đã có file tương ứng với phần lớn task.

**Hướng đề xuất: giữ nền đã làm, hoàn thiện một luồng thật upload → review → ghi chi tiêu → mục tiếp theo; sửa độ tin cậy của dữ liệu cùng với UI.** Chỉ chỉnh CSS sẽ cải thiện ảnh chụp nhưng chưa giải quyết lý do người dùng khó kiểm tra và tin kết quả.

## 2. Mốc đối chiếu và giới hạn bằng chứng

- [PR #141][pr] đang mở tại head `0ae9edc6ba718772f0d9149a3bc002f270c857e8`: 32 commit, 164 file thay đổi tại thời điểm đọc.
- [Plan ban đầu][original-plan] tại commit `5479f7b32f6aa4ac946d45c478d51f0066e21e4c`. Đã lấy nội dung ở cả commit đầu và head: **nội dung plan này không đổi**.
- [Implementation plan 18 task][implementation-plan] dùng làm bản đồ công việc bổ sung; checkbox và tên commit không được coi là bằng chứng nghiệm thu.
- Ảnh người dùng gửi: `codex-clipboard-9b8632fa-dd08-4207-bf5a-73d5db2e1640.png`, trang inbox trên môi trường local. Chưa xác minh build đang chạy trong ảnh trùng SHA của PR.
- Workspace hiện tại có HEAD `a925e93a3`, khác head PR. Đánh giá source dùng nội dung GitHub được ghim tại SHA của PR, không lấy workspace cũ làm trạng thái hiện tại.
- Đã đọc các đường chạy chính, test liên quan và diff. **Chưa chạy ứng dụng, app tests, browser E2E, PostgreSQL concurrency hoặc đo latency ở head PR**. Những mục chỉ có code/test được ghi nhận là nền triển khai, không phải tính năng đã được xác minh hoạt động.
- Nội dung plan, comment review và ảnh được dùng làm tài liệu đối chiếu. Các phát biểu cho phép reset DB hoặc chỉ dẫn triển khai trong tài liệu cũ không phải yêu cầu thực hiện hành động đó trong lần đánh giá này.

Mô tả PR hiện vẫn ghi “một commit, chỉ thêm tài liệu, không thay migration/config”. Điều này đã lệch đáng kể so với diff hiện tại; cần cập nhật trước review tiếp theo. [Nguồn: PR][pr]

## 3. Cách chấm mức hoàn thành

Trọng số ưu tiên trải nghiệm end-to-end và độ đúng khi ghi tiền. Trong mỗi nhóm: có cấu trúc nhận điểm một phần; được nối vào route thật nhận thêm điểm; đủ contract và có kiểm chứng tích hợp mới có thể nhận trọn điểm. Không tự cộng điểm cho kết quả runtime chưa được chứng minh.

| Nhóm yêu cầu của plan | Tối đa | Ghi nhận | Căn cứ chính |
|---|---:|---:|---|
| Inbox theo tác vụ, lọc, tóm tắt và CTA | 12 | 8 | Có list/filter/CTA; chưa giữ filter, mất phân trang, thiếu count và CTA POSTED chưa đi thẳng ledger |
| Capture nhiều file và hàng đợi phục hồi được | 12 | 5 | Có chọn nhiều file/gộp; thiếu preview trước upload, progress byte thật, hủy/retry từng file, dùng capabilities |
| Review tập trung và evidence thật | 18 | 5 | Có viewer và form mới; route thật vẫn dùng form cũ; evidence backend bị tạo cố định |
| Autosave, conflict và confirm an toàn | 15 | 5 | Có hook/locking/posting; còn lỗi flush, version/ownership, nullable PATCH và wiring |
| Realtime, cache, reconnect | 12 | 6 | Có SSE/BFF/outbox/provider; màn hình vẫn local state + polling, thiếu phục hồi client đầy đủ |
| Schema và persistence theo trách nhiệm | 10 | 8 | Có 14 bảng/adapters; vẫn giữ code legacy và chưa chứng minh clean-baseline rollout đầy đủ |
| Worker, upload lifecycle và lease | 8 | 4 | Có run execution, outbox, lease/fence; inference còn nằm trong transaction dài, chưa thấy heartbeat trong luồng execute |
| OCR routing, benchmark và lựa chọn model | 7 | 1 | Có scaffold; benchmark dùng đáp án làm prediction, Paddle VL chưa inference thật |
| Visual quality, accessibility, responsive | 3 | 1 | Có breakpoint/target ở một số control; token lệch, thumbnail hỏng, thiếu keyboard/dropzone và kiểm chứng mobile |
| Kiểm chứng tích hợp, tài liệu và release | 3 | 1 | Có test source; chưa có bằng chứng browser/proxy/benchmark thật và mô tả PR còn cũ |
| **Tổng** | **100** | **44** | **Báo cáo gọn: khoảng 45%** |

Nguồn cho từng nhóm được triển khai cụ thể ở mục 4–6. Điểm này không có nghĩa 56% công sức còn lại: phần nối hệ thống và kiểm chứng có thể mất thời gian khác hẳn phần scaffold.

## 4. UI trong ảnh đang có vấn đề gì?

### 4.1 Các lỗi ảnh hưởng trực tiếp đến độ tin cậy

| Quan sát / bằng chứng | Tác động | Hướng sửa |
|---|---|---|
| Thumbnail hỏng, hiện alt text bị cắt trong ô nhỏ | Không nhận diện được hóa đơn; sản phẩm trông chưa hoạt động ổn định | Sửa đường preview qua BFF, thêm fallback ảnh lỗi và refresh URL hết hạn; PDF dùng thumbnail trang đầu |
| Breadcrumb hiện `nav.tools` | Lộ translation key ra UI | Sửa key/mapping i18n; test locale vi/en/ja trên route thật |
| Nhiều dòng hiển thị ngày 2026-09-09 | Có nguy cơ người dùng hiểu nhầm ngày upload là ngày mua | Trả ngày mua thực từ summary; nếu chưa đọc được ghi “Chưa rõ ngày mua”, ngày nhận phải có nhãn riêng |
| Dòng thiếu số tiền chỉ để khoảng trống | Không biết chưa OCR được hay UI bị lỗi | Hiển thị “Chưa rõ số tiền” và lý do cần kiểm tra |
| “Kiểm tra ngay” trông như chữ thường | Không rõ đâu là hành động | Sửa token màu và dùng Button/Link variant nhất quán, có focus/hover |

**Nguyên nhân source đã tìm thấy:**

- [API mapper][frontend-api] gán thẳng `previewUrl` cho `thumbnailUrl`; [card][list-card] dùng trực tiếp trong `img.src`. [Backend][query-service] trả đường `/receipts/{id}/preview/content?token=...`, trong khi helper `toReceiptBffUrl` chưa được áp dụng ở inbox. Đây là lỗi mapping phù hợp với hiện tượng trong ảnh; cần Network panel xác nhận HTTP status và content type trên môi trường chạy, không suy đoán riêng rằng lỗi do S3.
- Card chỉ fallback khi URL rỗng, chưa có xử lý `onError`; đường preview hiện dùng original nên PDF cũng không thể coi là ảnh thumbnail.
- Các component mới dùng `--color-primary`, `--color-primary-hover`, `--color-primary-contrast`, `--color-surface`, `--color-text-primary`… nhưng [globals.css ở head][tokens] định nghĩa các tên như `--color-primary-700`, `--color-surface-default`, `--color-text-strong`, `--color-text-inverse`. Thiếu token khiến declaration màu không có giá trị dùng được; đây là nguyên nhân cụ thể cần sửa trước việc chọn palette khác.
- `fetchReceipts()` dùng ngày `uploadedAt` thay `transactionDate` khi thiếu dữ liệu, đồng thời mặc định currency thành JPY. Card còn có fallback VND. **Không được biến giá trị mặc định thành kết quả OCR.**
- `t("nav.tools") || "Công cụ"` không cứu được trường hợp hàm dịch trả lại chính key, vì key vẫn là chuỗi truthy. [Nguồn: inbox][inbox]

### 4.2 Bố cục và thứ tự chú ý

- Vùng upload lớn vẫn đứng đầu khi đã có nhiều hóa đơn cần kiểm tra; nhiệm vụ xử lý danh sách bị đẩy xuống.
- Mỗi dòng là một card bo góc riêng, khoảng cách lớn; khoảng trống giữa thông tin hóa đơn và hành động làm mắt phải di chuyển xa.
- Badge “Sẵn sàng kiểm tra” lặp lại trên mọi dòng trong tab “Cần kiểm tra”, nhưng không nói dòng nào thiếu tổng, ngày hoặc cần xử lý ngoại lệ.
- Không có count giúp trả lời “còn bao nhiêu hóa đơn?”, không có thao tác tiếp tục mục kế tiếp.
- Không nên kết luận sidebar sai cỡ CSS chỉ từ ảnh đã resize hoặc browser zoom. Khi nghiệm thu đo computed style: navigation desktop mặc định 14px theo policy.

Đây là màn hình tác vụ cá nhân có bước review vận hành. **Inbox dùng list gọn; review dùng ảnh + form tập trung.** Bảng nhiều cột chỉ phù hợp nếu sau này nhu cầu chính là so sánh hoặc xử lý hàng loạt. Hướng này bám [policy UI/UX](../../40_standards/frontend/ui-ux-language-policy.md) và [policy data table](../../40_standards/frontend/data-table-policy.md).

## 5. Những khoảng cách lớn hơn chuyện CSS

### 5.1 Form autosave mới chưa chạy trên route thật

[Route chi tiết][detail-route] render `ReceiptDetailScreen`. [Màn này][detail] vẫn dùng:

- State/form draft riêng và form confirm riêng.
- `updateReceiptDraft()` và `confirmReceiptDraft()` qua endpoint `/drafts/...` cũ.
- Nút lưu thủ công; polling 2,5 giây khi PROCESSING.
- Tự chọn tài khoản đầu tiên; currency mặc định JPY; thông tin kỹ thuật receipt/run còn xuất hiện.

[ReceiptReviewForm][review-form] có tồn tại nhưng chưa được màn này sử dụng. Kể cả khi nối component mới, nó vẫn tự chọn `accounts[0]` nếu không có recent account và mặc định JPY. Phải sửa hành vi trước khi nối.

### 5.2 Autosave chưa bảo đảm “lưu xong rồi confirm/để sau”

Trong [hook autosave][autosave], `executeSave()` return ngay khi có request đang bay. `flush()` chỉ await hàm đó; vì vậy không đợi request hiện tại và các thay đổi đang xếp hàng hoàn tất. Lỗi save bị catch trong hook, nên caller không được đảm bảo flush thất bại sẽ chặn confirm.

Trong [form][review-form], handler confirm còn dùng `version` của render trước khi await flush; nút “Để sau” gọi thẳng callback, chưa chờ lưu. Field số đang gõ được schedule trực tiếp, chưa có bước tách chuỗi nhập dở dang khỏi decimal hợp lệ.

Cần contract `flush(): Promise<{ version }>` chỉ resolve khi toàn bộ patch đã được xác nhận; reject khi lỗi/conflict. Confirm dùng version trả về và full snapshot cuối; “Để sau” áp cùng quy tắc bảo toàn edit.

### 5.3 Backend command còn thiếu invariant quan trọng

Đây là phát hiện từ source, cần regression test xác nhận trước khi mở rộng luồng mới:

- [Confirm controller][controller] không nhận expected-version, mặc dù client gửi header. [Command confirm mới][commands] cũng không nhận version mong đợi, nên chưa bảo đảm từ chối snapshot cũ của tab thứ hai.
- Trong command PATCH mới, draft được load bằng receiptId nhưng chưa kiểm tra receipt thuộc owner. Command confirm mới đọc `r.owner_id` dưới lock nhưng không so sánh với caller trước khi cập nhật receipt. Cần bổ sung ownership guard cho chính receipt, không chỉ trông vào validation tài khoản ở ledger.
- PATCH dùng `if (field != null)`, nên chưa phân biệt “không gửi” và “chủ động xóa”, trái contract nullable trong plan.
- Confirm cần kiểm tra currency bắt buộc/khớp account và precision; không coi mặc định JPY là validation.
- Có transaction, replay và posting unique là nền tốt; chưa đủ để tuyên bố toàn bộ confirm invariant đã đạt.

### 5.4 SSE có hạ tầng nhưng chưa là nguồn cập nhật cho màn hình

[Inbox][inbox] fetch vào `useState` và dùng interval 3 giây. [Detail][detail] dùng local state và interval 2,5 giây. Trong khi đó [SSE hook][realtime] cập nhật TanStack Query cache, nên việc cache đổi không tự cập nhật hai màn hình này.

Hook cũng chưa hoàn thiện lọc event theo version/ID, trạng thái reconnect, fallback hữu hạn và reconcile khi tab hiện lại. [Provider][realtime-provider] đang đặt từ root layout, cần ràng buộc vòng đời theo session của protected shell.

**Không giữ cả polling thường trực lẫn SSE rồi coi task realtime hoàn thành.** Query key/cache của list, detail và count phải thống nhất; dirty form giữ riêng.

### 5.5 Capture chưa đạt contract của plan

[Inbox][inbox] và [queue][upload-queue] đặt tiến độ theo mốc cố định 10/20/30/60/80/90%, chưa tính byte đã truyền. Có kiểu dữ liệu loadedBytes/totalBytes nhưng đường chạy chưa dùng chúng.

Upload hiện đi qua binary BFF thay vì sử dụng presigned URL trong manifest. Có gộp nhiều ảnh theo lựa chọn người dùng, nhưng còn thiếu preview trước upload, reorder, retry/hủy riêng, capabilities validation và duplicate resolution. Server nhận idempotency header/hash/allowDuplicate ở controller nhưng chưa đưa đầy đủ các giá trị này vào lệnh tạo manifest. [Nguồn: controller][controller]

Sau upload UI tự đổi sang tab PROCESSING; cần giữ tab của người dùng và hiển thị hàng đợi độc lập. `fetchReceipts()` bỏ `nextCursor`, trong khi backend mặc định trả 20 mục: người dùng chưa có đường xem phần còn lại. [Nguồn: API][frontend-api], [query][query-service]

### 5.6 Evidence và benchmark đang tạo cảm giác hoàn thiện sai

[ReceiptRunExecutionService][run-execution] tạo hai evidence cho merchant/total với box `0,0,1000,1000`, pageId null và confidence cố định 0,95. Đây không phải bằng chứng vị trí OCR đã được xác minh; plan yêu cầu **không có tọa độ thì không vẽ highlight giả**. Query/detail cũng chưa hoàn thiện contract page/evidence cho viewer.

[Benchmark][benchmark] dùng `pred_data = gt_data.copy()`; dataset rỗng còn trả exact-match 1,0. Không thể dùng kết quả đó để chọn model hoặc báo độ chính xác. [Paddle OCR VL adapter][vl-adapter] hiện trả object rỗng và dòng “parsing completed”, chưa thực hiện inference.

Cần phân biệt rõ engine chạy thật, engine chưa khả dụng, và fixture dùng trong test.

### 5.7 Worker còn lệch ranh giới transaction

[executeRun()][run-execution] có `@Transactional` bao cả gọi OCR và parser. [Lease manager][lease-manager] dùng propagation mặc định, nên claim không được tách thành transaction ngắn đã commit như plan; trong execute cũng chưa có vòng heartbeat gọi định kỳ.

Cần tách claim/finalize/heartbeat thành các transaction ngắn, inference ngoài transaction, kiểm chứng cancel, lease expiry và kết quả muộn. Không đánh đồng “đã có lớp lease” với việc toàn pipeline đã chịu được job dài và worker chết.

## 6. Đối chiếu đủ 18 task trong implementation plan

| Task | Ghi nhận | Phần còn lại có ý nghĩa nghiệm thu |
|---|---|---|
| 1 — Types/API | Có model/client | Loại `any` ở boundary; thống nhất DTO, cursor, nullable, decimal, version và URL preview |
| 2 — Inbox/upload | Có UI cơ bản | Compact list, filter persistence/count, staging preview, progress/hủy/retry thật |
| 3 — Dual pane/evidence | Viewer đã được gắn một phần | Page/evidence thật, mobile fullscreen, focus trở về field |
| 4 — Autosave/form | Có component/hook riêng | Nối vào route thật; sửa flush, conflict, validation và defer |
| 5 — Benchmark | Có runner/metric scaffold | Inference thật; tách ground truth; dataset/evaluation report thật |
| 6 — Multi-engine | Có adapters | Loại success giả; xác minh engine/version thực tế và trạng thái unavailable |
| 7 — Document pipeline | Có process API/normalization | PDF nhiều trang, evidence transform và end-to-end mapping cần kiểm chứng |
| 8 — Schema | Có V43 và 14 bảng | V43 drop legacy tables; tài liệu rollout phải mô tả đúng migration thực tế |
| 9 — Persistence | Có domain/entities/adapters | Kiểm chứng quan hệ cùng receipt, loại đường legacy không còn dùng |
| 10 — Outbox/cursor | Có allocator/publisher | Kiểm chứng commit order, delivery/replay dưới lỗi thật |
| 11 — Upload lifecycle | Có intent/promote/complete | Nối transport đích, checksum/idempotency/duplicate và recovery từ browser |
| 12 — Lease worker | Có run execution/lease/fence | Sửa transaction dài; heartbeat, retry budget và timeout/cancel |
| 13 — Command/confirm | Có endpoint và posting | Owner/version/currency/nullability; route UI dùng đúng command mới |
| 14 — Backend SSE | Có stream/fanout/replay code | Auth, gap, retention, slow client và nhiều instance qua môi trường tích hợp |
| 15 — BFF SSE | Có route proxy | Kiểm chứng buffering, timeout, abort và session qua proxy thật |
| 16 — Cache/provider | Có hook/provider | Nối query thật; dedupe/version/reconnect/count và session lifecycle |
| 17 — E2E | Có test backend/hook | Browser route thật + hai tab + offline + mất response + PostgreSQL/proxy |
| 18 — Docs/full verification | Có cập nhật một phần | Mô tả PR đúng diff; báo cáo test/ảnh/benchmark ở cùng SHA |

[Frontend test được gọi E2E][frontend-e2e] mock BFF và render hook; [backend E2E][backend-e2e] seed receipt đã REVIEW_READY rồi gọi service. Các test này có giá trị cho phạm vi đó, nhưng chưa chứng minh browser upload → OCR → review → ledger xuyên qua hệ thống thật.

## 7. Hướng thiết kế tiếp theo

### 7.1 Chọn phương án

| Phương án | Lợi ích | Hạn chế |
|---|---|---|
| **A. Hoàn thiện luồng hiện có + chỉnh UI theo nhiệm vụ — đề xuất** | Tận dụng phần nền; xử lý đồng thời lỗi nhìn thấy và các đoạn chưa nối | Cần sửa contract/test trước khi nghiệm thu |
| B. Chỉ polish inbox | Tạo cải thiện thị giác nhanh | Review/SSE/confirm/evidence vẫn lệch plan |
| C. Viết lại thành dashboard/bảng nhiều cột | Hợp khi workflow thật là so sánh/bulk review | Tăng scope, chưa giải quyết integration, không bám inbox cá nhân ban đầu |

### 7.2 Inbox: nội dung cần xử lý là trọng tâm

Nhiệm vụ chính: **biết hóa đơn nào cần kiểm tra và mở đúng mục tiếp theo**.

- Header gọn: “Hóa đơn”, summary “5 cần kiểm tra”, CTA “Thêm hóa đơn”.
- Empty inbox dùng dropzone rõ. Inbox đã có dữ liệu dùng upload strip thấp hoặc vùng mở rộng theo CTA; staging chỉ chiếm chỗ khi có file.
- Filter có count từ server/query đáng tin cậy; không dùng số mục của một trang làm tổng. Lưu filter và vị trí cuộn khi quay lại.
- List chia bằng divider nhẹ; desktop mục tiêu row 72–88 CSS px, cho phép cao thêm khi tên dài hoặc zoom. Thumbnail khoảng 48px, số tiền căn phải/tabular.
- “Cần kiểm tra” ưu tiên lời nhắc ngoại lệ như “Thiếu ngày mua”, thay vì mọi dòng đều có badge ready giống nhau.
- Một CTA nổi bật cấp trang/vùng; row action dùng text/link có affordance rõ. POSTED mở ledger transaction; FAILED có giải thích lỗi và retry khi server cho phép.
- Thêm tìm theo cửa hàng/tên file khi danh sách dài, kèm tải thêm bằng cursor.

Wireframe định hướng, số lượng dưới đây chỉ minh họa:

```text
Hóa đơn                           5 cần kiểm tra    [+ Thêm hóa đơn]
Cần kiểm tra (5)   Đang đọc (2)   Đã ghi   Có lỗi (1)   Tất cả
[Tìm cửa hàng hoặc tên file...]

[ảnh] Yakitori...      08/09/2026                1.371 JPY   Kiểm tra →
[ảnh] Wine...          Chưa rõ ngày mua          5.000 JPY   Kiểm tra →
[PDF] Tamashii...       Cần bổ sung số tiền       Chưa rõ     Kiểm tra →

                         Xem thêm hóa đơn
```

### 7.3 Review: một form, một lần xác nhận

- Desktop: viewer khoảng 45%, form khoảng 55%; chỉ tổng tiền/tiền tệ và hành động xác nhận có visual weight cao.
- Form theo thứ tự: tổng/tiền tệ → ngày/cửa hàng → tài khoản/danh mục → ghi chú → hàng hóa/thuế/giảm giá mở rộng.
- Không có tài khoản gần đây khớp currency thì yêu cầu chọn; không chọn phần tử đầu.
- Thanh dưới hiển thị trạng thái lưu, “Để sau” và “Ghi chi tiêu và tiếp”. Mục cuối dùng “Ghi chi tiêu”.
- Confirm thành công mới chuyển mục; lỗi giữ form. POSTED mở giao dịch đã có.
- Mobile 375px: form là nội dung chính; thumbnail mở viewer fullscreen; đóng viewer trả focus và vị trí về field trước đó. Giữ chỗ cho footer/safe area, không che input khi bàn phím mở.
- Thiếu evidence: “Xem ảnh gốc”, không highlight. Thiếu giá trị: để trống kèm cảnh báo cụ thể.

### 7.4 Visual tokens và tương tác

Dùng hệ màu xanh hiện có. Map token theo vai trò hoặc dùng component đã chuẩn hóa; không đổi palette/font toàn ứng dụng để chữa một feature.

- Primary: token `--color-primary-700`, hover `--color-primary-800`, chữ `--color-text-inverse`.
- Text: strong/base/muted; surface: default/muted; border: subtle/default.
- Navigation desktop 14px; field mobile 16px; target tương tác ít nhất khoảng 44px; label liên kết đúng input.
- Dropzone có control focus được bằng bàn phím, không chỉ `div onClick` với input ẩn.
- Preview có kích thước dự trữ, skeleton/fallback; loading không thay cả danh sách mỗi lần refresh.
- Success/info qua NotificationProvider. Validation và lỗi autosave ở sát form; reconnect ở trạng thái hệ thống, không biến thành “OCR thất bại”.
- Kiểm tra theme thực tế của app; chưa coi dark mode đạt chỉ vì sử dụng CSS variables.

## 8. Các gói công việc cho PR tiếp theo

Thực hiện theo thứ tự phụ thuộc. P0 là điều kiện chặn nghiệm thu; công việc polish inbox có thể làm trong cùng vòng nhưng không thay thế P0.

### Gói 0 — Khôi phục contract và tính đúng đắn (P0)

1. Thêm regression cho owner receipt ở PATCH/confirm; expected draft version ở confirm; currency/precision và nullable PATCH.
2. Xóa evidence/confidence cố định khỏi kết quả thật; giữ null/empty khi chưa có nguồn.
3. Benchmark thiếu dataset phải báo không có kết quả; prediction bắt buộc đến từ inference, không từ ground truth.
4. Tách transaction worker và nối heartbeat/cancel/fence.
5. Chốt một contract list/detail/draft/command; sửa mapper ngày/currency, cursor và available actions.

**Hoàn thành khi:** các regression trên chạy được ở head mới, không còn đường ghi receipt của owner khác, snapshot cũ bị từ chối, không sinh evidence hoặc số liệu đánh giá giả.

### Gói 1 — Inbox dễ dùng và preview hoạt động (P1)

1. Sửa token/i18n/preview BFF + fallback ảnh/PDF.
2. Chuyển card rời thành list gọn; upload theo empty/populated state.
3. Giữ filter/scroll; bổ sung cursor/count có contract rõ; CTA POSTED mở ledger.
4. Empty/loading/error và thiếu ngày/tiền được phân biệt.

**Hoàn thành khi:** ảnh tại desktop 1440px và mobile 375px thể hiện rõ mục cần xử lý, thumbnail hợp lệ hoặc fallback, không translation key và không giới hạn âm thầm ở 20 mục.

### Gói 2 — Nối review/autosave/confirm thành một luồng (P0)

1. Thay composition của route detail bằng form thống nhất; bỏ Save/Confirm trùng và endpoint legacy khỏi luồng mới.
2. Sửa flush để chờ đủ request; confirm dùng snapshot cuối + version mới + key được giữ khi mất response.
3. Bổ sung conflict recovery, validation số đang nhập, defer có chờ lưu và bảo vệ điều hướng khi chưa lưu.
4. Nối page/evidence thật và mobile viewer; sau confirm đi mục tiếp theo theo filter.

**Hoàn thành khi:** thao tác từ inbox thật ghi đúng một giao dịch chứa sửa đổi cuối cùng, không cần bấm Save; lỗi và hai tab không làm mất edit.

### Gói 3 — Upload/realtime hoạt động theo thiết kế (P1)

1. Dùng capabilities thay giới hạn hardcode; preview/gộp/reorder rõ trước “Đọc hóa đơn”.
2. Upload tối đa 2 file đồng thời, tiến độ byte thật, hủy/retry từng file. Một file lỗi không làm các mục khác mất kết quả.
3. Dùng presigned transport theo plan; nếu tiếp tục BFF binary cho dev phải ghi rõ đây là bước chuyển tiếp và chưa tính direct-upload hoàn thành.
4. Nối inbox/detail/count vào query cache chung; SSE có version/dedupe và lifecycle session.
5. Bỏ polling thường trực khi stream khỏe. Fallback đúng budget của plan: 15 giây/lần trong tối đa 2 phút khi còn processing; dừng khi stream hồi phục/tab ẩn, reconcile khi trở lại.

**Hoàn thành khi:** network trace chứng minh trạng thái cập nhật qua SSE, không interval fetch lúc stream khỏe; reconnect không làm mất edit hoặc notification trùng.

### Gói 4 — Đánh giá thật và chuẩn bị review lại (P1/P2)

1. Hoàn thiện engine đang dùng trước; engine chưa inference được phải trả unavailable rõ ràng.
2. Benchmark theo plan: 100–200 receipt đại diện, tách tuning/evaluation, đo field exact-match, lỗi thiếu cảnh báo, correction time, p50/p95, chi phí và memory. Có thể dùng tập nhỏ để smoke trước, chưa dùng để tuyên bố model thắng.
3. Browser E2E đi từ route thật qua BFF/backend/DB/storage; fixture synthetic có số liệu chuẩn. Kiểm chứng OCR riêng bằng tập evaluation phù hợp.
4. Cập nhật title/body PR, phạm vi migration V43 và storage/config, test evidence ở đúng SHA, screenshot desktop/mobile và tài liệu active.
5. Chạy các check theo project ở checkout đúng PR: backend Spotless/test/build, frontend lint/test/build, OCR tests; ghi rõ skipped/blocker nếu có.

**Hoàn thành khi:** người review phân biệt được điều gì đã chạy thật, điều gì mock, metric nào đã đo và điều gì còn được hoãn có chủ đích.

## 9. Checklist nghiệm thu bắt buộc

| Kịch bản | Kết quả cần quan sát |
|---|---|
| Mở inbox bằng tài khoản đã đăng nhập | Ảnh qua BFF tải đúng hoặc fallback; không key i18n; ngày mua không bị thay bằng ngày upload |
| 25+ hóa đơn | Xem được phần sau trang đầu; count và filter không đánh lừa |
| Chọn 3 file, một file lỗi | Preview đúng, progress byte, retry riêng; hai file còn lại được giữ |
| OCR xong khi ở trang khác | Badge/notification cập nhật; không tự điều hướng |
| Sửa số tiền, confirm ngay trong khi autosave đang chạy | Đợi lưu, ghi đúng snapshot cuối, đúng version; một posting |
| Hai tab sửa/xác nhận cùng receipt | Conflict rõ, edit local còn nguyên, không ghi trùng hoặc overwrite âm thầm |
| Mất mạng khi lưu hoặc mất response confirm | Không báo thành công giả; giữ form/key, retry xác định được kết quả cũ |
| Tài khoản A gọi PATCH/confirm receipt của B | Bị từ chối, DB của cả receipt và ledger không bị thay đổi |
| OCR không có ngày/currency/evidence | Giá trị vẫn thiếu có cảnh báo; không tự điền JPY/ngày hiện tại hoặc box giả |
| Worker chậm/chết, lease hết hạn, người dùng hủy | Kết quả muộn không finalize sai; heartbeat/transaction không giữ lock trong inference |
| SSE rớt, event lặp/sai thứ tự, tab ẩn rồi hiện | Reconcile đúng version; fallback có hạn; không mất edit |
| Desktop 1440, tablet 768, mobile 375, keyboard | CTA/focus/label dùng được; không tràn ngang trang; viewer đóng về đúng field |
| Benchmark dataset thiếu hoặc model unavailable | Báo không có phép đo, không trả accuracy 100% hoặc success giả |

Mục tiêu p95 event-to-UI dưới 1 giây và tap feedback dưới 100ms vẫn là **mục tiêu cần đo** của plan, chưa phải số liệu đạt được trong PR.

## 10. Phạm vi đề xuất và điều kiện đánh giá lại

Giữ scope ở Receipt OCR, shared token/i18n cần thiết và ranh giới ledger liên quan. Chưa cần thêm dashboard quản trị, bulk confirm, WebSocket, CRDT, queue offline tự ghi tiền hoặc một đợt thay design system toàn app.

Chỉ tăng đánh giá lên mức sẵn sàng nghiệm thu khi route thực tế đáp ứng checklist trên. “Có component”, “đã có endpoint” và “test mock pass” phải được ghi thành các mức riêng. Cập nhật lại bảng điểm với SHA mới và bằng chứng mới, thay vì tự tích hết checkbox của 18 task.

Tài liệu này chỉ bổ sung định hướng; chưa sửa code ứng dụng, chưa thay mô tả PR trên GitHub và chưa triển khai/reset dữ liệu.

[pr]: https://github.com/monmun018/kakeibo-app/pull/141
[original-plan]: https://github.com/monmun018/kakeibo-app/blob/5479f7b32f6aa4ac946d45c478d51f0066e21e4c/docs/20_engineering/backend/receipt-ocr-end-to-end-redesign.md
[implementation-plan]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/docs/90_archive/superpowers/plans/2026-09-07-receipt-ocr-ux-redesign.md
[inbox]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/features/receipts/ReceiptInboxScreen.tsx
[list-card]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/features/receipts/components/ReceiptListItemCard.tsx
[frontend-api]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/features/receipts/api.ts
[query-service]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptQueryService.java
[tokens]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/app/globals.css
[detail-route]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/app/%28protected%29/tools/receipt-ocr/%5BreceiptId%5D/page.tsx
[detail]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/features/receipts/ReceiptDetailScreen.tsx
[review-form]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/features/receipts/components/ReceiptReviewForm.tsx
[autosave]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/features/receipts/hooks/useReceiptAutosave.ts
[controller]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/backend/src/main/java/kakeibo/api/controller/ReceiptController.java
[commands]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptCommandService.java
[realtime]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/features/receipts/hooks/useReceiptEventStream.ts
[realtime-provider]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/providers/ReceiptRealtimeProvider.tsx
[upload-queue]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/features/receipts/components/UploadStagingQueue.tsx
[run-execution]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptRunExecutionService.java
[lease-manager]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptRunLeaseManager.java
[benchmark]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/ocr-service/app/benchmark.py
[vl-adapter]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/ocr-service/app/adapters/paddleocr_vl_adapter.py
[frontend-e2e]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/frontend/src/__tests__/receipt-e2e-workflow.test.tsx
[backend-e2e]: https://github.com/monmun018/kakeibo-app/blob/0ae9edc6ba718772f0d9149a3bc002f270c857e8/backend/src/test/java/kakeibo/contexts/receipt/ReceiptEndToEndIntegrationTest.java

