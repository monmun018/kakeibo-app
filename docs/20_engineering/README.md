# Kỹ Thuật Và Kiến Trúc

## Mục đích
- Ghi lại thiết kế hệ thống theo định hướng triển khai.
- Giữ kiến trúc, ranh giới package, hành vi API, vận hành, và technical debt trong một cấu trúc nhất quán.

## Phạm vi
- Kiến trúc
- Thiết kế kỹ thuật backend và frontend
- Hành vi định hướng API
- Technical debt ảnh hưởng đáng kể đến chất lượng kiến trúc

## Hướng dẫn thư mục
- `architecture`
  - Kiến trúc cấp hệ thống và kiến trúc backend hiện tại.
- `backend`
  - Sơ đồ package backend, thiết kế ledger/transactions, và phân tích debt.
- `frontend`
  - Kiến trúc frontend, ghi chú triển khai điều hướng, và các UI spec kỹ thuật.
- `api`
  - Hành vi API và xử lý cho các flow chính.

## Thứ tự đọc
1. [system-overview.md](architecture/system-overview.md)
2. [current-backend-architecture.md](architecture/current-backend-architecture.md)
3. [dashboard-actionable-overview-spec.md](frontend/dashboard-actionable-overview-spec.md)
4. Đọc thêm backend/API khi cần.

## Tài liệu liên quan
- [Sản phẩm và nghiệp vụ](../10_product/README.md)
- [Vận hành hệ thống](../30_operations/README.md)
- [Bản đồ tài liệu](../00_overview/document-map.md)
- [Thiết kế đích cho giao dịch](backend/transactions-target-design.md)
- [Quy tắc đặt tên package và class backend](../40_standards/backend/package-and-class-naming-policy.md)
