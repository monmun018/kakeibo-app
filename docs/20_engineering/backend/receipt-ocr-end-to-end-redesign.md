# Receipt OCR: thiết kế từ UX, realtime và mô hình dữ liệu mới

Ngày cập nhật: 2026-09-07. Trạng thái: đề xuất kiến trúc thay thế bản cải tiến dựa trên schema cũ; chưa triển khai hay reset DB.

## 1. Quyết định và mục tiêu

Người dùng đã chốt: chưa production, có thể xây lại DB; ưu tiên tối ưu UX/UI và tận dụng kỹ thuật hiện đại, được đề xuất công nghệ bổ sung. OCR chỉ tạo bản nháp, người dùng kiểm tra và xác nhận trước khi ghi giao dịch.

Thiết kế đi theo thứ tự trải nghiệm → nghiệp vụ → contract → kiến trúc → schema. Không giữ API v2/v3 hoặc bảng cũ chỉ để tương thích. Việc reset DB sẽ thực hiện khi triển khai schema đã chốt trên môi trường development của ứng dụng; trong bước thiết kế này không chạy lệnh xóa dữ liệu. Ledger/auth vẫn là các ranh giới nghiệp vụ của ứng dụng, không viết lại tính năng ngoài OCR chỉ vì có thể reset DB.

Kết quả cần tối ưu: thời gian từ chọn file đến bản nháp có thể dùng; thời gian người dùng sửa; tỷ lệ hoàn thành; số lỗi ghi tiền; khả năng tiếp tục sau gián đoạn. Realtime giúp người dùng thấy kết quả sớm, không làm OCR tự chạy nhanh hơn.

## 2. Trải nghiệm đích

### 2.1 Hộp hóa đơn và tiếp nhận

- Hộp hóa đơn là danh sách tác vụ cá nhân, mỗi dòng có thumbnail, cửa hàng/tên file, số tiền, ngày và CTA đúng trạng thái. Không lộ UUID, job ID, model hay tên stage kỹ thuật.
- Các bộ lọc Cần kiểm tra / Đang xử lý / Đã ghi / Có lỗi / Tất cả. Mặc định Cần kiểm tra; khu upload đang chạy được ghim riêng để không biến mất do filter. Lưu filter khi quay lại.
- Chọn/chụp một hoặc nhiều file, preview ngay, xoay/cắt bằng thao tác tùy chọn. Một batch upload tạo nhiều receipt độc lập; nhiều ảnh mặt trước/sau chỉ gộp thành một receipt khi người dùng chủ động chọn “Cùng một hóa đơn”. Không tự gộp nhiều cửa hàng thành một giao dịch.
- Một receipt có thể có nhiều asset có thứ tự; mỗi asset ảnh/PDF sinh các trang chuẩn hóa. Giới hạn đề xuất ban đầu: 10 MiB/file, tối đa 10 trang/receipt và 10 receipt/lượt chọn. Server công bố capabilities để UI không hardcode giới hạn.
- Upload tự bắt đầu sau khi người dùng bấm Đọc hóa đơn; mỗi file có tiến độ byte thật, hủy và retry riêng, hàng đợi client tối đa 2 upload đồng thời. Sau khi server nhận file, người dùng có thể rời trang.
- Upload lại cùng file chỉ cảnh báo trùng trong tài khoản người dùng: mở hóa đơn cũ hoặc tiếp tục tạo mới có chủ đích. File hash không thay thế idempotency nghiệp vụ.
- Với ảnh mờ/cắt mất nội dung: cảnh báo có hành động Chụp lại hoặc Tiếp tục. Chỉ chặn file hỏng/không hỗ trợ/vượt giới hạn. HEIC chưa được quảng cáo là hỗ trợ trước khi có decoder và fixture kiểm chứng.

### 2.2 Chờ xử lý

Hiển thị “Đã nhận → Đang đọc → Sẵn sàng kiểm tra”, cập nhật từ server. Không có nút Process, phần trăm OCR giả hoặc luồng chat. Có thể hiển thị số trang xong/tổng số vì đây là tiến độ đo được. Nếu lâu hơn dự kiến: “Hóa đơn vẫn đang được xử lý”, giữ hành động quay lại sau.

Thông báo sẵn sàng qua NotificationProvider trong app; badge hộp hóa đơn cập nhật kể cả đang ở trang khác. Không tự chuyển trang khi người dùng đang nhập liệu. SSE không đánh thức trình duyệt đã đóng; Web Push/PWA là phần mở rộng nếu cần thông báo ngoài app, không coi đó là khả năng mặc định của SSE.

### 2.3 Review tập trung

Desktop: vùng ảnh có zoom/đổi trang bên trái, form bên phải, thanh hành động dưới. Mobile: form chính và thumbnail mở ảnh toàn màn hình; đóng ảnh trở về đúng field đang sửa.

```text
← Hóa đơn             2/5 cần kiểm tra          Đã lưu
┌────────────────────────┬──────────────────────────┐
│ Ảnh, zoom, trang 1/2   │ Tổng tiền *   Tiền tệ *   │
│                        │ Ngày mua *    Cửa hàng    │
│ Vùng tổng được đánh dấu│ Tài khoản *   Danh mục    │
│ khi chọn field         │ Ghi chú                   │
│                        │ 2 mục cần kiểm tra        │
│                        │ ▸ Hàng hóa, thuế, giảm giá│
└────────────────────────┴──────────────────────────┘
                  Để sau        Ghi chi tiêu và tiếp
```

- Chỉ một form cho draft và confirm; không lặp ngày/danh mục và không yêu cầu Save rồi Confirm.
- Field có evidence hiển thị nút xem vị trí trên ảnh. Bounding box phải đến từ kết quả OCR có tọa độ hoặc mapping được kiểm chứng; nếu không có thì chỉ mở trang nguồn, không vẽ highlight giả.
- Cảnh báo cụ thể “Chưa xác định ngày mua”, “Tổng dòng hàng lệch 120 JPY”; không đưa confidence tổng thành xác suất tiền đúng. Không tự điền ngày hôm nay/currency mặc định vào dữ liệu chưa đọc được.
- Gợi ý tài khoản từ lựa chọn người dùng từng lưu và currency khớp; nhãn rõ “Tài khoản đã dùng gần đây”, luôn thấy giá trị trước confirm. Không lấy phần tử đầu danh sách. Danh mục là gợi ý có thể sửa.
- Autosave debounce 800ms khi field hợp lệ; trạng thái Đang lưu / Đã lưu / Chưa lưu do mất mạng. Lưu nháp cho phép thiếu trường bắt buộc khi confirm. Field đang gõ số dở dang giữ ở client, không gửi giá trị số lỗi.
- Mỗi draft chỉ có một mutation lưu đang bay; gom thay đổi tiếp theo, dùng version server trả về. Response cũ không đè lên edit mới. Trước confirm, dừng debounce và chờ save đang bay kết thúc, rồi gửi toàn bộ form cuối cùng cùng expected version. Confirm lỗi giữ nguyên form.
- Version conflict ở hai tab: giữ nội dung local, cho xem bản mới hoặc áp lại chỉnh sửa; không last-write-wins âm thầm. Không cần CRDT khi chưa có review cộng tác.
- “Ghi chi tiêu và tiếp” xác nhận riêng từng receipt rồi mở mục kế tiếp; “Để sau” chỉ điều hướng sau khi lưu thành công hoặc người dùng chủ động bỏ thay đổi. Không bulk confirm ngầm.
- Receipt đã ghi mở giao dịch ledger. Sửa giao dịch không khởi động OCR hoặc tạo posting mới.

### 2.4 Chất lượng UI và phục hồi

Dùng design tokens hiện có, light/dark, navigation desktop 14px, touch target khoảng 44px trở lên; label rõ, focus/keyboard, reduced motion, thông báo bằng chữ ngoài màu. Không đổi toàn bộ palette theo gợi ý tự động của skill. Skeleton giữ bố cục, ảnh có kích thước dự trữ, hàng mới không đẩy vị trí đang review.

Autosave lưu server là nguồn chính. Bản đầu bảo toàn edit trong bộ nhớ khi mất mạng và cảnh báo trước rời trang; không hứa sống sót sau đóng tab nếu chưa lưu. IndexedDB phục hồi offline là bước tiếp theo nếu thử nghiệm người dùng chứng minh cần, với TTL/user scope/xóa khi logout. Confirm không được xếp hàng offline để tự ghi tiền khi người dùng không còn ở đó.

## 3. Realtime: chọn SSE cho phiên bản đầu

| Phương án | Đánh giá cho OCR |
|---|---|
| SSE + HTTP command — đề xuất | Server đẩy trạng thái một chiều; sửa/xác nhận qua HTTP. Phù hợp tiến trình nền và notification |
| WebSocket | Phù hợp nếu cần cùng sửa một hóa đơn, presence hoặc tương tác hai chiều liên tục. Phải thiết kế reconnect/replay/authorization tương tự SSE |
| Polling | Chỉ fallback hữu hạn khi stream lỗi; không có vòng tải lại danh sách thường trực |

SSE là kết nối push thật, có event ID và reconnect; HTTP/2 tránh giới hạn kết nối thấp của HTTP/1.1. Đây là lựa chọn theo luồng dữ liệu, không khẳng định SSE nhanh hơn WebSocket. [MDN SSE](https://developer.mozilla.org/en-US/docs/Web/API/Server-sent_events/Using_server-sent_events).

### 3.1 Contract stream

- Một stream/user/tab ở protected shell, không một stream/receipt: `GET /api/bff/receipt-events`.
- Envelope: eventId, receiptId, aggregateVersion, type, occurredAt, payload. Type tối thiểu: receipt.processing, receipt.review-ready, receipt.failed, receipt.posted, receipt.cancelled, draft.updated, stream.reset.
- Event chỉ được phát sau commit. Payload nhỏ gồm trạng thái và summary/version; client fetch draft khi mở review hoặc nhận ready, không stream token AI vào field đang sửa.
- TanStack Query giữ server state, SSE patch cache theo ID/version hoặc invalidate query liên quan. Form state giữ riêng để event không overwrite dirty fields. Response mutation cập nhật cache ngay, event trùng bị bỏ qua. [TanStack Query](https://tanstack.com/query/latest/docs/framework/react/guides/updates-from-mutation-responses).

### 3.2 Bền vững và nhiều instance

State mutation ghi domain state + durable event/outbox trong cùng transaction. Publisher đưa event đến RabbitMQ fanout; mỗi API instance có queue riêng cho broadcast tới các connection local. Không dùng một competing-consumer queue chung cho mọi SSE instance vì có thể gửi nhầm instance không giữ connection.

PostgreSQL giữ event để replay, RabbitMQ là đường giao nhanh. Dùng sequence riêng theo user được tăng dưới row lock trong transaction phát event, tạo thứ tự commit có thể replay; không dùng BIGSERIAL toàn cục như bằng chứng thứ tự commit. Tải hiện tại dự kiến phù hợp vì số stage/user thấp; đo contention trước mở rộng.

Connection mới: đăng ký nhận live và buffer, đọc high-water cursor, replay/snapshot đến cursor đó, sau đó drain buffer có dedupe. Không để khoảng trống giữa GET snapshot và subscribe. Event tới sai thứ tự làm server đọc phần thiếu từ event log trước khi tiến cursor. Retention event đề xuất 7 ngày; cursor quá cũ gửi stream.reset và đồng bộ snapshot. Không cần full event sourcing để làm điều này.

Reconnect dùng Last-Event-ID trong cùng EventSource; sau reload client truyền cursor opaque đã lưu nếu có. Server kiểm tra cursor thuộc user, không nhận user ID tùy ý. Slow client bị giới hạn buffer và reconnect/replay, không tăng RAM vô hạn.

### 3.3 BFF/auth/proxy

Hiện BFF dùng session cookie và backend credentials server-side. Tạo route stream chuyên dụng xác thực như các route khác, forward Last-Event-ID, propagate abort khi browser đóng; không đưa JWT vào query string. Spring MVC có SseEmitter, không cần đổi cả backend sang WebFlux chỉ vì SSE. [Spring async/SSE](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-ann-async.html).

Bật HTTP/2 ở ingress, tắt buffering/cache cho stream, heartbeat comment 20 giây, proxy idle timeout lớn hơn heartbeat. BFF không dùng total request timeout ngắn của API JSON cho stream. Định kỳ kết thúc stream để xác thực lại session, đóng khi logout/revoke được phát hiện; TTL kết nối không vượt thời gian session còn hiệu lực. Test qua Next.js và ingress thật, không chỉ gọi trực tiếp Spring.

Khi stream lỗi, badge “Đang kết nối lại”; reconnect backoff có jitter. Fallback snapshot tối đa mỗi 15 giây trong 2 phút khi đang có receipt xử lý; dừng khi stream hồi phục, tab ẩn hoặc hết thời gian. Sau đó nút Thử kết nối lại. Khi tab quay lại luôn reconcile một lần. Không để lỗi stream báo OCR thất bại.

## 4. Công nghệ OCR/document understanding

Đề xuất kiến trúc lai có routing, không bắt mọi receipt chạy cả OCR lẫn VLM. Service mới là document-understanding worker, sở hữu chuẩn hóa/trích xuất/evidence và adapter model; Spring sở hữu lifecycle, validation nghiệp vụ, draft và ledger. Python không ghi DB nghiệp vụ; trả kết quả có schema cho worker điều phối.

| Lựa chọn | Sử dụng đề xuất | Điểm phải đo |
|---|---|---|
| PP-OCRv6 + parser structured output | Ứng viên đường xử lý thường cho ảnh rõ, cần evidence theo text | Độ chính xác từng ngôn ngữ, tọa độ, CPU/RAM và latency |
| PaddleOCR-VL-1.6 | Ứng viên self-host cho layout khó, PDF scan | GPU/CPU thực tế, chất lượng receipt, nguồn evidence |
| Gemini đọc ảnh/PDF + structured output | Ứng viên managed cho document understanding hoặc fallback khó | Chi phí, latency, privacy/retention của provider và lỗi nghiệp vụ |

Nguồn chính thức Paddle hiện liệt kê PP-OCRv6 và PaddleOCR-VL-1.6; đây là ứng viên hiện tại, không lấy benchmark tài liệu tổng quát làm độ chính xác hóa đơn của Kakeibo. [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR).

Gemini hỗ trợ document understanding và structured output theo schema; JSON đúng cấu trúc vẫn phải qua kiểm tra tiền/ngày/ownership ở backend. [Document understanding](https://ai.google.dev/gemini-api/docs/document-processing), [Structured output](https://ai.google.dev/gemini-api/docs/structured-output).

Pipeline: validate/decode → chuẩn hóa trang và tạo preview → route extract → validate schema + field evidence → business validation → review draft. PDF có text đọc theo trang, scan mới render OCR. Giữ tọa độ chuẩn hóa và phép biến đổi sang preview để crop/rotate không làm sai highlight. Crop xử lý tạo asset dẫn xuất, không thay original.

Kết quả parser giữ giá trị, nguồn trang/text region, warnings, model/prompt/schema version. Field không rõ là null. Evidence thiếu không chặn review nhưng không được bịa vị trí. Model không được gọi ledger tool; tài liệu đầu vào chỉ là dữ liệu.

Benchmark trước chọn mặc định: 100–200 hóa đơn đại diện Nhật/Việt/Anh, ảnh nghiêng/mờ, nhiều thuế, giảm giá, PDF scan; ưu tiên phân bố hóa đơn thực tế của app. Tập tuning và evaluation tách biệt. Đo exact match tổng/currency/ngày, lỗi thiếu cảnh báo, thời gian sửa của người dùng, p50/p95 latency, chi phí/receipt và peak memory. Không chốt model thắng khi chưa có dữ liệu. Managed provider chỉ bật sau cấu hình và review điều kiện dữ liệu; tác vụ này chưa gửi hóa đơn ra ngoài.

## 5. Hệ thống và upload

```mermaid
flowchart LR
  UI[Next.js: capture, inbox, review] --> BFF[BFF có session]
  UI -->|presigned upload| OBJ[Private object storage]
  BFF --> API[Spring receipt API]
  API --> DB[(PostgreSQL)]
  DB --> PUB[Outbox publisher]
  PUB --> MQ[RabbitMQ jobs và fanout events]
  MQ --> WORKER[Worker điều phối]
  WORKER --> DOC[Python document understanding]
  DOC --> MODELS[OCR hoặc VLM adapters]
  WORKER --> OBJ
  DOC --> OBJ
  WORKER --> DB
  MQ --> SSE[SSE trên API instances]
  SSE --> BFF
  BFF -->|event stream| UI
  API --> LEDGER[Canonical ledger]
  LEDGER --> DB
```

Presigned upload tránh đưa binary lớn qua BFF; S3 hỗ trợ upload có URL ký hạn chế thời gian. [S3 presigned URLs](https://docs.aws.amazon.com/AmazonS3/latest/userguide/using-presigned-url.html). Backend cấp object key riêng theo owner, upload intent và checksum; complete kiểm tra object thực, kích thước/type/hash rồi mới queue.

Presigned URL có thể được dùng lại đến khi hết hạn: dùng upload staging key, sau verify copy/promote tới immutable processing key mà URL upload không ghi được. Retry complete trả cùng kết quả, staging bị ghi lại không thay đầu vào job đã nhận. Garbage collection dọn intent hết hạn và object mồ côi; không hứa atomic transaction giữa S3 và DB. Dùng checksum do server xác minh, không coi multipart ETag là SHA-256.

PostgreSQL, RabbitMQ, private S3-compatible storage, Spring và Python vẫn phù hợp; giữ vì trách nhiệm rõ ràng. Bổ sung TanStack Query cho cache realtime; React Hook Form + Zod là ứng viên form/validation cần kiểm chứng tương thích dependency khi implementation. Redis hiện có ở frontend cho auth không được dùng làm nguồn truth của draft. Chưa thêm Kafka, Temporal, vector DB hay dịch vụ WebSocket riêng: không có yêu cầu hiện tại cần chúng; đánh giá Temporal khi workflow trở thành nhiều nhánh dài/ngày hoặc quá nhiều timer và compensation.

## 6. Schema mới theo trách nhiệm

Không ánh xạ một-một schema cũ. Tách receipt, file/trang, lần xử lý, kết quả máy, bản review và posting.

| Bảng mới | Trách nhiệm / invariant |
|---|---|
| receipts | owner_id, state, version, active_run_id, current_draft_id, summary; một receipt nghiệp vụ có nhiều asset |
| receipt_upload_intents | receipt_id, staging_key, expected metadata, expiry, completion status; complete idempotent |
| receipt_assets | receipt_id, ordinal, immutable object_key, hash, mime, size; UNIQUE(receipt_id, ordinal) |
| receipt_pages | asset_id, page_number, preview_key, dimensions, transform; UNIQUE(asset_id, page_number) |
| receipt_runs | receipt_id, attempt, state, stage, lease_token, expiry, heartbeat, error, provider metadata; tối đa một active run/receipt |
| receipt_extractions | run_id UNIQUE, schema_version, immutable structured result, raw refs, validation; kết quả máy không bị edit |
| receipt_evidence | extraction_id, field_path, page_id, normalized box/text/score; không có evidence thì không tạo hàng giả |
| receipt_drafts | receipt_id UNIQUE, extraction_id, version, merchant, date, currency, total, account/category, note; dữ liệu đang review |
| receipt_draft_items | draft_id, ordinal, label, quantity, unit_price, amount; chỉnh sửa từng dòng và kiểm tra tổng |
| receipt_draft_revisions | draft_id, version, actor, patch, reason, created_at; UNIQUE(draft_id, version) |
| receipt_postings | receipt_id PRIMARY KEY, transaction_id UNIQUE, confirmed_version, confirmed_snapshot; một posting/receipt |
| receipt_commands | owner_id + idempotency_key UNIQUE, request_hash, stored_response; upload/confirm/retry replay rõ ràng |
| receipt_events | owner_id + sequence UNIQUE, receipt/version/type/payload, publish status; durable replay và outbox |
| receipt_event_cursors | owner_id PRIMARY KEY, last_sequence; serialize event allocation trong transaction ngắn |

Foreign keys phải bảo đảm draft/extraction/run/page thuộc cùng receipt qua composite keys thích hợp; không chỉ dựa trên UUID hợp lệ. Account/category phải được kiểm tra owner và loại nghiệp vụ trong command. Tiền dùng NUMERIC và BigDecimal, contract decimal string; validate số lẻ theo currency. Chưa bổ sung FX tự động.

Không lưu binary trong DB. Dữ liệu raw và original có retention cấu hình; không tự xóa hóa đơn đã gắn posting khi cleanup jobs. Domain audit và stream replay có retention riêng, không xóa audit chỉ vì event đã qua 7 ngày.

Lifecycle: UPLOADING → PROCESSING → REVIEW_READY → POSTED; UPLOADING/PROCESSING có thể FAILED hoặc CANCELLED, FAILED có thể retry khi đủ điều kiện, REVIEW_READY có thể CANCELLED, POSTED kết thúc. Draft lưu được khi thiếu dữ liệu, confirm thì không. Reprocess tạo extraction mới và cho chọn áp kết quả; không overwrite draft đang sửa. Bản đầu chưa cần UI reprocess draft đã review.

## 7. Worker và transaction ghi chi tiêu

Claim run bằng transaction ngắn, commit lease; gọi OCR/VLM/storage ngoài DB transaction; heartbeat/checkpoint bằng transaction độc lập. Chỉ lease holder và active_run_id hiện hành được hoàn tất. Timeout/cancel fence kết quả muộn. Worker có thể tính toán trùng do delivery nhưng chỉ kết quả hợp lệ được commit. Cancel cập nhật state bền vững và worker ngừng ở checkpoint; không hứa hủy được inference provider đang chạy.

Finalize ghi extraction/evidence/draft, state REVIEW_READY và event trong cùng transaction. Retry lỗi transient có budget/backoff; dùng checkpoint artifact khi phiên bản/hash phù hợp, không OCR lại chỉ vì parser lỗi. Thông số ban đầu: heartbeat 15s, lease 90s, deadline stage 120s, toàn run 5 phút, tối đa 3 attempts tự động; phải đo và điều chỉnh theo cấu hình model.

Confirm nhận full form snapshot + expected version + idempotency key, không phụ thuộc autosave cuối có đến server chưa. Trong một transaction:

1. Kiểm tra replay cùng key/hash trước version. Khóa receipt rồi draft theo thứ tự thống nhất.
2. Validate REVIEW_READY, version, amount > 0, ngày/currency bắt buộc, owner tài khoản/danh mục, currency tài khoản khớp; loại giao dịch EXPENSE rõ ràng.
3. Ghi draft/revision cuối, tạo giao dịch qua canonical ledger, insert posting unique.
4. Đánh dấu POSTED, lưu response command và receipt event; commit chung. Không gọi provider/storage trong transaction.

Nếu constraint race: rollback rồi đọc lại ở transaction mới. Hai key khác nhau cùng receipt không tạo hai posting. Response mất sau commit: gửi lại cùng key/payload; UI giữ pending command đến khi xác định kết quả. Không optimistic success cho ghi tiền. Ledger report cập nhật theo contract hiện có; không đổi consistency của toàn app trong thiết kế OCR.

## 8. API mới và reset development

API thống nhất `/receipts`: create/upload intents, complete uploads, list/detail, PATCH draft, POST confirm/retry/cancel và stream `/receipt-events`. Response dùng version, availableActions, error codes/fieldErrors. PATCH absent = giữ, null = xóa nullable; confirm full snapshot bắt buộc trường nghiệp vụ. Không duy trì đường confirm cũ bỏ qua validation.

Khi implementation: tạo baseline schema mới trên DB dev rỗng, seed dữ liệu mẫu có ảnh synthetic và scenario lỗi; dừng worker cũ, loại queue/job cũ và thay API/UI cùng release development. Xóa migration cũ chỉ sau khi xác minh baseline chứa đầy đủ schema các context và dependency; không chỉ tạo OCR rồi bỏ mất users/accounts/ledger. Không cần migration dữ liệu OCR legacy hoặc song song v2/v3.

## 9. Thứ tự triển khai và tiêu chí kiểm chứng

1. Prototype responsive capture/inbox/review dùng fixture, walkthrough bình thường + lỗi + mất mạng; chốt layout và cách autosave trước schema implementation.
2. Benchmark OCR/VLM để chọn route mặc định và fallback; pin phiên bản model/container sau kết quả.
3. Baseline DB mới + API command + posting invariants + outbox/worker lease.
4. Upload trực tiếp, document pipeline/evidence, SSE qua BFF/ingress và cache integration.
5. Autosave/review liên tiếp, accessibility và test end-to-end; cập nhật các tài liệu OCR cũ để không còn hai hướng thiết kế active.

Acceptance bắt buộc: stream khỏe không có polling định kỳ; event sau commit đến UI mục tiêu p95 dưới 1 giây trong môi trường test; tap feedback mục tiêu dưới 100ms; autosave response cũ/reconnect không làm mất edit; đóng/mở lại receipt khôi phục bản đã lưu; confirm double click/two tabs/mất response chỉ có một posting. Đây là mục tiêu cần đo, chưa phải số liệu đã đạt.

Test qua PostgreSQL thực cho concurrency/rollback; qua proxy thực cho buffering/auth/reconnect; event ordering/gap/duplicate/retention; upload URL reuse và complete crash; cancel/lease hết hạn; PDF scan/hỗn hợp, currency/ngày sai; 375/768/1440px và keyboard. Benchmark user correction time so với UI hiện tại, không chỉ đo tốc độ API.

Chưa chạy model benchmark hoặc app tests trong bước thiết kế. Mới đọc repository, tra nguồn chính thức và viết lại đề xuất. Không phát sinh dịch vụ trả phí, không upload hóa đơn thật và không reset DB trong bước này.
