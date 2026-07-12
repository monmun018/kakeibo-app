# BFF Authentication Refactor

**Date:** 2026-07-12

**Scope:** Next.js authentication, Spring Boot token contract, Redis-backed web sessions, protected-route UX, Jenkins operations cutover

**Status:** Approved

---

## Problem

The browser currently keeps the access token in JavaScript memory. A hard reload loses it, so `ProtectedShell` calls `/auth/refresh` from a client effect and replaces the entire screen with a session-checking view. Dashboard compounds this by rendering different `ProtectedShell` instances for loading, error, and success; the shell remounts and checks the session again. Page data can also start loading before refresh completes.

This creates visible flashes, duplicate refresh/profile requests, false logout risk during infrastructure failures, and refresh-token rotation races. Authentication is spread across the shell, login page, page components, and request helpers.

## Goals

- Reloading a protected route must not flash a full-screen session checker.
- No protected data may render before server-side session verification.
- The browser must not receive, store, read, or attach access or refresh tokens.
- Concurrent requests for one session must share one refresh operation.
- Refresh-token rotation must not permit stale results to overwrite newer tokens.
- The app shell must remain stable while page data loads or fails.
- Temporary backend or Redis failures must not be treated as logout.
- The design must work with one Next.js instance today and multiple instances later.

## Non-goals

- Moving business authorization from Spring Boot to Next.js.
- Caching financial data in a browser cookie or public cache.
- Preserving legacy browser sessions during cutover.
- Introducing offline access or stale protected-data snapshots.

## Jenkins Operations Cutover

Jenkins is the only supported deployment orchestrator. The repository-local Python operations package under root `tools/` is retired completely. This removal includes its source, tests, packaging metadata, deploy-target configuration, and documentation references. `AGENTS.md` and bilingual operations documentation must describe Jenkins-owned deployment rather than `kakeiboctl` or `kakeibo_ops` commands.

Frontend product routes under `frontend/src/app/tools/` are unrelated OCR/import features and remain in scope for the BFF migration; they must not be removed as part of the operations-tool cleanup.

## Chosen Architecture

```text
Browser
  |  __Host-kakeibo_session (opaque HttpOnly cookie)
  v
Next.js BFF
  |  Bearer access token (server-side only)
  v
Spring Boot API
```

Next.js is the only public application endpoint in production. Spring Boot remains private to the service network and continues to own credential validation, token issuance and rotation, JWT validation, authorization, and business APIs.

Redis is the production session store. An implementation of the same `SessionStore` interface may use memory only for local development and isolated tests. In-memory storage is not a production fallback because it logs users out on restart and cannot coordinate multiple instances.

## Browser Contract

The browser stores only:

```text
__Host-kakeibo_session=<256-bit random opaque value>
HttpOnly; Secure; SameSite=Lax; Path=/
```

The cookie has no `Domain` attribute. Protected data and tokens never appear in the cookie. Login and BFF API responses never include token fields.

The browser calls only same-origin Next.js endpoints:

```text
POST /api/auth/login
POST /api/auth/google
POST /api/auth/logout
GET  /api/auth/session
/api/bff/accounts/**
/api/bff/categories/**
/api/bff/transactions/**
/api/bff/budgets/**
/api/bff/reports/**
/api/bff/users/me
```

The BFF business proxy uses an explicit path and method allowlist. It must not expose Spring auth, actuator, or internal endpoints through a user-controlled path.

## Next.js Modules

```text
frontend/src/
|-- auth/
|   |-- auth-types.ts
|   |-- cookie.ts
|   |-- session-store.ts
|   |-- redis-session-store.ts
|   |-- memory-session-store.ts
|   |-- session-service.ts
|   |-- token-service.ts
|   `-- refresh-coordinator.ts
|-- backend/
|   `-- api-client.ts
`-- app/
    |-- (public)/
    |-- (protected)/
    |   |-- layout.tsx
    |   |-- loading.tsx
    |   `-- ...existing protected pages
    `-- api/
        |-- auth/
        `-- bff/[...path]/route.ts
```

All token-handling modules are server-only. Import boundaries must prevent them from entering a client bundle.

## Spring Boot Token Contract

The server-to-server login and refresh response supplies the authenticated user ID and one complete token set:

```ts
type AuthSessionBootstrap = {
  userId: string;
  tokenSet: {
    accessToken: string;
    refreshToken: string;
    accessTokenExpiresAt: number;
    refreshTokenExpiresAt: number;
    tokenType: "Bearer";
  };
};
```

Next.js stores this response and returns only a success/session representation to the browser. Expiration timestamps are authoritative; the BFF does not depend on browser state or repeatedly decode tokens to decide when to refresh.

Spring Boot is not exposed directly from the production host. Deployment and routing must enforce that boundary; CORS alone is not treated as access control.

## Session Model and Store

```ts
type WebSession = {
  userId: string;
  accessToken: string;
  refreshToken: string;
  accessTokenExpiresAt: number;
  refreshTokenExpiresAt: number;
  tokenVersion: number;
  createdAt: number;
  lastSeenAt: number;
};
```

Redis uses `web-session:<sha256(sessionId)>`; raw session IDs are not included in keys, values, or logs. TTL never extends beyond refresh-token expiry. Logout deletes the Redis record and expires the browser cookie.

Because a Server Component cannot mutate cookies while rendering, a protected layout that finds a stale cookie redirects through an idempotent same-origin session-expired Route Handler. That handler expires the cookie and immediately redirects to the public login route. A request with no cookie can redirect directly.

```ts
interface SessionStore {
  create(session: WebSession): Promise<void>;
  get(sessionId: string): Promise<WebSession | null>;
  replaceTokens(
    sessionId: string,
    expectedVersion: number,
    nextTokens: TokenSet,
  ): Promise<"updated" | "version-conflict" | "missing">;
  touch(sessionId: string): Promise<void>;
  delete(sessionId: string): Promise<void>;
}
```

`replaceTokens` updates the complete token set and increments `tokenVersion` atomically using a Redis Lua script or equivalent transaction. Partial token updates are forbidden.

## Token Refresh and Single-flight

The centralized threshold is configurable:

```text
ACCESS_TOKEN_REFRESH_SKEW_SECONDS=60
BACKEND_REQUEST_TIMEOUT_MS=10000
REFRESH_REQUEST_TIMEOUT_MS=10000
```

`TokenService.getValidAccessToken(sessionId)` behaves as follows:

1. Missing session or expired refresh token returns an invalid-session result.
2. An access token valid beyond the refresh skew is returned immediately.
3. A token inside the skew enters `refreshSingleFlight(sessionId)`.

Within one process, `RefreshCoordinator` stores `Map<sessionId, Promise<WebSession>>`. The first request creates the job; later requests await it; the entry is removed in `finally`.

Across instances, Redis supplies a per-session lock:

- Acquire with `SET refresh-lock:<sessionHash> <ownerId> NX PX <lease>`.
- The lease exceeds the refresh timeout and is extended while the owner is active.
- Release uses an owner-checking Lua compare-and-delete operation.
- A waiter reads the session again after the lock holder finishes instead of immediately refreshing.
- After acquiring a lock, the owner reads the session again and skips refresh if another instance already produced a sufficiently valid token.
- Atomic `tokenVersion` compare-and-set prevents a stale result from overwriting a newer token set.

On refresh-token rotation, access token, refresh token, both expiration timestamps, and `tokenVersion` change in one logical update. No request may continue refreshing with a previously read token after acquiring the lock without rereading the session.

## Backend API Client

All BFF-to-Spring calls go through `backend/api-client.ts`:

1. Obtain a valid access token.
2. Add `Authorization: Bearer <token>`.
3. Call Spring Boot with a bounded timeout.
4. For a non-401 response, return it.
5. For `401`, coordinate one forced refresh and retry exactly once.
6. If the retry is also `401`, delete the web session and return `401`.

There is no recursive or unlimited retry. Mutation retry is allowed only because Spring authentication rejects an invalid bearer token before controller/business execution. Tests must pin this assumption, and correlation IDs must make retries observable.

## Protected Rendering and UX

Existing protected routes move under one `(protected)/layout.tsx`; route groups do not change URLs. The server layout reads the opaque cookie and verifies the Redis session before emitting protected HTML.

```text
Direct protected reload
  -> verify session server-side
  -> invalid: redirect to login
  -> valid: render stable app shell
  -> render content skeleton
  -> stream/render protected page data
```

`ProtectedShell` is split into a server auth guard in the protected layout and a token-agnostic `AppShell`. The shell never knows about access tokens, refresh endpoints, or a `checking session` state.

Static, non-sensitive shell elements may render after session verification: logo, navigation, header geometry, fonts, and skeletons. Name, email, balances, transactions, permissions, and cached user data must not render before verification. User-menu data may use its own fixed-size Suspense boundary so it does not delay or shift the entire shell.

Navigation between protected pages preserves the shared layout. Only the content boundary changes. Dashboard loading, error, and success states must be children of one stable shell rather than separate shell instances.

## Error Semantics

- Invalid, expired, or revoked refresh token: delete session, expire cookie, return `401`, and redirect to login once.
- Spring timeout, network error, `502`, or `503`: retain session and return `503`; show recovery UI inside the content region.
- Redis unavailable: fail closed for protected data and return `503`; do not convert the failure into logout.
- Token version conflict: reread the session and use its valid newer token.
- Lock timeout: reread the session, then perform only a bounded retry; never spin indefinitely.
- Page-data error: preserve the app shell and localize the error to page content.

## CSRF and Request Security

Because the browser authenticates to the BFF with a cookie, every `POST`, `PUT`, `PATCH`, and `DELETE` route must:

- require an allowed same-origin `Origin`;
- enforce the endpoint's expected content type;
- use a method/path allowlist;
- reject wildcard CORS behavior;
- rely on `SameSite=Lax` only as one layer, not the sole check.

If future requirements introduce cross-site clients, add a dedicated CSRF token rather than weakening origin checks.

Protected responses default to:

```text
Cache-Control: private, no-store
```

Only static assets, CSS, JavaScript, fonts, icons, and non-user-specific shell assets are publicly cacheable.

## Frontend Migration

Client components use a same-origin `bffFetch` helper that does not manage tokens. It handles the shared error envelope, redirects once on BFF `401`, and treats `503` as recoverable without logout.

The cutover order is:

1. Add the backward-compatible Spring server-to-server token contract and keep Spring private.
2. Add Redis and implement/test session, cookie, coordinator, and API-client foundations.
3. Add BFF login, Google login, logout, session, and business proxy routes.
4. Split `ProtectedShell` and introduce the server-side protected layout.
5. Convert every protected page and helper to same-origin BFF requests.
6. Remove `auth-client.ts`, browser refresh, browser bearer headers, token globals, and legacy storage cleanup.
7. Update technical documentation that still says the frontend reads tokens from local storage.
8. Deploy Redis and compatible backend changes before deploying the BFF frontend.

Production must not be released in a long-lived mixed mode where some pages use browser tokens and others use BFF sessions. Existing sessions may require one login after cutover; JavaScript must not attempt to migrate the old refresh cookie.

## Required Tests

### Session service

- Create, retrieve, expire, touch, and delete a session.
- Reject malformed/unknown cookie values.
- Keep TTL bounded by refresh-token expiry.
- Never log raw session IDs or token values.

### Refresh coordinator

- Concurrent requests for one session call refresh once.
- Different sessions refresh independently.
- Failure releases local and Redis locks.
- A waiter rereads and uses the new token.
- A stale version cannot overwrite a newer token set.

### Backend API client

- A sufficiently valid token does not refresh.
- A token inside skew refreshes proactively.
- Spring `401` refreshes and retries once.
- A second `401` does not retry again.
- Invalid refresh deletes the session.
- `503` and network errors do not delete the session.
- Mutation retry never results in duplicate controller execution.

### Protected layout and UX

- Missing session redirects before protected content renders.
- Valid session renders one stable app shell.
- Protected data never renders before verification.
- Content loading does not replace or remount the shell.
- Dashboard loading-to-success does not repeat session verification.

### Security

- Browser storage and client bundles contain no tokens.
- Browser JSON responses contain no token fields.
- Cookie has `HttpOnly`, `Secure`, `SameSite=Lax`, `Path=/`, and no `Domain`.
- Cross-origin mutation requests are rejected.
- Protected responses are private and no-store.
- Proxy allowlist blocks auth, actuator, and internal paths.

### Backend and deployment

- Login/refresh returns the complete server-to-server token set.
- Refresh rotation invalidates or supersedes the old refresh token as designed.
- Spring authentication rejects invalid tokens before controller execution.
- Redis health checks and persistence/restart behavior are covered operationally.
- Spring Boot is not reachable through the public production ingress.

## Completion Gates

The refactor is complete only when:

- Reloading each protected route produces no full-screen session-check view.
- One shared protected layout owns server-side session verification.
- All browser business calls go through the BFF.
- No client component calls `/auth/refresh` or adds a bearer header.
- Access and refresh tokens exist only in server-only code and Redis.
- Concurrent refresh and rotation tests pass for same-session and multi-session cases.
- `401` and `503` have distinct, verified behavior.
- Redis is present in production composition and deployment configuration.
- Root `tools/` no longer exists and repository guidance contains no `kakeiboctl`, `kakeibo_ops`, or `tools/deploy.targets` references.
- Frontend type-check, frontend tests, backend tests, and relevant integration/security tests pass.

The final source audit must classify every remaining match from:

```bash
rg -n "getAccessToken|refreshAuth|authHeaders|Authorization|accessToken|refreshToken" frontend/src
```

Any remaining token references must be confined to server-only BFF modules and their tests; client-side matches are a release blocker.
