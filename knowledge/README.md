# Kakeibo Knowledge Base

> Nguồn tri thức chính thức (Single Source of Truth) về kiến trúc, nghiệp vụ từng chức năng và vận hành của **kakeibo-app**, được tổ chức theo chức năng và đối chiếu trực tiếp với mã nguồn thực tế.
>
> - Quy chuẩn code, UI/UX, Git và bảo mật áp dụng xuyên repo nằm tại [docs/40_standards/README.md](../docs/40_standards/README.md).
> - Hồ sơ lịch sử (plans/specs/legacy docs) nằm tại [docs/90_archive/README.md](../docs/90_archive/README.md).
> - Mục lục điều hướng dạng Wiki nằm tại [_Sidebar.md](_Sidebar.md).

## Tra cứu nhanh theo tác vụ

| Tôi cần… | Bắt đầu tại |
| --- | --- |
| Hiểu topology runtime (Next.js BFF, Redis, Spring Boot, PostgreSQL, MongoDB, RabbitMQ, OCR) | [Tổng quan hệ thống](architecture/system-overview.md) |
| Hiểu kiến trúc Backend (7 bounded contexts, DDD/CQRS, ArchUnit, Flyway) | [Kiến trúc Backend](architecture/backend-architecture.md) |
| Hiểu Frontend, BFF proxy, bảo mật CSRF/origin, Orval API, màu sắc & điều hướng | [Frontend & BFF](architecture/frontend-and-bff.md) |
| Hiểu luồng đăng nhập, Trusted Browser Session, Redis lock & Step-up Re-auth | [Auth & Sessions](features/auth-and-sessions.md) |
| Hiểu quy tắc sổ cái (Accounts, Categories, Transactions, Transfers, Safe Deletion) | [Ledger & Transactions](features/ledger-and-transactions.md) |
| Hiểu Ngân sách, Lịch, Dashboard và Reporting đa tiền tệ | [Budgets & Reporting](features/budgets-and-reporting.md) |
| Hiểu nhập sao kê PDF (Suica), Preset CSV (PayPay/Kakeibo) và MUFG Direct | [Statement Import](features/statement-import.md) |
| Hiểu Mail Import (Gmail forwarding + Mercari/Merpay) | [Mail Import](features/mail-import.md) |
| Hiểu Receipt OCR (Backend + `ocr-service` PaddleOCR + CatBoost JP KIE) | [Receipt OCR](features/receipt-ocr.md) |
| Hiểu Notification Inbox & Realtime SSE | [Notifications & Realtime](features/notifications-and-realtime.md) |
| Hiểu Export CSV/XLSX và Backup/Restore JSON ZIP | [Data Portability](features/data-portability.md) |
| Triển khai production, giám sát (Prometheus/Loki/Grafana) hoặc xoay secret/TLS | [Deployment & Security](operations/deployment-and-security.md) |
| Xem sự cố đã xảy ra và bài học rút ra | [Incidents](operations/incidents.md) |
| Xem giới hạn hiện tại, nợ kỹ thuật và định hướng tương lai | [Roadmap & Gaps](operations/roadmap-and-gaps.md) |
| Tra cứu thuật ngữ domain thống nhất | [Glossary](glossary.md) |

## Danh mục đầy đủ

### Kiến trúc (`architecture/`)
- [Tổng quan hệ thống](architecture/system-overview.md) — Runtime topology, hạ tầng và ranh giới thành phần.
- [Kiến trúc Backend](architecture/backend-architecture.md) — Modular monolith Spring Boot 4 / Java 25, 7 bounded contexts và giao thức ghi tài chính.
- [Frontend & BFF](architecture/frontend-and-bff.md) — Next.js App Router, BFF allowlist/CSRF, Orval, IA & hệ thống màu.

### Chức năng (`features/`)
- [Auth & Sessions](features/auth-and-sessions.md) — Identity, Trusted Browser Sessions, Refresh Rotation, Step-up Re-auth & thu hồi phiên (bao gồm sơ đồ sequence [#269](https://github.com/monmun018/kakeibo-app/issues/269)).
- [Ledger & Transactions](features/ledger-and-transactions.md) — Accounts, Categories, Transactions, Transfers, Archive & Safe Deletion.
- [Budgets & Reporting](features/budgets-and-reporting.md) — Budgets, cảnh báo ngưỡng 80%/100%, Calendar, Dashboard & FX Reporting.
- [Statement Import](features/statement-import.md) — PDF Statement (Suica), Preset CSV (PayPay, Kakeibo Export) và MUFG Direct Bank CSV + Rules.
- [Mail Import](features/mail-import.md) — Forwarding alias Gmail, Mercari/Merpay parser và hàng đợi duyệt ứng viên.
- [Receipt OCR](features/receipt-ocr.md) — Upload đa tài sản, `ocr-service` (`jp-receipt-v1` PaddleOCR + CatBoost KIE), duyệt draft và đối chiếu bounding box.
- [Notifications & Realtime](features/notifications-and-realtime.md) — Durable Notification Inbox (90 ngày) và nền tảng Realtime SSE dùng chung.
- [Data Portability](features/data-portability.md) — Export CSV/XLSX bất đồng bộ và Full JSON ZIP Backup/Restore.

### Vận hành & Định hướng (`operations/`)
- [Deployment & Security](operations/deployment-and-security.md) — Topology PoC, CI/CD GHCR + Jenkins, Prometheus/Loki/Grafana và runbook bảo mật.
- [Incidents](operations/incidents.md) — Tổng hợp sự cố vận hành và nguyên nhân gốc.
- [Roadmap & Gaps](operations/roadmap-and-gaps.md) — Giới hạn sản phẩm, nợ kỹ thuật kiến trúc và phạm vi tương lai.

### Tham chiếu chung
- [Glossary](glossary.md) — Định nghĩa thuật ngữ domain thống nhất.

## Quy ước bảo trì Knowledge

1. Mỗi trang nội dung trong `knowledge/` (trừ `README.md` và `_Sidebar.md`) bắt buộc có YAML frontmatter (`title`, `category`, `status`, `verified_against`, `last_verified`).
2. Mọi thay đổi kiến trúc, hợp đồng API hoặc luồng nghiệp vụ chính phải cập nhật trang chức năng tương ứng trong cùng PR.
3. Chạy `python3 -m unittest tools/tests/test_standards_docs.py tools/tests/test_knowledge_docs.py` sau khi sửa tài liệu để đảm bảo không có link gãy hoặc trang mồ côi.
