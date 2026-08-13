# Task 6 Report: Statement Import feature organization

## Status

Completed in the Task 6 worktree and ready for independent review.

- Commits: the Statement organization commit plus scoped invariant-review and stale-fact fixes.

## Implemented

- Reorganized PDF statement parsing, its domain records/exceptions, command/query workflows, and
  persistence under `contexts.imports.statement`.
- Replaced `MobilePdfUtils` with the injected `StatementParser` capability and
  `PdfStatementParser`; Suica, PASMO, and ICOCA profile parsers remain private because they have no
  independent caller or lifecycle.
- Replaced the forwarding application service, workflow port, and external service with direct
  `StatementImportCommandService` preview/commit and `StatementImportQueryService` history/detail
  boundaries.
- Kept the session entity, JSON/hash mapper, Spring Data repository, and JPA implementation inside
  Statement infrastructure. Application code depends only on `StatementImportSessionRepository`
  records and does not import JPA or persistence types.
- Moved duplicate/idempotency checks out of `TransactionQueryRepository` into the narrow Ledger
  application contract `ImportedTransactionDuplicateChecker`.
- Added `ImportedTransactionTargetResolver`, implemented directly by Ledger's
  `TransactionCommandService`, so account/category ownership and currency/direction compatibility
  remain Ledger-owned. `Transaction.reviewEntry(...)` is the single domain implementation used by
  review, record, reconstitution, and update validation; Statement maps its stable outcomes to the
  existing skip reasons and records accepted rows through
  `TransactionCommands.recordImportedTransaction(...)`.
- Kept final target resolution inside the Ledger write transaction rather than caching the earlier
  review snapshot. The final write uses the persistence-only
  `TransactionWriteFactRepository`, whose JPA adapter executes owned scalar `FOR SHARE` reads so
  the surrounding Statement transaction cannot reuse account/category entities cached by advisory
  review. No new transaction is opened and accepted rows remain atomic with session assignment.
- Preserved PDF source metadata, row and commit idempotency, dedupe strategies, report rebuilds,
  preview retention, history pagination, API routes/shapes, and stable error/metric mappings.
- Updated the moved entity import used by UUIDv7 coverage and retained broad entity/repository
  scanning under `kakeibo.contexts`.

## TDD evidence

- RED: `./gradlew test --tests 'kakeibo.contexts.imports.statement.*'` failed test compilation on
  the intentionally absent statement domain, parser, command/query services, session repository,
  committer, and Ledger contracts.
- GREEN: the same focused Statement Import suite passed after implementing the direct boundaries.
- Review-fix RED: new Ledger tests failed compilation because
  `Transaction.reviewEntry(...)`/`EntryReviewDecision` did not exist. GREEN followed after the
  target resolver and aggregate factory validation delegated to that single domain decision.
- Direct tests cover generated Suica PDF parsing, recoverable warnings, byte/page limits, encrypted
  PDF rejection, AUTO/SUICA/PASMO/ICOCA selection, preview options/mapping, commit account
  assignment, SKIP/ABORT/idempotency dedupe, currency/category skip outcomes, PDF source metadata,
  session JSON/hash/24-hour retention and owner lookup, history paging/detail, Ledger target
  compatibility, and HTTP controller command/query mapping.
- Stale-fact RED: the service test failed compilation on the intentionally absent
  `TransactionWriteFactRepository`/`TransactionWriteFacts`. GREEN followed after final recording
  used the locked scalar repository while advisory review retained normal Ledger reads.

## Verification

- Fresh command: `./gradlew spotlessCheck compileTestJava test --rerun-tasks --tests
  'kakeibo.contexts.imports.statement.*' --tests 'kakeibo.api.controller.*Import*' --tests
  'kakeibo.api.contract.ApiEndpointContractTest' --tests
  'kakeibo.api.contract.GlobalErrorContractTest' --tests
  'kakeibo.platform.observability.*Mutation*' --tests 'kakeibo.architecture.*' --tests
  'kakeibo.platform.config.AppConfigJpaScanningTest' --tests
  'kakeibo.platform.id.GeneratedEntityUuidV7Test' --tests
  'kakeibo.contexts.ledger.transaction.domain.TransactionTest' --tests
  'kakeibo.contexts.ledger.transaction.application.TransactionCommandServiceTest' --tests
  'kakeibo.contexts.ledger.transaction.infrastructure.persistence.JpaTransactionWriteFactRepositoryTest'
  --tests
  'kakeibo.contexts.ledger.transaction.infrastructure.persistence.ImportedTransactionFreshFactPersistenceTest'`
  passed with 7 actionable tasks executed.
- Result: 118 tests discovered, 115 executed, zero failures, zero errors. The two existing
  sample-file diagnostics were skipped because `sample.pdf` is not present. The PostgreSQL
  stale-persistence regression also skipped because Testcontainers found no valid local Docker
  environment; it compiles, while the direct adapter and service contract tests executed.
- Architecture rules, JPA scanning, UUID entity discovery, endpoint/error contracts,
  `spotlessCheck`, `compileTestJava`, and `git diff --check` passed.
- Zero-symbol searches found no old Statement forwarding service/port, catch-all PDF utility,
  legacy Statement persistence package, Ledger account/category repository dependency, or Ledger
  transaction read-repository dependency in Statement application.

## Concerns / follow-up

- The real PostgreSQL stale-cache regression could not execute because Testcontainers found no
  valid Docker environment. Its disabled-without-Docker skip is explicit; non-container contract
  evidence proves final writes invoke fresh owned scalar queries with row locks.
- The optional real `sample.pdf` diagnostics remain skipped when that local fixture is absent;
  deterministic generated-PDF tests cover the parser contracts required by this task.
