# Final Review Fix Wave

Date: 2026-07-12

## Distributed refresh

- The production coordinator now derives its initial and extension lease from `REFRESH_REQUEST_TIMEOUT_MS + 1000 ms`. The documented one-second margin covers scheduling, Redis, and cleanup latency.
- A lock waiter performs an explicit deadline reread, then one additional acquire attempt. An acquired retry rereads under ownership before refreshing; a failed acquire gets one last reread and then returns the existing recoverable infrastructure error. There is no recursive or unbounded retry.
- New deterministic coverage pins slow-owner success, deadline reread adoption, one acquired retry, exhausted retry, and lease/timeout ordering.

## Auth request bounds and timeouts

- Login, registration, and Google authentication reuse the BFF bounded-body reader with the 1 MiB JSON limit. Invalid JSON/read failures return 400; invalid declared lengths and oversized declared or streamed bodies return 413 before Spring or session creation.
- Private Spring authentication fetches combine request cancellation with `BACKEND_REQUEST_TIMEOUT_MS`; timeout/network failures return sanitized private/no-store 503 responses without creating a session or cookie.
- Spring logout revoke uses the same bounded timeout and request cancellation, while local deletion and cookie expiry remain unconditional and best effort.
- New route tests cover all three handlers' declared/streamed limits, malformed JSON, stalled timeout behavior, and logout timeout behavior.

## Protected 503 before verified shell

- Redis/session-store failure in the protected layout redirects only to the fixed same-origin `/api/auth/session-unavailable` path before `AppShell` is constructed.
- The Route Handler returns exact HTTP 503 minimal HTML with `private, no-store`, no protected data, no host-derived redirect, and no cookie mutation.
- Tests pin the layout decision, absence of the shell path, handler status/cache/content/cookie behavior, and retain the existing missing/stale-session redirects.

## Minor regression

- The non-default transaction page/date/type filter test now also renders returned transaction content while pinning the preserved query string.

## Verification

- Focused: `npm test -- --run src/__tests__/refresh-coordinator.test.ts src/__tests__/transactions-bff.test.tsx src/__tests__/bff-auth-routes.test.ts src/__tests__/protected-layout.test.tsx src/__tests__/auth-cookie.test.ts` — 5 files, 92 tests passed.
- Full frontend with Node 24 and real Redis: `REDIS_TEST_URL=redis://127.0.0.1:6380 npm test` — 21 files, 300 tests passed.
- `npm run lint` — passed.
- `npm run build` — passed; 29 static pages generated and the session-unavailable route recognized as dynamic.
- `git diff --check` — passed.
- Compose validation could not run because the environment has no `docker` executable. No Compose files were changed; both already expose `BACKEND_REQUEST_TIMEOUT_MS=10000` and `REFRESH_REQUEST_TIMEOUT_MS=10000` defaults.
- Backend was not touched, so the Java test gate was not applicable.

## Source audit

- Auth Route Handlers contain no `request.json()` calls.
- Every private auth/logout Spring `fetch` has a configured abort timeout.
- The 503 handler contains no token, navigation, session identifier, user, or protected-data rendering.
- The protected layout renders `AppShell` only after a successful non-null session read.
