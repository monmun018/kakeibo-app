# Tài liệu Kakeibo

> Cổng vào tài liệu dự án. Chọn theo việc bạn cần làm; mỗi chủ đề có README dẫn tới nội dung liên quan.

## Tìm nhanh

| Tôi cần… | Bắt đầu tại |
| --- | --- |
| Hiểu sản phẩm, nghiệp vụ hoặc luồng người dùng | [Sản phẩm và nghiệp vụ](10_product/README.md) |
| Thay đổi code, API hoặc kiến trúc | [Tiêu chuẩn repository](40_standards/README.md), sau đó [Kỹ thuật và kiến trúc](20_engineering/README.md) |
| Triển khai, theo dõi hệ thống hoặc xử lý vận hành | [Vận hành hệ thống](30_operations/README.md) |
| Tìm tài liệu theo chủ đề hoặc xác định tài liệu nào đang có hiệu lực | [Bản đồ tài liệu](00_overview/document-map.md) |
| Tra cứu quyết định, kế hoạch hoặc báo cáo lịch sử | [Kho lưu trữ](90_archive/README.md) |

## Cấu trúc

- `00_overview/`: cách đọc, trạng thái tài liệu và bản đồ tra cứu.
- `10_product/`: domain, business rules, workflow và roadmap sản phẩm.
- `20_engineering/`: kiến trúc, backend, frontend và API.
- `30_operations/`: deployment, observability và runbook.
- `40_standards/`: quy tắc bắt buộc cho repository; xem mục lục trước khi thay đổi code.
- `90_archive/`: tài liệu lịch sử được giữ để truy vết; không dùng làm hướng dẫn hiện hành.

## Quy tắc chọn nguồn

- README của mỗi nhóm là mục lục; nội dung chi tiết nằm trong tài liệu được liên kết.
- Quy tắc phát triển hiện hành lấy từ `40_standards/`; quy trình Issue/PR lấy từ `AGENT-RULES.md`.
- `current` mô tả trạng thái triển khai; `target` mô tả hướng đích; `proposal` là đề xuất chưa mặc định được chấp nhận.
- Tài liệu trong `90_archive/` chỉ cung cấp bối cảnh lịch sử.
