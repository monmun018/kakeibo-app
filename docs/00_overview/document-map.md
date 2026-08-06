# Bản Đồ Tài Liệu

## Mục đích

- Ghi lại vị trí canonical của từng nhóm tài liệu.
- Giữ khả năng truy vết sau khi bỏ cấu trúc song ngữ và tổ chức lại `docs`.
- Giúp review nhanh một file mới nên được đặt ở đâu.

## Tài liệu canonical

### Sản phẩm và nghiệp vụ

- [Tổng quan domain](../10_product/domain/domain-overview.md)
- [Bản đồ capability](../10_product/domain/capability-map.md)
- [Thuật ngữ domain](../10_product/domain/domain-terms.md)
- [Quy tắc ledger](../10_product/business-rules/ledger-rules.md)
- [Khoảng trống và giới hạn sản phẩm](../10_product/business-rules/product-gaps-and-known-limitations.md)
- [Điều hướng và UX cốt lõi](../10_product/workflows/navigation-and-core-ux.md)
- [Calendar](../10_product/workflows/calendar.md)
- [Import giao dịch](../10_product/workflows/transaction-import.md)
- [Receipt OCR](../10_product/workflows/receipt-ocr.md)
- [Roadmap và phạm vi tương lai](../10_product/roadmap/roadmap-and-future-scope.md)
- [Đề xuất redesign Receipt OCR](../10_product/roadmap/receipt-ocr-redesign-proposal.md)

### Kỹ thuật và kiến trúc

- [Tổng quan hệ thống](../20_engineering/architecture/system-overview.md)
- [Kiến trúc backend hiện tại](../20_engineering/architecture/current-backend-architecture.md)
- [Bản đồ package và bounded context](../20_engineering/backend/backend-package-and-context-map.md)
- [Thiết kế ledger và transactions](../20_engineering/backend/ledger-and-transactions-design.md)
- [Technical debt của receipt và import](../20_engineering/backend/receipt-and-imports-technical-debt.md)
- [Frontend và điều hướng](../20_engineering/frontend/frontend-and-navigation.md)
- [Dashboard actionable overview](../20_engineering/frontend/dashboard-actionable-overview-spec.md)
- [API import giao dịch](../20_engineering/api/transaction-import-api.md)
- [API và xử lý Receipt OCR](../20_engineering/api/receipt-ocr-api-and-processing.md)

### Vận hành và tiêu chuẩn

- [Deployment, observability và security](../30_operations/deployment-observability-and-security.md)
- [Tiêu chuẩn repository](../40_standards/README.md)

## Mapping cấu trúc gần nhất

| Vị trí cũ | Hành động | Vị trí canonical mới |
|---|---|---|
| `docs/vi/00_overview` | MOVE | `docs/00_overview` |
| `docs/vi/10_business/domain-overview.md` | MOVE | `docs/10_product/domain/domain-overview.md` |
| `docs/vi/10_business/glossary` | MOVE | `docs/10_product/domain` |
| `docs/vi/10_business/use-cases/capability-map.md` | MOVE | `docs/10_product/domain/capability-map.md` |
| `docs/vi/10_business/use-cases/*roadmap*` | MOVE | `docs/10_product/roadmap` |
| `docs/vi/10_business/business-rules` | MOVE | `docs/10_product/business-rules` |
| `docs/vi/10_business/workflows` | MOVE | `docs/10_product/workflows` |
| `docs/vi/20_technical/{architecture,backend,frontend,api}` | MOVE | `docs/20_engineering` |
| `docs/vi/20_technical/operations` | MOVE | `docs/30_operations` |
| `docs/rule` | MOVE + TRANSLATE | `docs/40_standards` |
| `docs/vi/90_archive` | MOVE | `docs/90_archive` |
| `docs/en` | DELETE | Nội dung canonical được giữ trong cây tài liệu tiếng Việt |
| `docs/superpowers` | DELETE | Plan/spec cũ chỉ còn trong Git history |
| `docs/.DS_Store` | DELETE | Không áp dụng |

## Quy tắc phân loại file mới

- Hành vi người dùng, business rule, workflow và roadmap → `10_product`.
- Kiến trúc, API và thiết kế triển khai → `20_engineering`.
- Runbook deployment, observability và security → `30_operations`.
- Policy bắt buộc cho repository → `40_standards`.
- Tài liệu lịch sử còn giá trị truy vết nhưng không còn hiệu lực → `90_archive`.
- Checklist hoặc plan tạm thời không được coi là tài liệu canonical.

## Tài liệu liên quan

- [Tổng quan tài liệu](README.md)
- [Điểm vào tài liệu](../README.md)
