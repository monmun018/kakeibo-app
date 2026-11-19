# Tiêu Chuẩn Repository (Single Source of Truth)

## Mục đích

- Đây là **nguồn chuẩn trung tâm (Single Source of Truth)** cho toàn bộ quy tắc phát triển, thiết kế UI/UX, kiến trúc, bảo mật và quy trình Git/PR của repository Kakeibo.
- `AGENTS.md` đóng vai trò điểm vào tóm tắt cho developer và AI agent; chi tiết quy tắc của từng miền nằm duy nhất tại các tài liệu được liệt kê dưới đây.
- `AGENT-RULES.md` quy định vòng đời Issue / Project / PR và điều phối worker (`tools/agy-worker`).

## Quy tắc Git & Quy trình Issue / PR

- [Quy tắc đặt tên branch](git/branch-naming-policy.md)
- [Quy tắc commit message](git/commit-message-policy.md)
- [Quy trình Issue, Project và PR](../../AGENT-RULES.md#2-issue-and-project-lifecycle) — kết hợp [PR template](../../.github/pull_request_template.md), [workflow kiểm tra liên kết Issue](../../.github/workflows/pr-issue-link.yml) (`Require Closes issue reference`) và script cục bộ `tools/check_pr_issue_link.py`.

## Quy tắc Backend

- [Chuẩn Java coding style](backend/java-coding-style.md) — Spotless, Checkstyle, mốc mềm 120 cột, Javadoc/`Step N` và runner advisory `tools/review_java_style.py`.
- [Quy tắc đặt tên package và class backend](backend/package-and-class-naming-policy.md) — Pragmatic Layered DDD + CQRS, ranh giới context và import hygiene cho JDK types.
- [Quy tắc database và Flyway migration](backend/database-and-migration-policy.md) — đặt tên `V<n>__*.sql`, PostgreSQL 18 `uuidv7()`, data ownership và rollout/Testcontainers.
- [Checklist thay đổi kiến trúc backend](backend/architecture-change-checklist.md) — checklist review khi thay đổi boundary, contract, persistence hoặc concurrency.

## Quy tắc Frontend

- [Ngôn ngữ thiết kế UI/UX](frontend/ui-ux-language-policy.md) — consumer vs operational mode, hierarchy, typography (`14px` desktop nav, `15-16px` touch/a11y, `18px+` heading/hero) và anti-pattern.
- [Thành phần UI dùng chung và đa ngôn ngữ (i18n)](frontend/shared-ui-and-i18n-policy.md) — bắt buộc tái sử dụng `components/ui/*` (`Button`, `TextField`, `SelectField`, `TextareaField`, `EmptyState`, `TransactionRow`, v.v.) và đối ứng đủ 3 ngôn ngữ `en` / `ja` / `vi` qua `useI18n()`.
- [Thông báo và phản hồi](frontend/notification-policy.md) — toast-first qua `NotificationProvider` / `useNotification()` và quy tắc giữ thông báo inline.
- [Bảng dữ liệu](frontend/data-table-policy.md) — khi nào dùng bảng thay cho feed/list, layout, sort, bulk action và accessibility.
- [Kiến trúc boundary, BFF và kiểm thử frontend](frontend/architecture-and-verification-policy.md) — feature barrel `index.ts`, thin App Router pages, luồng BFF, Orval client và checklist `typecheck`, `lint`, `prettier`, `test`, `build`.

## Quy tắc OCR Service (`ocr-service`)

- [Quy tắc OCR service](ocr-service/ocr-service-policy.md) — PEP 8, type annotations, giao thức chống rò rỉ dữ liệu training/eval, quản lý artifact và `pytest`.

## Quy tắc Bảo mật, Dữ liệu cá nhân & Vận hành

- [Quy tắc bảo mật, secret và dữ liệu kiểm thử](security/privacy-and-test-data-policy.md) — cấm commit PII/dữ liệu tài chính thật, bắt buộc dùng synthetic fixtures, quản lý secret và ranh giới auth BFF.
- [Deployment, observability và security](../../knowledge/operations/deployment-and-security.md) — runbook triển khai, TLS/Nginx, Redis/PostgreSQL, secret runtime và Prometheus/Loki.

## Tài liệu kỹ thuật tham chiếu (Knowledge Base)

- [Kakeibo Knowledge Base](../../knowledge/README.md) — cổng vào tri thức theo chức năng.
- [Frontend & BFF](../../knowledge/architecture/frontend-and-bff.md) — tổ chức source frontend, hệ thống màu, điều hướng và sinh client Orval/OpenAPI.
- [Kiến trúc Backend](../../knowledge/architecture/backend-architecture.md) — ranh giới 7 bounded contexts và giao thức ghi tài chính.

## Kiểm tra tự động và CI tương ứng

| Miền / Quy tắc | Công cụ / Test tự động | CI Workflow / Vị trí |
| --- | --- | --- |
| PR Issue Linking (`Closes #<n>`) | `python3 tools/check_pr_issue_link.py` | `.github/workflows/pr-issue-link.yml` (`Require Closes issue reference`) |
| Backend Style, Architecture & Contracts | `cd backend && ./gradlew check` (`spotlessCheck`, `checkstyleMain`, `checkstyleTest`, `checkApiContractSourceHygiene`, ArchUnit `ArchitectureRulesTest` / `NamingConventionTest` / `MailImportArchitectureTest`, JUnit & Testcontainers) | `.github/workflows/backend-java-style.yml` |
| Backend Java Readability (Advisory) | `python3 tools/review_java_style.py` | Chạy thủ công / PR review |
| Frontend Typecheck, Lint, Format & Build | `cd frontend && npm run typecheck`, `npm run lint`, `npx prettier --check <files>`, `npm run build` | Checklist trước PR |
| Frontend Boundaries, Shared UI, i18n & Auth | `cd frontend && npm test` (`frontend-source-boundaries.test.ts`, `shared-ui-adoption.test.ts`, `i18n-translations.test.ts`, `auth-source-audit.test.ts`, `production-deployment-audit.test.ts`) | Checklist trước PR (và `production-infrastructure-check.yml` cho observability/infra) |
| OCR Service & Anti-leakage Protocol | `cd ocr-service && pytest` (`tests/test_jp_training_data.py`, v.v.) | Checklist trước PR |
| Standards Index & Link Integrity | `python3 -m unittest tools/tests/test_standards_docs.py` | Checklist trước PR |

## Thứ tự đọc

1. Đọc mục lục này (hoặc bắt đầu từ `AGENTS.md`).
2. Đọc toàn bộ policy thuộc miền đang thay đổi trước khi thiết kế hoặc viết code.
3. Chỉ đọc tài liệu kỹ thuật ở `20_engineering` / `30_operations` khi cần chi tiết triển khai hoặc vận hành.
4. Khi có mâu thuẫn, tài liệu policy trong `docs/40_standards/` được ưu tiên hơn ghi chú lịch sử hay proposal cũ.
