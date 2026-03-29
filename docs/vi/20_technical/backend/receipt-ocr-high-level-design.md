# High-level Design Cho Receipt OCR Mới

## Mục đích
- Chốt kiến trúc tổng thể cho phiên bản mới của chức năng receipt OCR.
- Biến proposal hiện tại thành một technical design cấp cao đủ rõ để product và engineering cùng review.
- Làm rõ ranh giới giữa những gì đã được quyết định ở cấp kiến trúc và những gì sẽ defer sang detailed design.

## Phạm vi
- Bao phủ kiến trúc tổng thể, domain model cấp cao, runtime flow, state model, API surface ở mức high-level, UX responsibilities, và mô hình observability/retry/failure ở mức hệ thống.
- Không chốt schema DB chi tiết, request/response JSON chi tiết, timeout/retention exact values, hay state transition table đầy đủ.

## Bối cảnh và các quyết định đã kế thừa

### Tài liệu đầu vào
- Đầu vào của tài liệu này là proposal tại:
  - [receipt-ocr-redesign-proposal.md](../../10_business/use-cases/receipt-ocr-redesign-proposal.md)

### Các quyết định đã được kế thừa
- `1 receipt = 1 file = 1 OCR session`
- `receipt` là aggregate root của toàn bộ lifecycle OCR.
- `draft` là artifact review trước confirm.
- transaction chỉ được tạo sau bước confirm.
- flow receipt OCR legacy đã bị loại bỏ; tài liệu này mô tả implementation active duy nhất.
- binary file lưu ở object storage.
- metadata, lifecycle state, và audit pointers lưu trong DB.
- `receiptStatus` là lifecycle persisted của session, bao gồm cả pre-upload state để tránh orphan session không có trạng thái hợp lệ.
- `processingStage` là lifecycle kỹ thuật của pipeline.
- Refresh trạng thái mặc định dùng **polling-first** ở cấp HLD.

### Vấn đề mà HLD này giải quyết
- Luồng hiện tại tách rời `create -> upload -> process`, làm UX có cảm giác người dùng phải tự điều khiển pipeline.
- Session OCR chưa được mô hình hóa thành một đơn vị lifecycle đủ rõ để người dùng có thể quay lại sau.
- Trạng thái hiện tại thiên về kỹ thuật, chưa đủ tách bạch giữa:
  - trạng thái user-facing cho UX
  - trạng thái kỹ thuật cho tracking và operations

## Kiến trúc tổng thể

### Thành phần chính
- **Frontend**
  - chịu trách nhiệm chọn file, preview, local validation, upload progress, list screen, detail screen, draft review/edit, và confirm action
- **Backend API**
  - tạo upload session, nhận file binary, cung cấp list/detail/draft APIs, xác thực người dùng, và điều phối confirm
- **Preview Delivery Layer**
  - cung cấp renderable preview cho file đã upload qua signed URL ngắn hạn hoặc proxy endpoint có kiểm soát quyền truy cập
- **Object Storage**
  - lưu file gốc của hóa đơn
- **OCR Worker**
  - chạy bất đồng bộ các bước normalize, OCR extraction, AI parsing, draft upsert, và state update
- **OCR Service**
  - engine chuyên dụng để đọc text từ ảnh hoặc scan
- **AI Parser**
  - chuyển raw text thành cấu trúc nghiệp vụ như merchant/date/amount/items/warnings
- **Database**
  - lưu session, trạng thái, artifact metadata, draft, confirm requests, và links sang transaction

### Topology

```mermaid
flowchart LR
  U[User]
  FE[Frontend]
  API[Backend API]
  DB[(PostgreSQL)]
  PREV[Preview Delivery]
  OBJ[Object Storage]
  W[OCR Worker]
  OCR[OCR Service]
  AI[AI Parser]
  TX[Transaction Domain]

  U --> FE
  FE --> API
  API --> DB
  API --> PREV
  PREV --> OBJ
  API --> OBJ
  API --> W
  W --> OBJ
  W --> OCR
  W --> AI
  W --> DB
  API --> TX
  TX --> DB
```

### Kiến trúc trách nhiệm
- Frontend không hiểu pipeline nội bộ ngoài:
  - upload progress ở client
  - `receiptStatus`
  - `processingStage` nếu cần hiển thị ở màn detail
- Backend API không trực tiếp chạy OCR/AI parsing trong request sync.
- Worker là nơi chịu trách nhiệm orchestration chính của pipeline async.
- Backend API khởi tạo pre-upload session state và queued state.
- Spring `@Scheduled` maintenance job chịu trách nhiệm timeout-driven failure transition nếu worker không hoàn tất trong thời gian cho phép.
- OCR service chỉ chịu trách nhiệm extraction/perception.
- AI parser chỉ chịu trách nhiệm semantic parsing/structuring.
- Confirm transaction không đi qua OCR worker; nó là nghiệp vụ sync sau khi draft đã sẵn sàng.

## Domain model cấp cao

### Aggregate root: `ReceiptSession`
`ReceiptSession` đại diện cho một phiên OCR đầy đủ của một hóa đơn.

Nó chịu trách nhiệm giữ:
- identity của session
- owner/user scope
- status nghiệp vụ hiện tại
- processing stage gần nhất
- uploadedAt / registrationAt / completedAt / confirmedAt ở mức session
- tham chiếu tới file gốc
- tham chiếu tới draft hiện tại
- tham chiếu tới transaction đã confirm nếu có
- thông tin lỗi/retryability ở mức session
- upload expiry / cleanup eligibility cho các session chưa upload xong

### Artifact: `StoredReceiptFileRef`
Đây là tham chiếu tới file gốc đã upload.

Nó giữ ở mức HLD:
- object key
- file name
- content type
- file size
- preview pointer hoặc preview access contract
- checksum/hash nếu detailed design thấy cần

Nó không phải aggregate root riêng; nó là artifact thuộc session.

### Artifact: `ReceiptDraft`
Đây là kết quả parse mà người dùng có thể review và chỉnh sửa.

Nó giữ:
- merchant
- purchasedAt
- currency
- subtotal/tax/total
- items
- warnings
- confidence
- editable fields

### Artifact: `ConfirmRequest`
Đây là record phục vụ exactly-once cho confirm.

Nó giữ:
- idempotency key
- session/draft association
- trạng thái confirm request
- response payload đã xác nhận nếu có

Ở cấp HLD, `ConfirmRequest` chỉ có ý nghĩa đúng nếu consistency boundary được chốt rõ:
- client phải gửi `Idempotency-Key`
- việc ghi `ConfirmRequest`, tạo transaction, và gắn `ConfirmedTransactionLink` phải commit trong cùng một transactional boundary của monolith
- nếu tương lai transaction domain tách khỏi DB boundary hiện tại, mô hình này phải chuyển sang outbox/saga; đó không phải assumption của HLD hiện tại

### Artifact: `ConfirmedTransactionLink`
Đây là liên kết từ OCR session sang transaction cuối cùng sau khi confirm.

Nó giúp hệ thống trả lời:
- session này đã tạo transaction nào
- user có thể mở transaction đó từ detail screen hay không

### External dependencies
- OCR engine / OCR service
- AI parser
- object storage
- transaction domain

## Runtime flow và orchestration

### Flow tổng thể
1. register upload session
2. upload binary
3. dispatch async worker
4. move to queued state
5. normalize
6. OCR extraction
7. AI parsing
8. draft upsert
9. review/edit
10. confirm transaction

### Sequence flow

```mermaid
sequenceDiagram
  actor U as User
  participant FE as Frontend
  participant API as Backend API
  participant DB as PostgreSQL
  participant OBJ as Object Storage
  participant W as OCR Worker
  participant OCR as OCR Service
  participant AI as AI Parser
  participant TX as Transaction Domain

  U->>FE: Chọn 1 file hóa đơn
  FE->>FE: Preview + local validation
  FE->>API: POST /receipts/uploads/register
  API->>DB: Tạo ReceiptSession (receiptStatus=AWAITING_UPLOAD)
  API-->>FE: receiptId + upload instruction

  FE->>API: POST /receipts/{receiptId}/binary
  API->>OBJ: Lưu file gốc
  API->>DB: receiptStatus=PROCESSING
  API->>DB: processingStage=FILE_ACCEPTED
  API->>DB: processingStage=QUEUED
  API->>W: Dispatch async job
  API-->>FE: Upload success

  W->>DB: processingStage=NORMALIZING
  W->>OBJ: Đọc file gốc
  W->>W: Normalize file
  W->>DB: processingStage=OCR_RUNNING
  W->>OCR: OCR extraction
  OCR-->>W: raw text + warnings + confidence
  W->>DB: processingStage=AI_PARSING
  W->>AI: Parse semantics
  AI-->>W: structured fields + warnings
  W->>DB: processingStage=DRAFT_SAVING
  W->>DB: Upsert draft + audit pointers
  W->>DB: receiptStatus=READY_FOR_REVIEW hoặc FAILED
  W->>DB: processingStage=DRAFT_READY hoặc ERROR

  FE->>API: GET /receipts
  API-->>FE: List receipts + receiptStatus

  FE->>API: GET /receipts/{receiptId}
  API-->>FE: Detail + processingStage + draft summary

  FE->>API: GET /receipts/{receiptId}/draft
  API-->>FE: Editable draft

  FE->>API: PATCH /drafts/{draftId}
  API->>DB: Update draft
  API-->>FE: Updated draft

  FE->>API: POST /drafts/{draftId}/confirm
  API->>DB: Lock ConfirmRequest by Idempotency-Key
  API->>TX: Create transaction in same tx boundary
  TX->>DB: Persist transaction
  API->>DB: Persist ConfirmRequest + session link + receiptStatus=CONFIRMED
  API-->>FE: Confirm success
```

### Orchestration rules
- `register` tạo persisted session với `receiptStatus=AWAITING_UPLOAD`.
- `AWAITING_UPLOAD` là trạng thái pre-upload hợp lệ, có retention/cleanup riêng.
- Pipeline OCR là async và luôn bắt đầu sau khi file gốc được lưu thành công.
- Backend API cập nhật `FILE_ACCEPTED` và `QUEUED`.
- Worker cập nhật các stage xử lý chính.
- Spring `@Scheduled` maintenance job có quyền chuyển session/job sang `ERROR`/`FAILED` khi timeout.
- `receiptStatus` chỉ đổi ở các mốc business có ý nghĩa:
  - `AWAITING_UPLOAD`
  - `PROCESSING`
  - `READY_FOR_REVIEW`
  - `CONFIRMED`
  - `FAILED`
- User edit draft không thay đổi `receiptStatus` khỏi `READY_FOR_REVIEW`.
- Confirm thành công là đường duy nhất chuyển session sang `CONFIRMED`.
- Session bị bỏ dở ở `AWAITING_UPLOAD` phải được cleanup hoặc expire theo chính sách retention riêng; detailed design sẽ chốt exact TTL.

## API surface cấp cao

### `POST /receipts/uploads/register`
Responsibility:
- tạo `ReceiptSession`
- kiểm tra file metadata cơ bản
- trả upload instruction cho binary upload tiếp theo

Ownership:
- Backend API sở hữu việc sinh `receiptId` và khởi tạo lifecycle session

High-level I/O:
- Input: file name, content type, size
- Output: receipt id, upload instruction, initial session metadata

Notes:
- `receiptStatus` sau call này là `AWAITING_UPLOAD`
- session chưa xuất hiện như “đang xử lý OCR” cho tới khi binary upload thành công
- list API có thể filter ẩn các session `AWAITING_UPLOAD` đã hết hạn; detailed design sẽ chốt exact visibility rule

### `POST /receipts/{receiptId}/binary`
Responsibility:
- nhận binary file thật
- lưu file gốc vào object storage
- chuyển session sang `PROCESSING`
- chuyển `processingStage` sang `FILE_ACCEPTED` rồi `QUEUED`
- dispatch async worker

Ownership:
- Backend API sở hữu ingestion boundary

High-level I/O:
- Input: file binary
- Output: upload success/failure, session state summary

### `GET /receipts`
Responsibility:
- trả danh sách OCR sessions của user
- làm nguồn dữ liệu cho list screen

Ownership:
- Backend API sở hữu projection dành cho OCR inbox/history

High-level I/O:
- Output per item:
  - receiptId
  - uploadedAt
  - receiptStatus
  - merchant/total preview nếu có
  - thumbnail URL hoặc preview token nếu có

Notes:
- `GET /receipts` phải trả về trạng thái hợp lệ cho cả session chưa upload xong nếu chúng còn trong visibility window.
- session `AWAITING_UPLOAD` hết hạn có thể bị ẩn khỏi default list sau cleanup.

### `GET /receipts/{receiptId}`
Responsibility:
- trả detail của một OCR session
- làm nguồn dữ liệu cho detail screen

Ownership:
- Backend API sở hữu session detail projection

High-level I/O:
- Output:
  - receiptStatus
  - processingStage nếu còn processing
  - warnings/error summary
  - file metadata
  - renderable preview contract
  - draft summary nếu có
  - confirmed transaction link nếu có

### `GET /receipts/{receiptId}/draft`
Responsibility:
- trả draft đầy đủ để review/edit

### `GET /receipts/{receiptId}/preview`
Responsibility:
- trả khả năng render preview cho file đã upload
- cho phép user quay lại sau vẫn xem lại hóa đơn gốc

High-level contract:
- hoặc trả signed URL ngắn hạn tới object storage
- hoặc proxy stream/thumbnail qua backend
- detailed design sẽ chốt endpoint cụ thể, TTL, và access control exact rules

### `PATCH /drafts/{draftId}`
Responsibility:
- cho phép người dùng chỉnh sửa draft trước confirm

### `POST /drafts/{draftId}/confirm`
Responsibility:
- tạo transaction đúng một lần
- cập nhật session thành `CONFIRMED`
- trả thông tin transaction đã được tạo

Notes:
- client phải gửi `Idempotency-Key`
- confirm request record, transaction write, và session link phải hoàn tất trong cùng transactional boundary của monolith hiện tại

## State model

### Business status
`receiptStatus` là trạng thái dành cho UX và lifecycle nghiệp vụ.

- `AWAITING_UPLOAD`
  - session đã được đăng ký nhưng backend chưa nhận binary thành công
- `PROCESSING`
  - session đã nhận file và hệ thống đang tự xử lý
- `READY_FOR_REVIEW`
  - đã có draft đủ để người dùng kiểm tra và chỉnh sửa
- `CONFIRMED`
  - draft đã được chuyển thành transaction
- `FAILED`
  - session không thể tiến tiếp nếu không có retry hoặc xử lý lại

### Processing stage
`processingStage` là trạng thái dành cho tracking, observability, retry policy, và detail/debug.

- `FILE_ACCEPTED`
- `QUEUED`
- `NORMALIZING`
- `OCR_RUNNING`
- `OCR_DONE`
- `AI_PARSING`
- `AI_DONE`
- `DRAFT_SAVING`
- `DRAFT_READY`
- `ERROR`

### Quan hệ giữa hai lớp trạng thái
- `receiptStatus` trả lời câu hỏi “session này hiện đang ở bước business nào?”
- `processingStage` trả lời câu hỏi “pipeline kỹ thuật đang chạy tới đâu?”
- `receiptStatus=PROCESSING` có thể đi kèm nhiều `processingStage` khác nhau
- `receiptStatus=AWAITING_UPLOAD` không đi kèm `processingStage`
- `receiptStatus=READY_FOR_REVIEW` tương ứng với `processingStage=DRAFT_READY`
- `receiptStatus=FAILED` tương ứng với `processingStage=ERROR`

### Upload progress không thuộc business status
- Upload progress là state tạm thời của client/browser
- Nó không phải persisted business status của session
- HLD chốt rõ:
  - upload progress hiển thị ở client
  - nhưng session persisted vẫn có `AWAITING_UPLOAD` để tránh orphan records không có trạng thái hợp lệ

## UX interaction model

### Màn list
Màn list là “inbox/history” cho các OCR sessions.

Mỗi item hiển thị:
- preview thumbnail hoặc icon
- uploadedAt
- merchant preview nếu đã có
- total preview nếu đã có
- `receiptStatus`
- CTA phù hợp

List screen chỉ dùng `receiptStatus`, không lộ `processingStage`.

CTA mapping:
- `AWAITING_UPLOAD` -> `Tiếp tục tải lên` hoặc `Hủy`
- `PROCESSING` -> `Xem chi tiết`
- `READY_FOR_REVIEW` -> `Kiểm tra draft`
- `CONFIRMED` -> `Xem giao dịch`
- `FAILED` -> `Thử lại`

### Màn detail
Màn detail hiển thị:
- preview file gốc
- receipt status
- processing stage nếu còn processing
- warnings/error summary
- draft summary hoặc draft đầy đủ
- actions:
- review/edit
- tiếp tục upload nếu session còn ở `AWAITING_UPLOAD`
- retry nếu fail
- confirm nếu ready

### UX principle
- list screen = business lifecycle
- detail screen = technical progress vừa đủ để tăng trust
- user không phải điều khiển pipeline
- user có thể rời đi và quay lại sau mà vẫn nhìn thấy session lifecycle rõ ràng

## Observability, retry, và failure model

### Observability model
HLD chốt rằng hệ thống phải có khả năng theo dõi:
- `receiptStatus`
- `processingStage`
- stage timestamps
- last updated time
- error category
- retryability
- upload registration timeout / queued timeout / processing timeout

### Error model cấp cao
Tách hai lớp lỗi:
- **user-facing failure**
  - ví dụ file không hợp lệ, OCR thất bại, draft không thể tạo
  - dùng để render trạng thái `FAILED` và CTA retry
- **operator-facing failure signal**
  - lỗi stage nào, error code nào, elapsed time, worker failure, OCR timeout, parser failure
  - dùng cho logs/metrics/debug

Ngoài ra cần tách riêng:
- **pre-upload expiry**
  - session đăng ký nhưng không bao giờ upload xong
- **queued stall / worker starvation**
  - session đã vào `QUEUED` nhưng không được worker nhận trong thời gian kỳ vọng

### Retry model cấp cao
- Retry ở mức business được xem như retry lại session hoặc rerun pipeline cho session.
- HLD chưa chốt retry từ stage nào, nhưng chốt rằng:
  - system phải biết stage fail
  - retry policy có thể dựa trên stage boundary
  - detailed design sẽ quyết định retry từ đầu hay retry từ checkpoint

### Spring `@Scheduled` maintenance ownership
- HLD chốt rằng timeout-driven failure transition không thuộc riêng worker.
- Một Spring `@Scheduled` maintenance component chịu trách nhiệm phát hiện:
  - session stuck ở `AWAITING_UPLOAD`
  - session stuck ở `QUEUED`
  - session stuck ở processing stages quá lâu
- Component này có quyền cập nhật `processingStage=ERROR` và `receiptStatus=FAILED` theo chính sách timeout.

### Polling-first
- HLD chốt polling-first cho status refresh:
  - đơn giản hơn
  - phù hợp monolith hiện tại
  - không kéo HLD sang kiến trúc push phức tạp quá sớm
- Realtime push là future option hoặc defer sang detailed design nếu thực sự cần.

## Những gì defer sang detailed design
- Schema bảng/field chính xác
- JSON request/response contract chi tiết
- Pagination/filter/search specifics cho list screen
- Timeout values chính xác
- Retention/cleanup values chính xác
- State transition table đầy đủ
- Error code catalog chi tiết
- Retry policy chi tiết theo stage
- Test matrix và acceptance criteria chi tiết

## Migration và compatibility

### Quan điểm rollout
- Đây là redesign breaking ở mức API/state model, nên HLD chốt rollout theo hướng coexistence thay vì cutover ngay.
- Flow hiện tại `create -> upload -> process` vẫn tồn tại như v1 cho tới khi frontend mới được rollout hoàn chỉnh.
- Flow mới `register -> binary upload -> auto-dispatch` là v2 target architecture.

### Compatibility rule ở mức HLD
- v1 và v2 có thể cùng tồn tại trong một giai đoạn chuyển tiếp.
- List/detail projection cho OCR inbox/history phải có khả năng biểu diễn cả session v1 và v2 trong cùng UX nếu rollout diễn ra từng bước.
- Mapping chi tiết giữa status/job model cũ và model mới sẽ được chốt ở detailed design.
- Quyết định cutover, backfill, và deprecation timeline không nằm trong HLD này.

## Tài liệu liên quan
- [receipt-ocr-redesign-proposal.md](../../10_business/use-cases/receipt-ocr-redesign-proposal.md)
- [receipt-ocr-api-and-processing.md](../api/receipt-ocr-api-and-processing.md)
- [receipt-and-imports-technical-debt.md](receipt-and-imports-technical-debt.md)
