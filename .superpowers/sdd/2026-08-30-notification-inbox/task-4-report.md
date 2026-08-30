# Task 4 Report: Receipt, mail-import, and export completion events

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. The source integration and domain event contracts (`ReceiptReadyForReviewV1`, `MailImportCandidateReadyV1`, `ExportJobCompletedV1`, `ExportJobFailedV1`), transactional event ports, outbox adapters with exact routing keys, atomic completion publishing in `ReceiptJobProcessor`, candidate persistence publishing in `JpaMailRunItemRepository`, and dedicated `ExportJobCompletionService` delegating from `ExportJobWorker` have been implemented following strict TDD. Focused unit/integration tests, full test suite, and Spotless pass cleanly with all positive and negative assertions satisfied.

## Changes

- **Receipt Ready For Review Fact:**
  - `ReceiptReadyForReviewV1`: Record representing version-1 receipt review fact (`eventId`, `userId`, `receiptId`, `occurredAt`) under routing key `receipt.review.ready.v1`.
  - `ReceiptEventOutboxPort`: Added `appendReadyForReview(ReceiptReadyForReviewV1 event)` method to port interface.
  - `ReceiptEventOutboxAdapter`: Implemented outbox serialization and persistence for `ReceiptReadyForReview` under `receipt.review.ready.v1`.
  - `ReceiptJobProcessor`: Updated `complete(...)` to append `ReceiptReadyForReviewV1` via injected `UuidGenerator` and `ReceiptEventOutboxPort` atomically in the owning transaction only after session, job, and draft states are saved.
- **Mail Import Candidate Ready Fact:**
  - `MailImportCandidateReadyV1`: Record representing version-1 candidate review fact (`eventId`, `userId`, `importCandidateId`, `occurredAt`) under routing key `mail.candidate.ready.v1`.
  - `MailCandidateEvents`: Port interface defining `void append(MailImportCandidateReadyV1 event)`.
  - `OutboxMailCandidateEvents`: Outbox adapter serializing `MailImportCandidateReady` facts to outbox under `mail.candidate.ready.v1`.
  - `JpaMailRunItemRepository`: Updated `saveCandidate(...)` inside the existing `REQUIRES_NEW` outcome transaction to append `MailImportCandidateReadyV1` atomically only when a new candidate entity is saved and flushed.
- **Export Job Completion & Failure Facts:**
  - `ExportJobCompletedV1`: Record representing version-1 export completion fact (`eventId`, `userId`, `exportJobId`, `exportType`, `occurredAt`) under routing key `export.job.completed.v1`.
  - `ExportJobFailedV1`: Record representing version-1 export failure fact (`eventId`, `userId`, `exportJobId`, `exportType`, `occurredAt`) under routing key `export.job.failed.v1`.
  - `ExportJobEvents`: Port interface defining `void append(ExportJobCompletedV1 event)` and `void append(ExportJobFailedV1 event)`.
  - `OutboxExportJobEvents`: Outbox adapter serializing export completion/failure events under exact versioned routes.
  - `ExportJobCompletionService`: `@Transactional` application service that updates aggregate status to `COMPLETED` / `FAILED` and atomically appends `ExportJobCompletedV1` or `ExportJobFailedV1` using `UuidGenerator`.
  - `ExportJobWorker`: Retained file generation (CSV, XLSX, JSON backup) within the worker while delegating terminal DB state persistence and domain event appending to `ExportJobCompletionService`.
- **Tests & Negative Path Assertions:**
  - `ReceiptJobProcessorTest`: Verified positive receipt ready fact emission, and negative paths (OCR failure, unprocessable AI parsing response, missing session, terminal duplicate delivery) where ready facts are never emitted.
  - `JpaMailRunItemRepositoryTest`: Verified positive candidate ready fact emission on new candidate creation, and negative paths (duplicate run items, provider event unique conflict recovery, non-candidate outcomes, stale lease fence) where candidate ready facts are never emitted.
  - `ExportJobCompletionServiceTest`: Verified atomic completion and failure persistence/event emission, and negative paths where completion does not emit failure and vice versa, plus `NotFoundException` handling for missing jobs.
  - `ExportJobWorkerTest`: Verified worker file generation and delegation to `ExportJobCompletionService` for both `TRANSACTIONS` and `BACKUP` export types, as well as failure delegation upon exception.
  - `ReceiptEventOutboxAdapterTest`, `OutboxMailCandidateEventsTest`, `OutboxExportJobEventsTest`: Unit tests for exact payload serialization, routing keys, aggregate IDs, user IDs, and timestamps in outbox entities.

## RED evidence

### Producer and Worker Test Compilation & Execution Failure
Command before implementing production code:
```bash
./gradlew test --tests '*ReceiptJobProcessorTest' --tests '*JpaMailRunItemRepositoryTest' --tests '*ExportJobCompletionServiceTest' --tests '*ExportJobWorkerTest'
```
Output:
```text
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/dataportability/shared/infrastructure/ExportJobWorkerTest.java:51: error: cannot find symbol
  @Mock private ExportJobCompletionService completionService;
                ^
  symbol:   class ExportJobCompletionService
  location: class ExportJobWorkerTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/receipt/application/ReceiptJobProcessorTest.java:138: error: cannot find symbol
        .appendReadyForReview(
        ^
  symbol:   method appendReadyForReview(Object)
  location: interface ReceiptEventOutboxPort
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/receipt/application/ReceiptJobProcessorTest.java:140: error: cannot find symbol
                (ReceiptReadyForReviewV1 event) ->
                 ^
  symbol:   class ReceiptReadyForReviewV1
  location: class ReceiptJobProcessorTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailRunItemRepositoryTest.java:113: error: cannot find symbol
                (MailImportCandidateReadyV1 event) ->
                 ^
  symbol:   class MailImportCandidateReadyV1
  location: class JpaMailRunItemRepositoryTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/dataportability/shared/application/ExportJobCompletionServiceTest.java:45: error: cannot find symbol
    service = new ExportJobCompletionService(jobs, events, ids);
                  ^
  symbol:   class ExportJobCompletionService
  location: class ExportJobCompletionServiceTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/dataportability/shared/application/ExportJobCompletionServiceTest.java:66: error: cannot find symbol
            new ExportJobCompletedV1(
                ^
  symbol:   class ExportJobCompletedV1
  location: class ExportJobCompletionServiceTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/dataportability/shared/application/ExportJobCompletionServiceTest.java:87: error: cannot find symbol
            new ExportJobFailedV1(
                ^
  symbol:   class ExportJobFailedV1
  location: class ExportJobCompletionServiceTest
40 errors

> Task :compileTestJava FAILED
BUILD FAILED in 4s
```

## GREEN verification

### Focused Producer and Worker Tests
Command:
```bash
./gradlew test --tests '*ReceiptJobProcessorTest' --tests '*JpaMailRunItemRepositoryTest' --tests '*ExportJobCompletionServiceTest' --tests '*ExportJobWorkerTest'
```
Output:
```text
> Task :compileJava UP-TO-DATE
> Task :processResources UP-TO-DATE
> Task :classes UP-TO-DATE
> Task :compileTestJava UP-TO-DATE
> Task :processTestResources UP-TO-DATE
> Task :testClasses UP-TO-DATE
> Task :test

BUILD SUCCESSFUL in 7s
5 actionable tasks: 1 executed, 4 up-to-date
```

### Outbox Adapters and Architecture Tests
Command:
```bash
./gradlew test --tests '*ReceiptEventOutboxAdapterTest' --tests '*OutboxMailCandidateEventsTest' --tests '*OutboxExportJobEventsTest' --tests '*ArchitectureRulesTest'
```
Output:
```text
> Task :compileJava UP-TO-DATE
> Task :processResources UP-TO-DATE
> Task :classes UP-TO-DATE
> Task :compileTestJava UP-TO-DATE
> Task :processTestResources UP-TO-DATE
> Task :testClasses UP-TO-DATE
> Task :test

BUILD SUCCESSFUL in 5s
5 actionable tasks: 1 executed, 4 up-to-date
```

### Full Backend Test Suite
Command:
```bash
./gradlew test
```
Output:
```text
> Task :compileJava UP-TO-DATE
> Task :processResources UP-TO-DATE
> Task :classes UP-TO-DATE
> Task :compileTestJava UP-TO-DATE
> Task :processTestResources UP-TO-DATE
> Task :testClasses UP-TO-DATE
> Task :test

BUILD SUCCESSFUL in 56s
5 actionable tasks: 1 executed, 4 up-to-date
```

### Spotless Formatting Check
Command:
```bash
./gradlew spotlessApply spotlessCheck
```
Output:
```text
> Task :spotlessJava
> Task :spotlessJavaApply
> Task :spotlessApply
> Task :spotlessJavaCheck UP-TO-DATE
> Task :spotlessCheck UP-TO-DATE

BUILD SUCCESSFUL in 799ms
3 actionable tasks: 2 executed, 1 up-to-date
```

## Risks/Blockers

None. Task 4 acceptance criteria are fully satisfied. All source events (`ReceiptReadyForReviewV1`, `MailImportCandidateReadyV1`, `ExportJobCompletedV1`, `ExportJobFailedV1`) are emitted atomically with their owning transactions under exact versioned routes, UUIDv7 generator is utilized for source event IDs, negative paths emit no incorrect facts, and architecture boundaries are strictly preserved for downstream Task 5 (Ledger & Budget threshold events) and Task 6 (Idempotent notification projection).
