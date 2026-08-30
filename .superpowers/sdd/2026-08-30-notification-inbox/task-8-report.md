# Task 8 Report: Structured actions, localized content, and accessible drawer controls

## Status

Completed and verified in `/home/mun/wp/kakeibo-notifications-110`. Addressed all Codex Task 8 review findings with strict TDD: closed/validated `VIEW_EXPORT_JOB` action routing, localized export-type presentation across EN/JA/VI, streamlined provider ownership with active filter drawer reopen revalidation, and drawer-attached persistent action-error recovery with exact retry.

## Changes

- **Closed Action Parameter Resolver (`frontend/src/features/notifications/action-resolver.ts`):**
  - Enforced closed validation on `VIEW_EXPORT_JOB`: `exportJobId` must be a valid UUID and `exportType` must be strictly `"BACKUP"` (routing to `/tools/backup`) or `"TRANSACTIONS"` (routing to `/tools/export`).
  - Missing, unknown, or arbitrary `exportType` values return `null` and never route to arbitrary paths.
- **Localized Export Type Presentation (`frontend/src/features/notifications/presentation.ts`, `frontend/src/i18n/translations.ts`):**
  - Added `exportTypes` translation keys (`BACKUP`, `TRANSACTIONS`) and action-error keys in English (`en`), Japanese (`ja`), and Vietnamese (`vi`).
  - `EXPORT_COMPLETED` and `EXPORT_FAILED` resolve the localized export type string before message interpolation, avoiding raw constant leaks across all locales.
- **Streamlined Provider & Active Filter Drawer Ownership (`frontend/src/components/notification-center/notification-center-provider.tsx`, `NotificationCenter.tsx`):**
  - Refactored `NotificationCenterProvider` to focus strictly on open state (`isOpen`, `setIsOpen`, `toggleOpen`) and unread count (`unreadCount`).
  - Removed duplicate `useNotifications("ALL")` observer, mutation hooks, and unused legacy compatibility properties (`notifications`, `markAsRead`, `markAllAsRead`, `deleteNotification`, `clearAll`, `dismiss`, `dismissAll`, `isPending`, `addNotification`).
  - Moved active filter query, mutations, and drawer reopen invalidation to `NotificationCenter`: each closed-to-open transition revalidates whichever filter (`ALL`, `UNREAD`, `ALERTS`) is currently active without duplicate Strict Mode side effects.
- **Drawer-Attached Action-Error Recovery Region (`frontend/src/components/notification-center/NotificationCenter.tsx`):**
  - Rendered a persistent drawer-attached action error banner with localized message and `Retry` button upon single or bulk read/dismiss mutation failures following optimistic rollback.
  - Clicking `Retry` re-invokes the exact failed mutation (`markRead`, `markAllRead`, `dismiss`, or `dismissAll`).
  - Successful retry or any subsequent successful operation clears the action error banner.
  - Kept list-load error recovery completely separate.
- **Tests (`frontend/src/__tests__/notification-presentation.test.ts`, `frontend/src/__tests__/notification-center.test.tsx`, `frontend/src/__tests__/notification-center-data.test.tsx`):**
  - Added tests for `VIEW_EXPORT_JOB` closed validation rejecting missing/unknown/arbitrary export types.
  - Added tests asserting exact locale-specific messages and labels for `EXPORT_COMPLETED` and `EXPORT_FAILED` in EN, JA, and VI.
  - Added tests verifying drawer-attached action-error recovery, exact retry dispatch, and success-driven error clearing.
  - Added tests verifying active filter revalidation on drawer reopen and clean provider state isolation.

## RED evidence

Command:
```bash
npm exec --yes --package=node@24.19.0 -- npm test -- src/__tests__/notification-presentation.test.ts src/__tests__/notification-center.test.tsx
```

Output:
```text
 RUN  v4.1.11 /home/mun/wp/kakeibo-notifications-110/frontend

 ❯ src/__tests__/notification-presentation.test.ts (22 tests | 4 failed)
     × returns null for VIEW_EXPORT_JOB when exportType is missing, unknown, or arbitrary
     × resolves genuinely localized export type messages and labels in English
     × resolves genuinely localized export type messages and labels in Japanese
     × resolves genuinely localized export type messages and labels in Vietnamese
 ❯ src/__tests__/notification-center.test.tsx (12 tests | 4 failed)
     × renders drawer-attached action-error recovery region on mutation failure and retries exact failed operation
     × renders action-error recovery on mark-all-read failure, retries exact bulk operation, and clears on success
     × clears action-error recovery region when a subsequent operation succeeds
     × reopening the drawer invalidates and revalidates the currently active filter query (e.g. UNREAD or ALERTS, not just ALL)

 Test Files  2 failed (2)
      Tests  8 failed | 26 passed (34)
```

## GREEN verification

### 1. Focused Notification Suites
Command:
```bash
npm exec --yes --package=node@24.19.0 -- npm test -- src/__tests__/notification-presentation.test.ts src/__tests__/notification-center.test.tsx src/__tests__/notification-center-data.test.tsx
```

Output:
```text
 RUN  v4.1.11 /home/mun/wp/kakeibo-notifications-110/frontend

 Test Files  3 passed (3)
      Tests  46 passed (46)
   Start at  05:32:32
   Duration  2.13s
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

### 3. Full Frontend Test Suite
Command:
```bash
npm exec --yes --package=node@24.19.0 -- npm test
```

Output:
```text
 RUN  v4.1.11 /home/mun/wp/kakeibo-notifications-110/frontend

 Test Files  73 passed | 1 skipped (74)
      Tests  855 passed | 7 skipped (862)
   Start at  05:33:11
   Duration  19.15s
```

## Risks/Blockers

None. Action params are strictly closed, export types are localized in all three languages, provider state is clean with zero unused observers, drawer reopen revalidates the active filter, action errors show persistent localized recovery with exact retry, and all 855 frontend tests and typechecks pass.
