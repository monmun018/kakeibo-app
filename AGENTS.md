# Repository Guidelines

## Project Structure & Module Organization
- `backend/`: Single-module Spring Boot 3 / Java 21 app. Main code under `src/main/java/com/example/kakeibo` with top-level packages `api`, `bootstrap`, `contexts`, `platform`, and `sharedkernel`; Flyway migrations are in `src/main/resources/db/migration`.
- `frontend/`: Next.js App Router + TypeScript + Tailwind. Entry at `src/app`, tests in `src/__tests__`.
- `ocr-service/`: FastAPI + PaddleOCR image OCR service used by receipt OCR workflows.
- `tools/`: Repository-local operations/deploy CLI package (`kakeibo_ops`).
- `docs/`: Bilingual docs organized under `docs/en` and `docs/vi` (`00_overview`, `10_business`, `20_technical`, `90_archive`).

## Build, Test, and Development Commands
- Backend: `cd backend && ./gradlew build`, `./gradlew test`, `./gradlew bootRun`.
- Frontend: `cd frontend && npm install` once, then `npm run dev`, `npm run build`, `npm run start`, `npm run lint` (TypeScript type-check), `npm test` (Vitest).
- OCR service: `cd ocr-service && python3 -m venv .venv && source .venv/bin/activate && pip install -r requirements.txt && uvicorn app.main:app --host 0.0.0.0 --port 8000`.
- Ops tooling: `python3 -m pip install -e tools` then `kakeiboctl --help` (or `PYTHONPATH=tools/src python3 -m kakeibo_ops --help`).
- Run backend and frontend in separate terminals; point UI to API with `NEXT_PUBLIC_API_BASE_URL`. For local OCR integration, set `RECEIPT_OCR_IMAGE_ADAPTER=remote` and ensure `RECEIPT_OCR_IMAGE_ADAPTER_URL` (backend) matches the OCR service endpoint.

## Coding Style & Naming Conventions
- Java: 4-space indent, package `com.example.kakeibo.*`, prefer constructor injection and Spring stereotypes. Keep bounded-context and layer boundaries clear under `contexts/*` and shared cross-cutting concerns under `platform`/`sharedkernel`.
- TypeScript/React: 2-space indent, PascalCase components/types, camelCase state/handlers. Mark client components with `"use client"`. Favor typed helpers and Tailwind utilities.
- Frontend typography rule: keep desktop sidebar/navigation labels at 14px by default, with 15-16px reserved for touch-first navigation or explicit accessibility modes. Reserve 18px+ text for page titles, prominent values, or intentional hero/header hierarchy.
- Frontend notification rule: use `NotificationProvider` / `useNotification()` for transient success and informational feedback. Keep inline alerts only for field/form validation, section-scoped load/save failures, or persistent recovery states that must stay attached to the current screen region.
- Frontend data table rule: follow `docs/rule/frontend-data-table-policy.md` before adding or changing table-like screens. Use tables only when comparison, sorting/filtering, bulk actions, inline review, or export are central to the workflow; otherwise prefer feed/list rhythm for consumer finance screens.
- Python (`ocr-service`, `tools`): PEP 8, typed functions where practical, small focused modules.
- Config: Environment variables in UPPER_SNAKE_CASE; never hardcode secrets.

## Testing Guidelines
- Backend: JUnit 5 via Gradle. Place tests under `src/test/java`; mirror package paths. Prefer integration coverage around API contracts, projections/events, and persistence adapters.
- Frontend: Tests run with Vitest + Testing Library (`npm test`). Keep tests as `*.test.tsx` under `src/__tests__` or feature-local folders.
- Tools: `cd tools && pytest` for ops CLI/tests.
- Prioritize auth, ledger/transaction/account/budget mutations, receipt/import workflows, and error handling; add regression tests before fixes.

## Commit & Pull Request Guidelines
- Commits follow `docs/rule/commit-message-policy.md`: use Conventional Commit style such as `type(scope): summary` in present tense (e.g., `feat(api): add ledger DTOs`).
- Branches follow `docs/rule/branch-naming-policy.md`: use `<type>/<scope>-<short-description>` in lowercase kebab-case (for example, `feat/frontend-budget-editor`).
- PRs: include a summary, linked issues, testing notes (`./gradlew test`, `npm run lint`, `npm test`, relevant manual steps), screenshots/GIFs for UI changes, and call out migrations or config impacts.

## Security & Configuration Tips
- Backend defaults: `DB_URL` (`jdbc:postgresql://localhost:5432/kakeibo`), `DB_USER`/`DB_PASSWORD` (`kakeibo`), RabbitMQ settings (`RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `RABBITMQ_VHOST`), JWT settings (`JWT_SECRET`, `JWT_EXP_SECONDS`, `JWT_REFRESH_EXP_SECONDS`), and receipt OCR settings (`RECEIPT_OCR_*`).
- Flyway is enabled; always ship migration files with schema changes.
- Frontend: use `frontend/.env.local` for `NEXT_PUBLIC_API_BASE_URL`; never commit tokens or secrets.
- Local/prod orchestration is standardized on `docker-compose.yml`, `docker-compose.prod.yml`, and `tools/deploy.targets.yaml`.
