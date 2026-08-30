# Codex Review Fixes Report: Idempotent Dismiss & Mutation Settlement List Invalidation

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. Addressed all three verified Codex P2 review findings on PR #112 with strict TDD:
1. Idempotent repeated dismiss for the owner preserving the original `dismissed_at` timestamp while maintaining 404 / NotFound for missing/foreign rows.
2. Invalidation of notification list queries (`notificationKeys.lists()`) on mutation settlement across all four mutations (`markRead`, `markAllRead`, `dismiss`, `dismissAll`) so shortened paged caches are not authoritative.
3. Concurrency-safe recovery after whole-snapshot rollback preventing resurrected dismissals in active query views.

## Changes

- **Backend Atomic & Idempotent Dismiss (`backend/src/main/java/kakeibo/contexts/notifications/infrastructure/persistence/NotificationJpaRepository.java`, `NotificationRepository.java`, `NotificationCommandService.java`):**
  - Updated native SQL in `NotificationJpaRepository.dismiss` to `SET dismissed_at = COALESCE(dismissed_at, :now) WHERE user_id = :userId AND id = :id`.
  - Repeated dismiss by the owning user now succeeds idempotently with affected rows = 1 and preserves the original `dismissed_at` timestamp.
  - Foreign user and non-existent notification dismissals continue to match 0 rows and return `false`, raising `NotFoundException` in `NotificationCommandService`.
  - Updated Javadocs across repository port, JPA repository, and command service to document idempotent repeated owner dismiss as success without weakening tenant isolation.
- **Frontend Mutation Settlement List Invalidation (`frontend/src/features/notifications/queries.ts`):**
  - Added `queryClient.invalidateQueries({ queryKey: notificationKeys.lists() })` to `onSettled` in all four notification mutation hooks: `useMarkNotificationAsReadMutation`, `useMarkAllNotificationsAsReadMutation`, `useDismissNotificationMutation`, and `useDismissAllNotificationsMutation`.
  - Preserved optimistic updates, snapshot rollback, and unread-count revalidation (`notificationKeys.unreadCount()`).
  - Active list queries automatically refetch authoritative server state upon mutation settlement according to TanStack Query defaults, ensuring shortened paged caches refetch to fill pages and concurrent failed mutation rollbacks do not leave successfully dismissed items resurrected.
- **Backend & Frontend Tests (`NotificationPersistenceIntegrationTest.java`, `notification-center-data.test.tsx`):**
  - Updated `NotificationPersistenceIntegrationTest` to verify repeated owner dismiss returns `true` and preserves the initial `dismissed_at` timestamp in the database.
  - Added regression test suite in `notification-center-data.test.tsx` asserting all four mutations invalidate `notificationKeys.lists()` on settlement, active list queries refetch while inactive queries remain stale without wire calls, and concurrent failed mutation rollbacks recover safely without resurrecting dismissed items.

## RED evidence

### 1. Backend RED
Command:
```bash
cd backend
./gradlew test --tests '*NotificationPersistenceIntegrationTest'
```
Output:
```text
> Task :test

NotificationPersistenceIntegrationTest > readAndDismissMutationsPreserveFirstReadAtAndEnforceOwnership() FAILED
    org.opentest4j.AssertionFailedError at NotificationPersistenceIntegrationTest.java:197

41 tests completed, 1 failed
```

### 2. Frontend RED
Command:
```bash
cd frontend
npm exec --yes --package=node@24.19.0 -- npm test -- src/__tests__/notification-center-data.test.tsx
```
Output:
```text
 FAIL  src/__tests__/notification-center-data.test.tsx > Notification Server State & Queries > Mutation settlement invalidation, pagination revalidation, and concurrency recovery > invalidates notification lists and unread count on settlement for all four mutations (success and failure)
AssertionError: expected "invalidateQueries" to be called with arguments: [ { queryKey: [ "notifications", "list" ] } ]

 FAIL  src/__tests__/notification-center-data.test.tsx > Notification Server State & Queries > Mutation settlement invalidation, pagination revalidation, and concurrency recovery > revalidates active list queries on mutation settlement without refetching inactive list queries
AssertionError: expected "listNotifications" to be called 2 times, but got 1 times

 Test Files  1 failed (1)
      Tests  2 failed | 13 passed (15)
```

## GREEN verification

### 1. Backend Focused Notification Tests
Command:
```bash
cd backend
./gradlew test --tests 'kakeibo.contexts.notifications.*'
```
Output:
```text
> Task :test
BUILD SUCCESSFUL in 15s
5 actionable tasks: 1 executed, 4 up-to-date
```

### 2. Backend Spotless Check
Command:
```bash
cd backend
./gradlew spotlessCheck
```
Output:
```text
> Task :spotlessJava
> Task :spotlessJavaCheck
> Task :spotlessCheck
BUILD SUCCESSFUL in 901ms
2 actionable tasks: 2 executed
```

### 3. Frontend Notification Tests
Command:
```bash
cd frontend
npm exec --yes --package=node@24.19.0 -- npm test -- src/__tests__/notification-center-data.test.tsx src/__tests__/notification-center.test.tsx src/__tests__/notification-presentation.test.ts
```
Output:
```text
 RUN  v4.1.11 /home/mun/wp/kakeibo-notifications-110/frontend

 Test Files  3 passed (3)
      Tests  49 passed (49)
   Start at  06:15:03
   Duration  2.05s
```

### 4. Frontend Prettier Formatting Check
Command:
```bash
cd frontend
npm exec --yes --package=node@24.19.0 -- npx prettier --check src/features/notifications/queries.ts src/__tests__/notification-center-data.test.tsx
```
Output:
```text
Checking formatting...
All matched files use Prettier code style!
```

### 5. Frontend Typecheck and Lint
Command:
```bash
cd frontend
npm exec --yes --package=node@24.19.0 -- npm run lint
```
Output:
```text
> kakeibo-frontend@0.1.0 lint
> next typegen && tsc --noEmit

Generating route types...
✓ Types generated successfully
```

## Risks/Blockers

None. The dismiss query is atomic and tenant-isolated, repeated owner dismiss is idempotent and preserves the initial timestamp, and all notification mutations invalidate list queries on settlement ensuring authoritative cache revalidation.
