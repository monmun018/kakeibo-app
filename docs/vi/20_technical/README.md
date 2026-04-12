# Tài Liệu Kỹ Thuật

## Mục đích
- Ghi lại thiết kế hệ thống theo định hướng triển khai.
- Giữ kiến trúc, ranh giới package, hành vi API, vận hành, và technical debt trong một cấu trúc nhất quán.

## Phạm vi
- Kiến trúc
- Thiết kế kỹ thuật backend và frontend
- Hành vi định hướng API
- Deployment, security, observability, và vận hành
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
- `operations`
  - Deployment, security, observability, và ghi chú mức runbook.

## Thứ tự đọc
1. [system-overview.md](architecture/system-overview.md)
2. [current-backend-architecture.md](architecture/current-backend-architecture.md)
3. [dashboard-actionable-overview-spec.md](frontend/dashboard-actionable-overview-spec.md)
4. Đọc thêm backend/API/operations khi cần

## Tài liệu liên quan
- [README.md](../10_business/README.md)
- [document-map.md](../00_overview/document-map.md)
- [transactions-target-design.md](backend/transactions-target-design.md)
