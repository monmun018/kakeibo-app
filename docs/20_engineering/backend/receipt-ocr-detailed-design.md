# Detailed Design Cho Receipt OCR V2

> [!NOTE]
> **Tài liệu này đã được thay thế (superseded)** bởi:
> - Thiết kế toàn diện: [receipt-ocr-end-to-end-redesign.md](receipt-ocr-end-to-end-redesign.md)
> - Kế hoạch triển khai chi tiết: [2026-09-07-receipt-ocr-ux-redesign.md](../../90_archive/superpowers/plans/2026-09-07-receipt-ocr-ux-redesign.md)

## Mục đích
- Chốt implementation contract cho Receipt OCR v2 dựa trên proposal và High-level Design hiện tại.
- Làm tài liệu chuẩn để backend, frontend, và worker implementation có thể triển khai mà không phải tự quyết định thêm về API, state machine, persistence contract, hay failure handling.

## Tài liệu đầu vào
- [receipt-ocr-redesign-proposal.md](../../10_product/roadmap/receipt-ocr-redesign-proposal.md)
- [receipt-ocr-high-level-design.md](receipt-ocr-high-level-design.md)

## Quyết định đã khóa
- `1 receipt = 1 file = 1 OCR session`
- `receipt` là aggregate root của toàn bộ lifecycle OCR
- binary file lưu ở object storage; DB chỉ lưu metadata, state, draft, confirm records, và audit pointers
- async pipeline dùng **RabbitMQ-first**
- dispatch boundary giữa DB và RabbitMQ **bắt buộc** dùng transactional outbox
- frontend refresh trạng thái theo **polling-first**
- preview mặc định dùng **signed URL ngắn hạn**
- `Idempotency-Key` là bắt buộc cho `POST /drafts/{draftId}/confirm`
- retry dùng cùng `receipt session` qua `POST /receipts/{receiptId}/retry`, không tạo session mới
- v2 là flow receipt OCR active duy nhất; schema và code v1 đã bị loại bỏ

## Runtime Model và Boundaries

### Thành phần runtime
- **Frontend**
  - chọn file, preview tại client, local validation, upload progress, list/detail polling, draft review/edit, confirm action
- **Backend API**
  - tạo session, nhận binary, publish OCR job, trả projections cho list/detail/draft/preview, xử lý confirm
- **RabbitMQ**
  - durable queue cho OCR job dispatch
- **OCR Worker**
  - consume message, normalize file, gọi OCR service, gọi AI parser, lưu draft, cập nhật states
- **Spring `@Scheduled` Maintenance Job**
  - expire pre-upload sessions, fail queued/running sessions bị timeout, cleanup raw payloads theo retention
- **Object Storage**
  - lưu file gốc và thumbnail/normalized artifact nếu detailed implementation cần

### Quyền cập nhật trạng thái
- **Backend API** được phép cập nhật:
  - `receiptStatus=AWAITING_UPLOAD` tại `register`
  - `receiptStatus=PROCESSING`
  - `processingStage=FILE_ACCEPTED`
  - `processingStage=QUEUED`
  - confirm state trong transactional boundary của confirm
- **OCR Worker** được phép cập nhật:
  - `processingStage=NORMALIZING|OCR_RUNNING|OCR_DONE|AI_PARSING|AI_DONE|DRAFT_SAVING|DRAFT_READY|ERROR`
  - `receiptStatus=READY_FOR_REVIEW|FAILED`
- **Spring `@Scheduled` Maintenance Job** được phép cập nhật:
  - timeout/expiry transitions
  - `processingStage=ERROR`
  - `receiptStatus=FAILED`
- **Frontend** không được suy diễn hay tự cập nhật business state

## Data Model và Persistence Contract

### 1. `receipt_sessions`
Aggregate root của OCR session.

| Field | Type | Null | Default | Ghi chú |
| --- | --- | --- | --- | --- |
| `id` | UUID | No |  | PK |
| `user_id` | UUID | No |  | FK |
| `receipt_status` | varchar | No |  | Trạng thái nghiệp vụ hiện tại |
| `processing_stage` | varchar | Yes |  | Canonical current stage cho API/UI/watchdog |
| `original_file_name` | varchar | No |  | Tên file gốc |
| `original_content_type` | varchar | No |  | MIME type của file gốc |
| `original_size_bytes` | bigint | No |  | Kích thước file gốc |
| `object_key` | varchar | Yes |  | Chỉ có giá trị sau khi upload thành công |
| `preview_object_key` | varchar | Yes |  | Pointer tới preview artifact nếu có |
| `merchant_preview` | varchar | Yes |  | Preview summary cho list/detail |
| `total_preview` | numeric | Yes |  | Preview summary cho list/detail |
| `currency_preview` | varchar | Yes |  | Preview summary cho list/detail |
| `error_code` | varchar | Yes |  | Mã lỗi cuối cùng ở mức session |
| `error_message` | text | Yes |  | Chi tiết lỗi cuối cùng ở mức session |
| `retryable` | boolean | No | `false` | Có thể retry hay không |
| `registration_at` | timestamptz | No |  | Thời điểm register session |
| `uploaded_at` | timestamptz | Yes |  | Thời điểm upload thành công |
| `processing_started_at` | timestamptz | Yes |  | Thời điểm pipeline bắt đầu xử lý |
| `completed_at` | timestamptz | Yes |  | Thời điểm pipeline kết thúc |
| `confirmed_at` | timestamptz | Yes |  | Thời điểm người dùng confirm |
| `confirmed_transaction_id` | UUID | Yes |  | Transaction link canonical ở aggregate root |
| `awaiting_upload_expires_at` | timestamptz | Yes |  | Deadline cho pre-upload session |
| `last_stage_updated_at` | timestamptz | Yes |  | Timestamp cập nhật stage gần nhất |
| `created_at` | timestamptz | No |  | Audit timestamp |
| `updated_at` | timestamptz | No |  | Audit timestamp |

| Index/Constraint | Định nghĩa | Mục đích |
| --- | --- | --- |
| PK | `id` | Khóa chính |
| Index | `(user_id, created_at desc)` | Tối ưu list screen |
| Index | `(user_id, receipt_status, updated_at desc)` | Tối ưu inbox filtering |
| Index | `(confirmed_transaction_id)` | Tối ưu lookup từ receipt sang transaction |
| Index | `(receipt_status, awaiting_upload_expires_at)` | Tối ưu cleanup/timeout scan |
| Check | `receipt_status` thuộc enum đã chốt | Bảo toàn lifecycle contract |
| Check | `processing_stage` nullable, nhưng nếu có phải thuộc enum đã chốt | Bảo toàn pipeline contract |

### 2. `receipt_processing_jobs`
Lưu lifecycle từng OCR job đã được enqueue để tracking, retry, và timeout monitoring bởi Spring scheduled jobs.

| Field | Type | Null | Default | Ghi chú |
| --- | --- | --- | --- | --- |
| `id` | UUID | No |  | PK |
| `receipt_id` | UUID | No |  | FK; unique cho active job |
| `job_status` | varchar | No |  | Trạng thái job |
| `stage` | varchar | No |  | Mirror stage cho active job; dùng cho diagnostics/history |
| `attempt_no` | integer | No |  | Số lần chạy pipeline của cùng receipt session |
| `stage_attempt` | integer | No | `1` | Số lần thử ở stage hiện tại |
| `queue_message_id` | varchar | Yes |  | Message id từ queue nếu có |
| `error_code` | varchar | Yes |  | Mã lỗi cuối cùng ở mức job |
| `error_message` | text | Yes |  | Chi tiết lỗi cuối cùng ở mức job |
| `retryable` | boolean | No | `false` | Có thể retry hay không |
| `queued_at` | timestamptz | No |  | Thời điểm enqueue |
| `started_at` | timestamptz | Yes |  | Thời điểm bắt đầu xử lý |
| `finished_at` | timestamptz | Yes |  | Thời điểm kết thúc job |
| `last_heartbeat_at` | timestamptz | Yes |  | Heartbeat gần nhất cho timeout monitoring của Spring scheduled jobs |
| `created_at` | timestamptz | No |  | Audit timestamp |
| `updated_at` | timestamptz | No |  | Audit timestamp |

| Index/Constraint | Định nghĩa | Mục đích |
| --- | --- | --- |
| PK | `id` | Khóa chính |
| Index | `(receipt_id, created_at desc)` | Tối ưu truy vết lịch sử job theo receipt |
| Unique | `(receipt_id, attempt_no)` | Bảo toàn audit cho từng lần retry |
| Partial unique index | `receipt_id` khi `job_status in ('QUEUED','RUNNING')` | Chỉ cho phép 1 active job |
| Index | `(job_status, updated_at)` | Tối ưu timeout scan cho Spring scheduled jobs |

### 3. `receipt_drafts`
Artifact review trước confirm.

| Field | Type | Null | Default | Ghi chú |
| --- | --- | --- | --- | --- |
| `id` | UUID | No |  | PK |
| `receipt_id` | UUID | No |  | FK; mỗi receipt có tối đa 1 draft active |
| `merchant_name` | varchar | Yes |  | Tên merchant đã parse/chỉnh sửa |
| `purchased_at` | date | Yes |  | Ngày mua hàng |
| `currency` | varchar | Yes |  | Mã tiền tệ |
| `subtotal` | numeric | Yes |  | Tạm tính |
| `tax` | numeric | Yes |  | Thuế |
| `total` | numeric | Yes |  | Tổng tiền |
| `category_id` | UUID | Yes |  | Category gợi ý hoặc do user chọn |
| `warnings_json` | jsonb | No | `[]` | Danh sách cảnh báo parse/review |
| `items_json` | jsonb | No | `[]` | Danh sách item đã parse |
| `confidence_score` | numeric | Yes |  | Điểm confidence tổng hợp |
| `raw_ocr_text_ref` | varchar | Yes |  | Pointer tới raw OCR payload |
| `raw_ai_output_ref` | varchar | Yes |  | Pointer tới raw AI output |
| `draft_status` | varchar | No | `ACTIVE` | Trạng thái draft |
| `version` | bigint | No | `0` | Optimistic lock cho edit/confirm |
| `created_at` | timestamptz | No |  | Audit timestamp |
| `updated_at` | timestamptz | No |  | Audit timestamp |

| Index/Constraint | Định nghĩa | Mục đích |
| --- | --- | --- |
| Unique | `(receipt_id)` | Mỗi receipt có tối đa 1 draft |
| Check | `version >= 0` | Bảo toàn optimistic locking contract |

### 4. `receipt_confirm_requests`
Exactly-once record cho confirm.

| Field | Type | Null | Default | Ghi chú |
| --- | --- | --- | --- | --- |
| `id` | UUID | No |  | PK |
| `draft_id` | UUID | No |  | FK |
| `receipt_id` | UUID | No |  | FK |
| `user_id` | UUID | No |  | FK |
| `idempotency_key` | varchar | No |  | Exactly-once key từ client |
| `request_hash` | varchar | No |  | Hash của payload confirm |
| `status` | varchar | No |  | Trạng thái xử lý confirm; `STARTED` chỉ là trạng thái nội bộ ngắn hạn |
| `transaction_id` | UUID | Yes |  | Transaction được tạo nếu thành công |
| `response_json` | jsonb | Yes |  | Cached response cho retry cùng key |
| `created_at` | timestamptz | No |  | Audit timestamp |
| `updated_at` | timestamptz | No |  | Audit timestamp |

| Index/Constraint | Định nghĩa | Mục đích |
| --- | --- | --- |
| Unique | `(user_id, idempotency_key)` | Bảo đảm exactly-once theo user |
| Index | `(draft_id, created_at desc)` | Tối ưu truy vết confirm history |
| Check | `status in ('STARTED','SUCCEEDED','FAILED')` | Giới hạn trạng thái hợp lệ |

### 5. `outbox_events`
Reuse shared transactional outbox table của platform để publish OCR job sang RabbitMQ.

| Field | Type | Null | Default | Ghi chú |
| --- | --- | --- | --- | --- |
| `event_id` | UUID | No |  | PK; đồng thời là outbox event id |
| `event_type` | varchar | No |  | Ví dụ `ReceiptOcrJobQueued` |
| `event_version` | integer | No |  | Version của event schema |
| `routing_key` | varchar | No |  | `receipt.ocr.process` |
| `aggregate_id` | UUID | No |  | `receipt_id` |
| `user_id` | UUID | No |  | Owner của receipt |
| `payload_json` | text/json | No |  | Chứa `jobId`, `receiptId`, `attemptNo`, `objectKey` |
| `status` | varchar | No |  | `PENDING`, `PUBLISHED`, `FAILED` |
| `retry_count` | integer | No | `0` | Retry count của publisher |
| `published_at` | timestamptz | Yes |  | Thời điểm publish thành công |
| `created_at` | timestamptz | No |  | Audit timestamp |
| `updated_at` | timestamptz | No |  | Audit timestamp |

### 6. Object storage contract
| Contract item | Giá trị / Quy tắc | Ghi chú |
| --- | --- | --- |
| `object_key` persistence rule | Chỉ được ghi vào DB sau khi binary write thành công | Tránh dangling DB pointer |
| Object naming format | `receipts/{userId}/{receiptId}/original/{safeFileName}` | Cho file gốc |
| Preview key format | `receipts/{userId}/{receiptId}/preview/thumb.jpg` | Nếu preview artifact được tạo |
| Raw payload reference | Object storage key hoặc internal opaque blob reference | Tùy implementation lưu raw OCR/AI payload |

### Cross-table consistency rules
- `receipt_sessions.processing_stage` là source of truth duy nhất cho current stage được trả ra API, dùng bởi UI, retry gating, và Spring `@Scheduled` timeout scan.
- `receipt_processing_jobs.stage` là mirror của active job để diagnostics/audit; với active job, field này **phải** được update trong cùng DB transaction với `receipt_sessions.processing_stage`.
- `receipt_sessions.confirmed_transaction_id` là source of truth duy nhất cho transaction link của aggregate; draft không giữ canonical link này.

## API Contract Chi Tiết

### `POST /receipts/uploads/register`
Mục tiêu:
- đăng ký OCR session trước upload
- validate metadata cơ bản
- trả instruction cho bước upload binary

Request:
```json
{
  "fileName": "receipt.jpg",
  "contentType": "image/jpeg",
  "sizeBytes": 2451000
}
```

Response `201`:
```json
{
  "receiptId": "uuid",
  "receiptStatus": "AWAITING_UPLOAD",
  "upload": {
    "method": "POST",
    "url": "/receipts/{receiptId}/binary",
    "contentType": "multipart/form-data"
  },
  "expiresAt": "2026-03-28T15:30:00Z"
}
```

Validation:
- `contentType` phải thuộc `image/jpeg`, `image/png`, `application/pdf`
- `sizeBytes > 0`
- `sizeBytes <= 10 * 1024 * 1024`

Contract notes:
- metadata đăng ký ở bước này là binding contract cho bước upload binary
- backend không được silently overwrite `original_file_name`, `original_content_type`, `original_size_bytes` bằng giá trị khác ở bước upload

Errors:
- `400 INVALID_FILE_TYPE`
- `400 FILE_TOO_LARGE`
- `401 UNAUTHORIZED`

### `POST /receipts/{receiptId}/binary`
Mục tiêu:
- nhận binary
- lưu object gốc
- chuyển session sang `PROCESSING`
- tạo `receipt_processing_jobs`
- publish RabbitMQ message

Request:
- `multipart/form-data`
- field `file`

Response `200`:
```json
{
  "receiptId": "uuid",
  "receiptStatus": "PROCESSING",
  "processingStage": "QUEUED",
  "uploadedAt": "2026-03-28T15:05:00Z"
}
```

State precondition:
- receipt tồn tại
- owner đúng user
- `receiptStatus=AWAITING_UPLOAD`
- current time < `awaiting_upload_expires_at`

Metadata consistency rules:
- file thực upload phải match metadata đã register:
  - tên file phải bằng `original_file_name`
  - content type sniffed từ server phải bằng `original_content_type`
  - kích thước byte thực tế phải bằng `original_size_bytes`
- nếu không match, request bị reject và session giữ nguyên `AWAITING_UPLOAD`
- server không được tự động sửa metadata đã register theo file thực upload

Errors:
- `404 RECEIPT_NOT_FOUND`
- `409 INVALID_RECEIPT_STATE`
- `410 UPLOAD_SESSION_EXPIRED`
- `400 EMPTY_FILE`
- `400 INVALID_FILE_TYPE`
- `400 FILE_TOO_LARGE`
- `409 FILE_METADATA_MISMATCH`
- `500 STORAGE_WRITE_FAILED`
- `503 JOB_DISPATCH_FAILED`

Dispatch rule:
- sau khi object storage write thành công, API phải mở một DB transaction duy nhất để:
  - update `receipt_sessions` sang `PROCESSING + QUEUED`
  - tạo `receipt_processing_jobs` mới với `attempt_no=1`
  - persist `outbox_events` với payload chứa `jobId`
- request thread **không được** publish trực tiếp sang RabbitMQ
- publish sang RabbitMQ chỉ được thực hiện bởi outbox publisher riêng
- nếu outbox publisher thất bại hoặc kết quả publish đang mơ hồ, session vẫn giữ `PROCESSING + QUEUED`; source of truth khi đó là `outbox_events.status`, không được tự ý mark `FAILED`

### `POST /receipts/{receiptId}/retry`
Mục tiêu:
- retry lại pipeline OCR trên cùng receipt session đã fail
- reuse file đã upload, không tạo receipt session mới

Request:
- body rỗng

Response `202`:
```json
{
  "receiptId": "uuid",
  "receiptStatus": "PROCESSING",
  "processingStage": "QUEUED",
  "jobId": "uuid",
  "attemptNo": 2
}
```

Precondition:
- receipt tồn tại
- owner đúng user
- `receiptStatus=FAILED`
- `retryable=true`
- `object_key` tồn tại
- không có active job khác ở `QUEUED` hoặc `RUNNING`

Rules:
- retry **reuse** `object_key`, file metadata đã register, và cùng aggregate `receipt_sessions`
- retry tạo `receipt_processing_jobs` mới với `attempt_no = previous max + 1`
- retry không tạo row `receipt_sessions` mới
- API phải clear `error_code`, `error_message`, `retryable`, `completed_at` của session và chuyển session về `PROCESSING + QUEUED`
- nếu đã có active job do retry trước vừa được accept, API trả active job hiện tại thay vì tạo job mới; repeated call trong trạng thái này được coi là idempotent theo resource state
- nếu trước đó có `receipt_drafts`, worker được phép overwrite cùng draft row ở bước `DRAFT_SAVING`

Errors:
- `404 RECEIPT_NOT_FOUND`
- `409 INVALID_RECEIPT_STATE`
- `409 RETRY_NOT_ALLOWED`

### `GET /receipts`
Mục tiêu:
- nguồn dữ liệu cho list screen

Query params:
- `status` optional
- `cursor` optional
- `limit` optional, default `20`, max `100`

Ordering:
- sort cố định theo `created_at desc, id desc`
- cursor là opaque encoding của cặp `(created_at, id)`
- mọi lần poll và paginate phải dùng cùng sort key này; `updated_at` không được dùng làm primary sort key

Response `200`:
```json
{
  "items": [
    {
      "receiptId": "uuid",
      "uploadedAt": "2026-03-28T15:05:00Z",
      "receiptStatus": "READY_FOR_REVIEW",
      "merchantPreview": "FamilyMart",
      "totalPreview": "125000",
      "currencyPreview": "VND",
      "previewUrl": "https://signed.example/...",
      "previewUrlExpiresAt": "2026-03-28T15:20:00Z"
    }
  ],
  "nextCursor": "opaque"
}
```

Visibility rules:
- `AWAITING_UPLOAD` còn trong expiry window: hiển thị
- `AWAITING_UPLOAD` hết hạn: không trả trong default list
- `FAILED`, `PROCESSING`, `READY_FOR_REVIEW`, `CONFIRMED`: luôn hiển thị nếu user sở hữu

List item contract:
- `previewUrl` và `previewUrlExpiresAt` là nullable
- nếu preview chưa sẵn sàng hoặc thumbnail generation fail, frontend phải render fallback icon và có thể gọi `GET /receipts/{receiptId}/preview` khi cần

### `GET /receipts/{receiptId}`
Mục tiêu:
- detail projection cho 1 session

Response `200`:
```json
{
  "receiptId": "uuid",
  "receiptStatus": "PROCESSING",
  "processingStage": "OCR_RUNNING",
  "uploadedAt": "2026-03-28T15:05:00Z",
  "file": {
    "fileName": "receipt.jpg",
    "contentType": "image/jpeg",
    "sizeBytes": 2451000
  },
  "preview": {
    "url": "https://signed.example/...",
    "expiresAt": "2026-03-28T15:20:00Z"
  },
  "warnings": [],
  "error": null,
  "draftSummary": null,
  "confirmedTransactionId": null
}
```

### `GET /receipts/{receiptId}/draft`
Mục tiêu:
- trả draft đầy đủ để edit/review

Response `200`:
```json
{
  "draftId": "uuid",
  "receiptId": "uuid",
  "merchantName": "FamilyMart",
  "purchasedAt": "2026-03-28",
  "currency": "VND",
  "subtotal": "115000",
  "tax": "10000",
  "total": "125000",
  "categoryId": "uuid-or-null",
  "warnings": [],
  "items": [],
  "confidenceScore": 0.93,
  "version": 3,
  "updatedAt": "2026-03-28T15:10:00Z",
  "editable": true
}
```

Precondition:
- chỉ trả `200` khi draft tồn tại
- nếu session chưa tới `READY_FOR_REVIEW`, trả `409 DRAFT_NOT_READY`

### `GET /receipts/{receiptId}/preview`
Mục tiêu:
- cung cấp signed URL ngắn hạn để render preview

Response `200`:
```json
{
  "url": "https://signed.example/...",
  "expiresAt": "2026-03-28T15:20:00Z",
  "contentType": "image/jpeg"
}
```

Contract:
- signed URL TTL mặc định: `5 phút`
- URL chỉ cấp cho owner của receipt
- frontend phải refresh URL khi hết hạn bằng cách gọi lại endpoint này
- proxy preview endpoint không thuộc v2 default

### `PATCH /drafts/{draftId}`
Mục tiêu:
- cập nhật draft trước confirm

Request:
```json
{
  "expectedVersion": 3,
  "merchantName": "FamilyMart",
  "purchasedAt": "2026-03-28",
  "currency": "VND",
  "subtotal": "115000",
  "tax": "10000",
  "total": "125000",
  "categoryId": "uuid",
  "items": []
}
```

Rules:
- chỉ cho phép khi receipt ở `READY_FOR_REVIEW`
- validate `total > 0`
- không làm thay đổi `receiptStatus`
- `expectedVersion` là bắt buộc; nếu khác version hiện tại của draft thì trả `409 DRAFT_VERSION_CONFLICT`
- response phải trả draft mới nhất cùng `version` và `updatedAt`

### `POST /drafts/{draftId}/confirm`
Mục tiêu:
- tạo transaction đúng một lần

Headers:
- `Idempotency-Key: <required>`

Request:
```json
{
  "accountId": "uuid",
  "categoryId": "uuid",
  "noteTemplate": "{merchant} / receipt OCR",
  "txnDateOverride": "2026-03-28",
  "expectedDraftVersion": 3
}
```

Response `200`:
```json
{
  "transactionId": "uuid",
  "draftId": "uuid",
  "receiptId": "uuid",
  "receiptStatus": "CONFIRMED"
}
```

Rules:
- same `Idempotency-Key` + same payload => replay result cũ
- same `Idempotency-Key` + khác payload => `409 IDEMPOTENCY_KEY_CONFLICT`
- only allowed when receipt ở `READY_FOR_REVIEW`
- client phải giữ nguyên cùng `Idempotency-Key` cho toàn bộ một confirm attempt cho tới khi nhận response cuối cùng
- nếu client retry network request với cùng key trong khi request đầu vẫn đang commit, request sau sẽ bị DB serialize trên unique key/row lock và cuối cùng nhận cùng kết quả replay; v2 không dùng `202 CONFIRM_IN_PROGRESS` cho flow này
- `expectedDraftVersion` là bắt buộc; nếu draft đã đổi sau khi user review thì trả `409 DRAFT_VERSION_CONFLICT`

## State Machine Chi Tiết

### Receipt status
- `AWAITING_UPLOAD`
- `PROCESSING`
- `READY_FOR_REVIEW`
- `CONFIRMED`
- `FAILED`

### Processing stage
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

### Current stage source of truth
- `receipt_sessions.processing_stage` là canonical current stage cho API response, polling UI, và timeout governance
- `receipt_processing_jobs.stage` là stage mirror cho active job và lịch sử retry
- mọi transition của active job phải update cả hai field trong cùng DB transaction; nếu có divergence do bug, reader phải tin `receipt_sessions.processing_stage`

### Transition table

| Current | Trigger | Owner | Next receiptStatus | Next processingStage | Retryable |
|---|---|---|---|---|---|
| none | register success | API | `AWAITING_UPLOAD` | `null` | no |
| `AWAITING_UPLOAD` | binary upload success | API | `PROCESSING` | `FILE_ACCEPTED` | n/a |
| `PROCESSING` | job persisted/published | API | `PROCESSING` | `QUEUED` | n/a |
| `PROCESSING` | worker starts normalize | Worker | `PROCESSING` | `NORMALIZING` | n/a |
| `PROCESSING` | OCR started | Worker | `PROCESSING` | `OCR_RUNNING` | n/a |
| `PROCESSING` | OCR completed | Worker | `PROCESSING` | `OCR_DONE` | n/a |
| `PROCESSING` | AI parse started | Worker | `PROCESSING` | `AI_PARSING` | n/a |
| `PROCESSING` | AI parse completed | Worker | `PROCESSING` | `AI_DONE` | n/a |
| `PROCESSING` | draft save started | Worker | `PROCESSING` | `DRAFT_SAVING` | n/a |
| `PROCESSING` | draft save completed | Worker | `READY_FOR_REVIEW` | `DRAFT_READY` | n/a |
| `AWAITING_UPLOAD` | expiry timeout | Spring `@Scheduled` Job | `FAILED` | `ERROR` | yes |
| `PROCESSING` | queued timeout | Spring `@Scheduled` Job | `FAILED` | `ERROR` | yes |
| `PROCESSING` | stage timeout | Spring `@Scheduled` Job | `FAILED` | `ERROR` | yes |
| `PROCESSING` | OCR/AI/draft failure | Worker | `FAILED` | `ERROR` | yes/no theo error code |
| `FAILED` | retry accepted | API | `PROCESSING` | `QUEUED` | n/a |
| `READY_FOR_REVIEW` | confirm success | API | `CONFIRMED` | `DRAFT_READY` | no |

### Invariants
- `receiptStatus=AWAITING_UPLOAD` => `processingStage` phải `null`
- `receiptStatus=READY_FOR_REVIEW` => draft phải tồn tại
- `receiptStatus=CONFIRMED` => `receipt_sessions.confirmed_transaction_id` phải tồn tại
- `receiptStatus=FAILED` => `error_code` phải tồn tại
- `receiptStatus=PROCESSING` => phải tồn tại đúng 1 active `receipt_processing_jobs`
- active `receipt_processing_jobs.stage` phải bằng `receipt_sessions.processing_stage`

## MQ-first Async Design

### RabbitMQ contract
- exchange: `receipt.ocr.exchange`
- queue: `receipt.ocr.jobs`
- dead-letter exchange: `receipt.ocr.dlx`
- dead-letter queue: `receipt.ocr.jobs.dlq`
- routing key: `receipt.ocr.process`

### Message payload
```json
{
  "jobId": "uuid",
  "receiptId": "uuid",
  "userId": "uuid",
  "objectKey": "receipts/u/r/original/file.jpg",
  "attemptNo": 1,
  "enqueuedAt": "2026-03-28T15:05:00Z"
}
```

### Producer behavior
- API tạo `receipt_processing_jobs` ở trạng thái `QUEUED`
- API persist `outbox_events` trong cùng DB transaction với update của `receipt_sessions` và `receipt_processing_jobs`
- request thread không gọi `RabbitTemplate` trực tiếp
- Spring `@Scheduled` outbox publisher publish message dựa trên `outbox_events`
- `jobId` là message identity bắt buộc trong payload và là consumer idempotency key
- publisher failure chỉ cập nhật `outbox_events.status/retry_count`; không được tự đánh `receipt_sessions` sang `FAILED` chỉ vì publish outcome đang mơ hồ

### Consumer behavior
- consumer load job trước theo `jobId`, sau đó load session theo `receiptId`
- nếu job không còn ở `QUEUED` hoặc `RUNNING`, coi là duplicate consume và ack
- nếu session không còn ở `PROCESSING`, ack và bỏ qua
- nếu `processingStage` đã ở stage sau payload hiện tại, coi là duplicate consume và ack
- mỗi boundary stage update phải durable cho cả session và active job trước khi đi tiếp
- retry exhaustion hoặc poison message:
  - message vào DLQ
  - job/session cập nhật `FAILED/ERROR`

### Spring `@Scheduled` maintenance behavior
- `awaiting_upload_ttl` mặc định: `30 phút`
- `AWAITING_UPLOAD` timeout:
  - nếu quá `awaiting_upload_expires_at` mà chưa upload xong => `FAILED/ERROR`
- `queued_timeout` mặc định: `5 phút`
- `QUEUED` timeout:
  - nếu `queued_at + queued_timeout < now` và chưa `started_at` => `FAILED/ERROR`
- worker heartbeat cadence tối đa: `30 giây/lần`
- `processing_timeout` mặc định: `10 phút` từ cấu hình `receipt.ocr.processing-timeout-minutes`
- running timeout:
  - nếu `last_heartbeat_at + processing_timeout < now` => `FAILED/ERROR`
- cleanup raw payload chạy theo `receipt.ocr.cleanup-cron`; retention mặc định `90 ngày`

## Confirm Exactly-once

### Transactional boundary
Trong một DB transaction duy nhất:
1. lock `receipt_drafts` và `receipt_sessions`
2. validate `expectedDraftVersion`
3. tìm hoặc tạo `receipt_confirm_requests` theo `(user_id, idempotency_key)`
4. nếu request đã `SUCCEEDED` và `request_hash` trùng => trả response cũ
5. nếu key đã tồn tại nhưng `request_hash` khác => `409 IDEMPOTENCY_KEY_CONFLICT`
6. nếu request đang bị concurrent transaction giữ lock, request hiện tại phải wait và replay kết quả sau khi transaction trước commit/rollback
7. validate draft/account/category/current receipt state
8. tạo transaction domain record
9. cập nhật `receipt_sessions.receipt_status=CONFIRMED`, `confirmed_at`, `confirmed_transaction_id`
10. tăng `receipt_drafts.version`
11. cập nhật `receipt_confirm_requests.status=SUCCEEDED`, `transaction_id`, `response_json`
12. commit

### Yêu cầu bắt buộc
- không được tạo transaction ngoài transaction boundary này
- không được cập nhật `CONFIRMED` sau khi transaction đã commit ở transaction khác
- response replay phải đọc từ `receipt_confirm_requests.response_json`
- `STARTED` chỉ là trạng thái nội bộ rất ngắn để giữ idempotency lock; API client không phụ thuộc vào trạng thái này
- frontend phải persist cùng `Idempotency-Key` cho tới khi user đổi confirm input hoặc nhận được response cuối cùng

## Validation, Error Model, và Retryability

### User-facing error codes
- `INVALID_FILE_TYPE`
- `FILE_TOO_LARGE`
- `EMPTY_FILE`
- `FILE_METADATA_MISMATCH`
- `RECEIPT_NOT_FOUND`
- `INVALID_RECEIPT_STATE`
- `UPLOAD_SESSION_EXPIRED`
- `DRAFT_NOT_READY`
- `DRAFT_VERSION_CONFLICT`
- `IDEMPOTENCY_KEY_REQUIRED`
- `IDEMPOTENCY_KEY_CONFLICT`
- `RETRY_NOT_ALLOWED`
- `PREVIEW_ACCESS_DENIED`

### Operator-facing stage/error codes
- `JOB_DISPATCH_FAILED`
- `AWAITING_UPLOAD_TIMEOUT`
- `QUEUED_TIMEOUT`
- `OCR_REQUEST_FAILED`
- `OCR_RESPONSE_PARSE_FAILED`
- `AI_REQUEST_FAILED`
- `AI_RESPONSE_PARSE_FAILED`
- `DRAFT_SAVE_FAILED`
- `PROCESSING_TIMEOUT`
- `UNEXPECTED_PROCESSING_FAILURE`

### Retryability
- retryable:
  - `AWAITING_UPLOAD_TIMEOUT`
  - `QUEUED_TIMEOUT`
  - `OCR_REQUEST_FAILED`
  - `AI_REQUEST_FAILED`
  - `PROCESSING_TIMEOUT`
- non-retryable mặc định:
  - invalid file
  - ownership/auth errors
  - malformed payload

### Raw payload governance
- `raw_ocr_text_ref` và `raw_ai_output_ref` có retention mặc định `90 ngày`
- raw payload không được ghi verbatim vào application logs; log chỉ chứa `ref`, `byte_length`, `hash/checksum` nếu có, và `error_code`
- dereference raw payload chỉ cho backend service và tooling nội bộ có quyền vận hành; không thuộc user-facing API mặc định
- raw payload phải được lưu với encryption-at-rest tương đương object storage chuẩn của hệ thống

## UX Contract

### List screen
Per item fields:
- `receiptId`
- `uploadedAt`
- `receiptStatus`
- `merchantPreview`
- `totalPreview`
- `currencyPreview`
- `previewUrl` nullable
- `previewUrlExpiresAt` nullable

CTA mapping:
- `AWAITING_UPLOAD` -> `Tiếp tục tải lên` / `Hủy`
- `PROCESSING` -> `Xem chi tiết`
- `READY_FOR_REVIEW` -> `Kiểm tra draft`
- `CONFIRMED` -> `Xem giao dịch`
- `FAILED` + `retryable=true` -> `Thử lại`
- `FAILED` + `retryable=false` -> `Xem lỗi`

### Detail screen
Fields bắt buộc:
- `receiptStatus`
- `processingStage`
- `warnings`
- `error`
- `preview`
- `draftSummary`
- `confirmedTransactionId`

Rule:
- upload progress chỉ là client-transient state
- frontend không persist hay suy luận business status từ progress bar

## Compatibility Note
- v2 target flow là `register -> upload -> enqueue -> process -> draft -> confirm`
- v1 hiện tại `create -> upload -> process` có thể còn tồn tại trong giai đoạn chuyển tiếp
- detailed design này chỉ mô tả v2 canonical contract
- mapping state cũ/mới và deprecation timeline sẽ được quản lý ở tài liệu rollout riêng nếu cần

## Test Cases và Review Scenarios
- Register session thành công tạo `AWAITING_UPLOAD`
- `AWAITING_UPLOAD` hết hạn bị cleanup hoặc ẩn khỏi default list
- Upload binary thành công tạo object key, job record, `PROCESSING + QUEUED`
- Upload binary với metadata không khớp register bị reject bằng `FILE_METADATA_MISMATCH`
- Publish RabbitMQ thất bại không làm mất job vì outbox record đã durable
- Consumer happy path tạo draft và chuyển `READY_FOR_REVIEW + DRAFT_READY`
- OCR fail / AI fail / draft save fail đều ra `FAILED + ERROR` đúng error code
- Retry từ `FAILED` reuse cùng `object_key`, tạo `attempt_no` mới, không tạo receipt session mới
- `QUEUED` bị treo được Spring `@Scheduled` job fail đúng timeout rule
- Signed preview URL chỉ cấp cho owner và hết hạn đúng TTL
- `GET /receipts` paginate ổn định theo `created_at desc, id desc` không bị duplicate/miss khi poll
- `GET /receipts` và `GET /receipts/{receiptId}` đủ dữ liệu để frontend render mà không cần suy luận thêm
- preview nullable trên list không làm frontend vỡ contract
- PATCH draft với `expectedVersion` cũ trả `DRAFT_VERSION_CONFLICT`
- Confirm cùng `Idempotency-Key` replay đúng response
- Confirm với cùng key nhưng payload khác trả conflict
- Confirm retry network request với cùng key không tạo transaction trùng
- Confirm không để transaction mồ côi hoặc session chưa `CONFIRMED`

## Tài liệu liên quan
- [receipt-ocr-redesign-proposal.md](../../10_product/roadmap/receipt-ocr-redesign-proposal.md)
- [receipt-ocr-high-level-design.md](receipt-ocr-high-level-design.md)
