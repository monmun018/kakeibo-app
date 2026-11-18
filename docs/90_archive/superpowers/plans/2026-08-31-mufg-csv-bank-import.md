# MUFG CSV Bank Import Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement the approved MUFG Direct CSV import vertical slice from issue #116, including provider-aware accounts, CP932 parsing, preview/commit APIs, strict/flexible provenance, configurable rules, source dedupe, and the designed frontend workflow.

**Architecture:** Keep provider-specific parsing and orchestration inside `contexts.imports`; expose ledger behavior through existing application ports and store canonical source metadata in PostgreSQL. Add a Mongo-backed source registry behind an application port, reserving the complete selected batch before one PostgreSQL transaction and finalizing Mongo after commit. The frontend uses the existing App Router/BFF conventions and reads provider metadata from the backend.

**Tech Stack:** Spring Boot 4, Java 25, JPA/Flyway, MongoDB Java driver, PostgreSQL, Next.js App Router, TypeScript, Tailwind, Vitest, Testing Library, Docker Compose.

**Spec:** `docs/90_archive/superpowers/specs/2026-08-31-mufg-csv-bank-import-design.md`

## Global Constraints

- Parse Windows-31J/CP932 and exactly the nine MUFG Direct columns; do not infer account or currency from file name.
- Provider persistence uses explicit `SMALLINT` codes through a Java enum/converter; never JPA ordinal or PostgreSQL enum.
- Parser only parses/validates; Salary, Suica, PayPay, and Paidy recognition is configurable rule data, not parser keywords.
- Preview never writes ledger rows or reserves source documents.
- MongoDB is authoritative for immutable source payload and source dedupe; memo, file name, file hash, preview ID, import timestamp, and source row number are excluded from payload/hash.
- Reserve every selected identity before opening one PostgreSQL batch transaction; `ABORT` is all-or-nothing and foreign live reservations are retryable conflicts.
- Strict locks bank-controlled fields; enrichment keeps strict; confirmed bank-field edit transitions to flexible; reset restores Mongo source facts and strict mode.
- Enforce current-user ownership on every account, category, rule, transaction, preview, and source lookup.
- Follow repository Java Javadoc, frontend typography, notification, and data-table policies.
- Add regression/integration coverage for parser, rules, reservation concurrency, batch atomicity, provenance, reset, API contracts, and UI states.

---

### Task 1: Provider-aware account and source metadata foundation

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/ledger/account/domain/AccountProvider.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/account/domain/AccountProviderConverter.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/domain/source/BankSourceMode.java`
- Modify: existing account entity/application DTOs and account validation service
- Modify: existing transaction source metadata entity/read projection
- Create: `backend/src/main/resources/db/migration/V*__add_bank_provider_and_source_metadata.sql`
- Test: account/provider and source metadata integration tests mirroring existing account/transaction tests

**Interfaces:** `AccountProvider` exposes explicit code/key/allowed type/currency metadata; account commands accept nullable `providerCode`; transaction source views expose `providerCode`, `providerKey`, `sourceMode`, and `resetAvailable`.

- [x] Write failing tests for MUFG code 101, JPY/BANK validation, converter rejection of unknown codes, catalog metadata, source-mode persistence, and partial unique source-document reference.
- [x] Run the focused Gradle tests and confirm failure is caused by missing provider/source behavior.
- [x] Add the enum/converter, migration, entity fields, validation, and catalog projection with constructor injection and Javadocs.
- [x] Run focused tests, then existing account and transaction tests.
- [x] Commit `feat(imports): add bank provider and source metadata foundation`.

### Task 2: MUFG canonical model, hashing, and CP932 parser

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/imports/domain/mufg/MufgCsvRow.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/domain/mufg/MufgCsvPreviewItem.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/domain/mufg/MufgSourceNormalizer.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/infrastructure/csv/mufg/MufgCsvParser.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/infrastructure/csv/mufg/MufgCsvParseException.java`
- Test: `backend/src/test/java/kakeibo/contexts/imports/infrastructure/csv/mufg/MufgCsvParserTest.java` and canonicalizer tests with anonymized fixtures

**Interfaces:** `MufgCsvParser.parse(byte[])` returns ordered rows/warnings; canonicalizer returns versioned canonical JSON, SHA-256 row hash, and namespace document ID from user/account/provider; parser has no rule or persistence dependency.

- [x] Add failing tests for BOM/CP932, quoted commas, exact headers, non-zero-padded dates, amount direction, both/neither amount, direction mismatch, balance continuity, funds warnings, memo exclusion, normalization, and hash stability.
- [x] Run the parser tests and verify the expected red failures.
- [x] Implement minimal parser/canonicalizer using standard CSV handling already present or a narrowly scoped dependency; reject unsupported profile/rows with stable error codes.
- [x] Run parser tests and Spotless; preserve raw display values only in source payload while hashing canonical normalized values.
- [x] Commit `feat(imports): add MUFG CP932 parser and source identity`.

### Task 3: Configurable rule DSL and provider catalog/rule APIs

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/imports/domain/rules/BankImportRule.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/domain/rules/RuleConditionEvaluator.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/domain/rules/RuleAction.java`
- Create/modify: rule JPA entity/repository/application service/controller under `contexts/imports`
- Modify: account-provider controller to expose `GET /account-providers`
- Test: evaluator unit tests and rule API integration tests

**Interfaces:** Conditions are a bounded JSONB DSL over `summary`/`details` with whitelisted operators and bounded depth/value sizes; actions support category and transfer suggestions with `AUTO`/`SUGGEST`, priority, provider/account references, and ownership validation.

- [x] Write failing tests for NFKC/case/whitespace normalization, all/any/not, operator/depth limits, account-specific precedence, first valid action per kind, ownership/type validation, template copying, and no parser keyword special cases.
- [x] Run focused tests to confirm red.
- [x] Implement immutable rule evaluation and persistence; return stable `RULE_CONDITION_INVALID`/`RULE_REFERENCE_INVALID` errors and provider catalog from enum metadata.
- [x] Run focused and existing import tests; verify category/target deletion behavior is `SET NULL`.
- [x] Commit `feat(imports): add configurable bank import rules`.

### Task 4: Mongo source registry and reservation/reconciliation protocol

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/imports/application/port/BankSourceRegistryPort.java`
- Create: source document model, status/state transition types, Mongo adapter, index initializer, reconciliation job under `contexts/imports/infrastructure/mongo`
- Modify: `backend/build.gradle`, application configuration, Docker Compose files, health/readiness configuration
- Create: unit/integration tests (Testcontainers where available) for unique reservation and indexes

**Interfaces:** The port supports preview lookup without reservation, bulk reservation by `reservationOwner`, compare-and-set release/finalize, source payload load for reset, and ownership-scoped purge. It must report `RESERVED_BY_THIS_COMMAND`, `COMMITTED_DUPLICATE`, and `RESERVED_BY_OTHER_COMMAND` distinctly.

- [x] Write failing tests for deterministic IDs, immutable payload, concurrent unique reservation, partial bulk results, same-owner retry, foreign live lease, valid transitions, stale batch recovery/release, partial-ledger incident, purge, and index initialization.
- [x] Run tests and confirm red without Mongo behavior.
- [x] Implement the port/adapter with explicit indexes and configurable lease; never use read-then-insert as the concurrency guard.
- [x] Run Mongo tests and existing Spring tests; verify Mongo outage maps to `SOURCE_REGISTRY_UNAVAILABLE`.
- [x] Commit `feat(imports): add Mongo bank source registry`.

### Task 5: Preview/commit orchestration and transaction source behavior

**Files:**
- Create: preview session models/repository/service/controller for `/banks/mufg/imports/preview`
- Create: commit command/result/service/controller for `/banks/mufg/imports/commit`
- Modify: ledger transaction application service/ports for source summary, strict unlock confirmation, reset-from-source, and source metadata
- Modify: monthly reporting snapshot application port so rebuild is inside the PostgreSQL batch transaction
- Test: end-to-end integration tests for preview, `SKIP`/`ABORT`, batch rollback, idempotency, strict/flexible, enrichment, reset, and recovery

**Interfaces:** Preview accepts multipart `file/accountId/defaultMode`; commit accepts trusted preview ID, selected row IDs, dedupe strategy, enrichment/overrides, and idempotency key. Commit reserves the full eligible set, opens one PostgreSQL transaction, creates `mufg:<sourceDocumentId>` ledger idempotency keys, rebuilds affected snapshots, then finalizes Mongo.

- [x] Write failing tests proving preview has no ledger/source writes, account guard, trusted preview restoration, duplicate-at-end `ABORT`, duplicate `SKIP`, foreign reservation conflict, PostgreSQL rollback, finalization recovery, and retry idempotency.
- [x] Run focused integration tests and verify red.
- [x] Implement orchestration using existing canonical transaction application ports; never hold PostgreSQL transaction open across Mongo calls. Validate client-supplied mode/hash/proposal/ownership against preview/current state.
- [x] Add `POST /transactions/{id}/reset-from-source` and strict bank-field unlock confirmation; keep note/category/compatible transfer enrichment strict.
- [x] Run all backend tests, Spotless, and build; commit `feat(imports): implement MUFG preview commit and reset flow`.

### Task 6: Frontend MUFG workflow, rules, provenance, and navigation

**Files:**
- Create: `frontend/src/app/banks/mufg/page.tsx`, `import/page.tsx`, `rules/page.tsx`, `history/page.tsx`
- Create: `frontend/src/features/mufg-import/*` and `frontend/src/features/bank-import-rules/*`
- Modify: navigation metadata/sidebar/mobile-more, transaction list/detail/edit source UI, BFF route allowlist and multipart proxy helpers
- Test: Vitest/Testing Library tests under `frontend/src/__tests__/`

**Interfaces:** Use existing BFF fetch conventions and notification provider. Desktop preview is a review table; mobile preview is cards. Strict rows have no bank-field editors, flexible rows do; reset/unlock confirmations and MUFG badge wording follow the design.

- [x] Write failing tests for no-account gate/prefilled CTA, account selector, upload/default strict mode, preview editors, rule suggestions, target-account CTA, badge visibility, unlock confirmation, reset notifications, BFF policy, and responsive review layout.
- [x] Run focused Vitest tests and verify red.
- [x] Implement pages/components with typed API models, provider catalog from backend, section-scoped errors, and transient notifications through `useNotification()`.
- [x] Run frontend lint/tests/build and commit `feat(frontend): add MUFG bank import workflow`.

### Task 7: Operations, documentation, and release verification

**Files:**
- Modify: `docker-compose.yml`, `docker-compose.prod.yml`, application configuration, Jenkins/build validation if present
- Modify: relevant `docs/20_engineering`, `docs/30_operations`, and API docs
- Test: compose config and full backend/frontend suites

- [x] Write failing configuration/contract checks for Mongo health, environment variables, readiness degradation, and authenticated production configuration where project test conventions permit.
- [x] Implement local/production Mongo service, named volume, healthcheck, timeout/lease settings, backup/retention notes, and non-sensitive structured logging/metrics.
- [x] Run the complete verification matrix:
  `cd backend && ./gradlew spotlessCheck && ./gradlew test && ./gradlew build`;
  `cd frontend && npm install && npm run lint && npm test && npm run build`;
  `docker compose config -q`;
  `docker compose -f docker-compose.prod.yml config -q`.
- [x] Review the complete diff against the approved spec and commit `docs(operations): document MUFG import rollout`.
