# Bản Đồ Tài Liệu

## Mục đích
- Theo dõi cách các tài liệu cũ được chuyển đổi sang cấu trúc tài liệu mới.
- Giúp việc review tài liệu và kiểm tra diff dễ dàng hơn.
- Giữ khả năng truy vết từ tài liệu cũ sang tài liệu mới trước khi archive hoặc xóa.

## Phạm vi
- Bao phủ các file trước đây nằm dưới `docs/architecture`, `docs/`, và `docs/guideline`.
- Ghi lại file nào được giữ, gộp, tách, lưu trữ, hoặc xóa.

## Tập Tài Liệu Canonical

### Nghiệp vụ
- [domain-overview.md](../10_business/domain-overview.md)
- [capability-map.md](../10_business/use-cases/capability-map.md)
- [roadmap-and-future-scope.md](../10_business/use-cases/roadmap-and-future-scope.md)
- [ledger-rules.md](../10_business/business-rules/ledger-rules.md)
- [product-gaps-and-known-limitations.md](../10_business/business-rules/product-gaps-and-known-limitations.md)
- [navigation-and-core-ux.md](../10_business/workflows/navigation-and-core-ux.md)
- [calendar.md](../10_business/workflows/calendar.md)
- [transaction-import.md](../10_business/workflows/transaction-import.md)
- [receipt-ocr.md](../10_business/workflows/receipt-ocr.md)
- [domain-terms.md](../10_business/glossary/domain-terms.md)

### Kỹ thuật
- [system-overview.md](../20_technical/architecture/system-overview.md)
- [current-backend-architecture.md](../20_technical/architecture/current-backend-architecture.md)
- [backend-package-and-context-map.md](../20_technical/backend/backend-package-and-context-map.md)
- [ledger-and-transactions-design.md](../20_technical/backend/ledger-and-transactions-design.md)
- [receipt-and-imports-technical-debt.md](../20_technical/backend/receipt-and-imports-technical-debt.md)
- [frontend-and-navigation.md](../20_technical/frontend/frontend-and-navigation.md)
- [dashboard-actionable-overview-spec.md](../20_technical/frontend/dashboard-actionable-overview-spec.md)
- [transaction-import-api.md](../20_technical/api/transaction-import-api.md)
- [receipt-ocr-api-and-processing.md](../20_technical/api/receipt-ocr-api-and-processing.md)
- [deployment-observability-and-security.md](../20_technical/operations/deployment-observability-and-security.md)

## Ánh Xạ Từ Tài Liệu Cũ Sang Mới

| Tài liệu cũ | Phân loại | Hành động | Tài liệu canonical mới |
|---|---|---|---|
| `docs/architecture/00-overview.md` | Technical overview | MERGE | [system-overview.md](../20_technical/architecture/system-overview.md) |
| `docs/architecture/01-key-architectural-decisions.md` | Technical architecture | MERGE | [system-overview.md](../20_technical/architecture/system-overview.md) |
| `docs/architecture/02-high-level-architecture.md` | Technical architecture | MERGE | [system-overview.md](../20_technical/architecture/system-overview.md) |
| `docs/architecture/03-contexts-and-services.md` | Mixed overview | SPLIT | [domain-overview.md](../10_business/domain-overview.md), [system-overview.md](../20_technical/architecture/system-overview.md) |
| `docs/architecture/04-frontend.md` | Mixed UX + technical | SPLIT | [navigation-and-core-ux.md](../10_business/workflows/navigation-and-core-ux.md), [frontend-and-navigation.md](../20_technical/frontend/frontend-and-navigation.md) |
| `docs/architecture/05-auth-identity.md` | Mixed business + technical | SPLIT | [capability-map.md](../10_business/use-cases/capability-map.md), [system-overview.md](../20_technical/architecture/system-overview.md), [current-backend-architecture.md](../20_technical/architecture/current-backend-architecture.md) |
| `docs/architecture/06-ledger-service.md` | Mixed business + technical | SPLIT | [domain-overview.md](../10_business/domain-overview.md), [ledger-rules.md](../10_business/business-rules/ledger-rules.md), [ledger-and-transactions-design.md](../20_technical/backend/ledger-and-transactions-design.md) |
| `docs/architecture/07-notification-service.md` | Future technical design | MERGE | [roadmap-and-future-scope.md](../10_business/use-cases/roadmap-and-future-scope.md), [system-overview.md](../20_technical/architecture/system-overview.md) |
| `docs/architecture/08-communication-patterns.md` | Technical architecture | MERGE | [system-overview.md](../20_technical/architecture/system-overview.md) |
| `docs/architecture/09-security-overview.md` | Technical operations | MERGE | [deployment-observability-and-security.md](../20_technical/operations/deployment-observability-and-security.md) |
| `docs/architecture/10-observability-monitoring.md` | Technical operations | MERGE | [deployment-observability-and-security.md](../20_technical/operations/deployment-observability-and-security.md) |
| `docs/architecture/11-deployment-cicd.md` | Technical operations | MERGE | [deployment-observability-and-security.md](../20_technical/operations/deployment-observability-and-security.md) |
| `docs/architecture/12-evolution-roadmap.md` | Business roadmap | MERGE | [roadmap-and-future-scope.md](../10_business/use-cases/roadmap-and-future-scope.md), [product-gaps-and-known-limitations.md](../10_business/business-rules/product-gaps-and-known-limitations.md) |
| `docs/architecture/13-repository-structure.md` | Technical repository structure | MERGE | [backend-package-and-context-map.md](../20_technical/backend/backend-package-and-context-map.md), [current-backend-architecture.md](../20_technical/architecture/current-backend-architecture.md) |
| `docs/architecture/14-suica-pdf-import.md` | Mixed workflow + API design | SPLIT | [transaction-import.md](../10_business/workflows/transaction-import.md), [transaction-import-api.md](../20_technical/api/transaction-import-api.md), [receipt-and-imports-technical-debt.md](../20_technical/backend/receipt-and-imports-technical-debt.md) |
| `docs/architecture/15-navigation-ux-spec-v1.md` | Business UX | SPLIT | [navigation-and-core-ux.md](../10_business/workflows/navigation-and-core-ux.md), [frontend-and-navigation.md](../20_technical/frontend/frontend-and-navigation.md) |
| `docs/architecture/16-calendar-phases.md` | Mixed UX + API | SPLIT | [calendar.md](../10_business/workflows/calendar.md), [ledger-and-transactions-design.md](../20_technical/backend/ledger-and-transactions-design.md) |
| `docs/architecture/17-transactions-rapid-capture-ux-spec.md` | Business UX | MERGE | [navigation-and-core-ux.md](../10_business/workflows/navigation-and-core-ux.md) |
| `docs/architecture/18-transactions-rapid-mode-implementation-plan.md` | Frontend implementation plan | MERGE | [frontend-and-navigation.md](../20_technical/frontend/frontend-and-navigation.md) |
| `docs/architecture/19-receipt-ocr-official-spec.md` | Mixed feature spec + technical design | SPLIT | [receipt-ocr.md](../10_business/workflows/receipt-ocr.md), [receipt-ocr-api-and-processing.md](../20_technical/api/receipt-ocr-api-and-processing.md), [receipt-and-imports-technical-debt.md](../20_technical/backend/receipt-and-imports-technical-debt.md) |
| `docs/architecture/20-ledger-first-implementation-plan.md` | Mixed business rules + technical rollout | SPLIT | [ledger-rules.md](../10_business/business-rules/ledger-rules.md), [ledger-and-transactions-design.md](../20_technical/backend/ledger-and-transactions-design.md) |
| `docs/architecture/21-transactions-core-spec.md` | Mixed domain + technical design | SPLIT | [domain-overview.md](../10_business/domain-overview.md), [ledger-rules.md](../10_business/business-rules/ledger-rules.md), [ledger-and-transactions-design.md](../20_technical/backend/ledger-and-transactions-design.md) |
| `docs/architecture/22-backend-ddd-package-map.md` | Technical backend design | MERGE | [backend-package-and-context-map.md](../20_technical/backend/backend-package-and-context-map.md), [current-backend-architecture.md](../20_technical/architecture/current-backend-architecture.md) |
| `docs/architecture/23-ddd-cutover-runbook.md` | Technical rollout/runbook | MERGE | [deployment-observability-and-security.md](../20_technical/operations/deployment-observability-and-security.md) |
| `docs/architecture/24-current-backend-architecture.md` | Technical backend design | KEEP then MOVE | [current-backend-architecture.md](../20_technical/architecture/current-backend-architecture.md), [receipt-and-imports-technical-debt.md](../20_technical/backend/receipt-and-imports-technical-debt.md) |
| `docs/architecture/task_list.md` | Execution log / rollout checklist | ARCHIVE | archive only |
| `docs/chuc-nang-chua-hoan-thien.md` | Product status / mixed debt | SPLIT | [product-gaps-and-known-limitations.md](../10_business/business-rules/product-gaps-and-known-limitations.md), [receipt-and-imports-technical-debt.md](../20_technical/backend/receipt-and-imports-technical-debt.md) |
| `docs/danh-sach-chuc-nang.md` | Business capabilities | MERGE | [capability-map.md](../10_business/use-cases/capability-map.md), [domain-overview.md](../10_business/domain-overview.md) |
| `docs/guideline/button-interaction-and-micro-interaction-guideline.md` | Frontend guideline | KEEP then MOVE | [frontend-and-navigation.md](../20_technical/frontend/frontend-and-navigation.md) |
| `docs/guideline/prod-deploy-scripts-guide.md` | Operations guide | KEEP then MOVE | [deployment-observability-and-security.md](../20_technical/operations/deployment-observability-and-security.md) |
| `docs/.DS_Store` | Finder artifact | DELETE | none |

## Ghi chú
- `KEEP then MOVE` nghĩa là tài liệu cũ có giá trị nhưng không còn là vị trí canonical nữa.
- `SPLIT` nghĩa là file cũ chứa cả nội dung nghiệp vụ lẫn kỹ thuật và đã được tách có chủ đích.
- Tài liệu lịch sử vẫn được giữ ở `docs/en/90_archive/old-docs`, trừ các file nhiễu rõ ràng như `.DS_Store`.

## Tài liệu liên quan
- [README.md](README.md)
- [README.md](../10_business/README.md)
- [README.md](../20_technical/README.md)
