---
title: Receipt OCR
category: feature
status: partial
verified_against:
  - backend/src/main/java/kakeibo/contexts/receipt
  - backend/src/main/java/kakeibo/api/controller/ReceiptController.java
  - frontend/src/features/receipts
  - ocr-service/app
last_verified: 2026-11-19
migrated_from:
  - docs/10_product/workflows/receipt-ocr.md
  - docs/20_engineering/api/receipt-ocr-api-and-processing.md
  - docs/20_engineering/backend/receipt-ocr-high-level-design.md
  - docs/20_engineering/backend/receipt-and-imports-technical-debt.md
  - docs/30_operations/receipt-ocr-validation/README.md
  - docs/30_operations/receipt-ocr-validation/benchmark-report-200.md
---

# Receipt OCR

> Cho phép tải ảnh hóa đơn, xử lý OCR + trích xuất thông tin cục bộ bằng **`ocr-service` (`jp-receipt-v1`: PaddleOCR + CatBoost JP KIE)**, theo dõi trạng thái qua **Realtime SSE**, đối chiếu trực quan bằng bounding-box overlay và xác nhận ghi sổ vào Ledger.

## Tóm tắt & Phạm vi

- **Trạng thái**: `partial` — luồng end-to-end đã chạy trên production PoC (VM OCR riêng) với contract **`jp-receipt-v1` (Schema v2)** chỉ dành cho **ảnh hóa đơn tiếng Nhật 1 trang** (`image/jpeg`, `image/png`); hóa đơn nhiều trang/PDF và hóa đơn VN/EN nằm ngoài phạm vi hiện tại.
- **Chính xác hóa so với tài liệu cũ**:
  - Thiết kế HLD cũ ghi "polling-first", nhưng thực tế đã chuyển sang **Realtime SSE dùng chung** (`/api/bff/events` qua `receiptsRealtimeAdapter`) kết hợp REST recovery.
  - Ở chế độ `jp-local` (`jp-receipt-v1`), hệ thống **tuyệt đối không gọi cloud VLM/Gemini** (`allowsExternalAiFallback = false`); hóa đơn không phải tiếng Nhật trả `UNSUPPORTED_LOCALE`.

## Luồng hoạt động end-to-end

```mermaid
sequenceDiagram
    participant U as Trình duyệt (Receipt UI)
    participant BE as Spring Boot (receipt context)
    participant S3 as Object Storage (S3/Local)
    participant RMQ as RabbitMQ (kakeibo.receipt.ocr)
    participant OCR as ocr-service (FastAPI + PaddleOCR + CatBoost)

    U->>BE: POST /receipts/upload-manifest
    BE-->>U: receiptId + asset upload intents
    U->>BE: POST /receipts/{id}/assets/{intentId}/binary → .../complete
    BE->>S3: Lưu ảnh gốc
    BE->>RMQ: Outbox → đẩy OCR job
    RMQ->>BE: ReceiptRabbitStreamConsumer nhận job
    BE->>OCR: POST /process (profile=jp-receipt-v1)
    OCR-->>BE: Schema v2 (merchantName, transactionDate, totalAmount, currency, bounding boxes)
    BE-->>U: SSE receipt.review-ready + Notification Inbox
    U->>BE: PATCH /receipts/{id}/draft (autosave + X-Expected-Version)
    U->>BE: POST /receipts/{id}/confirm (X-Expected-Version + X-Idempotency-Key)
    BE-->>U: Giao dịch mới trong Ledger + SSE receipt.posted
```

## Kiến trúc 2 tầng (Backend + `ocr-service`)

### 1. Backend (`backend/src/main/java/kakeibo/contexts/receipt/`)
- Áp dụng **Layered DDD chặt** (`receipt.application` không phụ thuộc JPA/Spring Data/infrastructure).
- **Adapter OCR (`ImageOcrAdapterConfiguration`)**: hỗ trợ `noop` (mặc định dev), `lambda`, hoặc `self-host` (`RemoteImageOcrAdapter` gọi `RECEIPT_OCR_IMAGE_ADAPTER_URL`).
- **Text Parser (`ReceiptTextParserConfiguration`)**: chế độ `jp-local`/`jp` bỏ qua LLM bên ngoài; chế độ `legacy` hỗ trợ `heuristic`/`local` hoặc `gemini`.
- **Active v2 Endpoints (`ReceiptController`)**:
  - `GET /receipts/capabilities`
  - `POST /receipts/upload-manifest` (`201`, tùy chọn `X-Idempotency-Key`)
  - `POST /receipts/{receiptId}/assets/{intentId}/{binary,complete}`
  - `GET /receipts?status|filter=&cursor=&limit=`, `GET /receipts/{receiptId}`, `GET /receipts/{receiptId}/draft` (kèm `evidence` bounding boxes), `GET /receipts/{receiptId}/preview`, `GET /receipts/{receiptId}/preview/content?token=...`
  - `PATCH /receipts/{receiptId}/draft` (debounced autosave với `X-Expected-Version` & `X-Idempotency-Key`)
  - `POST /receipts/{receiptId}/{confirm,cancel,retry}`
- **Legacy compatibility endpoints** (vẫn giữ tạm trên `ReceiptController`): `/receipts/uploads/register`, `/receipts/{id}/binary`, `PATCH /drafts/{id}`, `POST /drafts/{id}/confirm`.

### 2. OCR Service (`ocr-service/app/`)
- **FastAPI** (`main.py`, tương thích `Mangum` cho Lambda), giới hạn đồng thời bằng `asyncio.Semaphore` + `ThreadPoolExecutor` (`OCR_MAX_CONCURRENT_REQUESTS=1`, `OCR_THREADPOOL_WORKERS=1`), chuẩn hóa EXIF (`image_preprocessing.py`), hỗ trợ `pillow_heif` và tải payload từ S3 (`s3_payload.py`).
- **Endpoints**:
  - `GET /health`: báo trạng thái engine + `jpKieModel` (`READY`/`UNAVAILABLE`) và version; trả `503` nếu `RECEIPT_OCR_PROCESSING_MODE=jp-local` mà model JP KIE chưa sẵn sàng.
  - `POST /process`: endpoint chính trả `ProcessResponseV2` cho `profile="jp-receipt-v1"` (hoặc `ProcessResponse` v1 cho engine legacy).
  - `POST /ocr/image`: endpoint OCR ảnh thô legacy.
- **Pipeline `jp-receipt-v1`**: PaddleOCR (`PpocrAdapter`) + bộ xếp hạng **CatBoost KIE (`app/jp_kie/`, bundle `artifacts/jp-kie-v1`)** trích xuất 4 trường cốt lõi (`merchantName`, `transactionDate`, `totalAmount`, `currency` mặc định `JPY`) cùng tọa độ chuẩn hóa `[ymin, xmin, ymax, xmax]` (thang `0..1000`) và `regionIds`.

### 3. Frontend (`frontend/src/features/receipts/`)
- Routes: `/tools/receipt-ocr`, `/tools/receipt-ocr/[receiptId]`.
- Tính năng UI: `UploadStagingQueue`, `ReceiptInboxScreen`, `ReceiptDetailScreen` với `ReceiptImageViewer` + `ReceiptEvidenceOverlay` (highlight vùng OCR theo trường đang sửa), `useReceiptAutosave`, và `receiptsRealtimeAdapter`.

## Kết quả Benchmark & Giới hạn đã biết

- **Benchmark khám phá 200 hóa đơn JP (`llm-jp/jawildtext`, PaddleOCR v3.7.0 `PP-OCRv6_small_det/rec` trên GPU)**:
  - Tỷ lệ suy luận thành công: `100%`; độ trễ p50 **547.66 ms**, p95 **1,115.73 ms**; Mean CER **27.87%**.
  - Độ chính xác heuristic thô trước KIE: currency `94.50%`, date `84.50%`, total `47.00%`, merchant `3.50%` — đây là động lực xây dựng bộ xếp hạng CatBoost KIE cục bộ (`jp-kie-v1`).
- **Lệch cấu hình capabilities cần lưu ý**: `ReceiptController.getCapabilities()` đang khai báo giới hạn cấp controller `maxPagesPerReceipt=10` và chấp nhận `webp`/`heic`/`pdf`, trong khi `ocr-service` ở profile `jp-receipt-v1` thực thi nghiêm ngặt `maxPages=1` và chỉ liệt kê `image/jpeg`, `image/png`.
- **Ngoài phạm vi v1**: thuế chi tiết, địa chỉ cửa hàng, mã hóa đơn, giờ giao dịch và danh sách từng dòng sản phẩm (line items) chưa được bảo đảm trong `jp-receipt-v1`.
- **Nợ i18n nhỏ**: `receiptsRealtimeAdapter.ts` hiện còn chứa một số chuỗi toast tiếng Việt hardcode.

## Liên quan
- [Notifications & Realtime](notifications-and-realtime.md)
- [Deployment & Security](../operations/deployment-and-security.md)
- [Chính sách OCR Service](../../docs/40_standards/ocr-service/ocr-service-policy.md)
