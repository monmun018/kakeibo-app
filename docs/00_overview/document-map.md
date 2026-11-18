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
- [Thiết kế UI/UX ngân hàng liên kết](../10_product/proposals/bank-integration-ui-ux-design.md)

### Kỹ thuật và kiến trúc

- [Tổng quan hệ thống](../20_engineering/architecture/system-overview.md)
- [Kiến trúc backend hiện tại](../20_engineering/architecture/current-backend-architecture.md)
- [Thiết kế backend dài hạn](../20_engineering/architecture/backend-long-term-design.md)
- [Thiết kế transactions đích](../20_engineering/backend/transactions-target-design.md)
- [Frontend và điều hướng](../20_engineering/frontend/frontend-and-navigation.md)
- [Dashboard actionable overview](../20_engineering/frontend/dashboard-actionable-overview-spec.md)
- [API import giao dịch](../20_engineering/api/transaction-import-api.md)
- [API và xử lý Receipt OCR](../20_engineering/api/receipt-ocr-api-and-processing.md)

### Tài liệu reference, historical và superseded

- **Reference snapshot:** [Bản đồ package và bounded context](../20_engineering/backend/backend-package-and-context-map.md)
- **Reference:** [Technical debt của receipt và import](../20_engineering/backend/receipt-and-imports-technical-debt.md)
- **Reference:** [Kết quả React Profiler trước/sau PR #186](../20_engineering/frontend/render-profiler-pr186.md)
- **Reference:** [So sánh Playwright browser trước/sau PR #186](../20_engineering/frontend/browser-comparison-pr186.md)
- **Reference:** [Đo sâu render/load và CPU trace sau PR #186](../20_engineering/frontend/deep-profile-pr186.md)
- **Reference proposal:** [Receipt OCR End-to-End Redesign](../20_engineering/backend/receipt-ocr-end-to-end-redesign.md)
- **Historical:** [Thiết kế ledger và transactions](../20_engineering/backend/ledger-and-transactions-design.md)
- **Historical:** [Kiến trúc modular monolith cũ](../20_engineering/architecture/backend-modular-monolith-architecture.md)
- **Superseded:** [Thiết kế Receipt OCR chi tiết](../20_engineering/backend/receipt-ocr-detailed-design.md)

## Inventory tài liệu kiến trúc backend

| Tài liệu | Trạng thái | Quyền hạn |
| --- | --- | --- |
| `architecture/system-overview.md` | canonical | Mô hình runtime và topology cấp hệ thống |
| `architecture/current-backend-architecture.md` | current | Snapshot code và dependency boundary hiện tại |
| `architecture/backend-long-term-design.md` | target/canonical | Quyết định kiến trúc cho thay đổi mới |
| `backend/transactions-target-design.md` | target/canonical | Semantics và financial write/read contract của transaction |
| `backend/backend-package-and-context-map.md` | reference snapshot | Tra cứu layout tại một thời điểm |
| `backend/receipt-and-imports-technical-debt.md` | reference | Debt và giới hạn cần cân nhắc |
| `backend/receipt-ocr-end-to-end-redesign.md` | reference proposal | Thiết kế proposal của Receipt OCR |
| `backend/ledger-and-transactions-design.md` | historical | Rationale ledger-first cũ |
| `architecture/backend-modular-monolith-architecture.md` | historical | Rationale modular monolith cũ |
| `backend/receipt-ocr-detailed-design.md` | superseded | Thiết kế Receipt OCR đã được thay thế |

### Vận hành và tiêu chuẩn

- [Deployment, observability và security](../30_operations/deployment-observability-and-security.md)
- [Tiêu chuẩn repository (Single Source of Truth)](../40_standards/README.md) — mục lục đầy đủ mọi policy về Git, Backend, Frontend, OCR Service và Privacy/Security.
- [Checklist thay đổi kiến trúc backend](../40_standards/backend/architecture-change-checklist.md)

## Quy tắc phân loại file mới

- Hành vi người dùng, business rule, workflow và roadmap → `10_product`.
- Kiến trúc, API và thiết kế triển khai → `20_engineering`.
- Runbook deployment, observability và security → `30_operations`.
- Policy bắt buộc cho repository → `40_standards`.
- Tài liệu lịch sử còn giá trị truy vết nhưng không còn hiệu lực → `90_archive`.
- Checklist hoặc plan tạm thời không được coi là tài liệu canonical.
- Tài liệu reference/superseded chỉ dùng để tra cứu hoặc truy vết; không dùng làm contract cho thay đổi mới.

## Tài liệu liên quan

- [Tổng quan tài liệu](README.md)
- [Điểm vào tài liệu](../README.md)
