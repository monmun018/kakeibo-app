# Task 7 Report: Frontend notification server state and BFF allowlist

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. Implemented frontend notification server state, typed models, BFF client APIs, query keys, count-only polling, on-demand infinite list queries, optimistic mutations with full rollback across multi-filter and multi-page caches, BFF proxy allowlist rules, and authenticated-only provider mounting in the protected layout. Addressed Codex review findings for unconditional TanStack Query client resolution, filter/pagination-consistent optimistic transforms, explicit drawer-open list invalidation, and decoupling of `AppShell` fallback from the provider. Removed all mock notifications, random ID generators, and legacy `localStorage` access.

## Changes

- **Notification Models (`frontend/src/features/notifications/model.ts`):**
  - Defined TypeScript models matching backend DTO contracts:
    - `NotificationType`: closed union (`RECEIPT_READY_FOR_REVIEW`, `MAIL_IMPORT_READY_FOR_REVIEW`, `EXPORT_COMPLETED`, `EXPORT_FAILED`, `BUDGET_THRESHOLD_REACHED`)
    - `NotificationActionType`: closed union (`REVIEW_RECEIPT`, `REVIEW_MAIL_IMPORT`, `VIEW_EXPORT_JOB`, `VIEW_BUDGET`)
    - `NotificationCategory`: closed union (`BUDGET`, `RECEIPT`, `MAIL_IMPORT`, `EXPORT`)
    - `NotificationPriority`: closed union (`HIGH`, `MEDIUM`, `LOW`)
    - `NotificationFilter`: `ALL`, `UNREAD`, `ALERTS`
    - `Notification`, `NotificationPage`, `NotificationListQuery`, and `UnreadCount`
- **Notification API Client (`frontend/src/features/notifications/api.ts`):**
  - Implemented typed API functions using `bffRequest`:
    - `listNotifications`: `GET /notifications?page=...&size=...&filter=...` with default size 20
    - `getUnreadCount`: `GET /notifications/unread-count`
    - `markNotificationAsRead`: `PATCH /notifications/:id/read`
    - `markAllNotificationsAsRead`: `POST /notifications/read-all`
    - `dismissNotification`: `POST /notifications/:id/dismiss`
    - `dismissAllNotifications`: `POST /notifications/dismiss-all`
- **Notification Query Hooks (`frontend/src/features/notifications/queries.ts`):**
  - Structured deterministic query keys under `notificationKeys` (`all`, `unreadCount`, `lists`, `list(filter)`).
  - Unconditional query client resolution: replaced `useSafeQueryClient` (and removed try-catch / global singleton fallback) with unconditional standard TanStack Query `useQueryClient(client)` resolution.
  - Count polling: `useUnreadNotificationCount` polls every 60,000 ms (`refetchInterval: 60_000`) without triggering list requests.
  - On-demand list query: `useNotifications` configured as an infinite query paginating at size 20, enabled only when the drawer is open.
  - Optimistic mutations with multi-filter and multi-page consistency and full rollback:
    - `useMarkNotificationAsReadMutation`: cancels active queries, snapshots cache, decrements count if unread, removes matching rows from `UNREAD` caches (and decrements `total` consistently across every page of `UNREAD`), updates `ALL` and `ALERTS` rows to `read: true` while preserving their totals, restores all caches on error, and invalidates unread count on settle.
    - `useMarkAllNotificationsAsReadMutation`: snapshots cache, sets count to 0, clears `UNREAD` caches (items empty, totals 0), sets all items in `ALL` and `ALERTS` to `read: true`, restores all caches on error, and invalidates unread count on settle.
    - `useDismissNotificationMutation`: snapshots cache, decrements count if unread, removes item from all matching list caches and decrements the shared `total` consistently across every page in the list, restores on error, and invalidates unread count on settle.
    - `useDismissAllNotificationsMutation`: snapshots cache, sets count to 0, clears all pages and sets `total: 0` across all filter caches, restores on error, and invalidates unread count on settle.
- **BFF Proxy Policy & Allowlist (`frontend/src/app/api/bff/proxy-policy.ts`):**
  - Permitted the six exact notification method/path shapes:
    - `GET /notifications`
    - `GET /notifications/unread-count`
    - `PATCH /notifications/:id/read`
    - `POST /notifications/read-all`
    - `POST /notifications/:id/dismiss`
    - `POST /notifications/dismiss-all`
  - Explicitly rejects `DELETE /notifications/:id`, `POST /notifications/:id/unknown`, and unexpected methods.
- **Provider & Layout Mounting (`notification-center-provider.tsx`, `layout.tsx`, `(protected)/layout.tsx`):**
  - Removed `NotificationCenterProvider` and `NotificationCenter` from root `app/layout.tsx`.
  - Mounted `NotificationCenterProvider` and `NotificationCenter` in `app/(protected)/layout.tsx` after session validation.
  - Removed unused `fallbackAppShellProps` and `AppShell` fallback branch from `NotificationCenterProvider`, keeping `AppShell` ownership plainly and solely in `(protected)/layout.tsx`.
  - Explicit list refresh: `NotificationCenterProvider` invalidates `notificationKeys.list("ALL")` on drawer open/reopen, guaranteeing fresh list fetches even when cached data is fresh within `staleTime`.
  - Removed all `kakeibo_in_app_notifications` `localStorage` reads/writes, random IDs, and mock seed arrays.
- **Tests (`frontend/src/__tests__/`):**
  - `bff-proxy.test.ts`: Added test cases for the six allowed notification routes and rejected routes.
  - `notification-center-data.test.tsx`: Comprehensive test suite covering:
    - Unconditional `QueryClient` resolution and provider error throwing.
    - 60s count-only polling without list requests.
    - List query enablement on drawer open.
    - Legacy storage absence.
    - Multi-filter & multi-page optimistic transforms and rollback for single/all read and dismiss mutations.
    - Explicit `ALL` list refetch on drawer open within fresh `staleTime`.
  - `hydration-safety.test.tsx`: Verified server and client hydration without reading or writing legacy notification local storage.
  - `protected-layout.test.tsx`: Verified protected server layout and `AppShell` rendering inside `QueryProvider` and `NotificationCenterProvider`.

## RED evidence

Command:
```bash
npm exec --yes --package=node@24.19.0 -- npm test -- src/__tests__/notification-center-data.test.tsx
```

Output:
```text
 RUN  v4.1.11 /home/mun/wp/kakeibo-notifications-110/frontend

 ❯ src/__tests__/notification-center-data.test.tsx (10 tests | 5 failed) 1208ms
       × throws when rendered outside QueryClientProvider without custom client 20ms
       × marking an unread alert notification as read removes it from UNREAD list and updates ALL/ALERTS rows with rollback 6ms
       × marking all notifications as read empties UNREAD caches, marks ALL/ALERTS items read, and rolls back on error 5ms
       × dismissing a notification decrements shared total consistently across all cached pages in the list and rolls back on error 3ms
       × invalidates and refetches ALL list every time the drawer is opened even when data is fresh in cache 1023ms

⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯ Failed Tests 5 ⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯

 FAIL  src/__tests__/notification-center-data.test.tsx > Notification Server State & Queries > Query client resolution > throws when rendered outside QueryClientProvider without custom client
AssertionError: expected [Function] to throw an error
- Expected: null
+ Received: undefined

 FAIL  src/__tests__/notification-center-data.test.tsx > Notification Server State & Queries > Optimistic mutations and rollback across multiple filters and pages > marking an unread alert notification as read removes it from UNREAD list and updates ALL/ALERTS rows with rollback
AssertionError: expected { ... } to be undefined

 FAIL  src/__tests__/notification-center-data.test.tsx > Notification Server State & Queries > Optimistic mutations and rollback across multiple filters and pages > marking all notifications as read empties UNREAD caches, marks ALL/ALERTS items read, and rolls back on error
AssertionError: expected [ ... ] to have a length of +0 but got 2

 FAIL  src/__tests__/notification-center-data.test.tsx > Notification Server State & Queries > Optimistic mutations and rollback across multiple filters and pages > dismissing a notification decrements shared total consistently across all cached pages in the list and rolls back on error
AssertionError: expected 4 to be 3

 FAIL  src/__tests__/notification-center-data.test.tsx > Notification Server State & Queries > NotificationCenterProvider integration > invalidates and refetches ALL list every time the drawer is opened even when data is fresh in cache
AssertionError: expected "listNotifications" to be called 1 times, but got 0 times
```

## GREEN verification

### 1. Focused Task 7 Test Suite
Command:
```bash
npm exec --yes --package=node@24.19.0 -- npm test -- src/__tests__/bff-proxy.test.ts src/__tests__/notification-center-data.test.tsx src/__tests__/hydration-safety.test.tsx src/__tests__/protected-layout.test.tsx
```

Output:
```text
 RUN  v4.1.11 /home/mun/wp/kakeibo-notifications-110/frontend

 Test Files  4 passed (4)
      Tests  154 passed (154)
   Start at  01:40:57
   Duration  1.31s (transform 528ms, setup 226ms, import 1.13s, tests 863ms, environment 1.27s)
```

### 2. Frontend Typecheck and Lint
Command:
```bash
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

None. All Codex Task 7 review findings are resolved and verified. Query hooks use unconditional `useQueryClient` without catch/fallback, optimistic mutations preserve filter semantics and page-consistent metadata across `ALL`, `UNREAD`, and `ALERTS` caches with full rollback on error, the `ALL` list explicitly refreshes on every drawer opening even within `staleTime`, and `NotificationCenterProvider` is decoupled from `AppShell`. Ready for Task 8 to implement presentation, localization, and accessible UI drawer controls.

