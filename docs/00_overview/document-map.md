# Bản đồ tài liệu

## Tra cứu theo việc cần làm

| Việc cần làm | Tài liệu bắt đầu |
| --- | --- |
| Hiểu domain, thuật ngữ và phạm vi sản phẩm | [Domain overview](../10_product/domain/domain-overview.md), [Capability map](../10_product/domain/capability-map.md), [Domain terms](../10_product/domain/domain-terms.md) |
| Kiểm tra quy tắc ledger hoặc giới hạn sản phẩm | [Ledger rules](../10_product/business-rules/ledger-rules.md), [Gaps and limitations](../10_product/business-rules/product-gaps-and-known-limitations.md) |
| Hiểu luồng màn hình và nghiệp vụ | [Product workflows](../10_product/README.md) |
| Sửa backend hoặc ranh giới kiến trúc | [Backend architecture](../20_engineering/README.md), [Architecture change checklist](../40_standards/backend/architecture-change-checklist.md) |
| Sửa frontend, BFF, UI hoặc API | [Frontend policy and verification](../40_standards/frontend/architecture-and-verification-policy.md), [Engineering index](../20_engineering/README.md) |
| Sửa database hoặc migration | [Database and migration policy](../40_standards/backend/database-and-migration-policy.md) |
| Triển khai hoặc xử lý sự cố | [Operations index](../30_operations/README.md) |
| Tìm quyết định hoặc kế hoạch cũ | [Archive index](../90_archive/README.md) |

## Tài liệu canonical và hiện hành

### Sản phẩm và nghiệp vụ — `10_product/`

- Domain: [overview](../10_product/domain/domain-overview.md), [capability map](../10_product/domain/capability-map.md), [terms](../10_product/domain/domain-terms.md).
- Quy tắc: [ledger rules](../10_product/business-rules/ledger-rules.md), [gaps and known limitations](../10_product/business-rules/product-gaps-and-known-limitations.md).
- Luồng người dùng: [navigation and core UX](../10_product/workflows/navigation-and-core-ux.md), [calendar](../10_product/workflows/calendar.md), [mail import](../10_product/workflows/mail-import.md), [transaction import](../10_product/workflows/transaction-import.md), [receipt OCR](../10_product/workflows/receipt-ocr.md).
- Proposal và phạm vi tương lai: [roadmap](../10_product/roadmap/roadmap-and-future-scope.md), [product README](../10_product/README.md).

### Kỹ thuật — `20_engineering/`

- Hệ thống/backend: [system overview](../20_engineering/architecture/system-overview.md), [current backend architecture](../20_engineering/architecture/current-backend-architecture.md), [backend target design](../20_engineering/architecture/backend-long-term-design.md).
- Giao dịch: [target transaction design](../20_engineering/backend/transactions-target-design.md); [ledger and transactions design](../20_engineering/backend/ledger-and-transactions-design.md) là historical.
- Frontend: [frontend and navigation](../20_engineering/frontend/frontend-and-navigation.md), [source organization](../20_engineering/frontend/source-organization.md), [color system](../20_engineering/frontend/color-system.md).
- API: [Orval generation](../20_engineering/api/orval-generation.md), [transaction import](../20_engineering/api/transaction-import-api.md), [receipt OCR](../20_engineering/api/receipt-ocr-api-and-processing.md).
- Đề xuất CSV gần đây: [CSV preset design](../20_engineering/backend/csv-import-preset-design.md) — proposal, chưa phải contract được chấp nhận.
- Xem [engineering index](../20_engineering/README.md) để biết ranh giới và trạng thái chi tiết hơn.

### Vận hành và quy tắc — `30_operations/`, `40_standards/`

- [Deployment, observability and security runbook](../30_operations/deployment-observability-and-security.md).
- [Incident reports](../30_operations/incident-reports/README.md) ghi nhận sự cố cụ thể; chúng bổ trợ nhưng không thay thế runbook.
- [Repository standards index](../40_standards/README.md) là nguồn chuẩn cho rule phát triển; [AGENT-RULES.md](../../AGENT-RULES.md) quản lý vòng đời Issue/Project/PR.

## Trạng thái của tài liệu tham chiếu

| Tài liệu | Trạng thái | Cách dùng |
| --- | --- | --- |
| `architecture/system-overview.md` | Canonical | Mô hình runtime và topology cấp hệ thống |
| `architecture/current-backend-architecture.md` | Current | Snapshot code và boundary đang có |
| `architecture/backend-long-term-design.md` | Target | Quyết định đích cho thay đổi kiến trúc mới |
| `backend/transactions-target-design.md` | Target | Contract đích cho semantics giao dịch tài chính |
| `backend/backend-package-and-context-map.md` | Reference snapshot | Tra cứu cấu trúc package tại thời điểm ghi |
| `backend/receipt-and-imports-technical-debt.md` | Reference | Debt và giới hạn cần cân nhắc |
| `backend/receipt-ocr-end-to-end-redesign.md` | Proposal/reference | Thiết kế đề xuất; kiểm tra trạng thái chấp nhận trước khi dùng làm contract |
| `backend/ledger-and-transactions-design.md` | Historical | Rationale ledger-first cũ |
| `architecture/backend-modular-monolith-architecture.md` | Historical | Rationale modular monolith cũ |
| `backend/receipt-ocr-detailed-design.md` | Superseded | Xem thiết kế thay thế được liên kết trong tài liệu |

## Tài liệu chuyển sang lưu trữ

Các kế hoạch/spec/report đã hoàn tất được chuyển nguyên trạng; hai tài liệu PayPay gần đây được giữ trong nhóm kỹ thuật/vận hành vì còn hữu ích cho công việc hiện tại. Ánh xạ:

| Vị trí cũ | Vị trí hiện tại | Lý do |
| --- | --- | --- |
| `docs/superpowers/plans/*.md` | `docs/90_archive/superpowers/plans/*.md` | Kế hoạch thực thi đã lưu để tra cứu lịch sử, không phải hướng dẫn hiện hành |
| `docs/superpowers/specs/*.md` ngoại trừ hai tài liệu PayPay 2026-11-16 | `docs/90_archive/superpowers/specs/*.md` | Spec của các đợt đã hoàn tất được giữ để truy vết quyết định |
| `docs/superpowers/sdd/*.md` | `docs/90_archive/superpowers/sdd/*.md` | Báo cáo hoàn tất công việc được lưu cùng hồ sơ lịch sử |
| `2026-11-16-paypay-csv-auto-detect-design.md` | `docs/20_engineering/backend/csv-import-preset-design.md` | Giữ proposal gần đây ở nhóm thiết kế kỹ thuật; trạng thái proposal được ghi rõ |
| `2026-11-16-paypay-csv-import-incident-report.md` | `docs/30_operations/incident-reports/paypay-csv-import-2026-11-16.md` | Đưa báo cáo sự cố gần đây vào nhóm vận hành để dễ tìm |

README trong từng thư mục archive là mục lục cho các hồ sơ đã chuyển. Tài liệu chủ đề đang được liên kết từ product/engineering giữ nguyên vị trí và được phân loại ở đây.

## Quy tắc đặt tài liệu mới

- Hành vi người dùng, domain, business rule và workflow → `10_product/`.
- Thiết kế triển khai, kiến trúc và API → `20_engineering/`.
- Runbook, deployment và observability → `30_operations/`.
- Rule bắt buộc áp dụng xuyên repository → `40_standards/`.
- Kế hoạch/spec/report đã hoàn tất hoặc tài liệu đã hết hiệu lực nhưng cần lưu vết → `90_archive/`.
- Proposal chưa được chấp nhận phải ghi rõ trạng thái proposal và liên kết tới quyết định nếu có.
- Mỗi nhóm chỉ có một nguồn canonical cho cùng một chủ đề; README/map dùng để dẫn đường, không sao chép nội dung policy.

## Liên quan

- [Tổng quan tài liệu](README.md)
- [Cổng vào tài liệu](../README.md)
