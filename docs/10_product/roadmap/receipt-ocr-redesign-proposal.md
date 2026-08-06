# Đề Xuất Thiết Kế Lại Receipt OCR

## Mục đích
- Ghi lại ý tưởng và hướng thiết kế mới cho chức năng receipt OCR trước khi đi vào tài liệu thiết kế kỹ thuật chính thức.
- Tạo sự đồng thuận về mental model, trải nghiệm người dùng, và các quyết định lớn trước khi chốt High-level design.

## Phạm vi
- Bao phủ vấn đề hiện tại, định hướng trải nghiệm mới, và các quyết định kiến trúc ở mức concept.
- Không cố gắng chốt schema DB, API contract chi tiết, hay state transition table đầy đủ.

## Tóm tắt đề xuất
- Thiết kế mới chốt mô hình đơn giản: **1 receipt = 1 file = 1 phiên OCR**.
- Mỗi lần người dùng tải lên một hóa đơn sẽ tạo ra một `receipt session` độc lập, có thể xử lý ngay, xem lại sau, chỉnh sửa draft sau, và confirm transaction ở thời điểm khác.
- `receipt status` nên là trạng thái lifecycle chính của session OCR để hiển thị ở màn danh sách và hỗ trợ người dùng quay lại làm việc tiếp.
- Chi tiết pipeline kỹ thuật như normalize, OCR, và parse AI không cần lộ hết ở màn danh sách; chúng chỉ nên xuất hiện ở màn chi tiết hoặc telemetry/debug.
- Trải nghiệm đích là: **upload một file -> hệ thống tự xử lý bất đồng bộ -> người dùng có thể quay lại khi draft đã sẵn sàng -> review -> confirm**.

## Bối cảnh và vấn đề hiện tại

### Hiện trạng
- Luồng hiện tại đang tách rời các bước `create -> upload -> process`.
- Trạng thái xử lý thiên về kỹ thuật, chưa thể hiện rõ lifecycle của một phiên OCR mà người dùng có thể mở lại sau này.
- UI khiến người dùng có cảm giác phải “điều khiển pipeline” thay vì hệ thống tự động làm việc.

### Vấn đề thực tế cần giải quyết
- Người dùng có thể chụp hoặc upload hóa đơn lúc đang di chuyển, nhưng không muốn confirm ngay.
- Người dùng cần một nơi để quay lại sau đó, nhìn danh sách các phiên OCR đã nộp, biết phiên nào:
  - đang xử lý
  - đã sẵn sàng review
  - đã confirm
  - bị lỗi
- Nếu tiếp tục đi theo mô hình multi-file aggregate cho một receipt, mô hình trở nên phức tạp hơn nhu cầu thực tế.

## Quyết định concept chính

### Mental model
- `receipt` là **OCR session** của một hóa đơn.
- Mỗi `receipt` chỉ gắn với **một file đầu vào**.
- `draft` là kết quả parse có thể chỉnh sửa.
- `transaction` chỉ được tạo sau bước confirm.

### Vai trò của receipt status
`receipt status` trong proposal này không phải là trạng thái tổng hợp của nhiều file. Nó là trạng thái lifecycle của **một phiên OCR duy nhất**.

Nó được đề xuất dùng để trả lời các câu hỏi ở mức nghiệp vụ:
- session này còn đang xử lý hay đã xong
- đã cho phép user review draft hay chưa
- đã confirm transaction hay chưa
- có lỗi cần retry hay không
- màn danh sách nên hiển thị item này như thế nào

### Hai lớp trạng thái được đề xuất

#### 1. Business status
- `PROCESSING`
- `READY_FOR_REVIEW`
- `CONFIRMED`
- `FAILED`

Lớp này dành cho UX và lifecycle nghiệp vụ.

#### 2. Processing stage
- `FILE_ACCEPTED`
- `NORMALIZING`
- `OCR_RUNNING`
- `OCR_DONE`
- `AI_PARSING`
- `AI_DONE`
- `DRAFT_SAVING`
- `DRAFT_READY`
- `ERROR`

Lớp này được đề xuất cho tracking, observability, retry policy, và màn detail/debug.

## Trải nghiệm người dùng được đề xuất

### Màn danh sách hóa đơn OCR
Mỗi item trong list đại diện cho **một hóa đơn đã upload**, không phải một file trong một batch.

Danh sách nên hiển thị:
- preview thumbnail hoặc icon file
- merchant dự đoán nếu đã có
- thời điểm upload
- `receipt status`
- CTA phù hợp

Ví dụ trạng thái người dùng có thể thấy:
- `AI đang xử lý`
- `Sẵn sàng kiểm tra`
- `Đã xác nhận`
- `Xử lý lỗi`

### Màn chi tiết session
Khi mở một receipt session, người dùng nên thấy:
- preview file gốc
- trạng thái session
- nếu đang xử lý: stage tiến trình chi tiết hơn
- nếu đã có draft: merchant, date, total, category suggestion, warnings, confidence
- các hành động như:
  - `Review draft`
  - `Retry`
  - `Confirm`

### Cảm giác AI-assisted
- Không dùng giao diện chat-agent.
- Dùng cảm giác “hệ thống đang tự làm việc giúp bạn”.
- Ở list:
  - chỉ hiển thị status cấp cao, dễ hiểu
- Ở detail:
  - có thể hiển thị stage phụ kiểu:
    - `AI đang chuẩn hóa ảnh`
    - `AI đang đọc chữ từ hóa đơn`
    - `AI đang dựng bản nháp`

Nguyên tắc:
- **list screen = lifecycle business**
- **detail screen = progress kỹ thuật vừa đủ để tăng trust**

## User flow được đề xuất
1. Người dùng chọn một file hóa đơn.
2. UI hiển thị preview ngay.
3. UI chạy preflight check local:
   - loại file
   - dung lượng
   - cảnh báo chất lượng cơ bản nếu có
4. UI bắt đầu upload như một trạng thái tạm thời ở client.
5. Backend tạo `receipt session` ngay khi xác nhận upload session.
6. Sau khi upload xong, backend chuyển:
   - `receipt.status = PROCESSING`
   - `receipt.processingStage = FILE_ACCEPTED`
7. Worker chạy normalize -> OCR -> AI parse -> draft upsert.
8. Khi thành công:
   - `receipt.status = READY_FOR_REVIEW`
   - `receipt.processingStage = DRAFT_READY`
9. Người dùng quay lại bất kỳ lúc nào để mở session, review draft, và confirm.
10. Khi confirm thành công, `receipt.status = CONFIRMED`.

## Hướng solution được đề xuất

### Kiến trúc tổng quát
- 1 file đầu vào tạo 1 receipt session.
- `receipt` là aggregate root của toàn bộ OCR lifecycle.
- `draft` là artifact review trước confirm.
- Chi tiết pipeline kỹ thuật là concern phụ trợ, không phải mô hình UX chính.

```mermaid
flowchart LR
  U[User]
  FE[List + Detail UI]
  API[Backend API]
  DB[(PostgreSQL)]
  OBJ[Object Storage]
  WORKER[OCR Worker]
  OCR[OCR Service]
  AI[AI Parser]

  U --> FE
  FE --> API
  API --> DB
  API --> OBJ
  API --> WORKER
  WORKER --> OBJ
  WORKER --> OCR
  WORKER --> AI
  WORKER --> DB
  API --> DB
```

### Hướng pipeline
- Normalize file bằng deterministic preprocessing.
- OCR bằng engine chuyên dụng để lấy text.
- Parse bằng AI/LLM để hiểu ngữ nghĩa từ text.
- Dựng draft trước khi cho phép confirm.

### Hướng lưu trữ
- Không nên xem proposal này là quyết định chốt cho schema, nhưng hướng mặc định là:
  - metadata và lifecycle trong DB
  - binary file ở object storage

### Hướng API
- Cần một flow upload session rõ ràng.
- Sau upload thành công, backend tự kích hoạt xử lý async.
- Dự kiến sẽ có:
  - API register upload
  - API upload binary
  - API list receipts
  - API detail receipt
  - API draft review/edit
  - API confirm

## Preview, chuẩn hóa, và giới hạn file

### Preview file upload
- Nên có.
- Mục tiêu:
  - giúp user xác nhận chọn đúng hóa đơn
  - tăng trust
  - hỗ trợ quay lại xem session sau này

### Chuẩn hóa file
- Nên có, và nên thực hiện ở backend worker.
- Hướng xử lý dự kiến:
  - auto-rotate theo EXIF
  - resize về max dimension hợp lý
  - convert về định dạng ổn định cho OCR nếu cần
  - có thể tăng contrast nhẹ nếu OCR engine cần

### Giới hạn file
- Vì 1 receipt = 1 file, rule đề xuất nên đơn giản:
  - tối đa `1 file` mỗi session
  - giới hạn size hợp lý, hiện đang nghiêng về mức như `10 MB`
  - hỗ trợ `image/jpeg`, `image/png`, `application/pdf`
- Giá trị chính xác sẽ được chốt ở HLD hoặc Detailed design.

## Những gì proposal này chưa chốt
- Schema bảng/field cụ thể
- JSON request/response cụ thể
- Pagination/filter/search cụ thể cho màn list
- Timeout cụ thể
- Cleanup/retention values cụ thể
- State transition table đầy đủ
- Error model và retry policy chi tiết
- Test matrix chi tiết

## Tài liệu tiếp theo
Proposal này là đầu vào cho hai tài liệu tiếp theo:

1. **High-level design**
   - chốt kiến trúc tổng thể, domain model, boundaries, state model, runtime flow, và API surface ở mức kỹ thuật.

2. **Detailed design**
   - chốt schema, contracts, transition rules, timeout, retention, error handling, và acceptance criteria triển khai.
