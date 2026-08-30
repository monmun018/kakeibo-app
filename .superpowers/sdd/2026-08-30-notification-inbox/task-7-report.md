# Task 7 Report: Frontend notification server state and BFF allowlist

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. Implemented frontend notification server state, typed models, BFF client APIs, query keys, count-only polling, on-demand infinite list queries, optimistic mutations with full rollback, BFF proxy allowlist rules, and authenticated-only provider mounting in the protected layout. Removed all mock notifications, random ID generators, and legacy `localStorage` access.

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
  - Count polling: `useUnreadNotificationCount` polls every 60,000 ms (`refetchInterval: 60_000`) without triggering list requests.
  - On-demand list query: `useNotifications` configured as an infinite query paginating at size 20, enabled only when the drawer is open.
  - Optimistic mutations with full rollback:
    - `useMarkNotificationAsReadMutation`: cancels active queries, snapshots cache, decrements count if unread, updates item `read: true`, restores on error, invalidates unread count on settle.
    - `useMarkAllNotificationsAsReadMutation`: snapshots cache, sets count to 0, sets all items `read: true`, restores on error, invalidates unread count on settle.
    - `useDismissNotificationMutation`: snapshots cache, decrements count if unread, removes item from list cache and updates `total`, restores on error, invalidates unread count on settle.
    - `useDismissAllNotificationsMutation`: snapshots cache, sets count to 0, empties list cache, restores on error, invalidates unread count on settle.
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
  - Removed all `kakeibo_in_app_notifications` `localStorage` reads/writes, random IDs, and mock seed arrays.
  - Provider connects to React Query server state for unread count, list queries, and mutations while maintaining interface compatibility for Task 8.
- **Tests:**
  - `frontend/src/__tests__/bff-proxy.test.ts`: Added test cases for the six allowed notification routes and rejected routes.
  - `frontend/src/__tests__/notification-center-data.test.tsx`: Unit and integration test suite covering 60s count-only polling, list query enablement on drawer open, legacy storage absence, and optimistic mutations with error rollback and settlement invalidation.
  - `frontend/src/__tests__/hydration-safety.test.tsx`: Verified server and client hydration without reading or writing legacy notification local storage.

## RED evidence

Command:
```bash
npm exec --yes --package=node@24.19.0 -- npm test -- src/__tests__/bff-proxy.test.ts src/__tests__/notification-center-data.test.tsx
```

Output:
```text
 RUN  v4.1.11 /home/mun/wp/kakeibo-notifications-110/frontend

 ❯ src/__tests__/notification-center-data.test.tsx (0 test)
 ❯ src/__tests__/bff-proxy.test.ts (133 tests | 6 failed) 79ms
     × allows GET /notifications 6ms
     × allows GET /notifications,unread-count 1ms
     × allows PATCH /notifications,id,read 0ms
     × allows POST /notifications,read-all 0ms
     × allows POST /notifications,id,dismiss 0ms
     × allows POST /notifications,dismiss-all 0ms

⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯ Failed Suites 1 ⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯

 FAIL  src/__tests__/notification-center-data.test.tsx [ src/__tests__/notification-center-data.test.tsx ]
Error: Failed to resolve import "../features/notifications/api" from "src/__tests__/notification-center-data.test.tsx". Does the file exist?
  Plugin: vite:import-analysis
  File: /home/mun/wp/kakeibo-notifications-110/frontend/src/__tests__/notification-center-data.test.tsx:12:21
```

## GREEN verification

### 1. Focused Task 7 Test Suite
Command:
```bash
npm exec --yes --package=node@24.19.0 -- npm test -- src/__tests__/bff-proxy.test.ts src/__tests__/notification-center-data.test.tsx src/__tests__/hydration-safety.test.tsx
```

Output:
```text
 RUN  v4.1.11 /home/mun/wp/kakeibo-notifications-110/frontend

 Test Files  3 passed (3)
      Tests  141 passed (141)
   Start at  01:35:31
   Duration  1.24s (transform 411ms, setup 194ms, import 1.21s, tests 377ms, environment 931ms)
```

### 2. Protected Layout Test
Command:
```bash
npm exec --yes --package=node@24.19.0 -- npm test -- src/__tests__/protected-layout.test.tsx
```

Output:
```text
 RUN  v4.1.11 /home/mun/wp/kakeibo-notifications-110/frontend

 Test Files  1 passed (1)
      Tests  10 passed (10)
   Start at  01:34:52
   Duration  1.25s (transform 205ms, setup 62ms, import 186ms, tests 564ms, environment 281ms)
```

### 3. Frontend Typecheck and Lint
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

None. Task 7 acceptance criteria are fully satisfied. All six notification endpoints are permitted in the BFF proxy and rejected on invalid methods. Polling is restricted to unread count every 60s, while the inbox list is fetched only when the drawer is opened. Optimistic mutations update both cache domains with full rollback on error and invalidate unread count on settlement. The notification center provider is mounted strictly in the authenticated protected layout. No legacy `localStorage` access remains. Ready for Task 8 to implement structured action presentation, localization, and accessible UI drawer controls.
