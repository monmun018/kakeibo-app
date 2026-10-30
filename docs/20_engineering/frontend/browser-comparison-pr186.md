# Playwright trước/sau PR #186

**Cập nhật 2026-10-30:** [Lượt đo sâu 30 cặp xen kẽ và CPU trace](deep-profile-pr186.md)
chưa xác nhận regression ổn định trên ba màn hình desktop từng có tín hiệu chậm.
Bảng dưới giữ nguyên kết quả lượt 5 mẫu; xem báo cáo mới để đánh giá kết luận.

## Phạm vi và thiết lập

- Trước: `5d54e8a8aa9990887684714fbfa87f4d8abf159f`; sau: `abfee211dc9db27786167fc3ab1d1c12e94cb47d`.
- Next.js 16.3.3 production, Webpack, React Compiler; Node 24.22.1, Chromium 140.0.7339.16. Build cả hai thành công. Turbopack bản trước lỗi font resolver nên dùng cùng Webpack cho cả hai.
- Desktop 1440×900; mobile emulation 390×844. Không throttle CPU/network. API fixture loopback trễ 30ms, BFF và Redis/auth thật ở local; không dùng backend/data production.
- 20 màn hình + 13 thao tác; 65 case áp dụng mỗi bản, 5 mẫu đo + 1 warmup/case. Mỗi mẫu có context sạch; chạy tuần tự một worker. 650 mẫu đo chính thức, chưa tính warmup/lượt kiểm tra thêm.
- Ảnh/trace/video chỉ ghi warmup, không ghi các mẫu đo.

## Tải màn hình

Median từ navigation start đến API cần thiết hoàn tất và trạng thái DOM yêu cầu xuất hiện, cộng hai RAF.

| Màn hình / thao tác    | Desktop trước → sau (ms) | Mobile trước → sau (ms) |
| ---------------------- | -----------------------: | ----------------------: |
| Đăng nhập              |                230 → 263 |               212 → 227 |
| Giao dịch              |                447 → 544 |               468 → 427 |
| Tạo giao dịch          |                421 → 544 |               409 → 386 |
| Tài khoản              |                359 → 407 |               349 → 324 |
| Ngân sách              |                378 → 469 |               394 → 327 |
| Lịch                   |                431 → 520 |               396 → 408 |
| Cài đặt                |                348 → 384 |               311 → 303 |
| Hồ sơ                  |                348 → 369 |               309 → 297 |
| Export                 |                362 → 392 |               357 → 336 |
| Backup                 |                293 → 330 |               266 → 313 |
| Import CSV             |                325 → 348 |               301 → 319 |
| Import PDF — chọn file |                358 → 362 |               317 → 323 |
| Lịch sử PDF            |                395 → 384 |               332 → 359 |
| Ngân hàng              |                392 → 377 |               342 → 349 |
| MUFG — import          |                362 → 361 |               312 → 331 |
| MUFG — quy tắc         |                374 → 354 |               338 → 342 |
| Mail import            |                392 → 394 |               362 → 360 |
| Lịch sử mail           |                362 → 394 |               323 → 346 |
| Receipt inbox          |                393 → 397 |               339 → 393 |
| Receipt detail         |                392 → 371 |               364 → 374 |

## Thao tác

Median từ DOM event thật đến target state, cộng hai RAF. Không đợi toàn bộ CSS animation kết thúc; không gọi đây là INP hay timestamp paint vật lý.

| Màn hình / thao tác            | Desktop trước → sau (ms) | Mobile trước → sau (ms) |
| ------------------------------ | -----------------------: | ----------------------: |
| Mở menu More (mobile)          |                        — |                 46 → 45 |
| Áp dụng lọc tài khoản          |                384 → 416 |               253 → 271 |
| Lưu tên hồ sơ                  |                141 → 143 |               126 → 126 |
| Đổi ngôn ngữ                   |                  40 → 46 |                 47 → 46 |
| Mở lịch sử phục hồi            |                  92 → 94 |                 78 → 79 |
| Export đến COMPLETED (fixture) |              4230 → 2237 |             4195 → 2207 |
| Mở form thêm tài khoản         |                  64 → 63 |                 45 → 45 |
| Lọc receipt Đã ghi             |                 97 → 103 |                 77 → 79 |
| CSV: upload → mapping          |                 96 → 122 |                 87 → 76 |
| PDF: tạo preview               |                110 → 110 |                 86 → 94 |
| Sửa nháp ngân sách             |                  51 → 54 |                 41 → 40 |
| Mở form quy tắc MUFG           |                  61 → 60 |                 45 → 45 |
| Đổi tháng lịch                 |                141 → 113 |                93 → 107 |

## Diễn giải

- Chưa thấy cải thiện đồng loạt sau refactor. Desktop giao dịch, tạo giao dịch và tài khoản chậm hơn trong cả lượt chính và lượt đảo thứ tự; số liệu còn ít nên chưa suy diễn thành regression trên production. Mobile các màn hình này lại nhanh hơn trong lượt chính.
- Ngân sách/lịch desktop đổi chiều ở lượt kiểm tra thêm: không nên kết luận từ riêng lượt chính.
- Menu, form, chọn ngôn ngữ và phần lớn thao tác ở mức chênh nhỏ. Đây là số đo mô tả trên máy thử, không phải kiểm định thống kê.
- Export giảm khoảng 2 giây trong fixture vì bản mới GET job ngay khi enabled, trong khi bản cũ đợi interval đầu tiên. Fixture chuyển COMPLETED ở lần GET status thứ hai. Đây là khác biệt lịch polling/quan sát trạng thái, **không chứng minh backend export chạy nhanh hơn hay React render rẻ hơn**. Cả hai dừng polling sau hoàn thành.
- Menu timing chỉ đo mở More; đổi route/quay lại là kiểm tra đúng hành vi sau đó. CSV timing chỉ đo upload→mapping; chọn file khác/reset là kiểm tra bổ sung. Ngân sách chỉ sửa nháp, không đo save.

## Kiểm tra đảo thứ tự

Chạy thêm 5 màn hình desktop theo thứ tự sau→trước, mỗi case 3 warmup + 5 mẫu. Số dưới vẫn biểu diễn trước→sau.

| Màn hình      | Median ms trước → sau |
| ------------- | --------------------: |
| Giao dịch     |             487 → 510 |
| Tạo giao dịch |             429 → 468 |
| Tài khoản     |             360 → 395 |
| Ngân sách     |             443 → 416 |
| Lịch          |             508 → 484 |

## Hành vi và xác minh

- 65/65 case mỗi bản có lượt xác minh cuối pass; mỗi bản có 1 skip chủ đích cho menu mobile trên desktop. Lượt chính trước: 63 pass, 2 lỗi selector CSV của harness, 1 skip. Đã scope input vào AppShell hoạt động và chạy lại CSV desktop/mobile: 2 pass đủ mẫu. Lượt chính sau: 65 pass, 1 skip. Lượt đảo thứ tự: 5/5 pass ở mỗi bản.
- Không phát hiện page exception, console error hoặc HTTP >=400 ở các lượt xác minh cuối. Kiểm tra filter/Apply, lưu hồ sơ, đổi ngôn ngữ, polling và dừng polling, mở dialog, upload/preview, reset và route-return đều pass trong phạm vi fixture.
- Review độc lập phát hiện marker loading quá rộng và tên thao tác mô tả quá khoảng đo. Đã siết trạng thái PDF/receipt/calendar, đợi response body, sửa nhãn thời gian trước lượt chính cuối. CSV sau đó được scope vào shell để tránh input ẩn trong HTML streaming.
- Nút thêm tài khoản ở header mobile thiếu accessible name khi text bị ẩn (có ở cả hai nguồn). Benchmark dùng nút Add new account trong nội dung; chưa sửa production.
- Không đo parser/OCR thật, DB mutation/import commit/restore/delete, delivery SSE hay zoom/rotate ảnh receipt. Fixture detail không có ảnh preview. Đây là ma trận đại diện, không phải kiểm thử mọi nhánh trên 37 file của PR.
- p95 với 5 mẫu là max. LCP/CLS/long-task/request-count của action row là thống kê vòng đời document, gồm setup/validation, không phải riêng action. Không đặt ngưỡng ms để gate CI.
- Vitest lượt trước: 1.023 pass/7 skip nhưng exit 1 do unhandled storage blocked trong protected-layout.test.tsx; chạy riêng cũng tái hiện. Không sửa production ngoài phạm vi để làm xanh suite.

## Artifacts và chạy lại

- Hướng dẫn: [browser harness](../../../frontend/performance/browser/README.md).
- Artifacts cục bộ: `frontend/artifacts/browser-comparison/comparison.md` (đủ median/p95); `comparison.json` (mọi sample/error/request); `comparison.html` (ảnh hai cột có lọc viewport).
- Mỗi case có `screen.png`, `trace.zip`, `video/*.webm`. CSV trước dùng bản rerun dưới `before/results/csv-rerun`; summary chọn bản mới nhất theo scenario/viewport. Lượt đảo nằm ở `reverse-before`, `reverse-after`.
- Các lượt đo giữ nguyên nguồn production. Bộ test được đóng gói riêng theo #190;
  các bản sửa/đề xuất production được theo dõi ở #187, #188 và #189.
