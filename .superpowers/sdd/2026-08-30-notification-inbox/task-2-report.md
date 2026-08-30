# Task 2 Report: Authenticated notification API and ownership-safe mutations

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. All six authenticated notification endpoints, query and command services with strict UserPrincipal ownership enforcement, pagination clamping, DTO exposure rules, stable `@MutationAction` names, 204 No Content mutation responses, and the unified "Notification not found" 404 contract are implemented following strict TDD. Focused unit/MockMvc tests, architecture rules tests, and Spotless pass cleanly.

## Changes

- **Application Services:**
  - `NotificationCommandService`: Handles notification mutations (`markRead`, `dismiss`, `markAllRead`, `dismissAll`) under `@Transactional`. All mutations enforce ownership by passing the authenticated `userId` to the repository port, use the injected `Clock` for deterministic timestamp generation, and throw `NotFoundException("Notification not found")` when single mutations target missing, unowned, or already-dismissed rows.
  - `NotificationQueryService`: Handles notification read queries (`list`, `countUnread`). Clamps page (`Math.max(0, page)`) and size (`Math.clamp(size, 1, 100)`), defaults null filter to `NotificationFilter.ALL`, and queries `countUnread(userId)`.
- **API DTO Contracts:**
  - `NotificationDtos.NotificationResponse`: Exposes `id`, `type`, `category`, `priority`, `contentParams`, `actionType`, `actionParams`, `createdAt`, and `read`. Omits internal/persistence fields (`userId`, `sourceEventId`, `deduplicationKey`, `dismissedAt`).
  - `NotificationDtos.UnreadCountResponse`: Exposes `count` representing visible unread notifications.
- **REST Controller:**
  - `NotificationController`: Implements the six approved authenticated endpoints under `/notifications`:
    - `GET /notifications`: Lists visible notifications with pagination (`page`, `size`) and filter (`ALL`, `UNREAD`, `ALERTS`), returning `200 OK` with `PageResponse<NotificationResponse>`.
    - `GET /notifications/unread-count`: Returns `200 OK` with `UnreadCountResponse`.
    - `PATCH /notifications/{id}/read`: Marked with `@MutationAction("notifications.read")`, returns `204 No Content`.
    - `POST /notifications/read-all`: Marked with `@MutationAction("notifications.read-all")`, returns `204 No Content`.
    - `POST /notifications/{id}/dismiss`: Marked with `@MutationAction("notifications.dismiss")`, returns `204 No Content`.
    - `POST /notifications/dismiss-all`: Marked with `@MutationAction("notifications.dismiss-all")`, returns `204 No Content`.
- **Tests:**
  - `NotificationCommandServiceTest`: Unit tests verifying single and bulk mutations derive user identity from the authenticated principal, use a single `Clock` instant, and throw `NotFoundException("Notification not found")` on missing or foreign notifications.
  - `NotificationQueryServiceTest`: Unit tests verifying pagination clamping (negative pages, oversized/zero page sizes) and unread count querying.
  - `NotificationControllerMockMvcTest`: MockMvc tests verifying exact routes, HTTP methods, 200/204/404 response statuses, DTO serialization omitting internal fields, filter parsing, and principal-to-service argument delegation.

## RED evidence

### Command Service RED evidence
Command:
```bash
./gradlew test --tests '*NotificationCommandServiceTest'
```
Output:
```text
> Task :compileTestJava FAILED
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/notifications/application/NotificationCommandServiceTest.java:28: error: cannot find symbol
  private NotificationCommandService service;
          ^
  symbol:   class NotificationCommandService
  location: class NotificationCommandServiceTest
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/contexts/notifications/application/NotificationCommandServiceTest.java:33: error: cannot find symbol
    service = new NotificationCommandService(repository, clock);
                  ^
  symbol:   class NotificationCommandService
  location: class NotificationCommandServiceTest
2 errors

BUILD FAILED in 2s
```

### Controller MockMvc RED evidence
Command:
```bash
./gradlew test --tests '*NotificationControllerMockMvcTest'
```
Output:
```text
> Task :compileTestJava FAILED
/home/mun/wp/kakeibo-notifications-110/backend/src/test/java/kakeibo/api/controller/NotificationControllerMockMvcTest.java:55: error: cannot find symbol
                new NotificationController(commandService, queryService))
                    ^
  symbol:   class NotificationController
  location: class NotificationControllerMockMvcTest
1 error

BUILD FAILED in 2s
```

## GREEN verification

### Focused Unit and MockMvc Tests
Command:
```bash
./gradlew test --tests '*NotificationCommandServiceTest' --tests '*NotificationQueryServiceTest' --tests '*NotificationControllerMockMvcTest'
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

BUILD SUCCESSFUL in 8s
5 actionable tasks: 3 executed, 2 up-to-date
```

### All Notification and Architecture Rules Tests
Command:
```bash
./gradlew test --tests '*Notification*' --tests '*ArchitectureRulesTest'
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

BUILD SUCCESSFUL in 15s
5 actionable tasks: 1 executed, 4 up-to-date
```

### Full Backend Test Suite
Command:
```bash
./gradlew test
```
Output:
```text
BUILD SUCCESSFUL in 58s
5 actionable tasks: 3 executed, 2 up-to-date
```

### Spotless Formatting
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

BUILD SUCCESSFUL in 608ms
3 actionable tasks: 2 executed, 1 up-to-date
```

## Risks/Blockers

None. All Task 2 acceptance criteria and boundary requirements are satisfied. The implementation is isolated to the notification inbox API and service contracts, and ready for Task 3 (Shared durable domain-event delivery topology).
