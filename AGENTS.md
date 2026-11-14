# Repository Guidelines

## Project Structure & Module Organization
- `backend/`: Single-module Spring Boot 4 / Java 25 app. Main code under `src/main/java/kakeibo` with top-level packages `api`, `bootstrap`, `contexts`, `platform`, and `sharedkernel`; Flyway migrations are in `src/main/resources/db/migration`.
- `frontend/`: Next.js App Router + TypeScript + Tailwind. Entry at `src/app`, tests in `src/__tests__`.
- `ocr-service/`: FastAPI + PaddleOCR image OCR service used by receipt OCR workflows.
- `docs/`: Vietnamese canonical docs organized by purpose: `00_overview`, `10_product`, `20_engineering`, `30_operations`, `40_standards`, and `90_archive`.

## Build, Test, and Development Commands
- Backend: `cd backend && ./gradlew spotlessApply` to sort imports and normalize trailing whitespace/EOF newlines, `./gradlew spotlessCheck checkstyleMain checkstyleTest` to verify static style rules, `./gradlew check` for full verification, `./gradlew build`, `./gradlew test`, and `./gradlew bootRun`.
- Frontend: `cd frontend && npm ci`, then `npm run dev`, `npm run build`, `npm run start`, `npm run typecheck` (TypeScript type-check), `npm run lint` (ESLint), `npm test` (Vitest).
- OCR service: `cd ocr-service && python3 -m venv .venv && source .venv/bin/activate && pip install -r requirements.txt && uvicorn app.main:app --host 0.0.0.0 --port 8000`.
- For separate local backend and frontend processes, point the Next.js BFF to Spring with `INTERNAL_API_BASE_URL=http://localhost:8080`. Set matching `BFF_SHARED_SECRET` values on both sides. For local image OCR, set `RECEIPT_OCR_IMAGE_ADAPTER=self-host` and `RECEIPT_OCR_IMAGE_ADAPTER_URL=http://localhost:8000/ocr/image` on the backend when running the OCR service on port 8000.

## Coding Style & Naming Conventions
- Java: follow [docs/40_standards/backend/java-coding-style.md](docs/40_standards/backend/java-coding-style.md) as the canonical standard. Mechanical rules (4-space indent, no tabs, same-line `{`, one statement per line, explicit non-redundant imports) are enforced by Checkstyle (`checkstyleMain` / `checkstyleTest`), while Spotless handles import ordering, trailing whitespace, and EOF newlines without reformatting Java bodies. Use 120 columns as a soft guide (no hard CI line/method/file length limit; both single-line and vertical argument layouts are valid). Package `kakeibo.*`, prefer constructor injection and Spring stereotypes, and keep bounded-context/layer boundaries clear under `contexts/*` and `platform`/`sharedkernel`.
- Java Javadoc & Code Comments:
  - Document application contracts and non-obvious invariants, side effects, or ordering constraints. Follow the [Java style guide](docs/40_standards/backend/java-coding-style.md#5-javadoc-và-quy-ước-step-n) for Javadoc, step comments, and meaningful literals.
- TypeScript/React: 2-space indent, PascalCase components/types, camelCase state/handlers. Mark client components with `"use client"`. Favor typed helpers and Tailwind utilities.
- Frontend typography rule: keep desktop sidebar/navigation labels at 14px by default, with 15-16px reserved for touch-first navigation or explicit accessibility modes. Reserve 18px+ text for page titles, prominent values, or intentional hero/header hierarchy.
- Frontend notification rule: use `NotificationProvider` / `useNotification()` for transient success and informational feedback. Keep inline alerts only for field/form validation, section-scoped load/save failures, or persistent recovery states that must stay attached to the current screen region.
- Frontend data table rule: follow `docs/40_standards/frontend/data-table-policy.md` before adding or changing table-like screens. Use tables only when comparison, sorting/filtering, bulk actions, inline review, or export are central to the workflow; otherwise prefer feed/list rhythm for consumer finance screens.
- Python (`ocr-service`): PEP 8, typed functions where practical, small focused modules.
- Config: Environment variables in UPPER_SNAKE_CASE; never hardcode secrets.

## Testing Guidelines
- Backend: JUnit 5 via Gradle. Place tests under `src/test/java`; mirror package paths. Prefer integration coverage around API contracts, projections/events, and persistence adapters.
- Frontend: Tests run with Vitest + Testing Library (`npm test`). Keep tests as `*.test.ts` or `*.test.tsx` under `src/__tests__` or feature-local folders.
- Prioritize auth, ledger/transaction/account/budget mutations, receipt/import workflows, and error handling; add regression tests before fixes.

## Commit & Pull Request Guidelines
- Commits follow `docs/40_standards/git/commit-message-policy.md`: use Conventional Commit style such as `type(scope): summary` in present tense (e.g., `feat(api): add ledger DTOs`).
- Branches follow `docs/40_standards/git/branch-naming-policy.md`: use `<type>/<scope>-<short-description>` in lowercase kebab-case (for example, `feat/frontend-budget-editor`).
- PRs: include a summary, linked issues, testing notes (`./gradlew test`, `npm run typecheck`, `npm run lint`, `npm test`, relevant manual steps), screenshots/GIFs for UI changes, and call out migrations or config impacts.

## Security & Configuration Tips
- Backend defaults: `DB_URL` (`jdbc:postgresql://localhost:5432/kakeibo`), `DB_USER`/`DB_PASSWORD` (`kakeibo`), RabbitMQ settings (`RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `RABBITMQ_VHOST`), JWT settings (`JWT_SECRET`, `JWT_EXP_SECONDS`, `JWT_REFRESH_EXP_SECONDS`), and receipt OCR settings (`RECEIPT_OCR_*`).
- Flyway is enabled; always ship migration files with schema changes.
- Frontend: store local server-side BFF settings in `frontend/.env.local`; never commit tokens or secrets.
- GitHub Actions runs PR checks and publishes images to GHCR. Jenkins manages production releases using the checked-in Compose manifests. See the [deployment runbook](docs/30_operations/deployment-observability-and-security.md).

## Issue, Project, and pull request workflow

Follow the [Issue and Project lifecycle](AGENT-RULES.md#2-issue-and-project-lifecycle) for implementation. Use the Issue for scope and decisions, the Project for status, and the PR for the diff, verification, and rollout impact. Before merge, confirm the PR closes the correct issue and that `Require Closes issue reference` passes.

Direct implementation and native skills are valid. Read the worker sections of [AGENT-RULES.md](AGENT-RULES.md) when using `tools/agy-worker`.
