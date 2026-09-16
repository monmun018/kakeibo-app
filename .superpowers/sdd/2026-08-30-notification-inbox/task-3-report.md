# Task 3 Report: Shared durable domain-event delivery topology

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. The shared durable `kakeibo.domain-events` topic topology, Dead-Letter Exchange (DLX) and Dead-Letter Queue (DLQ), dedicated Notifications projection queue and Budget transaction-events queue with exact bindings, listener container factory rejecting without requeue (`defaultRequeueRejected=false`), prefix-scoped domain outbox publisher with `eventId` deduplication, and isolated Receipt OCR publisher narrowed strictly to `receipt.ocr.` have been implemented following strict TDD. Focused unit/topology tests, architecture rules tests, full test suite, and Spotless pass cleanly.

## Changes

- **Properties & Configuration:**
  - `DomainEventMessagingProperties`: `@ConfigurationProperties(prefix = "app.domain-events")` defining `exchange` (`kakeibo.domain-events`), `notificationQueue` (`kakeibo.notifications.projection`), `budgetQueue` (`kakeibo.budget.transaction-events`), `deadLetterExchange` (`kakeibo.domain-events.dlx`), `deadLetterQueue` (`kakeibo.domain-events.dlq`), `outboxPollMs` (default 2000 ms), and `outboxMaxRetries` (default 25).
  - `DomainEventRabbitConfig`: Spring AMQP `@Configuration` declaring:
    - Durable topic exchange `domainEventsExchange` (`kakeibo.domain-events`).
    - Durable topic exchange `domainEventsDeadLetterExchange` (`kakeibo.domain-events.dlx`).
    - Durable queue `domainEventsNotificationQueue` with `x-dead-letter-exchange` argument.
    - Durable queue `domainEventsBudgetQueue` with `x-dead-letter-exchange` argument.
    - Durable queue `domainEventsDeadLetterQueue`.
    - `domainEventsBudgetBinding` binding the budget queue to `ledger.budget-impact.#`.
    - `domainEventsNotificationReceiptBinding` binding the notifications queue to `receipt.review.#`.
    - `domainEventsNotificationMailBinding` binding the notifications queue to `mail.candidate.#`.
    - `domainEventsNotificationExportBinding` binding the notifications queue to `export.job.#`.
    - `domainEventsNotificationBudgetBinding` binding the notifications queue to `budget.threshold.#`.
    - `domainEventsDeadLetterBinding` binding the DLQ to DLX with catch-all pattern `#`.
    - `domainEventsRabbitListenerContainerFactory` with `defaultRequeueRejected=false`.
  - `backend/src/main/resources/application.yml`: Added `app.domain-events` configuration block with exact environment variable fallbacks.
- **Outbox Publishing:**
  - `DomainEventOutboxPublisherJob`: Scheduled publisher under `@Transactional` owning only the five approved prefixes (`ledger.budget-impact.`, `receipt.review.`, `mail.candidate.`, `export.job.`, and `budget.threshold.`). Queries publishable rows, deduplicates merged candidate rows by `eventId` (retaining first encountered row via `putIfAbsent`), publishes to the domain exchange with routing key, and updates status to `PUBLISHED` or `FAILED` independently with retry count tracking.
  - `ReceiptOcrOutboxPublisherJob`: Narrowed `ROUTING_PREFIX` from `receipt.` to `receipt.ocr.` to prevent publisher collisions and race conditions between receipt worker tasks and domain event delivery.
- **Tests:**
  - `DomainEventOutboxPublisherJobTest`: Unit tests verifying that only approved domain prefixes are published to the domain exchange, non-approved prefixes are ignored, duplicate rows with identical `eventId` are published and saved exactly once, and AMQP publish failures mark rows `FAILED` with incremented retry count while leaving other rows unaffected.
  - `DomainEventRabbitConfigTest`: Unit tests verifying durable topic exchanges, queue DLX arguments, exact routing pattern bindings for budget, notifications, and DLQ, and container factory `defaultRequeueRejected=false`.
  - `ReceiptOcrOutboxPublisherJobTest`: Unit tests verifying that the Receipt OCR publisher queries only `receipt.ocr.`, never scans `receipt.`, publishes OCR events to the receipt OCR exchange, and handles AMQP failures.

## RED evidence

### Publisher and Topology RED evidence
Command before implementing production code:
```bash
./gradlew test --tests '*DomainEventOutboxPublisherJobTest' --tests '*ReceiptOcrOutboxPublisherJobTest'
```
Output:
```text
> Task :compileJava UP-TO-DATE
> Task :processResources UP-TO-DATE
> Task :classes UP-TO-DATE

> Task :compileTestJava FAILED
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/platform/messaging/domain/DomainEventOutboxPublisherJobTest.java:29: error: cannot find symbol
  private DomainEventMessagingProperties properties;
          ^
  symbol:   class DomainEventMessagingProperties
  location: class DomainEventOutboxPublisherJobTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/platform/messaging/domain/DomainEventOutboxPublisherJobTest.java:30: error: cannot find symbol
  private DomainEventOutboxPublisherJob publisher;
          ^
  symbol:   class DomainEventOutboxPublisherJob
  location: class DomainEventOutboxPublisherJobTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/platform/messaging/domain/DomainEventRabbitConfigTest.java:18: error: cannot find symbol
  private final DomainEventRabbitConfig config = new DomainEventRabbitConfig();
                ^
  symbol:   class DomainEventRabbitConfig
  location: class DomainEventRabbitConfigTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/platform/messaging/domain/DomainEventRabbitConfigTest.java:19: error: cannot find symbol
  private final DomainEventMessagingProperties properties = new DomainEventMessagingProperties();
                ^
  symbol:   class DomainEventMessagingProperties
  location: class DomainEventRabbitConfigTest
8 errors

BUILD FAILED in 2s
3 actionable tasks: 1 executed, 2 up-to-date
```

## GREEN verification

### Focused Unit and Topology Tests
Command:
```bash
./gradlew test --tests '*DomainEventOutboxPublisherJobTest' --tests '*ReceiptOcrOutboxPublisherJobTest' --tests '*DomainEventRabbitConfigTest'
```
Output:
```text
> Task :compileJava
> Task :processResources UP-TO-DATE
> Task :classes
> Task :compileTestJava UP-TO-DATE
> Task :processTestResources UP-TO-DATE
> Task :testClasses UP-TO-DATE
> Task :test

BUILD SUCCESSFUL in 7s
5 actionable tasks: 2 executed, 3 up-to-date
```

### Architecture Rules Tests
Command:
```bash
./gradlew test --tests '*ArchitectureRulesTest'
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

BUILD SUCCESSFUL in 4s
5 actionable tasks: 1 executed, 4 up-to-date
```

### Messaging and Outbox Test Suite
Command:
```bash
./gradlew test --tests '*Messaging*' --tests '*Outbox*'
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

BUILD SUCCESSFUL in 18s
5 actionable tasks: 1 executed, 4 up-to-date
```

### Full Backend Test Suite
Command:
```bash
./gradlew test
```
Output:
```text
BUILD SUCCESSFUL in 59s
5 actionable tasks: 3 executed, 2 up-to-date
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

BUILD SUCCESSFUL in 600ms
3 actionable tasks: 2 executed, 1 up-to-date
```

## Risks/Blockers

None. Task 3 acceptance criteria are fully satisfied. The shared durable topic topology, queue declarations, DLX/DLQ paths, container factory rejection policy, publisher prefix ownership, and Receipt OCR publisher isolation are in place and ready for Task 4 (Receipt, mail-import, and export completion events) and Task 5 (Ledger impact facts and Budget-owned threshold events).
