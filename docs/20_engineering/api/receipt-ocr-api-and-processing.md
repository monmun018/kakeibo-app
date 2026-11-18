# API Và Xử Lý Receipt OCR

## Mục đích
- Ghi lại ý đồ thiết kế kỹ thuật của luồng receipt OCR và pipeline xử lý của nó.

## Phạm vi
- Bao phủ hành vi register upload, upload binary, xử lý bất đồng bộ, draft review/edit, retry, confirm, và các kỳ vọng của pipeline.
- Ngữ nghĩa nghiệp vụ được ghi ở tài liệu riêng.

## Tóm tắt flow
- Người dùng đăng ký một OCR session cho đúng một file
- Tải file binary lên session đó
- Hệ thống enqueue job và chạy OCR/AI parse bất đồng bộ
- Tạo ra draft
- Người dùng cập nhật, retry nếu cần, hoặc xác nhận draft
- Ledger entry cuối cùng được tạo đúng một lần

## Kỳ vọng thiết kế kỹ thuật
- Truy cập theo người dùng thông qua API xác thực JWT
- Xử lý bất đồng bộ có theo dõi trạng thái
- Lưu draft trước khi xác nhận cuối cùng
- Tính an toàn exactly-once cho flow confirm
- Lưu audit cho OCR text, kết quả parse, confidence, và phiên bản model/prompt

## Các bề mặt chức năng
- register upload
- upload binary
- retry receipt
- list/get receipt status
- get/update draft
- confirm draft
- get preview

## Schema v2 & Profile `jp-receipt-v1` Contract

### Định dạng Schema v2
Endpoint `/process` của `ocr-service` cung cấp contract Schema v2 phục vụ bộ trích xuất thông tin cấu trúc (KIE) local:

```json
{
  "schemaVersion": "2.0",
  "profile": "jp-receipt-v1",
  "extractionStatus": "OK",
  "modelVersion": "jp-kie-v1",
  "fields": {
    "merchantName": {
      "value": "セブン-イレブン 渋谷店",
      "source": "local_model",
      "confidence": 0.96,
      "regionIds": ["p1-r1"]
    },
    "transactionDate": {
      "value": "2026-09-14",
      "source": "local_model",
      "confidence": 0.95,
      "regionIds": ["p1-r2"]
    },
    "totalAmount": {
      "value": "1343",
      "source": "local_model",
      "confidence": 0.98,
      "regionIds": ["p1-r3"]
    },
    "currency": {
      "value": "JPY",
      "source": "profile_default",
      "confidence": null,
      "regionIds": []
    }
  },
  "regions": [
    {
      "id": "p1-r1",
      "page": 1,
      "box": { "ymin": 120, "xmin": 80, "ymax": 160, "xmax": 450 },
      "text": "セブン-イレブン 渋谷店",
      "confidence": 0.96
    }
  ],
  "pages": [
    {
      "pageNumber": 1,
      "width": 800,
      "height": 1200
    }
  ],
  "warnings": [],
  "rawText": "セブン-イレブン 渋谷店\n2026年09月14日\n合計 ¥1,343",
  "capabilities": {
    "supportedMimeTypes": ["image/jpeg", "image/png"],
    "maxPages": 1,
    "supportedFields": ["merchantName", "transactionDate", "totalAmount", "currency"],
    "allowsExternalAiFallback": false
  }
}
```

### Đặc tả trường & Schema Field
- `schemaVersion`: Luôn là `"2.0"`.
- `profile`: Định danh profile nghiệp vụ (ví dụ: `"jp-receipt-v1"`). Bắt buộc phải có đối với kết quả thành công.
- `extractionStatus`: Enum trạng thái trích xuất:
  - `OK`: Trích xuất thành công các trường core với bằng chứng và độ tin cậy cao.
  - `NEEDS_REVIEW`: Cần người dùng kiểm tra lại draft (thiếu trường, confidence thấp, hoặc có xung đột).
  - `UNSUPPORTED_LOCALE`: Hóa đơn ngoài thị trường Nhật (VN, EN...), không retry vô hạn.
  - `FAILED`: Lỗi kỹ thuật xử lý (ảnh lỗi, service crash).
- `modelVersion`: Chuỗi định danh phiên bản model/pipeline (ví dụ: `"jp-kie-v1"`). Bắt buộc phải có khi `extractionStatus == "OK"` trong `jp-receipt-v1`.
- `fields`: Map các trường trích xuất. Mỗi field gồm:
  - `value`: Giá trị chuẩn hóa (string) hoặc `null`.
  - `source`: Nguồn gốc sinh giá trị (`local_model`, `profile_default`, `ocr_evidence`, `rule`, `fallback`).
  - `confidence`: Điểm số độ tin cậy đã qua calibration trong khoảng [0.0, 1.0] hoặc `null` nếu chưa thể hiệu chỉnh đáng tin cậy.
  - `regionIds`: Danh sách các ID trong `regions` chứng minh cho giá trị của trường (grounding evidence).
- `regions`: Danh sách các vùng OCR tokens kèm tọa độ hộp bao và text thô.
- `pages`: Thông tin các trang tài liệu.
- `capabilities`: Khai báo giới hạn định dạng (chỉ 1 trang, MIME types hỗ trợ, nghiêm cấm fallback ngoại vi).

### Quy tắc tương thích Schema v1/v2 & Ràng buộc hợp đồng
- Trong profile `jp-receipt-v1`, extraction thành công (`OK`) bắt buộc phải có `modelVersion` và `profile`. Nếu thiếu bất kỳ trường nào trong hai trường này, payload không được coi là kết quả JP model hợp lệ và phải fail validation contract.
- Schema v1 legacy (`schemaVersion: "1.0"`) chỉ phục vụ backward compatibility cho các client cũ; không được dùng làm kết quả trích xuất JP model.
- Tiền tệ (`currency`): Mặc định `JPY` với nguồn gốc rõ ràng (`profile_default` hoặc `ocr_evidence`). Nếu xuất hiện ngoại tệ mâu thuẫn (USD, EUR, VND...), extractionStatus không được là `OK` mà phải là `NEEDS_REVIEW` hoặc `UNSUPPORTED_LOCALE`.

### Quy tắc cấm External AI Fallback trong chế độ `jp-local`
- Khi vận hành ở chế độ `RECEIPT_OCR_PROCESSING_MODE=jp-local`, hệ thống **tuyệt đối không gửi ảnh hoặc văn bản hóa đơn ra các dịch vụ AI bên ngoài (Gemini, OpenAI, cloud VLMs)**, ngay cả khi API key tồn tại trong môi trường.
- Hóa đơn ngoài locale Nhật (`vi-VN`, `en-US`) trả về `UNSUPPORTED_LOCALE`, tuyệt đối không fallback sang parser heuristic đa ngôn ngữ.
- Hóa đơn tại Nhật chứa tên thương hiệu quốc tế (Latin) như Starbucks, McDonald's, 7-Eleven, Uniqlo vẫn thuộc phạm vi hỗ trợ hợp lệ của `jp-receipt-v1`.

### Quy chuẩn tọa độ Bounding Box
- Chuẩn API tuân thủ thứ tự `[ymin, xmin, ymax, xmax]` trên thang đo chuẩn từ 0 đến 1000.
- Tọa độ được chuẩn hóa sau khi xoay đúng hướng EXIF và điều chỉnh kích thước ảnh hiển thị.
- `regionIds` của từng field phải liên kết chính xác với token sinh ra giá trị; không được gán bừa bounding box cũ vào giá trị do model dự đoán.

## Lưu ý hiện tại
- Flow active hiện chỉ còn v2; các lớp và bảng legacy của receipt OCR v1 đã được loại bỏ.
- Pipeline được phân rã theo các use case và command/query service cụ thể (như register upload, process job, confirm draft, retry receipt...).
- Contract JP-only và Schema v2 đã được khóa chuẩn mực, phục vụ tích hợp model KIE local.

## Tài liệu liên quan
- [receipt-ocr.md](../../10_product/workflows/receipt-ocr.md)
- [receipt-and-imports-technical-debt.md](../backend/receipt-and-imports-technical-debt.md)
- [2026-09-14-jp-receipt-local-training.md](../../90_archive/superpowers/plans/2026-09-14-jp-receipt-local-training.md)
