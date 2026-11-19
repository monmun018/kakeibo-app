# Repository Guidelines

## Project Structure & Module Organization
- `backend/`: Single-module Spring Boot 4 / Java 25 app under `src/main/java/kakeibo` (`api`, `bootstrap`, `contexts`, `platform`, `sharedkernel`); Flyway migrations live in `src/main/resources/db/migration`.
- `frontend/`: Next.js App Router + TypeScript + Tailwind under `src/` (`app`, `features`, `components/ui`, `i18n`, `auth`, `backend`, `lib`, `__tests__`).
- `ocr-service/`: FastAPI + PaddleOCR + JP KIE Python service (`app/`, `training/`, `tests/`).
- `knowledge/`: Feature-driven Vietnamese Knowledge Base (`architecture/`, `features/`, `operations/`, `glossary.md`, `_Sidebar.md`) — single source of truth for system architecture, product/feature workflows, and production runbooks.
- `docs/`: Repository standards (`40_standards/`) and historical archive (`90_archive/`).
- `tools/`: Repo automation scripts (`agy-worker`, `check_pr_issue_link.py`, `review_java_style.py`) and their tests (`tools/tests/`).

## Build, Test, and Development Commands
- **Backend**: `cd backend && ./gradlew spotlessApply` (import sorting & trailing whitespace/EOF), `./gradlew spotlessCheck checkstyleMain checkstyleTest`, `./gradlew check` (full style + ArchUnit + API hygiene + JUnit/Testcontainers verification), `./gradlew test`, `./gradlew bootRun`.
- **Frontend**: `cd frontend && npm ci`, `npm run dev`, `npm run typecheck`, `npm run lint`, `npx prettier --check <changed-files>`, `npm test`, `npm run build`, `npm run api:generate:check` (when backend OpenAPI changes).
- **OCR service**: `cd ocr-service && python3 -m venv .venv && source .venv/bin/activate && pip install -r requirements.txt && uvicorn app.main:app --host 0.0.0.0 --port 8000`; run `pytest` for tests.
- **Local multi-process wiring**: point Next.js BFF to Spring with `INTERNAL_API_BASE_URL=http://localhost:8080` and matching `BFF_SHARED_SECRET`. For local image OCR, set `RECEIPT_OCR_IMAGE_ADAPTER=self-host` and `RECEIPT_OCR_IMAGE_ADAPTER_URL=http://localhost:8000/ocr/image` on the backend.

## Canonical Standards (Single Source of Truth)
All detailed coding, UI/UX, architecture, Git, and privacy rules live in [docs/40_standards/README.md](docs/40_standards/README.md). Do not duplicate or diverge from those policies; follow the domain standards below before changing code:

- **Backend**:
  - [java-coding-style.md](docs/40_standards/backend/java-coding-style.md) — mechanical formatting (Spotless/Checkstyle), 120-col soft guide, Javadoc/`Step N`, and `tools/review_java_style.py`.
  - [package-and-class-naming-policy.md](docs/40_standards/backend/package-and-class-naming-policy.md) — Pragmatic Layered DDD + CQRS, ArchUnit boundaries, and JDK import hygiene (`checkApiContractSourceHygiene`).
  - [database-and-migration-policy.md](docs/40_standards/backend/database-and-migration-policy.md) — Flyway `V<n>__*.sql` migrations, PostgreSQL 18 `uuidv7()`, context data ownership, and Testcontainers verification.
  - [architecture-change-checklist.md](docs/40_standards/backend/architecture-change-checklist.md) — required review checklist for boundary, contract, persistence, or concurrency changes.
- **Frontend**:
  - [ui-ux-language-policy.md](docs/40_standards/frontend/ui-ux-language-policy.md) — consumer finance vs operational screen modes, visual hierarchy, and typography (`14px` desktop nav, `15-16px` touch/a11y, `18px+` headings/hero).
  - [shared-ui-and-i18n-policy.md](docs/40_standards/frontend/shared-ui-and-i18n-policy.md) — mandatory reuse of `components/ui/*` primitives (`Button`/`buttonClassName`, `TextField`, `SelectField`, `TextareaField`, `EmptyState`, `TransactionRow`, etc.) and full 3-locale i18n parity (`en` / `ja` / `vi` via `useI18n()` and `src/i18n/locales/*.ts`, no hardcoded UI copy).
  - [notification-policy.md](docs/40_standards/frontend/notification-policy.md) — toast-first via `NotificationProvider` / `useNotification()`, inline alerts only for validation, section-scoped errors, or persistent recovery (`undo`).
  - [data-table-policy.md](docs/40_standards/frontend/data-table-policy.md) — feed/list default for consumer screens vs data tables for comparison/bulk review.
  - [architecture-and-verification-policy.md](docs/40_standards/frontend/architecture-and-verification-policy.md) — `features/<feature>/index.ts` barrel boundaries, thin App Router routes, BFF transport flow, Orval client, and verification gates (`typecheck`, `lint`, Prettier, `test`, `build`).
- **OCR Service (`ocr-service/`)**:
  - [ocr-service-policy.md](docs/40_standards/ocr-service/ocr-service-policy.md) — PEP 8, typed functions/schemas, training/eval anti-leakage protocol, artifact hygiene, and `pytest`.
- **Security, Privacy & Test Fixtures**:
  - [privacy-and-test-data-policy.md](docs/40_standards/security/privacy-and-test-data-policy.md) — never commit real personal financial data, receipts, emails, or secrets; use synthetic fixtures only and follow server-only BFF auth boundaries. See [deployment-and-security.md](knowledge/operations/deployment-and-security.md) for production runbooks.

## Testing Priorities
- Prioritize regression coverage around auth, ledger/transaction/account/budget mutations, receipt/import workflows, and error handling; add regression tests before fixes.
- Run `python3 -m unittest tools/tests/test_standards_docs.py tools/tests/test_knowledge_docs.py` when editing standards or knowledge documentation.

## Git, Issue, Project & PR Workflow
- Branch naming: [branch-naming-policy.md](docs/40_standards/git/branch-naming-policy.md) (`<type>/<scope>-<short-description>` in lowercase kebab-case).
- Commit messages: [commit-message-policy.md](docs/40_standards/git/commit-message-policy.md) (`<type>(<scope>): <summary>` in present tense).
- Issue, Project & PR lifecycle: follow [AGENT-RULES.md](AGENT-RULES.md#2-issue-and-project-lifecycle) and [.github/pull_request_template.md](.github/pull_request_template.md). Every PR must include `Closes #<issue-number>` so `Require Closes issue reference` passes.
- Worker delegation: direct implementation and native skills are valid; read the worker sections of [AGENT-RULES.md](AGENT-RULES.md) before using `tools/agy-worker`.
