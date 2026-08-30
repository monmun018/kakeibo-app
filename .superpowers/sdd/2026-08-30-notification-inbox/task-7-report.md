# Task 7 Report: Frontend notification server state and BFF allowlist

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. Implemented frontend notification server state, typed models, BFF client APIs, query keys, count-only polling, on-demand infinite list queries, optimistic mutations with full rollback across multi-filter and multi-page caches, BFF proxy allowlist rules, and authenticated-only provider mounting in the protected layout. Addressed final Codex review findings for (1) filter membership inference during optimistic dismiss to decrement ALERTS total consistently across cached pages when an alert item is absent from loaded ALERTS pages, (2) moving drawer-open revalidation from impure `setState` updaters into a pure `isOpen` effect to prevent duplicate invalidations under React Strict Mode while preserving fresh-cache behavior, (3) importing `Notification` model type explicitly in `queries.ts`, and (4) eliminating the trailing blank-line git warning.

## Changes

- **Notification Models & Query Hooks (`frontend/src/features/notifications/model.ts`, `frontend/src/features/notifications/queries.ts`):**
  - Explicitly imported domain `Notification` model type to eliminate DOM `Notification` shadowing under TypeScript type checking.
  - Enhanced `useDismissNotificationMutation` to inspect all cached query copies across `notificationKeys.lists()` to infer `wasUnread` and `wasAlert` (`priority === "HIGH" || category === "BUDGET"`) before applying optimistic mutations.
  - When dismissing a high-priority or budget notification that is loaded in `ALL` or `UNREAD` but absent from the currently loaded items of `ALERTS`, the shared `total` across all cached `ALERTS` pages is consistently decremented.
  - Preserved exact rollback for all filters (`ALL`, `UNREAD`, `ALERTS`), pages, and unread count on mutation errors.
- **Pure Provider Revalidation (`frontend/src/components/notification-center/notification-center-provider.tsx`):**
  - Removed `queryClient.invalidateQueries` from the `setIsOpen` state updater function, making `setIsOpen` pure.
  - Implemented an `isOpen` transition effect using `useRef` to track `prevIsOpen`, triggering `queryClient.invalidateQueries({ queryKey: notificationKeys.list("ALL") })` exactly once per closed-to-open transition / reopen.
  - Guaranteed zero duplicate side effects under React Strict Mode double-invocation during render/state transitions.
  - Maintained fresh-cache behavior and list fetching on demand when drawer opens.
- **Tests (`frontend/src/__tests__/notification-center-data.test.tsx`):**
  - Added regression test `dismissing a budget or high-priority alert absent from loaded ALERTS items decrements ALERTS total across all pages and rolls back on error`.
  - Added regression test `performs one logical refresh per closed-to-open transition without duplicate Strict Mode side effects` verifying behavior inside `<React.StrictMode>`.

## RED evidence

Command:
```bash
npm exec --yes --package=node@24.19.0 -- npm test -- src/__tests__/notification-center-data.test.tsx
```

Output:
```text
 RUN  v4.1.11 /home/mun/wp/kakeibo-notifications-110/frontend

 ❯ src/__tests__/notification-center-data.test.tsx (12 tests | 2 failed) 259ms
       × dismissing a budget or high-priority alert absent from loaded ALERTS items decrements ALERTS total across all pages and rolls back on error 8ms
       × performs one logical refresh per closed-to-open transition without duplicate Strict Mode side effects 17ms

⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯ Failed Tests 2 ⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯

 FAIL  src/__tests__/notification-center-data.test.tsx > Notification Server State & Queries > Optimistic mutations and rollback across multiple filters and pages > dismissing a budget or high-priority alert absent from loaded ALERTS items decrements ALERTS total across all pages and rolls back on error
AssertionError: expected 5 to be 4 // Object.is equality

- Expected
+ Received

- 4
+ 5

 ❯ src/__tests__/notification-center-data.test.tsx:605:42
    603|       expect(alertsData?.pages[0].items).toHaveLength(1);
    604|       expect(alertsData?.pages[0].items[0].id).toBe(otherAlert.id);
    605|       expect(alertsData?.pages[0].total).toBe(4);
       |                                          ^
    606|       expect(alertsData?.pages[1].total).toBe(4);
    607|

⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯[1/2]⎯

 FAIL  src/__tests__/notification-center-data.test.tsx > Notification Server State & Queries > NotificationCenterProvider integration > performs one logical refresh per closed-to-open transition without duplicate Strict Mode side effects
AssertionError: expected "invalidateQueries" to be called 1 times, but got 2 times
 ❯ src/__tests__/notification-center-data.test.tsx:763:29
    761|
    762|       // In Strict Mode, updater functions run twice, but effect-driven invalidation must only run ONCE per transition
    763|       expect(invalidateSpy).toHaveBeenCalledTimes(1);
       |                             ^
    764|       expect(invalidateSpy).toHaveBeenCalledWith({
    765|         queryKey: notificationKeys.list("ALL"),

⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯⎯[2/2]⎯

 Test Files  1 failed (1)
      Tests  2 failed | 10 passed (12)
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
      Tests  156 passed (156)
   Start at  01:45:04
   Duration  1.40s (transform 552ms, setup 293ms, import 1.27s, tests 946ms, environment 1.50s)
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

None. All review findings are fully resolved and tested. Filter membership inference handles absent cached page items, state updaters remain pure, drawer-open invalidation runs safely without Strict Mode duplication, and all rollback paths restore counts and multi-page/multi-filter structures accurately. Ready for Task 8.
