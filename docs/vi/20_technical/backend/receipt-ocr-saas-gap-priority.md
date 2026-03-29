# Receipt OCR SaaS Gap Priority

## Mục đích
- Tóm tắt các khoảng cách chính giữa thiết kế receipt OCR hiện tại và mức thường thấy ở một SaaS OCR trưởng thành.
- Đề xuất thứ tự refactor thực dụng để tăng chất lượng vận hành mà không làm gián đoạn flow hiện tại.

## Giả định
- Mục tiêu là nâng chất lượng production cho receipt OCR trong monolith hiện tại trước, chưa ưu tiên tách microservice.
- Flow active hiện tại là v2 duy nhất: session -> async OCR/AI parse -> draft review -> confirm transaction.

## Bảng ưu tiên refactor

| Gap | Mức độ ưu tiên | Effort | Thứ tự refactor đề xuất | Trạng thái |
| --- | --- | --- | --- | --- |
| `ReceiptOcrApplicationService` còn ôm quá nhiều orchestration và side effects | Rất cao | L | 1 | `DONE` |
| Thiếu model/provider audit metadata rõ ở từng job/session (`ocr provider`, `parser provider`, `model`, `prompt version`) | Rất cao | M | 2 | `DONE` |
| Chưa có correction/feedback loop mới sau khi bỏ legacy feedback | Cao | M | 3 | `DONE` |
| Observability mới ở mức log/counter cơ bản, chưa có per-stage latency và tracing | Cao | M | 4 | `DONE` |
| Chưa có retry/backoff/replay policy chi tiết theo từng stage/provider | Cao | M | 5 | `TODO` |
| OCR/provider strategy còn mỏng, chưa có failover/degraded mode rõ ràng | Cao | M | 6 | `TODO` |
| Parsing pipeline còn thiên về text-only, chưa có layout-aware extraction contract | Trung bình cao | L | 7 | `TODO` |
| Polling-only cho status, chưa có webhook/event integration cho external consumers | Trung bình | M | 8 | `TODO` |
| Thiếu ingest dedupe/duplicate detection ở mức file/document | Trung bình | M | 9 | `TODO` |
| Multi-tenant governance chưa rõ ngoài `user_id` | Trung bình | L | 10 | `TODO` |
| Review flow mới phục vụ end-user, chưa có ops queue/tooling cho manual exception handling | Trung bình | L | 11 | `TODO` |
| Data governance kiểu SaaS như retention tier, redaction, PII policy chưa rõ | Trung bình | M | 12 | `TODO` |

## Tiến độ thực hiện

### Refactor 1
- `DONE`: tách workflow receipt OCR thành facade mỏng `ReceiptOcrApplicationService` và các handler nhỏ hơn dưới `contexts/receipt/infrastructure/external/usecase`.
- Đã giữ nguyên contract API và luồng xử lý hiện có cho controller, consumer, và maintenance job.
- Đã review bằng subagent; finding về timezone trong watchdog timeout đã được sửa về `UTC`.
- Xác nhận lại bằng `cd backend && ./gradlew test`.

### Refactor 2
- `DONE`: bổ sung audit metadata cho `receipt_sessions`, `receipt_processing_jobs`, và `receipt_drafts` với các field `ocr provider`, `ocr engine`, `parser provider`, `parser model`, `parser prompt version`.
- Stamp metadata theo provider thực tế ở lúc worker bắt đầu xử lý, rồi copy sang draft để giữ audit trail nhất quán theo từng lần process.
- Expose metadata này ra read model/API detail qua `audit` block trên receipt, latest job, và draft.
- Đã review bằng subagent; không có finding material.
- Xác nhận lại bằng `cd backend && ./gradlew test`.

### Refactor 3
- `DONE`: thêm correction loop mới bằng bảng `receipt_draft_corrections`, lưu structured diff theo field/item mỗi khi user sửa draft.
- Correction records có version lineage (`source_version`, `target_version`) và được promote từ `RECORDED` sang `CONFIRMED` khi user confirm draft.
- Dữ liệu correction hiện đã sẵn sàng để dùng cho rule tuning, parser evaluation, và benchmark prompt/model về sau.
- Đã review bằng subagent; finding về thời điểm ghi `target_version` đã được sửa bằng flush version trước khi persist correction record.
- Xác nhận lại bằng `cd backend && ./gradlew test`.

### Refactor 4
- `DONE`: thêm component `ReceiptOcrMetrics` để ghi `queue wait`, `OCR latency`, `AI parse latency`, `draft save latency`, `confirm latency`, và failure counter theo `stage/error_code`.
- Bọc `processQueuedJob` và `confirmDraft` bằng `Observation` để tracing/observation pipeline có context rõ ràng hơn.
- Đã review bằng subagent; finding về cardinality của `receipt_id` trong observation đã được sửa bằng high-cardinality key.
- Xác nhận lại bằng `cd backend && ./gradlew test`.

## Cách hiểu effort

| Mức | Ý nghĩa |
| --- | --- |
| `S` | Sửa nhỏ, chủ yếu bổ sung field, metric, hoặc wiring |
| `M` | Refactor vừa, đụng nhiều lớp nhưng không thay đổi kiến trúc nền |
| `L` | Refactor lớn, đụng domain boundary, DB contract, hoặc worker contract |

## Gợi ý triển khai theo phase

### Phase 1: Ổn định nền application và audit
- Tách `ReceiptOcrApplicationService` thành các use case nhỏ hơn:
  - `RegisterUpload`
  - `UploadBinary`
  - `ProcessQueuedJob`
  - `GetReceiptDetail`
  - `GetDraft`
  - `UpdateDraft`
  - `RetryReceipt`
  - `ConfirmDraft`
- Bổ sung metadata audit cho từng processing job và draft:
  - OCR provider
  - OCR engine/version
  - parser provider
  - model name
  - prompt version
- Chuẩn hóa result/error model theo stage để observability và retry policy dùng chung được.

### Phase 2: Tăng khả năng vận hành production
- Bổ sung metrics/tracing cho:
  - queue wait time
  - OCR latency
  - AI parse latency
  - draft save latency
  - confirm latency
  - retry/failure rate theo error code
- Thiết kế replay/retry policy rõ cho:
  - provider timeout
  - malformed provider response
  - transient network failure
  - non-retryable parse failure
- Thêm degraded mode khi OCR hoặc parser provider lỗi:
  - mark retryable
  - expose warning/error rõ cho UI
  - giữ raw payload để phân tích

### Phase 3: Nâng chất lượng extraction và learning loop
- Thiết kế correction model mới để lưu các chỉnh sửa user trên draft theo field/item thay vì free-form note.
- Dùng correction data này cho:
  - rule tuning
  - parser evaluation
  - prompt/model benchmarking
- Nâng contract OCR result để hỗ trợ layout-aware data khi cần:
  - line blocks
  - bounding boxes
  - per-field confidence

### Phase 4: SaaS-facing capabilities
- Nếu cần tích hợp ngoài hệ thống, bổ sung webhook hoặc event push cho các trạng thái quan trọng:
  - draft ready
  - failed
  - confirmed
- Thêm duplicate detection ở mức file/document fingerprint.
- Nếu roadmap đi theo B2B multi-tenant, bổ sung:
  - tenant/workspace scope
  - quota/config per tenant
  - provider/model policy per tenant

## Khuyến nghị ngắn
- Bước đáng làm đầu tiên là refactor lớp orchestration lớn và thêm audit metadata; hai việc này giảm rủi ro refactor sau và làm cho mọi cải tiến SaaS-level về observability, retry, hoặc learning loop dễ triển khai hơn.
- Correction loop là hạng mục có tác động chất lượng cao nhất sau khi nền orchestration/audit đã đủ sạch.

## Tài liệu liên quan
- [receipt-ocr-high-level-design.md](/home/mun/dev/kakeibo-app/docs/vi/20_technical/backend/receipt-ocr-high-level-design.md)
- [receipt-ocr-detailed-design.md](/home/mun/dev/kakeibo-app/docs/vi/20_technical/backend/receipt-ocr-detailed-design.md)
- [receipt-and-imports-technical-debt.md](/home/mun/dev/kakeibo-app/docs/vi/20_technical/backend/receipt-and-imports-technical-debt.md)
