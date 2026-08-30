# Review Fix Report: Wait for broker publisher confirms on domain events outbox

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. Addressed Codex P1 review comment 3888645761 with strict TDD: enabled RabbitMQ correlated publisher confirms in `application.yml`, introduced configurable timeout `app.domain-events.publish-confirm-timeout-ms` (`DOMAIN_EVENTS_PUBLISH_CONFIRM_TIMEOUT_MS`, default 5000 ms), dispatched each event with unique `CorrelationData` based on `eventId`, and ensured status is marked `PUBLISHED` only upon broker positive acknowledgement. Negative acknowledgement (nack), confirmation timeout, send failure, and execution exception are safely handled as `FAILED` with incremented retry count and null `publishedAt`. On thread interruption, the interrupt flag is restored, the active event is recorded as `FAILED`, and subsequent candidate publishing immediately halts.

## Changes

- **RabbitMQ Configuration & Properties (`backend/src/main/resources/application.yml`, `backend/src/main/java/kakeibo/platform/messaging/domain/DomainEventMessagingProperties.java`):**
  - Enabled `spring.rabbitmq.publisher-confirm-type: correlated`.
  - Added `app.domain-events.publish-confirm-timeout-ms` with 5000 ms default bound to `DOMAIN_EVENTS_PUBLISH_CONFIRM_TIMEOUT_MS`.
  - Added property field, getter, setter, and Javadoc in `DomainEventMessagingProperties`.
- **Domain Event Outbox Publisher (`backend/src/main/java/kakeibo/platform/messaging/domain/DomainEventOutboxPublisherJob.java`):**
  - Updated Javadoc to state the correlated publisher confirmation contract and thread interruption behavior.
  - Attached unique `CorrelationData(event.getEventId().toString())` to each AMQP message sent via `rabbitTemplate.convertAndSend`.
  - Awaited broker confirmation future with `properties.getPublishConfirmTimeoutMs()`.
  - Marked `PUBLISHED` and set `publishedAt` only when `confirm != null && confirm.ack()`.
  - Marked `FAILED` and incremented `retryCount` without setting `publishedAt` on nack, timeout, or general execution/AMQP exceptions.
  - Handled `InterruptedException` by restoring thread interrupt flag (`Thread.currentThread().interrupt()`), marking current event as `FAILED`, saving it, and breaking the candidate processing loop.
- **Canonical Operations Documentation (`docs/30_operations/deployment-observability-and-security.md`):**
  - Updated the domain events messaging section with `DOMAIN_EVENTS_PUBLISH_CONFIRM_TIMEOUT_MS` documentation and default 5000 ms value.
- **Unit & Integration Regression Tests (`backend/src/test/java/kakeibo/platform/messaging/domain/DomainEventOutboxPublisherJobTest.java`):**
  - Added unit regression tests for:
    - Default and custom `publishConfirmTimeoutMs` property values.
    - Positive acknowledgement publishing with `CorrelationData` and status transition to `PUBLISHED`.
    - Negative acknowledgement (nack) transition to `FAILED` with incremented retry count and null `publishedAt`.
    - Publisher confirmation timeout transition to `FAILED` with incremented retry count and null `publishedAt`.
    - Direct send failure (e.g. `AmqpException`) handling.
    - Exceptional completion / execution failure handling.
    - Thread interruption: interrupt flag restored, current event recorded as `FAILED`, and subsequent candidate processing stopped.
  - Updated existing tests to verify 4-argument `convertAndSend` with `CorrelationData`.

## RED evidence

Command:
```bash
./gradlew test --tests '*DomainEventOutboxPublisherJobTest'
```

Output:
```text
> Task :compileJava UP-TO-DATE
> Task :processResources UP-TO-DATE
> Task :classes UP-TO-DATE
> Task :compileTestJava
> Task :processTestResources UP-TO-DATE
> Task :testClasses
OpenJDK 64-Bit Server VM warning: Sharing is only supported for boot loader classes because bootstrap classpath has been appended

> Task :test

DomainEventOutboxPublisherJobTest > marksFailedWithoutPublishedAtOnSendFailure() FAILED
    org.opentest4j.AssertionFailedError at DomainEventOutboxPublisherJobTest.java:307

DomainEventOutboxPublisherJobTest > publishesOnlyApprovedDomainFactsToTheDomainExchange() FAILED
    org.mockito.exceptions.verification.opentest4j.ArgumentsAreDifferent at DomainEventOutboxPublisherJobTest.java:76

DomainEventOutboxPublisherJobTest > onInterruptedExceptionRestoresInterruptFlagMarksFailedAndStopsProcessingRemainingCandidates() FAILED
    org.opentest4j.AssertionFailedError at DomainEventOutboxPublisherJobTest.java:373

DomainEventOutboxPublisherJobTest > marksSuccessfulAndFailedPublishesIndependently() FAILED
    org.mockito.exceptions.verification.opentest4j.ArgumentsAreDifferent at DomainEventOutboxPublisherJobTest.java:181

DomainEventOutboxPublisherJobTest > marksFailedWithoutPublishedAtOnConfirmTimeout() FAILED
    org.opentest4j.AssertionFailedError at DomainEventOutboxPublisherJobTest.java:282

DomainEventOutboxPublisherJobTest > marksFailedWithoutPublishedAtOnExecutionFailure() FAILED
    org.opentest4j.AssertionFailedError at DomainEventOutboxPublisherJobTest.java:339

DomainEventOutboxPublisherJobTest > publishesWithCorrelationDataAndMarksPublishedOnPositiveAck() FAILED
    org.mockito.exceptions.verification.opentest4j.ArgumentsAreDifferent at DomainEventOutboxPublisherJobTest.java:225

DomainEventOutboxPublisherJobTest > marksFailedWithoutPublishedAtOnNack() FAILED
    org.opentest4j.AssertionFailedError at DomainEventOutboxPublisherJobTest.java:264

DomainEventOutboxPublisherJobTest > deduplicatesMergedRowsByEventId() FAILED
    org.mockito.exceptions.verification.opentest4j.ArgumentsAreDifferent at DomainEventOutboxPublisherJobTest.java:141

43 tests completed, 9 failed

> Task :test FAILED
```

## GREEN verification

### 1. Focused Domain Event Publisher Tests
Command:
```bash
./gradlew test --tests '*DomainEventOutboxPublisherJobTest'
```

Output:
```text
> Task :compileJava
> Task :processResources UP-TO-DATE
> Task :classes
> Task :compileTestJava
> Task :processTestResources UP-TO-DATE
> Task :testClasses
OpenJDK 64-Bit Server VM warning: Sharing is only supported for boot loader classes because bootstrap classpath has been appended
> Task :test

BUILD SUCCESSFUL in 7s
5 actionable tasks: 3 executed, 2 up-to-date
```

### 2. Messaging, Notification, and Architecture Test Suites
Command:
```bash
./gradlew test --tests '*DomainEvent*' --tests '*Notification*' --tests '*ArchitectureRulesTest'
```

Output:
```text
> Task :compileJava
> Task :processResources UP-TO-DATE
> Task :classes
> Task :compileTestJava
> Task :processTestResources UP-TO-DATE
> Task :testClasses
OpenJDK 64-Bit Server VM warning: Sharing is only supported for boot loader classes because bootstrap classpath has been appended
> Task :test

BUILD SUCCESSFUL in 21s
5 actionable tasks: 3 executed, 2 up-to-date
```

### 3. Spotless Format Verification
Command:
```bash
./gradlew spotlessApply && ./gradlew spotlessCheck
```

Output:
```text
> Task :spotlessJava
> Task :spotlessJavaApply
> Task :spotlessApply

BUILD SUCCESSFUL in 682ms
2 actionable tasks: 2 executed

> Task :spotlessJava
> Task :spotlessJavaCheck
> Task :spotlessCheck

BUILD SUCCESSFUL in 536ms
2 actionable tasks: 2 executed
```

### 4. Full Backend Build
Command:
```bash
./gradlew build
```

Output:
```text
> Task :compileJava UP-TO-DATE
> Task :processResources UP-TO-DATE
> Task :classes UP-TO-DATE
> Task :resolveMainClassName
> Task :bootJar
> Task :jar
> Task :assemble
> Task :spotlessJava UP-TO-DATE
> Task :spotlessJavaCheck UP-TO-DATE
> Task :spotlessCheck UP-TO-DATE
> Task :compileTestJava UP-TO-DATE
> Task :processTestResources UP-TO-DATE
> Task :testClasses UP-TO-DATE
OpenJDK 64-Bit Server VM warning: Sharing is only supported for boot loader classes because bootstrap classpath has been appended
> Task :test
> Task :check
> Task :build

BUILD SUCCESSFUL in 1m 1s
10 actionable tasks: 4 executed, 6 up-to-date
```

## Risks/Blockers

None. The shared outbox publisher enforces correlated broker confirms, respects timeout limits, gracefully handles thread interruption during shutdowns, and preserves prefix filtering and idempotency. All 43 test methods and the full backend build pass cleanly.
