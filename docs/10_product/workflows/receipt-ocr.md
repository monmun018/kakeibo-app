# Workflow Receipt OCR

## Mục đích
- Mô tả workflow người dùng dự kiến cho việc chuyển hóa đơn thành ledger entry.

## Phạm vi
- Chỉ bao phủ luồng nghiệp vụ và kỳ vọng của người dùng.
- Pipeline kỹ thuật và technical debt được liên kết riêng.

## Mục tiêu workflow
- Chuyển ảnh hóa đơn tải lên thành bản draft có thể chỉnh sửa và xác nhận ledger entry cuối cùng một cách an toàn.

## Luồng người dùng
1. Người dùng tạo một receipt capture và tải lên một hoặc nhiều file ảnh.
2. Hệ thống chạy OCR và parse bất đồng bộ.
3. Người dùng xem lại bản draft có các trường đã parse và cảnh báo.
4. Người dùng chỉnh sửa draft nếu cần.
5. Người dùng xác nhận draft.
6. Hệ thống tạo dữ liệu ledger transaction cuối cùng đúng một lần.

## Yêu cầu nghiệp vụ
- Dữ liệu người dùng phải luôn riêng tư và theo phạm vi người dùng.
- Việc xem lại draft phải diễn ra trước khi ghi dữ liệu cuối cùng vào ledger.
- Cần có khả năng retry và feedback cho trường hợp chất lượng parse kém.
- Dấu vết parse/audit cần được giữ lại để phục vụ debug và cải thiện chất lượng.

## Ma trận hỗ trợ (Profile jp-receipt-v1)

Hệ thống chuyên biệt hóa cho thị trường Nhật Bản theo profile `jp-receipt-v1` (locale `ja-JP`).

| Hạng mục | Quy định V1 |
|---|---|
| **Profile nhận dạng** | `jp-receipt-v1`, thị trường `JP`, locale `ja-JP` |
| **Định dạng file** | Ảnh đơn (`image/jpeg`, `image/png`, HEIC). Giới hạn PDF và tài liệu nhiều trang được kiểm soát qua `capabilities`. |
| **Trường được train (Core)** | Tên cửa hàng (`merchantName`), ngày giao dịch (`transactionDate`), tổng tiền (`totalAmount`) |
| **Trường thuế (`tax`)** | Giữ nguyên nhãn, đo lường baseline, kiêng dự đoán (abstain) trong V1 trừ khi đạt gate kiểm định riêng (exact match ≥90%) |
| **Tiền tệ (`currency`)** | Mặc định `JPY` theo profile kèm nguồn gốc (`profile_default` hoặc `ocr_evidence`). Không coi là nhãn học từ dataset. Ngoại tệ mâu thuẫn sẽ chuyển sang review/unsupported. |
| **Địa chỉ, mã hóa đơn, giờ, line items** | Giữ nguyên nhãn trong dataset để mở rộng sau; V1 chưa cam kết model hỗ trợ |
| **Hóa đơn VN / EN** | `UNSUPPORTED_LOCALE`; tuyệt đối không fallback sang dịch vụ AI bên ngoài hay parser đa ngôn ngữ |
| **Giao diện người dùng (vi/en/ja)** | Độc lập; ngôn ngữ UI không quyết định quốc gia/locale của hóa đơn |
| **Xác nhận giao dịch** | Người dùng bắt buộc phải kiểm tra draft trước khi tạo ledger transaction; không tự động ghi sổ (no auto-posting) |

### Quy tắc "JP-Only" & Nhận diện ngoại lệ
- “JP-only” không đồng nghĩa với “chỉ chấp nhận chữ Nhật (Kana/Kanji)”. Hóa đơn Nhật Bản có tên thương hiệu Latin (như Starbucks, McDonald's, 7-Eleven, Uniqlo), từ khóa tiếng Anh (`TOTAL`), hoặc chỉ gồm số tiền Yên vẫn thuộc phạm vi hỗ trợ hợp lệ.
- Không từ chối hóa đơn chỉ vì thiếu ký tự Kana. Trường hợp không đủ căn cứ xác định tin cậy, hệ thống trả về `NEEDS_REVIEW`.
- Hóa đơn ngoài thị trường Nhật (ví dụ hóa đơn tiếng Việt `vi-VN` hay tiếng Anh `en-US`) được xác định là `UNSUPPORTED_LOCALE`. Khi chạy chế độ `jp-local`, hệ thống **tuyệt đối không âm thầm gọi dịch vụ AI đám mây (Gemini) hoặc chuyển sang parser đa ngôn ngữ**.

### Giới hạn tài liệu & PDF
- Ảnh đơn là phạm vi benchmark và hỗ trợ ban đầu.
- PDF có text, PDF scan, và tài liệu nhiều trang/nhiều ảnh chưa được công bố hỗ trợ trong V1.
- Trong giai đoạn chuyển tiếp, các loại tài liệu chưa kiểm chứng phải thể hiện rõ giới hạn qua `capabilities` (ví dụ `maxPages: 1`, `supportedMimeTypes: ["image/jpeg", "image/png"]`), không âm thầm quay về parser cũ.
- Không tự động cộng gộp tổng tiền giữa nhiều ảnh khi chưa phân biệt được giữa một hóa đơn nhiều trang và nhiều hóa đơn riêng biệt.

### Trạng thái trích xuất (`extractionStatus`)
Trạng thái trích xuất nghiệp vụ được tách biệt khỏi trạng thái lifecycle của job kỹ thuật:
- `OK`: Trích xuất thành công các trường core với bằng chứng (evidence) và độ tin cậy thỏa mãn.
- `NEEDS_REVIEW`: Trích xuất có nghi ngờ, thiếu trường core, độ tin cậy thấp, hoặc phát hiện ngoại tệ xung đột cần người dùng kiểm tra lại draft.
- `UNSUPPORTED_LOCALE`: Hóa đơn ngoài thị trường Nhật (VN, EN...), không retry vô hạn, yêu cầu người dùng nhập tay hoặc đổi profile.
- `FAILED`: Lỗi kỹ thuật xử lý (lỗi hệ thống, corrupt ảnh không đọc được).

## Trạng thái hiện tại
- Contract JP-only (`jp-receipt-v1`) và Schema v2 đã được khóa chuẩn mực.
- Flow active sử dụng Schema v2 cho structured KIE pipeline chạy local.

## Tài liệu liên quan
- [transaction-import.md](transaction-import.md)
- [receipt-ocr-api-and-processing.md](../../20_engineering/api/receipt-ocr-api-and-processing.md)
- [receipt-and-imports-technical-debt.md](../../20_engineering/backend/receipt-and-imports-technical-debt.md)
- [2026-09-14-jp-receipt-local-training.md](../../90_archive/superpowers/plans/2026-09-14-jp-receipt-local-training.md)
