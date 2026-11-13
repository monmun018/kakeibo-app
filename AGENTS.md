# Repository Guidelines

## Project Structure & Module Organization
- `backend/`: Single-module Spring Boot 4 / Java 25 app. Main code under `src/main/java/kakeibo` with top-level packages `api`, `bootstrap`, `contexts`, `platform`, and `sharedkernel`; Flyway migrations are in `src/main/resources/db/migration`.
- `frontend/`: Next.js App Router + TypeScript + Tailwind. Entry at `src/app`, tests in `src/__tests__`.
- `ocr-service/`: FastAPI + PaddleOCR image OCR service used by receipt OCR workflows.
- `docs/`: Vietnamese canonical docs organized by purpose: `00_overview`, `10_product`, `20_engineering`, `30_operations`, `40_standards`, and `90_archive`.

## Build, Test, and Development Commands
- Backend: `cd backend && ./gradlew spotlessApply` to sort imports and normalize trailing whitespace/EOF newlines, `./gradlew spotlessCheck checkstyleMain checkstyleTest` to verify static style rules, `./gradlew check` for full verification, `./gradlew build`, `./gradlew test`, and `./gradlew bootRun`.
- Frontend: `cd frontend && npm install` once, then `npm run dev`, `npm run build`, `npm run start`, `npm run lint` (TypeScript type-check), `npm test` (Vitest).
- OCR service: `cd ocr-service && python3 -m venv .venv && source .venv/bin/activate && pip install -r requirements.txt && uvicorn app.main:app --host 0.0.0.0 --port 8000`.
- Run backend and frontend in separate terminals; point UI to API with `NEXT_PUBLIC_API_BASE_URL`. For local OCR integration, set `RECEIPT_OCR_IMAGE_ADAPTER=remote` and ensure `RECEIPT_OCR_IMAGE_ADAPTER_URL` (backend) matches the OCR service endpoint.

## Coding Style & Naming Conventions
- Java: follow [docs/40_standards/backend/java-coding-style.md](docs/40_standards/backend/java-coding-style.md) as the canonical standard. Mechanical rules (4-space indent, no tabs, same-line `{`, one statement per line, explicit non-redundant imports) are enforced by Checkstyle (`checkstyleMain` / `checkstyleTest`), while Spotless handles import ordering, trailing whitespace, and EOF newlines without reformatting Java bodies. Pre-existing 2-space indented files are temporarily exempted for `Indentation` only in `backend/config/checkstyle/suppressions.xml`; remove a file's suppression when converting it to 4-space indentation. Use 120 columns as a soft guide (no hard CI line/method/file length limit; both single-line and vertical argument layouts are valid). Package `kakeibo.*`, prefer constructor injection and Spring stereotypes, and keep bounded-context/layer boundaries clear under `contexts/*` and `platform`/`sharedkernel`.
- Java Javadoc & Code Comments:
  - Every public class, interface, enum, and record must have Javadoc describing the responsibility, abstraction, or boundary the type owns.
  - Every non-trivial public/protected method and constructor must have Javadoc describing the contract callers need to know.
  - Package-private/private methods and constructors require Javadoc when they contain business rules, side effects, transaction/locking, concurrency, non-obvious mapping, or orchestration that needs explanation.
  - Prioritize intent, contract, invariant, side effect, and constraint; do not repeat the type/method name or implementation.
  - Use `@param`, `@return`, and `@throws` only when they provide information the signature/type system does not already express.
  - An override whose contract is unchanged may use `{@inheritDoc}` or omit Javadoc when the supertype contract is complete.
  - Obvious getters/setters/accessors, Lombok-generated members, and record accessors need no separate Javadoc unless they add a contract.
  - Structured Step-by-Step Flow: Use numbered step comments (`// Step 1: ...`, `// Step 2: ...`) when the execution order is semantically significant (e.g., lock -> deadline check -> I/O -> state commit) or needs a stable anchor for review/documentation; prefer blank lines or well-named helper methods when the sequence is already self-explanatory.
  - Eliminate Magic Numbers & Literals: Avoid unexplained numeric literals, regex capture group indices (such as `group(1)`, `group(2)`), bitwise constants, or status codes. Assign them to descriptively named local variables and provide explicit comments documenting their semantic meaning and format (e.g. `String yearGroup = matcher.group(1); // Group 1: Year (YYYY)`).
- TypeScript/React: 2-space indent, PascalCase components/types, camelCase state/handlers. Mark client components with `"use client"`. Favor typed helpers and Tailwind utilities.
- Frontend typography rule: keep desktop sidebar/navigation labels at 14px by default, with 15-16px reserved for touch-first navigation or explicit accessibility modes. Reserve 18px+ text for page titles, prominent values, or intentional hero/header hierarchy.
- Frontend notification rule: use `NotificationProvider` / `useNotification()` for transient success and informational feedback. Keep inline alerts only for field/form validation, section-scoped load/save failures, or persistent recovery states that must stay attached to the current screen region.
- Frontend data table rule: follow `docs/40_standards/frontend/data-table-policy.md` before adding or changing table-like screens. Use tables only when comparison, sorting/filtering, bulk actions, inline review, or export are central to the workflow; otherwise prefer feed/list rhythm for consumer finance screens.
- Python (`ocr-service`): PEP 8, typed functions where practical, small focused modules.
- Config: Environment variables in UPPER_SNAKE_CASE; never hardcode secrets.

## Testing Guidelines
- Backend: JUnit 5 via Gradle. Place tests under `src/test/java`; mirror package paths. Prefer integration coverage around API contracts, projections/events, and persistence adapters.
- Frontend: Tests run with Vitest + Testing Library (`npm test`). Keep tests as `*.test.tsx` under `src/__tests__` or feature-local folders.
- Prioritize auth, ledger/transaction/account/budget mutations, receipt/import workflows, and error handling; add regression tests before fixes.

## Commit & Pull Request Guidelines
- Commits follow `docs/40_standards/git/commit-message-policy.md`: use Conventional Commit style such as `type(scope): summary` in present tense (e.g., `feat(api): add ledger DTOs`).
- Branches follow `docs/40_standards/git/branch-naming-policy.md`: use `<type>/<scope>-<short-description>` in lowercase kebab-case (for example, `feat/frontend-budget-editor`).
- PRs: include a summary, linked issues, testing notes (`./gradlew test`, `npm run lint`, `npm test`, relevant manual steps), screenshots/GIFs for UI changes, and call out migrations or config impacts.

## Security & Configuration Tips
- Backend defaults: `DB_URL` (`jdbc:postgresql://localhost:5432/kakeibo`), `DB_USER`/`DB_PASSWORD` (`kakeibo`), RabbitMQ settings (`RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `RABBITMQ_VHOST`), JWT settings (`JWT_SECRET`, `JWT_EXP_SECONDS`, `JWT_REFRESH_EXP_SECONDS`), and receipt OCR settings (`RECEIPT_OCR_*`).
- Flyway is enabled; always ship migration files with schema changes.
- Frontend: use `frontend/.env.local` for `NEXT_PUBLIC_API_BASE_URL`; never commit tokens or secrets.
- Jenkins owns build and deployment orchestration; `docker-compose.yml` and `docker-compose.prod.yml` remain the checked-in runtime manifests.

## Cross-provider orchestration

Before non-trivial implementation work, read and follow `./AGENT-RULES.md`.

Project-specific rules in this `AGENTS.md` remain authoritative for architecture,
conventions, testing, and repository-specific constraints.

Use the GitHub Issue and Kakeibo Project item as the workflow source of truth:
set the Project item to `In progress` before coding, record progress on the Issue,
open a PR with `Closes #<issue-number>`, set the item to `In review` when review
is requested, and confirm
the merged Issue/Project state is closed/`Done`. Log every milestone and material
change on the corresponding Issue; Issue #106 is the current workflow record.

Use `AGENT-RULES.md` for Codex ↔ optional worker orchestration behavior. Direct
Codex implementation and native skills are valid alternatives to the optional
`tools/agy-worker` path. Before requesting review or merge, check the PR links
the Issue, includes the required closing syntax, states verification results,
and calls out migrations, configuration changes, and remaining risks. The
`Require Closes issue reference` workflow check must pass before merge.
