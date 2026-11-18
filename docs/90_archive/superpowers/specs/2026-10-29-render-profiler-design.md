# So sánh render trước/sau bỏ effects

Người dùng chọn chỉ React Profiler để ưu tiên nhanh. So sánh mã thật tại
`5d54e8a8aa9990887684714fbfa87f4d8abf159f` và
`abfee211dc9db27786167fc3ab1d1c12e94cb47d` bằng cùng fixture/harness.

- Kịch bản: menu mobile đổi route rồi quay lại; bộ lọc nhận props mới;
  export mount, tạo job, polling đến hoàn thành và dừng polling.
- Đo số commit và tổng `actualDuration` theo thao tác; giữ từng commit cùng
  trạng thái DOM để thấy trạng thái trung gian. Bỏ warmup, báo median/p95.
- Assert hành vi đúng; không gate bằng millisecond phụ thuộc máy.
- Chỉ thay test/tooling/docs, không sửa production để làm đẹp số đo.
- Profiler/jsdom không đo paint, INP hay UX trình duyệt. Không chạy Playwright.
- Phương án đã cân nhắc: Profiler (người dùng chọn), Playwright, kết hợp cả hai.
  Profiler rẻ hơn và chỉ rõ commit thừa nhưng không chứng minh trải nghiệm paint.
- Triển khai trực tiếp trong worktree riêng; đầu ra JSON + Markdown cục bộ.

## Phạm vi bổ sung do người dùng yêu cầu

Sau kết quả Profiler, người dùng yêu cầu chạy thêm toàn bộ phần Playwright đã đề
xuất và báo bảng trước/sau theo màn hình/thao tác. Phần browser dùng hai build
Next production cùng Webpack, giữ React Compiler và nguồn nguyên bản tại hai SHA.
Auth/BFF và Redis thật ở local; upstream API fixture cố định 30ms.

Ma trận: 20 màn hình và 13 thao tác, Chromium desktop 1440×900 và mobile emulation
390×844. Mỗi case/phiên bản: 5 mẫu + 1 warmup; trace/video/ảnh chỉ warmup; chạy
tuần tự một worker. Đo navigation→required rendered state +2 RAF và actual DOM
event→target state +2 RAF. Bảng riêng load/action, median/p95, trạng thái chức năng,
lỗi JS/console/HTTP, kèm dữ liệu gốc và giới hạn mô phỏng. Không gọi đây là INP,
không suy diễn parser/OCR/backend thật. Xem `frontend/performance/browser/README.md`.
