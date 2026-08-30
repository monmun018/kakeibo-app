# Task 6 Report: Idempotent notification event projection

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. Implemented `NotificationEventMapper` and `NotificationProjectionConsumer` under `kakeibo.contexts.notifications.infrastructure.messaging` to project incoming domain events from the shared `kakeibo.domain-events` exchange into the durable PostgreSQL `notifications` inbox. Enforced the exact closed routing-key switch across all five approved routes, deterministic deduplication key formatting, enum-backed metadata, structured plain JSON action/content parameters without rendered copy/URLs, and strict input validation. Duplicate projections return normally (`ALREADY_PROJECTED`), while unexpected persistence errors escape for RabbitMQ dead-letter/retry processing.

## Changes

- **Notification Event Mapper (`NotificationEventMapper.java`):**
  - Implemented closed routing-key switch for the five approved domain routes:
    - `receipt.review.ready.v1` -> `ReceiptReadyForReviewV1`, deduplication key: `ocr-ready:{receiptId}`, type: `RECEIPT_READY_FOR_REVIEW`, category: `RECEIPT`, priority: `MEDIUM`, action: `REVIEW_RECEIPT`
    - `mail.candidate.ready.v1` -> `MailImportCandidateReadyV1`, deduplication key: `mail-import-review:{importCandidateId}`, type: `MAIL_IMPORT_READY_FOR_REVIEW`, category: `MAIL_IMPORT`, priority: `MEDIUM`, action: `REVIEW_MAIL_IMPORT`
    - `export.job.completed.v1` -> `ExportJobCompletedV1`, deduplication key: `export-completed:{exportJobId}`, type: `EXPORT_COMPLETED`, category: `EXPORT`, priority: `LOW`, action: `VIEW_EXPORT_JOB`
    - `export.job.failed.v1` -> `ExportJobFailedV1`, deduplication key: `export-failed:{exportJobId}`, type: `EXPORT_FAILED`, category: `EXPORT`, priority: `HIGH`, action: `VIEW_EXPORT_JOB`
    - `budget.threshold.reached.v1` -> `BudgetThresholdReachedV1`, deduplication key: `budget-threshold:{budgetId}:{yyyy-MM}:{threshold}`, type: `BUDGET_THRESHOLD_REACHED`, category: `BUDGET`, priority: `HIGH`, action: `VIEW_BUDGET`
  - Input validation: Rejects malformed JSON, unsupported routing keys, null/blank keys or payloads, invalid `yyyy-MM` format (`^\d{4}-(0[1-9]|1[0-2])$`), and threshold values outside `80` or `100`.
  - Structured storage: Persists plain JSON parameters without storing rendered titles, messages, CTA text, HTML, or URLs.
- **Notification Projection Consumer (`NotificationProjectionConsumer.java`):**
  - Configured `@RabbitListener` on queue `${app.domain-events.notification-queue:kakeibo.notifications.projection}` using container factory `domainEventsRabbitListenerContainerFactory`.
  - Maps incoming messages via `NotificationEventMapper` and delegates idempotent persistence to `NotificationProjectionService`.
  - Returns normally on `ProjectionResult.CREATED` and `ProjectionResult.ALREADY_PROJECTED`.
  - Emits structured logs without logging user content parameters.
  - Allows persistence and transaction exceptions to propagate so RabbitMQ retry and dead-letter queue policies operate as intended.
- **Tests:**
  - `NotificationEventMapperTest`: Unit tests covering exact mapping, deduplication key generation, parameter construction, route rejection, malformed JSON rejection, invalid month rejection, invalid threshold rejection, and omission of rendered text/URLs.
  - `NotificationProjectionConsumerTest`: Unit tests verifying normal return on `CREATED` and `ALREADY_PROJECTED`, exception propagation on database errors, and rejection on malformed payloads.
  - `NotificationProjectionIntegrationTest`: PostgreSQL integration test with Testcontainers proving retry of the same business fact with a different source event ID produces exactly one row, all five routes project durable notifications, malformed payloads create zero rows, and persisted parameters contain no rendered presentation or URLs.

## RED evidence

Command:
```bash
cd backend && ./gradlew test --tests '*NotificationEventMapperTest' --tests '*NotificationProjectionConsumerTest'
```

Output:
```text
> Task :compileJava UP-TO-DATE
> Task :processResources UP-TO-DATE
> Task :classes UP-TO-DATE

> Task :compileTestJava FAILED
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/notifications/infrastructure/messaging/NotificationProjectionConsumerTest.java:35: error: cannot find symbol
  private NotificationEventMapper mapper;
          ^
  symbol:   class NotificationEventMapper
  location: class NotificationProjectionConsumerTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/notifications/infrastructure/messaging/NotificationProjectionConsumerTest.java:37: error: cannot find symbol
  private NotificationProjectionConsumer consumer;
          ^
  symbol:   class NotificationProjectionConsumer
  location: class NotificationProjectionConsumerTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/notifications/infrastructure/messaging/NotificationEventMapperTest.java:40: error: cannot find symbol
  private NotificationEventMapper mapper;
          ^
  symbol:   class NotificationEventMapper
  location: class NotificationEventMapperTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/notifications/infrastructure/messaging/NotificationProjectionIntegrationTest.java:75: error: cannot find symbol
  @Autowired private NotificationProjectionConsumer consumer;
                     ^
  symbol:   class NotificationProjectionConsumer
  location: class NotificationProjectionIntegrationTest
9 errors

BUILD FAILED in 2s
```

## GREEN verification

### 1. Focused Mapper, Consumer, and Integration Tests
Command:
```bash
cd backend && ./gradlew test --tests '*NotificationEventMapperTest' --tests '*NotificationProjectionConsumerTest' --tests '*NotificationProjectionIntegrationTest'
```

Output:
```text
> Task :compileJava
> Task :processResources UP-TO-DATE
> Task :classes
> Task :compileTestJava
> Task :processTestResources UP-TO-DATE
> Task :testClasses
> Task :test

BUILD SUCCESSFUL in 17s
5 actionable tasks: 3 executed, 2 up-to-date
```

### 2. Full Notification Context Test Suite
Command:
```bash
cd backend && ./gradlew test --tests 'kakeibo.contexts.notifications.*'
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

BUILD SUCCESSFUL in 14s
5 actionable tasks: 1 executed, 4 up-to-date
```

### 3. Architecture Rules Test
Command:
```bash
cd backend && ./gradlew test --tests '*ArchitectureRulesTest'
```

Output:
```text
> Task :compileJava
> Task :processResources UP-TO-DATE
> Task :classes
> Task :compileTestJava
> Task :processTestResources UP-TO-DATE
> Task :testClasses
> Task :test

BUILD SUCCESSFUL in 6s
5 actionable tasks: 3 executed, 2 up-to-date
```

### 4. Spotless Code Formatting Check
Command:
```bash
cd backend && ./gradlew spotlessApply spotlessCheck
```

Output:
```text
> Task :spotlessJava
> Task :spotlessJavaApply
> Task :spotlessApply
> Task :spotlessJavaCheck UP-TO-DATE
> Task :spotlessCheck UP-TO-DATE

BUILD SUCCESSFUL in 509ms
3 actionable tasks: 2 executed, 1 up-to-date
```

## Risks/Blockers

None. Task 6 acceptance criteria are fully satisfied. All five exact routes map to deterministic deduplication keys and enum-backed models. Retried events and duplicate deliveries produce a single database row. Malformed inputs and invalid thresholds are rejected before persistence. Persistence errors propagate to allow broker retry/dead-lettering. Downstream tasks (Task 7 and 8) can consume the projected inbox data via existing APIs.
