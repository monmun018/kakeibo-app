# Durable Notification Inbox Design

## Status and scope

This specification implements GitHub Issue #110. It replaces the notification center's mock seed and browser `localStorage` persistence with a durable, account-scoped inbox in PostgreSQL. It also projects real business events from receipt OCR, mail import, export/backup, and budget thresholds, and makes every close or dismiss control comfortably operable.

Transient UI feedback remains outside this capability. Existing success, information, warning, and error toasts continue to use `NotificationProvider` and are never written to the notification inbox.

The approved architecture is event-driven projection. The rejected local-only and direct cross-context write approaches are not implementation alternatives for this work.

## Goals

- Persist user notifications across reloads, browsers, and devices.
- Keep business decisions in the bounded context that owns them.
- Make event delivery retry-safe without creating duplicate notifications.
- Keep backend data independent from Next.js route structure.
- Poll only the inexpensive unread count; load inbox pages on demand.
- Retain notifications long enough to be useful without creating a year-long secondary audit log.
- Meet a 44 by 44 CSS pixel minimum target for close, dismiss, and adjacent icon actions.

## Non-goals

- WebSocket, Server-Sent Events, mobile push, email, or SMS delivery.
- Persisting transient toast messages.
- Per-category notification preferences.
- A one-year notification archive.
- User-authored or administrator-authored arbitrary notification content.
- Arbitrary URLs or external links in persisted action data.

## Context boundaries and event flow

### Producer ownership

Each producer context owns the fact that occurred and publishes a versioned event through the existing transactional outbox. Producers do not write notification rows.

- Receipt owns the fact that an OCR receipt is ready for review.
- Mail import owns the fact that an import candidate is ready for review.
- Data portability owns export or backup job completion and failure.
- Budget owns threshold calculation and the `BudgetThresholdReached` event.
- Ledger emits the versioned transaction-change facts needed by Budget to re-evaluate affected budget periods. A transaction update includes both the previous and current affected category/month slices; create, import, and delete include the slices they affect.

Budget alone computes spending against a budget. Notification code must not contain `spent / amount`, threshold comparison, or logic that determines whether 80% or 100% has been reached. When one change jumps from below 80% to at least 100%, Budget emits both threshold events. A later drop and re-crossing may cause Budget to publish the same business fact again; inbox idempotency suppresses the duplicate naturally.

### Notification projection

Notification consumers subscribe to the approved event routing keys. Each consumer validates the event version and required identifiers, maps the business fact to a structured notification, and attempts one database insert in a transaction. The message is acknowledged only after that transaction completes.

If an insert succeeded but message acknowledgement failed, redelivery attempts the same deterministic key. The database uniqueness constraint treats the conflict as an already-applied projection and the consumer acknowledges it. A random UUID must never be used as the deduplication key.

Unknown event versions are rejected through the repository's existing messaging failure policy rather than being guessed or partially projected.

## Business events and deterministic keys

The initial event contracts are versioned records. Exact package names follow the producing context, but the fields below are mandatory.

| Event | Required projection fields | Deterministic `deduplication_key` |
| --- | --- | --- |
| `ReceiptReadyForReviewV1` | `eventId`, `userId`, `receiptId`, `occurredAt` | `ocr-ready:{receiptId}` |
| `MailImportCandidateReadyV1` | `eventId`, `userId`, `importCandidateId`, `occurredAt` | `mail-import-review:{importCandidateId}` |
| `ExportJobCompletedV1` | `eventId`, `userId`, `exportJobId`, `exportType`, `occurredAt` | `export-completed:{exportJobId}` |
| `ExportJobFailedV1` | `eventId`, `userId`, `exportJobId`, `exportType`, `occurredAt` | `export-failed:{exportJobId}` |
| `BudgetThresholdReachedV1` | `eventId`, `userId`, `budgetId`, `month`, `threshold`, `occurredAt` | `budget-threshold:{budgetId}:{yyyy-MM}:{threshold}` |

`threshold` is restricted to the integer values `80` and `100`. `month` is a `YearMonth` serialized as `yyyy-MM`. IDs use their canonical lowercase UUID text when interpolated. These formatting rules are part of the event-to-notification contract and are covered by tests.

An export job may represent a regular export or a backup archive; `exportType` supplies the presentation parameter. Completion and failure deliberately use different keys so a failed attempt that later completes may produce one actionable failure and one success notification.

## Persistence model

Flyway creates `notifications` with these logical columns:

- `id UUID PRIMARY KEY`
- `user_id UUID NOT NULL` with the repository's normal user ownership relationship
- `source_event_id UUID NOT NULL` for diagnostics and traceability
- `notification_type VARCHAR NOT NULL`
- `category VARCHAR NOT NULL`
- `priority VARCHAR NOT NULL`
- `content_params JSONB NOT NULL DEFAULT '{}'`
- `action_type VARCHAR NULL`
- `action_params JSONB NOT NULL DEFAULT '{}'`
- `deduplication_key VARCHAR NOT NULL`
- `created_at TIMESTAMPTZ NOT NULL`
- `read_at TIMESTAMPTZ NULL`
- `dismissed_at TIMESTAMPTZ NULL`

The required uniqueness rule is:

```sql
UNIQUE (user_id, deduplication_key)
```

The list query uses an index beginning with `user_id` and `dismissed_at`, ordered by `created_at DESC, id DESC`. The unread-count path has a partial or equivalent index for rows where both `read_at` and `dismissed_at` are null.

`notification_type` and `content_params` are structured presentation data. The frontend maps a known notification type to translation keys and validates the parameters it needs. The backend does not persist rendered Vietnamese, English, or Japanese copies, so changing the user's language also changes how old inbox rows render.

`dismissed_at` is a soft dismissal. Dismissed rows disappear from list and unread-count queries on every device but remain until retention cleanup. Reads and mutations always constrain by `user_id`; a missing row and a row owned by another user expose the same not-found behavior.

## Structured actions

Persisted actions use a closed `action_type` vocabulary and a validated JSON object. The initial mapping is:

| Action type | Required parameters | Frontend destination responsibility |
| --- | --- | --- |
| `REVIEW_RECEIPT` | `receiptId` | Receipt review/detail route |
| `REVIEW_MAIL_IMPORT` | `importCandidateId` | Mail candidate review route |
| `VIEW_EXPORT_JOB` | `exportJobId`, `exportType` | Export or backup job route |
| `VIEW_BUDGET` | `budgetId`, `month` | Budget screen with the relevant period selected |

The API returns `actionType` and `actionParams`; it never returns an arbitrary destination URL. A frontend resolver owns route construction. If a future frontend changes route structure, the resolver changes while persisted rows remain valid.

An unknown action type or invalid parameter object renders the notification without a CTA and records a client diagnostic; it must not build a partial route or navigate externally.

## Backend application and API contracts

The new Notifications context owns separate command and query services:

- Query service lists non-dismissed notifications for one user and counts unread rows.
- Command service marks one or all non-dismissed rows read and dismisses one or all rows.
- Projection service inserts a mapped event using the deterministic business key.
- Retention service deletes expired rows in bounded batches.

The authenticated HTTP contract is:

- `GET /notifications?page=0&size=20&filter=ALL|UNREAD|ALERTS`
- `GET /notifications/unread-count`
- `PATCH /notifications/{id}/read`
- `POST /notifications/read-all`
- `DELETE /notifications/{id}`
- `DELETE /notifications`

List results use the repository's page response shape and order newest first. Page size has a conservative upper bound. `ALERTS` includes high-priority notifications and budget alerts. The unread count excludes read and dismissed rows.

Single-item mutations are idempotent. Marking an already-read row read preserves its first `read_at`; dismissing an already-dismissed row succeeds without changing ownership semantics. Bulk commands operate only on the authenticated user's eligible rows.

API responses expose `id`, `type`, `category`, `priority`, `contentParams`, `actionType`, `actionParams`, `createdAt`, and `read`. They do not expose `userId`, `sourceEventId`, `deduplicationKey`, or internal dismissal timestamps.

## Frontend data flow and state

The notification provider remains responsible for drawer visibility, while server data moves to React Query-backed feature APIs. Mock seeds, random client IDs, and the `kakeibo_in_app_notifications` local-storage key are removed.

The provider is mounted only for authenticated protected UI. Its network behavior is:

1. The app shell fetches `GET /notifications/unread-count` and refreshes it approximately every 60 seconds while the authenticated page is active.
2. Opening the drawer enables the first notification-list query.
3. Scrolling or an explicit load-more affordance requests later pages; the list is not periodically refetched while the drawer is closed.
4. Mark-read, dismiss, mark-all-read, and dismiss-all update the relevant cached rows/count optimistically.
5. Mutation failure rolls back the optimistic snapshot, keeps the drawer usable, and reports a section-scoped recovery message with retry.
6. Mutation settlement invalidates unread count; opening the drawer invalidates the first list page to reconcile changes from another device.

The bell badge caps visual display at `9+` but its accessible label announces the full count. Loading the count does not block shell rendering. Drawer list loading uses a stable skeleton; empty and failure states are distinct.

The frontend notification presentation resolver maps `notification_type` plus `content_params` to existing i18n infrastructure. The action resolver separately maps structured actions to internal routes. Neither resolver accepts arbitrary HTML or URL strings from the API.

## Interaction and accessibility

The existing visual language is retained; this is not a restyle. The `ui-ux-pro-max` acceptance rules apply to the drawer:

- Header close, clear-all, mark-read, and per-item dismiss controls have a minimum `h-11 w-11` or equivalent 44 by 44 CSS pixel hit area.
- Icons remain visually proportionate at roughly 18 to 20 pixels; the hit target grows through padding, not an oversized glyph.
- Icon-only buttons have localized `aria-label` values, visible keyboard focus rings, pointer/pressed feedback, and disabled semantics during pending mutations.
- Adjacent targets maintain at least 8 pixels of separation where layout permits; mobile layout may wrap text actions rather than shrink targets.
- Opening the modal drawer moves focus into it, Escape closes it, focus is trapped while open, and closing returns focus to the bell trigger.
- Drawer and item transitions use 150–300 ms transform/opacity motion and respect `prefers-reduced-motion`.
- The panel remains usable at a 375-pixel viewport without horizontal scrolling, and background content does not scroll beneath it.

Both the drawer-level close button and each notification's dismiss button are covered because either may be understood as “turn off/close notification.”

## Retention and cleanup

The default retention is 90 days, configured by `NOTIFICATION_RETENTION_DAYS` and bound to a positive Spring property. A daily scheduled job deletes rows whose `created_at` is strictly older than `now - retentionDays`, using an injected `Clock` and bounded batches so cleanup does not hold one large transaction.

Retention applies equally to unread, read, and dismissed rows. Notification records are an operational inbox, not the audit source for transactions, budgets, receipts, imports, exports, or backups. Those owning records retain their own lifecycle, which is why one year of notification retention is unnecessary.

The boundary is explicit: a row exactly at the cutoff remains until it becomes older than the cutoff. Tests use a fixed clock to prove the boundary.

## Failure handling and observability

- Duplicate-key conflicts on the approved uniqueness constraint are successful idempotent projection outcomes.
- Other database failures propagate so the broker redelivers according to existing retry/dead-letter policy.
- Malformed or unsupported event contracts are not silently converted into generic notifications.
- Projection logs include source event ID, notification type, and outcome without logging user content parameters or sensitive payloads.
- Cleanup reports deleted row count and failure metrics without blocking application startup.
- Frontend fetch failures do not clear previously cached notifications or reset the unread badge to zero.

## Security and privacy

- Every query and mutation receives the authenticated principal's user ID; client-supplied ownership is never accepted.
- Repository methods include `user_id` in selection/update predicates.
- Action parameters are allowlisted identifiers and period values, not executable paths, HTML, or external URLs.
- Content parameters are treated as plain interpolation values and escaped by React.
- Notification API responses use the same BFF/authentication boundary as other protected feature APIs.
- Retention limits the amount of secondary behavioral metadata stored about a user.

## Testing strategy

Backend coverage includes:

- Flyway schema, indexes, and uniqueness behavior.
- Projection mapping for every event and exact deterministic key formatting.
- Retry of the same event and different event IDs representing the same business fact.
- User isolation for list, count, single, and bulk mutations.
- First-read timestamp preservation and soft-dismiss behavior.
- Page/filter ordering and unread-count exclusions.
- Budget ownership of 80%/100% decisions, including a jump across both thresholds and a drop/re-cross without a second notification.
- Transaction create, update, import, and delete re-evaluation of all affected budget slices.
- Retention before, on, and after the 90-day cutoff.
- Event consumer acknowledgement behavior on success, duplicate, and persistence failure.

Frontend Vitest and Testing Library coverage includes:

- No default mock rows and no notification local-storage access.
- Count-only polling and list fetch only after drawer open.
- Paging/filter behavior and structured content/action resolution.
- Optimistic mark/dismiss/all mutations, rollback, and count revalidation.
- Cross-device reconciliation when reopening the drawer.
- Empty, skeleton, and recoverable error states.
- 44 by 44 target classes, accessible names, keyboard focus, Escape close, focus return, and reduced-motion-safe classes.

Verification before review runs focused tests first, then backend tests and Spotless checks, frontend lint/typecheck and Vitest, and the relevant build commands. Generated OpenAPI clients are regenerated using the repository's established command rather than edited manually.

## Migration and rollout

The migration creates an empty inbox table; it does not migrate or seed browser mock data. On deployment, existing `localStorage` rows are ignored and the old storage key is removed best-effort by the frontend once, preventing stale mock data from returning if an older bundle is loaded later.

Consumers and producers ship in the same application release. Because consumers are idempotent and the table starts empty, redelivered outbox messages can safely populate the inbox. No compatibility bridge writes to both local storage and PostgreSQL.

## Acceptance summary

The work is accepted when persisted notifications survive reload/device changes, event retries cannot duplicate a business notification, Budget owns threshold decisions, structured actions remain route-independent, unread polling is separated from on-demand inbox loading, 90-day cleanup is deterministic, all user operations enforce ownership, and every close/dismiss interaction meets the approved accessibility target.
