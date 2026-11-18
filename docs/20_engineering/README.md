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
  - Thiết kế backend, transaction và technical debt; [CSV preset design](backend/csv-import-preset-design.md) hiện là proposal.
- `frontend`
  - Kiến trúc frontend, ghi chú triển khai điều hướng, các UI spec kỹ thuật, và báo cáo đo hiệu năng ([React Profiler](frontend/render-profiler-pr186.md), [Playwright browser](frontend/browser-comparison-pr186.md), [deep CDP profile](frontend/deep-profile-pr186.md)).
- `api`
  - Hành vi API và xử lý cho các flow chính.

## Thứ tự đọc
1. [system-overview.md](architecture/system-overview.md)
2. [current-backend-architecture.md](architecture/current-backend-architecture.md)
3. [backend-long-term-design.md](architecture/backend-long-term-design.md)
4. [dashboard-actionable-overview-spec.md](frontend/dashboard-actionable-overview-spec.md)
5. Đọc thêm backend/API khi cần.

## Quyền hạn tài liệu backend

- `architecture/current-backend-architecture.md` mô tả code đang có.
- `architecture/backend-long-term-design.md` mô tả quyết định đích và là nguồn chuẩn cho thay đổi kiến trúc mới.
- `backend/transactions-target-design.md` là contract đích cho semantics của financial transaction.
- Package snapshot, thiết kế feature và technical debt chỉ là reference khi tài liệu ghi rõ trạng thái.
- Tài liệu historical/superseded giữ lại để truy vết, không dùng làm nguồn thiết kế mới.
- Plan/spec theo từng đợt đã hoàn tất nằm trong [kho lưu trữ](../90_archive/superpowers/README.md); proposal còn hữu ích được giữ tại chủ đề và phải ghi rõ trạng thái.
- Trước khi đổi boundary, đọc [checklist thay đổi kiến trúc backend](../40_standards/backend/architecture-change-checklist.md).

## Tài liệu liên quan
- [Sản phẩm và nghiệp vụ](../10_product/README.md)
- [Vận hành hệ thống](../30_operations/README.md)
- [Bản đồ tài liệu](../00_overview/document-map.md)
- [Thiết kế đích cho giao dịch](backend/transactions-target-design.md)
- [Quy tắc đặt tên package và class backend](../40_standards/backend/package-and-class-naming-policy.md)
