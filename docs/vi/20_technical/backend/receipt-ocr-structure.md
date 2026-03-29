# Receipt OCR Structure

Tài liệu này mô tả nhanh cấu trúc mã nguồn của module `receipt` trong backend, tập trung vào flow OCR hiện tại.

```text
backend/src/main/java/com/example/kakeibo/contexts/receipt
├── application
│   └── ReceiptOcrApplicationService.java        # Service trung tâm của flow OCR: upload, queue, xử lý, draft, retry, confirm.
├── infrastructure
│   ├── ReceiptOcrStates.java                    # Hằng số status, stage, error code dùng xuyên suốt flow OCR.
│   ├── ReceiptProcessingException.java          # Exception nghiệp vụ cho pipeline OCR, kèm stage và error code.
│   ├── ReceiptProcessingProgress.java           # Hằng số stage/error phụ trợ cho OCR và AI processing.
│   ├── llm
│   │   ├── GeminiReceiptTextParser.java         # Gọi Gemini để parse raw OCR text thành JSON receipt có cấu trúc.
│   │   ├── HeuristicReceiptTextParser.java      # Parser local theo rule/heuristic khi không dùng LLM.
│   │   ├── ReceiptTextParser.java               # Interface chung cho parser text receipt.
│   │   └── ReceiptTextParserConfiguration.java  # Chọn parser đang active, ví dụ heuristic hoặc gemini.
│   ├── maintenance
│   │   └── ReceiptOcrMaintenanceJob.java        # Scheduled job để cleanup payload cũ và đánh fail job timeout.
│   ├── messaging
│   │   ├── ReceiptOcrJobConsumer.java           # RabbitMQ consumer nhận event job OCR và gọi pipeline xử lý.
│   │   ├── ReceiptOcrJobQueuedEvent.java        # Payload event khi một OCR job được đưa vào queue.
│   │   ├── ReceiptOcrOutboxPublisherJob.java    # Job publish event từ outbox DB sang RabbitMQ.
│   │   ├── ReceiptOcrRabbitConfig.java          # Cấu hình exchange, queue, DLQ, listener factory cho receipt OCR.
│   │   └── package-info.java                    # Ghi chú package cho nhóm messaging.
│   ├── ocr
│   │   ├── ImageOcrAdapter.java                 # Interface OCR cho ảnh.
│   │   ├── ImageOcrAdapterConfiguration.java    # Chọn adapter OCR ảnh: noop hoặc remote.
│   │   ├── LocalOcrProcessor.java               # Orchestrator OCR cấp file: PDFBox cho PDF, adapter cho image, gom kết quả OCR thô.
│   │   ├── NoopImageOcrAdapter.java             # Adapter giả, không OCR ảnh thật; dùng khi OCR image chưa bật.
│   │   ├── OcrProcessor.java                    # Interface processor OCR tổng quát, trả về raw text, warnings, confidence.
│   │   ├── ReceiptObjectStorage.java            # Đọc/ghi file receipt, preview, raw payload vào storage cục bộ.
│   │   ├── ReceiptOcrProperties.java            # Toàn bộ cấu hình OCR: file, timeout, queue, model, adapter URL.
│   │   └── RemoteImageOcrAdapter.java           # Gọi HTTP sang OCR service riêng để OCR ảnh.
│   └── persistence
│       ├── ReceiptConfirmRequestEntity.java     # Entity idempotency/confirm request của flow OCR mới.
│       ├── ReceiptConfirmRequestRepository.java # Repository cho confirm request của flow OCR mới.
│       ├── ReceiptDraftEntity.java              # Entity bản nháp receipt sau OCR + parse.
│       ├── ReceiptDraftRepository.java          # Repository cho draft receipt.
│       ├── ReceiptProcessingJobEntity.java      # Entity từng lần xử lý OCR trong flow mới.
│       ├── ReceiptProcessingJobRepository.java  # Repository cho processing job của flow mới.
│       ├── ReceiptSessionEntity.java            # Entity session OCR của flow mới.
│       ├── ReceiptSessionRepository.java        # Repository cho session OCR.
│       └── package-info.java                    # Ghi chú package cho nhóm persistence.
├── domain
│   ├── event
│   │   └── package-info.java                    # Placeholder tài liệu package domain event.
│   ├── model
│   │   └── package-info.java                    # Placeholder tài liệu package domain model.
│   ├── policy
│   │   └── package-info.java                    # Placeholder tài liệu package domain policy.
│   └── repository
│       └── package-info.java                    # Placeholder tài liệu package domain repository.
└── application
    ├── command
    │   └── package-info.java                    # Placeholder tài liệu package application command.
    ├── query
    │   └── package-info.java                    # Placeholder tài liệu package application query.
    └── usecase
        └── package-info.java                    # Placeholder tài liệu package application use case.
```

## Ghi chú nhanh

- Flow hiện tại xoay quanh `ReceiptOcrApplicationService`, `ReceiptSessionEntity`, `ReceiptProcessingJobEntity`, `ReceiptDraftEntity`, và nhóm `messaging`/`ocr`.
- Legacy receipt OCR flow và schema v1 đã được loại bỏ khỏi code active.
- OCR ảnh thật chỉ hoạt động khi `ImageOcrAdapterConfiguration` chọn `RemoteImageOcrAdapter`; nếu không hệ thống sẽ rơi về `NoopImageOcrAdapter`.
- Parse dữ liệu receipt sau OCR có thể đi qua parser heuristic hoặc Gemini, được chọn tại `ReceiptTextParserConfiguration`.
