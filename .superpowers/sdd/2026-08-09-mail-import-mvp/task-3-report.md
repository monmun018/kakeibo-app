# Task 3 Report: Mail Import durable persistence

## Status

Implemented and committed as `1ad6251650d97601b7aa4f16d29752e29d919a00` (`feat(mail-import): persist runs messages and candidates`).

## Changed files

- `backend/src/main/resources/db/migration/V30__create_mail_import_mvp.sql`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportCandidateStore.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunItemStore.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunStore.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportCandidateEntity.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportCandidateRepository.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportConnectionEntity.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportConnectionRepository.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportMessageEntity.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportMessageRepository.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportRunEntity.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportRunItemEntity.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportRunItemRepository.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportRunRepository.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportVerificationSessionEntity.java`
- `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/MailImportVerificationSessionRepository.java`
- `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailImportRunStoreIntegrationTest.java`

## RED evidence

Command: `cd backend && ./gradlew test --tests '*JpaMailImportRunStoreIntegrationTest'`

Expected RED reason: the newly written Flyway schema contract requires the six `mail_import_*` tables and indexes, which did not exist before V30.

Actual output: Gradle reported `BUILD SUCCESSFUL`, but the JUnit XML reports `tests="1" skipped="1"`. `@Testcontainers(disabledWithoutDocker = true)` skipped it because Docker was unavailable. Direct confirmation with `docker info` failed because the configured remote Docker host requires SSH access blocked by this environment (`connect to host 192.168.1.9 port 22: Operation not permitted`). Therefore a true database RED result could not be captured locally; it is not being represented as a passing schema assertion.

## GREEN verification

- `cd backend && ./gradlew spotlessApply compileJava testClasses` — passed.
- `cd backend && ./gradlew spotlessApply test --tests '*JpaMailImportRunStoreIntegrationTest'` — Gradle passed; focused Testcontainers test skipped as above.
- `cd backend && ./gradlew spotlessCheck compileJava test --tests '*JpaMailImportRunStoreIntegrationTest'` — passed (format and compile clean; focused test task up to date, with its prior skipped result).
- `git diff --cached --check` before commit — passed.

## Schema, FK and index assertions

V30 creates exactly six `mail_import_*` tables. The integration contract checks their exact names, current-connection/current-run partial unique indexes, and candidate cursor index. It also checks direct run/candidate user foreign keys use `CASCADE`, source message/account/category foreign keys use `SET NULL`, and required JSON/evidence columns are non-null where specified. The migration contains the provider-event uniqueness constraint, run-item fingerprint uniqueness, retry/history/verification/retention indexes, and no MIME/header/body/URL/token storage.

## Cursor, retention and fence evidence

- Candidate paging uses the full `(transactionDate, createdAt, id)` tuple in both predicate and ordering, reverses every tuple component for ascending pages, and fetches `limit + 1`.
- `purgeBefore` uses strict `< cutoff` predicates for runs, verification sessions, message audit expiry and discarded candidates, executed in a `REQUIRES_NEW` transaction.
- Run claims atomically require a non-terminal eligible status plus an absent/expired lease and increment `leaseGeneration`; completion, retry failure and run-item writes check owner plus generation. Run-item writes are `REQUIRES_NEW` and are protected by the database `UNIQUE(run_id,message_fingerprint)` constraint.
- Candidate uses `@Version`; provider event de-duplication is enforced by its four-field unique constraint.

## Self-review

Reviewed migration against every table, column, check, FK action and required index in the Task 3 brief. Reviewed all six entities against V30, including candidate optimistic version mapping and JSON columns. Public persistence types have Javadoc. A source scan confirms only the prescribed six `mail_import_*` tables are introduced by V30 and no raw message content or credential-bearing columns are declared. The commit has no unrelated files and `git status --short --branch` was clean immediately after commit.

## Concerns

The only verification gap is live PostgreSQL/Testcontainers execution: Docker is unavailable from this sandbox, so the focused schema contract is skipped. Run the focused test where Docker is reachable before merging. Also, this task deliberately keeps parsed funding data in the existing JSON column boundary; a later workflow should own its exact provider-to-JSON serialization contract.

## Round 1/5 follow-up

Changed `MailImportRunRepository`, `JpaMailImportRunStore`, `JpaMailImportRunItemStore`, and the focused integration test. Commit: `66f994e6c8079be6a581c39b3e5aff73c025cb8e`.

RED command: `cd backend && ./gradlew test --rerun-tasks --tests '*JpaMailImportRunStoreIntegrationTest'`. Removing the skip made this a real failure: Testcontainers cannot discover the CLI's SSH-only Docker context (`/var/run/docker.sock` is absent). Passing `DOCKER_HOST=ssh://mun-pc` also failed because Testcontainers 2.0.5 did not select an SSH provider. `docker info` itself succeeds with escalation (`29.6.2`).

GREEN compile: `cd backend && ./gradlew spotlessApply compileJava` passed. The focused non-skipped test remains blocked before test execution by Testcontainers Docker strategy discovery, so no false green is claimed.

The claim query now permits only QUEUED or expired RUNNING, excluding FAILED_RETRYABLE. Fenced failure and run-item mutations lock the run and require owner, generation and unexpired lease; completion is conditional on an unexpired lease. Remaining concerns: the requested real PostgreSQL behavior suite and duplicate-provider transaction recovery/funding JSON round-trip are not complete in this round and require a Testcontainers-reachable endpoint.

## Takeover attempt (incomplete)

Changed `JpaMailImportRunItemStore`, `MailImportCandidateRepository`, and added
`MailImportCandidateWriter`. The attempted design moves the provider-event insert into a separate
`REQUIRES_NEW` transaction and resolves the existing candidate in a second clean transaction;
it serializes the parsed funding map with the application `ObjectMapper` instead of the previous
hardcoded `{}`.

The requested real PostgreSQL command completed against the live tunnel:
`DOCKER_HOST=unix:///tmp/kakeibo-mail-import-docker.sock TESTCONTAINERS_HOST_OVERRIDE=192.168.1.9 TESTCONTAINERS_RYUK_DISABLED=true ./gradlew test --rerun-tasks --tests '*JpaMailImportRunStoreIntegrationTest'`.
Output: `BUILD SUCCESSFUL`, 5 actionable tasks, but the current focused class contains only one
schema test and therefore does not cover the required provider recovery, run-item, cursor, purge,
stale lease, and Parsed round-trip behavior.

`./gradlew spotlessApply && ./gradlew compileJava` also completed successfully. No commit was
created. Actual HEAD remains `b4f915ab47f8b53d8675f1aa0c195504db49c63d`.

Concern: this attempted split makes the successful candidate write independent from the fenced
audit/run-item transaction, so it does not meet the required atomic-fencing guarantee. Do not
commit it as Task 3 completion; replace it with a conditional insert/fence design and real
database behavior tests first.

## Takeover real-PostgreSQL behavior verification

Changed `JpaMailImportRunItemStore`, `MailImportCandidateRepository`, `Parsed`, and
`JpaMailImportRunStoreIntegrationTest`. The abandoned split-writer artifact is absent. The final
architecture keeps public orchestration outside the transaction; the first `REQUIRES_NEW`
transaction locks and revalidates the lease before atomically writing run item, message and
candidate. A provider unique violation rolls that transaction back, verifies the exact existing
provider event state, and writes the duplicate audit outcome in a second fenced `REQUIRES_NEW`
transaction. Parsed funding is serialized through the application `ObjectMapper`, and the note
is preserved explicitly.

RED: the mandated Docker-tunnel command first compiled the suite, then reached real PostgreSQL
and failed 3 behavior assertions after fixture issues were corrected: duplicate-run counts were
not scoped to their user, stale-slice counts included other tests, and provider recovery counts
included prior test data. The failures established that the Testcontainers path was live; they
were test isolation defects rather than persistence failures. The focused test file was corrected
to assert its own user/run/fingerprint state.

GREEN: `DOCKER_HOST=unix:///tmp/kakeibo-mail-import-docker.sock
TESTCONTAINERS_HOST_OVERRIDE=192.168.1.9 TESTCONTAINERS_RYUK_DISABLED=true ./gradlew test
--rerun-tasks --tests '*JpaMailImportRunStoreIntegrationTest'` completed successfully. Its JUnit
XML reports `tests="8" skipped="0" failures="0" errors="0"`: provider first-insert and duplicate
audit recovery, same-run fingerprint idempotency, full cursor tuple behavior, strict cutoff
retention, stale-slice takeover fencing, Parsed field round-trip, and claim eligibility all ran.
`./gradlew spotlessCheck` also completed successfully after `spotlessApply`.

Actual HEAD before the final commit: `b4f915ab47f8b53d8675f1aa0c195504db49c63d`.

Self-review: verified every new assertion uses the actual Spring/JPA stores and PostgreSQL, with
no mocks or source inspection. The test confirms duplicate recovery produces exactly one
candidate and a persisted `EXISTING_PENDING` run-item outcome, and confirms a stale worker does
not add a message, candidate, run item, or continuation token. No unresolved concerns remain for
the seven required behaviors.
