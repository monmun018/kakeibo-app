# Sản Phẩm Và Nghiệp Vụ

## Mục đích
- Mô tả sản phẩm từ góc nhìn người dùng và domain.
- Giữ business rules, workflow, thuật ngữ, và trạng thái sản phẩm tách biệt khỏi chi tiết triển khai.

## Phạm vi
- Tổng quan domain
- Capability map hướng người dùng
- Business rules và các giới hạn sản phẩm đã biết
- Workflow cốt lõi và ngữ nghĩa UX
- Glossary của domain

## Hướng dẫn thư mục
- `business-rules`
  - Business rules, policy, khoảng trống sản phẩm, và giới hạn đã biết.
- `workflows`
  - Luồng người dùng đầu cuối như navigation, calendar, import, và receipt OCR.
- `domain`
  - Tổng quan domain, capability và thuật ngữ dùng chung.
- `roadmap`
  - Đề xuất thiết kế sản phẩm và phạm vi tương lai.

## Thứ tự đọc
1. [Tổng quan domain](domain/domain-overview.md)
2. [Bản đồ capability](domain/capability-map.md)
3. Các tài liệu workflow trong `workflows/`
4. Các business rule trong `business-rules/`

## Tài liệu liên quan
- [Kỹ thuật và kiến trúc](../20_engineering/README.md)
- [Bản đồ tài liệu](../00_overview/document-map.md)
