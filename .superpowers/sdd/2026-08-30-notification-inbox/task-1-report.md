# Task 1 Report: Notification persistence, idempotency, and retention

## Status

Implemented and verified in `/home/mun/wp/kakeibo-notifications-110`. Focused tests and full test suite pass cleanly. Spotless checks pass with zero violations. Ready for Task 2.

## Changes

- **Schema & Migration:**
  - Created `backend/src/main/resources/db/migration/V36__create_notifications.sql` creating table `notifications` with `user_id` foreign key cascade, `UNIQUE (user_id, deduplication_key)` constraint `uq_notifications_user_dedup`, `idx_notifications_user_visible_created` (`user_id, dismissed_at, created_at DESC, id DESC`), and partial index `idx_notifications_user_unread` (`user_id, created_at DESC` WHERE `read_at IS NULL AND dismissed_at IS NULL`).
- **Domain vocabulary:**
  - `NotificationType`: closed enum containing `RECEIPT_READY_FOR_REVIEW`, `MAIL_IMPORT_READY_FOR_REVIEW`, `EXPORT_COMPLETED`, `EXPORT_FAILED`, and `BUDGET_THRESHOLD_REACHED`.
  - `NotificationCategory`: closed enum containing `BUDGET`, `RECEIPT`, `MAIL_IMPORT`, `EXPORT`.
  - `NotificationPriority`: closed enum containing `HIGH`, `MEDIUM`, `LOW`.
  - `NotificationActionType`: closed enum containing `REVIEW_RECEIPT`, `REVIEW_MAIL_IMPORT`, `VIEW_EXPORT_JOB`, `VIEW_BUDGET`.
- **Application layer:**
  - `NotificationProjection`: immutable projection record holding source event ID, user ID, type, category, priority, structured `contentParams`, action type, structured `actionParams`, deterministic deduplication key, and creation timestamp.
  - `ProjectionResult`: enum with `CREATED` and `ALREADY_PROJECTED`.
  - `NotificationView`: immutable read model record with structured params, timestamps, and `read()` helper.
  - `NotificationFilter`: enum supporting `ALL`, `UNREAD`, and `ALERTS`.
  - `NotificationPage`: paged slice record with items, page, size, and total element count.
  - `NotificationRepository`: interface defining `insertIfAbsent`, `list`, `countUnread`, `markRead`, `markAllRead`, `dismiss`, `dismissAll`, and `deleteCreatedBefore`.
  - `NotificationProjectionService`: application service handling transactional projection and assigning UUIDv7 identifiers.
  - `NotificationRetentionService`: application service executing strict-cutoff deletion in bounded batches based on configurable retention days and injected `Clock`.
- **Infrastructure layer:**
  - `NotificationEntity`: JPA entity mapping `notifications` with PostgreSQL `JSONB` columns for `content_params` and `action_params`.
  - `NotificationJpaRepository`: Spring Data JPA interface with native `INSERT ... ON CONFLICT (user_id, deduplication_key) DO NOTHING`, count, JPQL filtering, and batch delete queries.
  - `JpaNotificationRepository`: JPA adapter implementing `NotificationRepository`, mapping JSON parameters and views.
  - `NotificationRetentionProperties`: `@ConfigurationProperties(prefix = "app.notifications")` validating retention days (default 90) and batch size (default 500).
  - `NotificationRetentionJob`: scheduled job executing daily retention cleanup via cron.
  - `backend/src/main/resources/application.yml`: configured default `app.notifications` retention properties.
- **Tests:**
  - `NotificationPersistenceIntegrationTest`: PostgreSQL Testcontainers integration test verifying Flyway V36 schema/indexes, idempotency across repeated events and distinct event IDs, multi-user isolation, JSON parameter round-trip, first `read_at` preservation, soft dismissals, bulk mutations, and strict cutoff retention boundary.
  - `NotificationRetentionServiceTest`: Mockito unit test verifying strict-cutoff calculation and batch loop termination.

## RED evidence

Executed command before production code implementation:
```bash
./gradlew test --tests '*NotificationPersistenceIntegrationTest' --tests '*NotificationRetentionServiceTest'
```

Output:
```text
> Task :compileTestJava FAILED
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/notifications/infrastructure/persistence/NotificationPersistenceIntegrationTest.java:235: error: cannot find symbol
    NotificationProjection exact =
    ^
  symbol:   class NotificationProjection
  location: class NotificationPersistenceIntegrationTest
...
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/notifications/application/NotificationRetentionServiceTest.java:21: error: cannot find symbol
    @Mock private NotificationRepository repository;
                  ^
    symbol:   class NotificationRepository
    location: class NotificationRetentionServiceTest
75 errors

BUILD FAILED in 4s
```

## GREEN verification

Executed focused verification:
```bash
./gradlew test --tests '*NotificationPersistenceIntegrationTest' --tests '*NotificationRetentionServiceTest'
```
Output:
```text
> Task :compileJava UP-TO-DATE
> Task :processResources UP-TO-DATE
> Task :classes UP-TO-DATE
> Task :compileTestJava
> Task :processTestResources UP-TO-DATE
> Task :testClasses
> Task :test
BUILD SUCCESSFUL in 16s
```

Executed architecture rules verification:
```bash
./gradlew test --tests '*ArchitectureRulesTest'
```
Output:
```text
BUILD SUCCESSFUL in 4s
```

Executed full backend test suite:
```bash
./gradlew test
```
Output:
```text
BUILD SUCCESSFUL in 56s
```

Executed Spotless checks:
```bash
./gradlew spotlessApply && ./gradlew spotlessCheck
```
Output:
```text
> Task :spotlessApply
BUILD SUCCESSFUL in 4s
> Task :spotlessCheck
BUILD SUCCESSFUL in 730ms
```

## Risks/Blockers

None. Task 1 is completely self-contained and ready for Task 2 (Authenticated notification API and ownership-safe mutations).
