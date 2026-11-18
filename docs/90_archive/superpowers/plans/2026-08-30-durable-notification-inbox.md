# Durable Notification Inbox Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the browser-only mock notification center with an authenticated PostgreSQL inbox projected idempotently from real business events, retained for 90 days, and presented through an accessible on-demand drawer.

**Architecture:** Producer contexts append versioned facts to the shared transactional outbox. A common domain-event exchange delivers ledger facts to Budget and approved receipt, mail, export, and budget facts to the Notifications projection; Notifications never calculates business thresholds. The frontend polls only unread count, fetches pages when the drawer opens, and resolves structured actions locally.

**Tech Stack:** Java 25, Spring Boot 4.1, Spring Data JPA, PostgreSQL/Flyway, RabbitMQ, JUnit 5/Mockito/Testcontainers, Next.js 16 App Router, React 19, TypeScript 6, TanStack Query 5, Headless UI, Tailwind CSS, Vitest/Testing Library.

**Spec:** `docs/90_archive/superpowers/specs/2026-08-29-durable-notification-inbox-design.md`

## Global Constraints

- GitHub Issue #110 and its Kakeibo Project item are the workflow source of truth; each task ends with an Issue progress comment containing `Status`, `Changes`, `Verification`, and `Risks/Blockers`.
- Work only in `/home/mun/wp/kakeibo-notifications-110` on `feat/api-notification-inbox`; do not touch the user's dirty checkout at `/home/mun/wp/kakeibo-app`.
- Notifications is an event projection. Producer contexts never write `notifications` rows directly.
- Budget owns `spent / amount` and the 80/100 threshold decision. Notifications must not contain budget arithmetic.
- Deduplication keys are deterministic and exactly formatted; no consumer-generated random UUID may be used as a business key.
- Keep `UNIQUE (user_id, deduplication_key)` as the database idempotency authority.
- Persist only closed notification/action types and JSON parameters; never persist an arbitrary Next.js URL, HTML, or translated display string.
- Poll `GET /notifications/unread-count` at about 60 seconds; never poll the full inbox. Fetch list pages only while/opening the drawer.
- Retention defaults to exactly 90 days through `NOTIFICATION_RETENTION_DAYS`; cleanup uses a fixed-clock-testable strict-before cutoff.
- Toasts remain transient through `NotificationProvider` and never enter the inbox.
- All Java public types and non-trivial public/protected methods follow the repository Javadoc policy.
- All icon-only close/read/dismiss controls expose localized accessible names and at least `h-11 w-11` (44 by 44 CSS pixels), with visible focus and pending/disabled states.
- Follow TDD for every task: observe the focused test fail before implementing, then run it green before committing.
- Do not hand-edit Orval-generated files. Generate them from a running backend only after the backend contract is complete.

---

### Task 1: Notification persistence, idempotency, and retention

**Files:**
- Create: `backend/src/main/resources/db/migration/V36__create_notifications.sql`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/domain/NotificationType.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/domain/NotificationCategory.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/domain/NotificationPriority.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/domain/NotificationActionType.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/application/NotificationProjection.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/application/ProjectionResult.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/application/NotificationView.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/application/NotificationFilter.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/application/NotificationPage.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/application/NotificationRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/application/NotificationProjectionService.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/application/NotificationRetentionService.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/infrastructure/persistence/NotificationEntity.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/infrastructure/persistence/NotificationJpaRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/infrastructure/persistence/JpaNotificationRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/infrastructure/maintenance/NotificationRetentionProperties.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/infrastructure/maintenance/NotificationRetentionJob.java`
- Modify: `backend/src/main/resources/application.yml`
- Test: `backend/src/test/java/kakeibo/contexts/notifications/infrastructure/persistence/NotificationPersistenceIntegrationTest.java`
- Test: `backend/src/test/java/kakeibo/contexts/notifications/application/NotificationRetentionServiceTest.java`

**Interfaces:**
- Consumes: `kakeibo.platform.id.UuidGenerator`, injected `Clock`, and PostgreSQL JSONB.
- Produces: `NotificationRepository`, `NotificationProjectionService.project(NotificationProjection): ProjectionResult`, durable inbox schema, and strict-before batched cleanup for later API and consumers.

- [ ] **Step 1: Write failing persistence and idempotency tests**

```java
@Test
void insertsOneRowForRepeatedBusinessKeyEvenWhenEventIdsDiffer() {
  UUID userId = fixtureUser();
  NotificationProjection first = receiptProjection(userId, UUID.fromString("00000000-0000-0000-0000-000000000011"));
  NotificationProjection retry = receiptProjection(userId, UUID.fromString("00000000-0000-0000-0000-000000000012"));

  assertThat(service.project(first)).isEqualTo(ProjectionResult.CREATED);
  assertThat(service.project(retry)).isEqualTo(ProjectionResult.ALREADY_PROJECTED);
  assertThat(repository.countUnread(userId)).isEqualTo(1);
}

@Test
void sameBusinessKeyRemainsAvailableToAnotherUser() {
  assertThat(service.project(receiptProjection(firstUser, eventOne))).isEqualTo(ProjectionResult.CREATED);
  assertThat(service.project(receiptProjection(secondUser, eventTwo))).isEqualTo(ProjectionResult.CREATED);
}
```

The fixture must use the exact key `ocr-ready:{receiptId}` and assert `content_params`/`action_params` round-trip as JSON objects rather than strings containing JSON.

- [ ] **Step 2: Run the focused persistence test and confirm RED**

Run:

```bash
cd backend
./gradlew test --tests '*NotificationPersistenceIntegrationTest'
```

Expected: FAIL because migration V36 and notification types/repositories do not exist.

- [ ] **Step 3: Create the schema and closed domain vocabulary**

Use this schema shape, preserving the exact unique and read indexes:

```sql
CREATE TABLE notifications (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    source_event_id UUID NOT NULL,
    notification_type VARCHAR(64) NOT NULL,
    category VARCHAR(32) NOT NULL,
    priority VARCHAR(16) NOT NULL,
    content_params JSONB NOT NULL DEFAULT '{}'::jsonb,
    action_type VARCHAR(48),
    action_params JSONB NOT NULL DEFAULT '{}'::jsonb,
    deduplication_key VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    read_at TIMESTAMPTZ,
    dismissed_at TIMESTAMPTZ,
    CONSTRAINT uq_notifications_user_dedup UNIQUE (user_id, deduplication_key)
);

CREATE INDEX idx_notifications_user_visible_created
    ON notifications (user_id, dismissed_at, created_at DESC, id DESC);
CREATE INDEX idx_notifications_user_unread
    ON notifications (user_id, created_at DESC)
    WHERE read_at IS NULL AND dismissed_at IS NULL;
```

Define exact enum constants:

```java
public enum NotificationType {
  RECEIPT_READY_FOR_REVIEW,
  MAIL_IMPORT_READY_FOR_REVIEW,
  EXPORT_COMPLETED,
  EXPORT_FAILED,
  BUDGET_THRESHOLD_REACHED
}

public enum NotificationActionType {
  REVIEW_RECEIPT,
  REVIEW_MAIL_IMPORT,
  VIEW_EXPORT_JOB,
  VIEW_BUDGET
}

public enum NotificationCategory { BUDGET, RECEIPT, MAIL_IMPORT, EXPORT }

public enum NotificationPriority { HIGH, MEDIUM, LOW }

public record NotificationProjection(
    UUID sourceEventId,
    UUID userId,
    NotificationType type,
    NotificationCategory category,
    NotificationPriority priority,
    Map<String, Object> contentParams,
    NotificationActionType actionType,
    Map<String, Object> actionParams,
    String deduplicationKey,
    OffsetDateTime createdAt) {}

public record NotificationView(
    UUID id,
    NotificationType type,
    NotificationCategory category,
    NotificationPriority priority,
    Map<String, Object> contentParams,
    NotificationActionType actionType,
    Map<String, Object> actionParams,
    OffsetDateTime createdAt,
    OffsetDateTime readAt) {
  public boolean read() { return readAt != null; }
}

public enum NotificationFilter { ALL, UNREAD, ALERTS }

public record NotificationPage(List<NotificationView> items, int page, int size, long total) {}
```

- [ ] **Step 4: Implement an insert-on-conflict repository boundary**

Use a native `INSERT ... ON CONFLICT (user_id, deduplication_key) DO NOTHING`; do not catch `DataIntegrityViolationException` after `save()` because that marks the transaction rollback-only.

```java
public interface NotificationRepository {
  boolean insertIfAbsent(NotificationProjection projection, UUID notificationId);
  NotificationPage list(UUID userId, NotificationFilter filter, int page, int size);
  long countUnread(UUID userId);
  boolean markRead(UUID userId, UUID notificationId, OffsetDateTime now);
  int markAllRead(UUID userId, OffsetDateTime now);
  boolean dismiss(UUID userId, UUID notificationId, OffsetDateTime now);
  int dismissAll(UUID userId, OffsetDateTime now);
  int deleteCreatedBefore(OffsetDateTime cutoff, int limit);
}

public enum ProjectionResult { CREATED, ALREADY_PROJECTED }
```

`markRead` uses `read_at = COALESCE(read_at, :now)` and filters `dismissed_at IS NULL`. Every single and bulk mutation includes `user_id` in its predicate.

- [ ] **Step 5: Write the failing retention boundary tests**

```java
@Test
void deletesOnlyRowsStrictlyOlderThanTheConfiguredCutoff() {
  Clock clock = Clock.fixed(Instant.parse("2026-08-30T00:00:00Z"), ZoneOffset.UTC);
  when(repository.deleteCreatedBefore(OffsetDateTime.parse("2026-06-01T00:00:00Z"), 500))
      .thenReturn(2, 0);

  assertThat(new NotificationRetentionService(repository, clock, 90, 500).purgeExpired())
      .isEqualTo(2);
  verify(repository, times(2)).deleteCreatedBefore(OffsetDateTime.parse("2026-06-01T00:00:00Z"), 500);
}
```

Add an integration assertion that a row exactly at the cutoff survives while one nanosecond older is deleted.

- [ ] **Step 6: Implement configuration and daily bounded cleanup**

Bind the approved environment variable without inventing a second retention setting:

```yaml
app:
  notifications:
    retention-days: ${NOTIFICATION_RETENTION_DAYS:90}
    cleanup-cron: ${NOTIFICATION_CLEANUP_CRON:0 15 3 * * *}
    cleanup-batch-size: ${NOTIFICATION_CLEANUP_BATCH_SIZE:500}
```

Use `@Min(1)` on days/batch size and `@Scheduled(cron = "${app.notifications.cleanup-cron:0 15 3 * * *}")`. Loop until the repository deletes fewer than the batch size; keep each delete batch transactional rather than wrapping the entire purge in one transaction.

- [ ] **Step 7: Run focused tests, format, and commit**

```bash
cd backend
./gradlew test --tests '*NotificationPersistenceIntegrationTest' --tests '*NotificationRetentionServiceTest'
./gradlew spotlessApply
./gradlew spotlessCheck
cd ..
git add backend/src/main/resources/db/migration/V36__create_notifications.sql backend/src/main/java/kakeibo/contexts/notifications backend/src/test/java/kakeibo/contexts/notifications backend/src/main/resources/application.yml
git commit -m "feat(backend): persist notification inbox"
```

Expected: focused tests and Spotless pass; only Task 1 files are committed.

---

### Task 2: Authenticated notification API and ownership-safe mutations

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/notifications/application/NotificationQueryService.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/application/NotificationCommandService.java`
- Create: `backend/src/main/java/kakeibo/api/contract/notifications/NotificationDtos.java`
- Create: `backend/src/main/java/kakeibo/api/controller/NotificationController.java`
- Test: `backend/src/test/java/kakeibo/contexts/notifications/application/NotificationCommandServiceTest.java`
- Test: `backend/src/test/java/kakeibo/api/controller/NotificationControllerMockMvcTest.java`

**Interfaces:**
- Consumes: Task 1 `NotificationRepository`/`NotificationView`; `UserPrincipal`; `PageDtos.PageResponse<T>`.
- Produces: the six authenticated HTTP endpoints consumed by frontend Task 7.

- [ ] **Step 1: Write failing command ownership and timestamp tests**

```java
@Test
void markReadUsesTheAuthenticatedOwnerAndOneClockInstant() {
  UUID userId = UUID.randomUUID();
  UUID notificationId = UUID.randomUUID();
  when(repository.markRead(userId, notificationId, NOW)).thenReturn(true);

  service.markRead(userId, notificationId);

  verify(repository).markRead(userId, notificationId, NOW);
}

@Test
void foreignOrMissingNotificationUsesTheSameNotFoundContract() {
  when(repository.dismiss(userId, notificationId, NOW)).thenReturn(false);
  assertThatThrownBy(() -> service.dismiss(userId, notificationId))
      .isInstanceOf(NotFoundException.class)
      .hasMessage("Notification not found");
}
```

Also assert `markAllRead` and `dismissAll` never accept a user ID from an HTTP request body.

- [ ] **Step 2: Run command tests and confirm RED**

```bash
cd backend
./gradlew test --tests '*NotificationCommandServiceTest'
```

Expected: FAIL because the query/command services do not exist.

- [ ] **Step 3: Implement query/command contracts**

```java
public record ListNotificationsQuery(UUID userId, NotificationFilter filter, int page, int size) {}

public record UnreadCount(long count) {}
```

Consume the Task 1 `NotificationPage` record. Clamp `page >= 0` and `1 <= size <= 100`; default `filter=ALL`, `page=0`, `size=20`. `ALERTS` means priority `HIGH` or category `BUDGET`. Preserve the first `readAt` on repeated reads and make repeated bulk operations return success.

- [ ] **Step 4: Write failing authenticated controller tests**

```java
mockMvc.perform(get("/notifications/unread-count").with(user(principal)))
    .andExpect(status().isOk())
    .andExpect(jsonPath("$.count").value(3));

mockMvc.perform(post("/notifications/{id}/dismiss", notificationId).with(user(principal)))
    .andExpect(status().isNoContent());

verify(commands).dismiss(principal.id(), notificationId);
```

Cover exact routes:

```text
GET   /notifications
GET   /notifications/unread-count
PATCH /notifications/{id}/read
POST  /notifications/read-all
POST  /notifications/{id}/dismiss
POST  /notifications/dismiss-all
```

Assert the response does not serialize `userId`, `sourceEventId`, `deduplicationKey`, `dismissedAt`, or raw persistence fields.

- [ ] **Step 5: Implement controller and DTO mapping**

```java
public record NotificationResponse(
    UUID id,
    NotificationType type,
    NotificationCategory category,
    NotificationPriority priority,
    Map<String, Object> contentParams,
    NotificationActionType actionType,
    Map<String, Object> actionParams,
    OffsetDateTime createdAt,
    boolean read) {}

public record UnreadCountResponse(long count) {}
```

Annotate mutation methods with stable `@MutationAction` names (`notifications.read`, `notifications.read-all`, `notifications.dismiss`, `notifications.dismiss-all`) and return `204 No Content` for successful mutations.

- [ ] **Step 6: Run focused API tests and commit**

```bash
cd backend
./gradlew test --tests '*NotificationCommandServiceTest' --tests '*NotificationControllerMockMvcTest'
./gradlew spotlessApply spotlessCheck
cd ..
git add backend/src/main/java/kakeibo/api/contract/notifications backend/src/main/java/kakeibo/api/controller/NotificationController.java backend/src/main/java/kakeibo/contexts/notifications/application backend/src/test/java/kakeibo/api/controller/NotificationControllerMockMvcTest.java backend/src/test/java/kakeibo/contexts/notifications/application/NotificationCommandServiceTest.java
git commit -m "feat(api): add notification inbox endpoints"
```

---

### Task 3: Shared durable domain-event delivery topology

**Files:**
- Create: `backend/src/main/java/kakeibo/platform/messaging/domain/DomainEventMessagingProperties.java`
- Create: `backend/src/main/java/kakeibo/platform/messaging/domain/DomainEventRabbitConfig.java`
- Create: `backend/src/main/java/kakeibo/platform/messaging/domain/DomainEventOutboxPublisherJob.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptOcrOutboxPublisherJob.java`
- Modify: `backend/src/main/resources/application.yml`
- Test: `backend/src/test/java/kakeibo/platform/messaging/domain/DomainEventOutboxPublisherJobTest.java`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptOcrOutboxPublisherJobTest.java`

**Interfaces:**
- Consumes: existing `OutboxEventRepository`, `RabbitTemplate`, and event `routing_key` prefixes.
- Produces: one durable `kakeibo.domain-events` topic exchange, a Budget input queue, a Notifications projection queue, DLQ bindings, and a publisher for only the approved source-event prefixes.

- [ ] **Step 1: Write failing publisher isolation tests**

```java
@Test
void publishesOnlyApprovedDomainFactsToTheDomainExchange() {
  when(events.findPublishableByRoutingKeyPrefix(anyString(), eq(25), eq(100)))
      .thenAnswer(invocation -> rowsForPrefix(invocation.getArgument(0)));

  publisher.publishPendingEvents();

  verify(rabbit).convertAndSend("kakeibo.domain-events", "budget.threshold.reached.v1", payload);
  verify(rabbit, never()).convertAndSend("kakeibo.domain-events", "receipt.ocr.job.queued.v1", payload);
}

@Test
void receiptWorkerPublisherDoesNotClaimReceiptReviewFacts() {
  publisher.publishPendingEvents();
  verify(events).findPublishableByRoutingKeyPrefix("receipt.ocr.", 25, 100);
  verify(events, never()).findPublishableByRoutingKeyPrefix("receipt.", 25, 100);
}
```

- [ ] **Step 2: Run focused messaging tests and confirm RED**

```bash
cd backend
./gradlew test --tests '*DomainEventOutboxPublisherJobTest' --tests '*ReceiptOcrOutboxPublisherJobTest'
```

Expected: FAIL because the common publisher/topology is absent and receipt still scans the broad `receipt.` prefix.

- [ ] **Step 3: Implement properties and topology**

Bind exact defaults:

```yaml
app:
  domain-events:
    exchange: ${DOMAIN_EVENTS_EXCHANGE:kakeibo.domain-events}
    notification-queue: ${NOTIFICATION_EVENTS_QUEUE:kakeibo.notifications.projection}
    budget-queue: ${BUDGET_EVENTS_QUEUE:kakeibo.budget.transaction-events}
    dead-letter-exchange: ${DOMAIN_EVENTS_DLX:kakeibo.domain-events.dlx}
    dead-letter-queue: ${DOMAIN_EVENTS_DLQ:kakeibo.domain-events.dlq}
    outbox-poll-ms: ${DOMAIN_EVENTS_OUTBOX_POLL_MS:2000}
    outbox-max-retries: ${DOMAIN_EVENTS_OUTBOX_MAX_RETRIES:25}
```

Bind the Budget queue to `ledger.budget-impact.#`. Bind the Notifications queue to all four patterns:

```text
receipt.review.#
mail.candidate.#
export.job.#
budget.threshold.#
```

Declare durable queues/exchanges and a dead-letter exchange. Use a listener container factory with `defaultRequeueRejected=false`, matching existing messaging behavior.

- [ ] **Step 4: Implement prefix-owned outbox publishing**

The common publisher merges rows for these exact prefixes before publishing and marking each row independently:

```java
private static final List<String> PREFIXES = List.of(
    "ledger.budget-impact.",
    "receipt.review.",
    "mail.candidate.",
    "export.job.",
    "budget.threshold.");
```

Deduplicate the merged rows by `eventId`, publish to the configured domain exchange using each row's routing key, and retain the existing `PUBLISHED`/`FAILED`/retry-count behavior. Narrow `ReceiptOcrOutboxPublisherJob.ROUTING_PREFIX` to `receipt.ocr.` so the two publishers cannot race for the same row.

- [ ] **Step 5: Run focused tests, architecture tests, and commit**

```bash
cd backend
./gradlew test --tests '*DomainEventOutboxPublisherJobTest' --tests '*ReceiptOcrOutboxPublisherJobTest' --tests '*ArchitectureRulesTest'
./gradlew spotlessApply spotlessCheck
cd ..
git add backend/src/main/java/kakeibo/platform/messaging/domain backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptOcrOutboxPublisherJob.java backend/src/main/resources/application.yml backend/src/test/java/kakeibo/platform/messaging/domain backend/src/test/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptOcrOutboxPublisherJobTest.java
git commit -m "feat(backend): publish durable domain events"
```

---

### Task 4: Receipt, mail-import, and export completion events

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptReadyForReviewV1.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptEventOutboxPort.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptEventOutboxAdapter.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptJobProcessor.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailCandidateEvents.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/application/port/MailImportCandidateReadyV1.java`
- Create: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/messaging/OutboxMailCandidateEvents.java`
- Modify: `backend/src/main/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailRunItemRepository.java`
- Create: `backend/src/main/java/kakeibo/contexts/dataportability/shared/application/ExportJobEvents.java`
- Create: `backend/src/main/java/kakeibo/contexts/dataportability/shared/application/ExportJobCompletedV1.java`
- Create: `backend/src/main/java/kakeibo/contexts/dataportability/shared/application/ExportJobFailedV1.java`
- Create: `backend/src/main/java/kakeibo/contexts/dataportability/shared/application/ExportJobCompletionService.java`
- Create: `backend/src/main/java/kakeibo/contexts/dataportability/shared/infrastructure/messaging/OutboxExportJobEvents.java`
- Modify: `backend/src/main/java/kakeibo/contexts/dataportability/shared/infrastructure/ExportJobWorker.java`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/application/ReceiptJobProcessorTest.java`
- Test: `backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailRunItemRepositoryTest.java`
- Test: `backend/src/test/java/kakeibo/contexts/dataportability/shared/application/ExportJobCompletionServiceTest.java`
- Test: `backend/src/test/java/kakeibo/contexts/dataportability/shared/infrastructure/ExportJobWorkerTest.java`

**Interfaces:**
- Consumes: Task 3 domain routing prefixes and the shared outbox table.
- Produces: `ReceiptReadyForReviewV1`, `MailImportCandidateReadyV1`, `ExportJobCompletedV1`, and `ExportJobFailedV1` rows committed atomically with their owning aggregate changes.

- [ ] **Step 1: Write failing producer transaction tests**

```java
verify(receiptEvents).appendReadyForReview(argThat(event ->
    event.userId().equals(USER_ID) && event.receiptId().equals(RECEIPT_ID)));

verify(mailCandidateEvents).append(argThat(event ->
    event.userId().equals(USER_ID) && event.importCandidateId().equals(savedCandidate.getId())));

verify(exportEvents).append(argThat(event ->
    event instanceof ExportJobCompletedV1 completed
        && completed.exportJobId().equals(JOB_ID)
        && completed.exportType() == ExportType.BACKUP));
```

Add negative assertions: failed OCR does not emit ready; duplicate/existing mail candidate does not emit ready; export completion does not emit failure and vice versa.

- [ ] **Step 2: Run producer tests and confirm RED**

```bash
cd backend
./gradlew test --tests '*ReceiptJobProcessorTest' --tests '*JpaMailRunItemRepositoryTest' --tests '*ExportJobCompletionServiceTest' --tests '*ExportJobWorkerTest'
```

Expected: FAIL because completion facts and event ports do not exist.

- [ ] **Step 3: Implement receipt and mail facts in their existing transactions**

Use exact routes and payloads:

```text
receipt.review.ready.v1 -> ReceiptReadyForReviewV1(eventId, userId, receiptId, occurredAt)
mail.candidate.ready.v1 -> MailImportCandidateReadyV1(eventId, userId, importCandidateId, occurredAt)
```

`ReceiptJobProcessor.complete(...)` appends only after session/job/draft state has been saved as ready. `JpaMailRunItemRepository.saveCandidate(...)` appends only after `saveAndFlush(candidate)` inside the existing `REQUIRES_NEW` outcome transaction. Generate source `eventId` through the application's UUIDv7 generator; do not derive it from the notification deduplication key.

- [ ] **Step 4: Add a transactional export completion boundary**

Keep file generation in `ExportJobWorker`, but move terminal database state plus outbox append into this transactional service:

```java
@Transactional
public ExportJob complete(
    UUID jobId, String filePath, long fileSizeBytes, long rowCount, OffsetDateTime completedAt) {
  ExportJob current = jobs.findById(jobId).orElseThrow(() -> new NotFoundException("Export job not found"));
  ExportJob completed = jobs.save(current.markCompleted(filePath, fileSizeBytes, rowCount, completedAt));
  events.append(new ExportJobCompletedV1(ids.generate(), completed.userId(), completed.id(), completed.exportType(), completedAt));
  return completed;
}
```

Implement the equivalent `fail(jobId, errorMessage, failedAt)` that appends `ExportJobFailedV1`. Routes are exactly `export.job.completed.v1` and `export.job.failed.v1`.

- [ ] **Step 5: Run focused tests, format, and commit**

```bash
cd backend
./gradlew test --tests '*ReceiptJobProcessorTest' --tests '*JpaMailRunItemRepositoryTest' --tests '*ExportJobCompletionServiceTest' --tests '*ExportJobWorkerTest'
./gradlew spotlessApply spotlessCheck
cd ..
git add backend/src/main/java/kakeibo/contexts/receipt backend/src/main/java/kakeibo/contexts/imports/mail backend/src/main/java/kakeibo/contexts/dataportability/shared backend/src/test/java/kakeibo/contexts/receipt/application/ReceiptJobProcessorTest.java backend/src/test/java/kakeibo/contexts/imports/mail/infrastructure/persistence/JpaMailRunItemRepositoryTest.java backend/src/test/java/kakeibo/contexts/dataportability/shared
git commit -m "feat(backend): emit notification source events"
```

---

### Task 5: Ledger impact facts and Budget-owned threshold events

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionBudgetImpactChangedV1.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionEvents.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/transaction/application/TransactionCommandService.java`
- Modify: `backend/src/main/java/kakeibo/contexts/ledger/transaction/infrastructure/messaging/OutboxTransactionEvents.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/budget/application/BudgetThresholdReachedV1.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/budget/application/BudgetThresholdEvents.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/budget/application/BudgetThresholdEvaluator.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/budget/infrastructure/messaging/BudgetImpactChangedConsumer.java`
- Create: `backend/src/main/java/kakeibo/contexts/ledger/budget/infrastructure/messaging/OutboxBudgetThresholdEvents.java`
- Test: `backend/src/test/java/kakeibo/contexts/ledger/transaction/application/TransactionCommandServiceTest.java`
- Test: `backend/src/test/java/kakeibo/contexts/ledger/budget/application/BudgetThresholdEvaluatorTest.java`
- Test: `backend/src/test/java/kakeibo/contexts/ledger/budget/infrastructure/messaging/BudgetImpactChangedConsumerTest.java`

**Interfaces:**
- Consumes: Task 3 `ledger.budget-impact.#` queue and existing Budget/Transaction repositories.
- Produces: Budget-owned `BudgetThresholdReachedV1` facts at 80 and 100, without any notification dependency.

- [ ] **Step 1: Write failing Ledger event-coverage tests**

```java
verify(events).append(argThat((TransactionBudgetImpactChangedV1 event) ->
    event.affectedPeriods().equals(List.of(new AffectedBudgetPeriodV1(CATEGORY_ID, "2026-08")))));
```

Cover manual create, imported create, update, and delete. Update must include the de-duplicated union of old and new expense category/month periods. Income, transfer, and uncategorized entries produce an empty affected-period list and do not append a budget-impact event. Existing `TransactionDeletedV1` behavior remains unchanged.

- [ ] **Step 2: Run Ledger tests and confirm RED**

```bash
cd backend
./gradlew test --tests '*TransactionCommandServiceTest'
```

Expected: FAIL because `TransactionBudgetImpactChangedV1` and the append overload are absent.

- [ ] **Step 3: Implement the versioned impact fact**

```java
public record TransactionBudgetImpactChangedV1(
    UUID eventId,
    UUID transactionId,
    UUID userId,
    List<AffectedBudgetPeriodV1> affectedPeriods,
    OffsetDateTime occurredAt) {
  public record AffectedBudgetPeriodV1(UUID categoryId, String month) {}
}
```

Append the fact under `ledger.budget-impact.changed.v1` after successful balance/persistence effects. Build periods from `TransactionType.EXPENSE`, non-null category, and `transactionDate` formatted `yyyy-MM`; sort by category UUID then month so serialized payloads are deterministic.

- [ ] **Step 4: Write failing Budget ownership tests**

```java
@Test
void jumpFromSeventyToOneHundredTenEmitsBothOwnedThresholdFacts() {
  when(budgets.find(USER_ID, CATEGORY_ID, LocalDate.of(2026, 8, 1)))
      .thenReturn(Optional.of(budgetOf("1000")));
  when(transactions.expenseTotalsByCategory(USER_ID, start, end))
      .thenReturn(Map.of(CATEGORY_ID, new BigDecimal("1100")));

  evaluator.evaluate(USER_ID, CATEGORY_ID, YearMonth.of(2026, 8), NOW);

  verify(events).append(argThat(event -> event.threshold() == 80));
  verify(events).append(argThat(event -> event.threshold() == 100));
}
```

Also cover 79.99% (none), exactly 80 (80 only), exactly 100 (both), missing budget (none), and repeated evaluation (same deterministic business fields may be emitted again; Notifications deduplicates later).

- [ ] **Step 5: Implement evaluator and consumer without notification imports**

`BudgetImpactChangedConsumer` parses `TransactionBudgetImpactChangedV1`, validates `yyyy-MM`, and invokes the evaluator for every unique period. `BudgetThresholdEvaluator` queries the current budget and spending, decides thresholds, and appends:

```java
new BudgetThresholdReachedV1(
    ids.generate(), userId, budget.id(), month.toString(), threshold, occurredAt)
```

The outbox adapter serializes it under `budget.threshold.reached.v1`. Add or retain an ArchUnit assertion that `kakeibo.contexts.ledger.budget..` does not depend on `kakeibo.contexts.notifications..`.

- [ ] **Step 6: Run focused and architecture tests, then commit**

```bash
cd backend
./gradlew test --tests '*TransactionCommandServiceTest' --tests '*BudgetThresholdEvaluatorTest' --tests '*BudgetImpactChangedConsumerTest' --tests '*ArchitectureRulesTest'
./gradlew spotlessApply spotlessCheck
cd ..
git add backend/src/main/java/kakeibo/contexts/ledger backend/src/test/java/kakeibo/contexts/ledger backend/src/test/java/kakeibo/architecture/ArchitectureRulesTest.java
git commit -m "feat(ledger): emit budget threshold events"
```

---

### Task 6: Idempotent notification event projection

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/notifications/infrastructure/messaging/NotificationProjectionConsumer.java`
- Create: `backend/src/main/java/kakeibo/contexts/notifications/infrastructure/messaging/NotificationEventMapper.java`
- Test: `backend/src/test/java/kakeibo/contexts/notifications/infrastructure/messaging/NotificationEventMapperTest.java`
- Test: `backend/src/test/java/kakeibo/contexts/notifications/infrastructure/messaging/NotificationProjectionConsumerTest.java`
- Test: `backend/src/test/java/kakeibo/contexts/notifications/infrastructure/messaging/NotificationProjectionIntegrationTest.java`

**Interfaces:**
- Consumes: Tasks 1, 3, 4, and 5 projection service and versioned source events.
- Produces: exact structured notification types/parameters/actions and deterministic deduplication keys.

- [ ] **Step 1: Write failing exact-mapping tests**

```java
assertThat(mapper.map(receiptEvent)).satisfies(projection -> {
  assertThat(projection.deduplicationKey()).isEqualTo("ocr-ready:" + RECEIPT_ID);
  assertThat(projection.type()).isEqualTo(NotificationType.RECEIPT_READY_FOR_REVIEW);
  assertThat(projection.actionType()).isEqualTo(NotificationActionType.REVIEW_RECEIPT);
  assertThat(projection.actionParams()).containsEntry("receiptId", RECEIPT_ID.toString());
});

assertThat(mapper.map(budget80Event).deduplicationKey())
    .isEqualTo("budget-threshold:" + BUDGET_ID + ":2026-08:80");
assertThat(mapper.map(budget100Event).deduplicationKey())
    .isEqualTo("budget-threshold:" + BUDGET_ID + ":2026-08:100");
```

Assert all approved keys exactly:

```text
ocr-ready:{receiptId}
mail-import-review:{importCandidateId}
export-completed:{exportJobId}
export-failed:{exportJobId}
budget-threshold:{budgetId}:{yyyy-MM}:80
budget-threshold:{budgetId}:{yyyy-MM}:100
```

- [ ] **Step 2: Run mapper tests and confirm RED**

```bash
cd backend
./gradlew test --tests '*NotificationEventMapperTest' --tests '*NotificationProjectionConsumerTest'
```

Expected: FAIL because no consumer/mapper exists.

- [ ] **Step 3: Implement a closed routing-key switch and structured payload mapping**

```java
return switch (routingKey) {
  case "receipt.review.ready.v1" -> map(json.readValue(payload, ReceiptReadyForReviewV1.class));
  case "mail.candidate.ready.v1" -> map(json.readValue(payload, MailImportCandidateReadyV1.class));
  case "export.job.completed.v1" -> map(json.readValue(payload, ExportJobCompletedV1.class));
  case "export.job.failed.v1" -> map(json.readValue(payload, ExportJobFailedV1.class));
  case "budget.threshold.reached.v1" -> map(json.readValue(payload, BudgetThresholdReachedV1.class));
  default -> throw new IllegalArgumentException("Unsupported notification event route: " + routingKey);
};
```

Use only enum-backed type/category/priority/action values. Store identifiers and `month`/`threshold`/`exportType` as plain JSON values. Do not store title, message, CTA label, URL, or HTML.

- [ ] **Step 4: Prove broker retry idempotency and failure propagation**

```java
consumer.consume(route, payload);
consumer.consume(route, sameBusinessFactWithDifferentEventIdPayload);

assertThat(repository.countUnread(USER_ID)).isEqualTo(1);
```

Mock tests must show `ALREADY_PROJECTED` returns normally while an unrelated persistence exception escapes the listener so Rabbit dead-letter/replay policy remains in control. Malformed JSON, unsupported routes, invalid month, and threshold other than 80/100 must not create a row.

- [ ] **Step 5: Run projection tests, format, and commit**

```bash
cd backend
./gradlew test --tests '*NotificationEventMapperTest' --tests '*NotificationProjectionConsumerTest' --tests '*NotificationProjectionIntegrationTest'
./gradlew spotlessApply spotlessCheck
cd ..
git add backend/src/main/java/kakeibo/contexts/notifications/infrastructure/messaging backend/src/test/java/kakeibo/contexts/notifications/infrastructure/messaging
git commit -m "feat(backend): project notification events"
```

---

### Task 7: Frontend notification server state and BFF allowlist

**Files:**
- Create: `frontend/src/features/notifications/model.ts`
- Create: `frontend/src/features/notifications/api.ts`
- Create: `frontend/src/features/notifications/queries.ts`
- Create: `frontend/src/features/notifications/index.ts`
- Modify: `frontend/src/app/api/bff/proxy-policy.ts`
- Modify: `frontend/src/__tests__/bff-proxy.test.ts`
- Modify: `frontend/src/components/notification-center/notification-center-provider.tsx`
- Modify: `frontend/src/app/layout.tsx`
- Modify: `frontend/src/app/(protected)/layout.tsx`
- Test: `frontend/src/__tests__/notification-center-data.test.tsx`

**Interfaces:**
- Consumes: Task 2 endpoint/DTO shapes through `bffRequest`; TanStack Query.
- Produces: count-only polling, on-demand paged list state, optimistic read/dismiss mutations, and authenticated-only provider mounting for Task 8 UI.

- [ ] **Step 1: Write failing BFF allowlist tests**

```typescript
it.each([
  ["GET", ["notifications"]],
  ["GET", ["notifications", "unread-count"]],
  ["PATCH", ["notifications", "id", "read"]],
  ["POST", ["notifications", "read-all"]],
  ["POST", ["notifications", "id", "dismiss"]],
  ["POST", ["notifications", "dismiss-all"]],
])("allows %s /%s", (method, path) => expect(isAllowed(method, path)).toBe(true));

expect(isAllowed("POST", ["notifications", "id", "unknown"])).toBe(false);
expect(isAllowed("DELETE", ["notifications", "id"])).toBe(false);
```

- [ ] **Step 2: Write failing query timing and legacy-storage tests**

```typescript
expect(getUnreadCount).toHaveBeenCalledOnce();
expect(listNotifications).not.toHaveBeenCalled();
expect(storageGet).not.toHaveBeenCalled();
expect(storageSet).not.toHaveBeenCalled();

await user.click(screen.getByRole("button", { name: /notifications/i }));
expect(await screen.findByText("Receipt ready")).toBeInTheDocument();
expect(listNotifications).toHaveBeenCalledWith({ page: 0, size: 20, filter: "ALL" });
```

Define `storageGet = vi.spyOn(Storage.prototype, "getItem")` and `storageSet = vi.spyOn(Storage.prototype, "setItem")` before rendering. Mock `getUnreadCount` and `listNotifications` from `features/notifications/api`. Use fake timers to advance 60 seconds and prove unread count refetches while list does not.

- [ ] **Step 3: Run focused frontend tests and confirm RED**

```bash
cd frontend
npm test -- src/__tests__/bff-proxy.test.ts src/__tests__/notification-center-data.test.tsx
```

Expected: FAIL because the allowlist and server-state feature do not exist.

- [ ] **Step 4: Implement typed API and query keys**

```typescript
export const notificationKeys = {
  all: ["notifications"] as const,
  unreadCount: () => [...notificationKeys.all, "unread-count"] as const,
  list: (filter: NotificationFilter) => [...notificationKeys.all, "list", filter] as const,
};

export function useUnreadNotificationCount() {
  return useQuery({
    queryKey: notificationKeys.unreadCount(),
    queryFn: getUnreadCount,
    refetchInterval: 60_000,
  });
}

export function useNotifications(filter: NotificationFilter, enabled: boolean) {
  return useInfiniteQuery({
    queryKey: notificationKeys.list(filter),
    queryFn: ({ pageParam = 0 }) => listNotifications({ page: pageParam, size: 20, filter }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.page + 1) * last.size < last.total ? last.page + 1 : undefined,
    enabled,
  });
}
```

Model `actionType` as a closed union and `actionParams`/`contentParams` as `Record<string, unknown>`. Keep validation in the resolvers, not via unsafe casts in the component.

- [ ] **Step 5: Implement optimistic mutation behavior**

For each mutation, cancel count/list queries, snapshot affected cache data, update count/rows locally, and return the snapshot from `onMutate`. On error restore both snapshots. On settlement invalidate unread count; invalidate the first list page when the drawer opens. Pending bulk operations disable their corresponding controls.

```typescript
onError: (_error, _variables, context) => {
  if (context?.lists) restoreNotificationLists(queryClient, context.lists);
  if (context?.count !== undefined)
    queryClient.setQueryData(notificationKeys.unreadCount(), context.count);
},
onSettled: () => queryClient.invalidateQueries({ queryKey: notificationKeys.unreadCount() }),
```

- [ ] **Step 6: Move provider mounting under authenticated layout**

Remove `NotificationCenterProvider`/`NotificationCenter` from root `app/layout.tsx`. Wrap `AppShell` and render `NotificationCenter` inside `app/(protected)/layout.tsx`, after session validation. The provider owns `isOpen` and query hooks; it has no mock array, random IDs, default notifications, or `localStorage` calls.

- [ ] **Step 7: Run focused tests, lint, and commit**

```bash
cd frontend
npm test -- src/__tests__/bff-proxy.test.ts src/__tests__/notification-center-data.test.tsx src/__tests__/hydration-safety.test.tsx
npm run lint
cd ..
git add frontend/src/features/notifications frontend/src/app/api/bff/proxy-policy.ts frontend/src/app/layout.tsx 'frontend/src/app/(protected)/layout.tsx' frontend/src/components/notification-center/notification-center-provider.tsx frontend/src/__tests__/bff-proxy.test.ts frontend/src/__tests__/notification-center-data.test.tsx frontend/src/__tests__/hydration-safety.test.tsx
git commit -m "feat(frontend): load durable notifications"
```

---

### Task 8: Structured actions, localized content, and accessible drawer controls

**Files:**
- Create: `frontend/src/features/notifications/presentation.ts`
- Create: `frontend/src/features/notifications/action-resolver.ts`
- Modify: `frontend/src/components/notification-center/NotificationBell.tsx`
- Modify: `frontend/src/components/notification-center/NotificationCenter.tsx`
- Modify: `frontend/src/i18n/translations.ts`
- Modify: `frontend/src/__tests__/notification-center.test.tsx`
- Test: `frontend/src/__tests__/notification-presentation.test.ts`

**Interfaces:**
- Consumes: Task 7 models/provider/query mutations and existing app routes.
- Produces: safe route resolution, English/Japanese/Vietnamese presentation, recoverable UI states, and 44×44 accessible controls.

- [ ] **Step 1: Write failing structured-action and presentation tests**

```typescript
expect(resolveNotificationAction({
  actionType: "REVIEW_RECEIPT",
  actionParams: { receiptId: "0d27dca0-64cc-4daa-891f-b38a55290d88" },
})).toBe("/tools/receipt-ocr/0d27dca0-64cc-4daa-891f-b38a55290d88");

expect(resolveNotificationAction({
  actionType: "REVIEW_MAIL_IMPORT",
  actionParams: { importCandidateId: "0d27dca0-64cc-4daa-891f-b38a55290d88" },
})).toBe("/tools/mail-import/candidates/0d27dca0-64cc-4daa-891f-b38a55290d88");

expect(resolveNotificationAction({ actionType: "VIEW_BUDGET", actionParams: { budgetId, month: "2026-08" } }))
  .toBe("/budgets?month=2026-08");
expect(resolveNotificationAction({ actionType: "UNKNOWN", actionParams: { url: "https://evil.example" } } as never))
  .toBeNull();
```

Test `VIEW_EXPORT_JOB` maps BACKUP to `/tools/backup` and other export types to `/tools/export`. Invalid UUID/month/required params return `null`, never a partial or external URL.

- [ ] **Step 2: Write failing interaction/accessibility tests**

```typescript
expect(screen.getByRole("button", { name: /close notifications/i })).toHaveClass("h-11", "w-11");
expect(screen.getByRole("button", { name: /dismiss receipt ready/i })).toHaveClass("h-11", "w-11");
expect(screen.getByRole("button", { name: /mark receipt ready as read/i })).toHaveClass("h-11", "w-11");

await user.keyboard("{Escape}");
expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
expect(screen.getByRole("button", { name: /notifications/i })).toHaveFocus();
```

Cover focus staying inside the open drawer, backdrop close, pending disabled state, rollback error with retry, skeleton, empty state, filter tabs, load-more, and full unread count in the bell's accessible name.

- [ ] **Step 3: Run focused UI tests and confirm RED**

```bash
cd frontend
npm test -- src/__tests__/notification-center.test.tsx src/__tests__/notification-presentation.test.ts
```

Expected: FAIL because current drawer expects `title/message/actionUrl` and uses 24/32-pixel item/header targets.

- [ ] **Step 4: Implement safe presentation and action resolvers**

Map each `NotificationType` to existing `t(key, params)` calls and add all required keys in English, Japanese, and Vietnamese. Render parameters as text only. Keep CTA text derived from action type. Do not use `dangerouslySetInnerHTML`.

Use `encodeURIComponent` only after UUID/month validation. `VIEW_BUDGET` uses the month query; `budgetId` remains validated data for future highlighting but does not become an unsupported arbitrary URL fragment.

- [ ] **Step 5: Rebuild the drawer on Headless UI dialog semantics**

Use `Dialog`, `DialogBackdrop`, and `DialogPanel` from `@headlessui/react` to obtain focus trapping, Escape behavior, and focus return. Preserve current styling tokens and right-side drawer layout. Apply:

```text
header close/clear: h-11 w-11
item mark-read/dismiss: h-11 w-11
adjacent action gap: gap-2
icons: h-[18px] w-[18px] or h-5 w-5
focus: focus-visible:ring-2 or ring-4 using var(--focus-ring)
motion: duration-200/300 plus motion-reduce:transition-none
```

Make list/action mutations disable only the affected control and expose `aria-busy`. The error region remains attached to the drawer and offers a retry button; do not use a transient toast for a list-load failure.

- [ ] **Step 6: Run UI tests at small viewport assumptions, lint, and commit**

```bash
cd frontend
npm test -- src/__tests__/notification-center.test.tsx src/__tests__/notification-presentation.test.ts src/__tests__/notification-center-data.test.tsx
npm run lint
cd ..
git add frontend/src/features/notifications frontend/src/components/notification-center frontend/src/i18n/translations.ts frontend/src/__tests__/notification-center.test.tsx frontend/src/__tests__/notification-presentation.test.ts
git commit -m "feat(frontend): refine notification inbox UX"
```

Inspect the rendered class structure to confirm no fixed child width can force horizontal scrolling at 375 pixels and that all four themes/languages use semantic tokens rather than new hardcoded colors.

---

### Task 9: Contract generation, canonical documentation, and full verification

**Files:**
- Modify generated files under: `frontend/src/generated/api/` (Orval command only)
- Modify: `docs/10_product/domain/domain-overview.md`
- Modify: `docs/10_product/roadmap/roadmap-and-future-scope.md`
- Modify: `docs/20_engineering/architecture/backend-modular-monolith-architecture.md`
- Modify: `docs/30_operations/deployment-observability-and-security.md`
- Test: all backend/frontend suites and build gates listed below.

**Interfaces:**
- Consumes: Tasks 1–8 complete feature and API contract.
- Produces: generated typed API evidence, canonical operational/architecture documentation, a clean verified branch ready for Codex review and PR creation.

- [ ] **Step 1: Update canonical documentation with delivered behavior**

Document these exact facts:

```text
Notification inbox is delivered, PostgreSQL-backed, account-scoped, and event-projected.
Retention default: 90 days via NOTIFICATION_RETENTION_DAYS.
Domain event exchange default: kakeibo.domain-events.
Unread count polls separately; inbox pages load on drawer open.
Push/email/SMS/preferences remain future scope.
```

Remove or rewrite the roadmap statement saying notifications are only future capability. Do not claim WebSocket, push, or per-category preferences exist.

- [ ] **Step 2: Regenerate OpenAPI client from the completed backend**

Run backend and generation in separate terminals/sessions:

```bash
cd backend
./gradlew bootRun
```

Then:

```bash
cd frontend
npm run api:generate
git diff --check -- src/generated/api
```

Expected: generated notification controller operations/DTOs appear. Do not manually edit generated files. Stop `bootRun` after generation, then commit the docs and generated contract before running the no-drift gate:

```bash
cd ..
git add docs/10_product docs/20_engineering/architecture/backend-modular-monolith-architecture.md docs/30_operations/deployment-observability-and-security.md frontend/src/generated/api
git commit -m "docs(notifications): document durable inbox"
```

- [ ] **Step 3: Run backend formatting, tests, and build from fresh command output**

```bash
cd backend
./gradlew spotlessApply
./gradlew spotlessCheck
./gradlew test
./gradlew build
```

Expected: every command exits 0; inspect test totals and ensure notification, messaging, Ledger, Budget, receipt, mail, export, architecture, Flyway, API, and security tests actually ran.

- [ ] **Step 4: Run frontend formatting, tests, typecheck, generation check, and build**

Use the repository-supported Node 24 runtime:

```bash
cd frontend
npm run format:check
npm test
npm run lint
npm run api:generate:check
npm run build
```

Expected: every command exits 0. If Next regenerates an ignored `next-env.d.ts`, do not stage it. Inspect test output to confirm notification and BFF suites ran.

- [ ] **Step 5: Perform the scope and invariant audit**

```bash
git status --short
git diff origin/master...HEAD --stat
git diff origin/master...HEAD --check
rg -n "DEFAULT_NOTIFICATIONS|kakeibo_in_app_notifications|actionUrl" frontend/src/components/notification-center frontend/src/features/notifications
rg -n "spent.*amount|amount.*spent|0\.8|80|100" backend/src/main/java/kakeibo/contexts/notifications
rg -n "deduplicationKey|deduplication_key" backend/src/main/java/kakeibo/contexts/notifications backend/src/main/resources/db/migration/V36__create_notifications.sql
```

Expected: no mock/local-storage/action URL source remains; no Budget arithmetic exists in Notifications; exact deterministic key mapping and DB uniqueness are visible; no secrets, unrelated files, raw logs, or generated build artifacts are staged.

- [ ] **Step 6: Log final worker verification on Issue #110**

```bash
git status --short --branch
```

Expected: the branch is clean because docs/generated contract were committed in Step 2.

Post an Issue #110 comment with:

```text
Status: Implementation complete; Codex verification/review pending.
Changes: List backend events/projection/API, frontend query/UI, retention, and docs commits.
Verification: Exact commands and pass results from Steps 3–5.
Risks/Blockers: None, or name each genuinely unverified environment dependency.
```

Do not open the pull request from the worker. Codex must independently inspect the complete diff, rerun risk-proportionate verification, request review, and decide whether fixes are required.
