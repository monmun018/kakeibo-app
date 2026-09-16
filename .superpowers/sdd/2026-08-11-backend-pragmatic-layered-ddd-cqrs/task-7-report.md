# Task 7 Report: Mail Import command, query, processing, and persistence boundaries

## Status

Implemented in the Task 7 worktree and ready for independent review.

- Commit message: `refactor(mail-import): align command query and processor boundaries`

## Implemented

- Renamed Mail mutation services to `MailConnectionCommandService`,
  `MailCandidateCommandService`, and `MailRunCommandService`; retained
  `MailImportQueryService` for user-scoped projections.
- Renamed the worker to `MailImportRunProcessor` and extracted exactly one independently testable
  `MailMessageProcessor`. Provider probing and first-supported-provider selection moved to the
  message processor; Gmail search/batching, routing, message caps, lease renewal, page tokens,
  retry jitter, deadlines, durable outcome recording, connection activation, and finalization
  remain in the run processor.
- Merged only run creation and fenced run mutation persistence into `MailRunRepository` and
  `JpaMailRunRepository`.
- Split connection lifecycle persistence from verification-session persistence through
  `MailConnectionRepository` / `JpaMailConnectionRepository` and
  `MailVerificationRepository` / `JpaMailVerificationRepository`.
- Split locked candidate mutations from user-scoped projections through
  `MailCandidateRepository` / `JpaMailCandidateRepository` and
  `MailCandidateQueryRepository` / `JpaMailCandidateQueryRepository`.
- Renamed the run read and run-item contracts to `MailRunQueryRepository` and
  `MailRunItemRepository`, with responsibility-matching JPA implementations.
- Renamed all Mail Spring Data interfaces to the `*JpaRepository` convention and updated
  controllers, jobs, consumers, Gmail test support, persistence scans, and architecture rules.
- Preserved `EmailInboxPort`, `MailImportProvider`, `MailImportOutboxPort`, Ledger command
  contracts, HTTP contracts, queue/event names, feature flags, schedules, watchdog/retention
  behavior, schema, and candidate review/confirm semantics.

## TDD evidence

- RED: `MailMessageProcessorTest` failed test compilation because `MailMessageProcessor` did not
  exist. GREEN: its two tests pass and protect first-supported-provider order plus the unsupported
  result.
- RED: the updated ArchUnit Spring Data suffix rule failed against the six old Mail repository
  names. GREEN: `MailImportArchitectureTest` passes after the JPA renames and strengthened Mail
  infrastructure boundary.
- Refactor compile RED identified one remaining candidate projection call through the mutation
  adapter. It was moved to `JpaMailCandidateQueryRepository`; all test sources then compiled.

## Verification

- Fresh explicit non-container command covering Mail application, domain, Gmail fixtures,
  maintenance, messaging, provider, persistence unit tests, Mail controllers, Mail architecture,
  and `MailImportPropertiesTest`: 163 tests, zero failures, zero skipped.
- The successful run executed both `compileJava` and `compileTestJava` after the final source
  changes.
- Focused container command compiled all tests and discovered 11 tests: eight skipped through their
  existing no-Docker guard and three initialization failures. Testcontainers reported no
  `/var/run/docker.sock`, a null Docker Desktop socket path, and no valid Docker environment; the
  configured remote `ssh://mun-pc` path is not usable by these container-backed tests.
- `git diff --check` passed. Zero-symbol searches found no old Mail services, stores, processors,
  JPA adapter names, or old Spring Data repository names. No Flyway migration changed.

## Concerns / follow-up

- Staging and the requested commit are blocked in this session because the linked-worktree index
  is under `.git/worktrees/backend-pragmatic-layered-ddd`, which is read-only to the sandbox.
  `git add` failed creating `index.lock`, and the approval service rejected elevated execution
  because its usage limit was reached. No Git plumbing or alternate-index workaround was used.
- `./gradlew spotlessApply`, `./gradlew spotlessCheck`, and a standalone
  `./gradlew compileTestJava` attempt could not start because the sandbox denied the Gradle wrapper
  lock at `~/.gradle/wrapper/dists/gradle-9.6.1-bin/.../gradle-9.6.1-bin.zip.lck`. Escalation was
  unavailable because the approval service reported its usage limit. Source/test compilation did
  succeed inside the approved test command, and changed code was manually formatting-reviewed,
  but Spotless must be rerun when Gradle wrapper lock access is available.
- The three strict PostgreSQL/Testcontainers classes remain unexecuted in this environment; their
  sources compile and all non-container Mail behavior/architecture tests pass.

## Review fix round 1

- Added caller-facing lifecycle, transaction/network, row-lock, creation, and update contracts to
  the seven public methods identified by Task 7 review. No annotations, signatures, persistence
  operations, or control flow changed.
- Fresh command: `./gradlew spotlessCheck compileTestJava test --tests
  'kakeibo.contexts.imports.mail.application.MailConnectionCommandServiceTest' --tests
  'kakeibo.contexts.imports.mail.infrastructure.persistence.JpaMailVerificationRepositoryTest'`.
- Result: `BUILD SUCCESSFUL`; `spotlessCheck`, `compileTestJava`, and both covering test classes
  passed with seven actionable tasks, five executed and two up-to-date.
