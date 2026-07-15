# BFF Authentication Refactor Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace browser-managed JWTs with an opaque-cookie Next.js BFF session so protected reloads render one stable shell without exposing tokens or issuing duplicate refreshes.

**Architecture:** Spring Boot exposes a private, shared-secret-protected token exchange contract to Next.js. Next.js stores complete token sets in Redis behind a `SessionStore`, coordinates refreshes per session, and proxies allowlisted business requests. A server-side protected layout validates the opaque session before rendering a token-agnostic app shell; page loading remains inside the content region.

**Tech Stack:** Java 21, Spring Boot 3.3, Next.js 16 App Router, React 19, TypeScript, Vitest, Testing Library, Redis 7, Node `redis` client, Docker Compose.

## Global Constraints

- Browser storage, browser JSON responses, client components, and client bundles contain no access or refresh token.
- Production cookie is `__Host-kakeibo_session` with `HttpOnly`, `Secure`, `SameSite=Lax`, `Path=/`, and no `Domain`.
- Production uses Redis; memory storage is restricted to local development and isolated tests.
- Protected responses default to `Cache-Control: private, no-store`.
- `ACCESS_TOKEN_REFRESH_SKEW_SECONDS=60`, `BACKEND_REQUEST_TIMEOUT_MS=10000`, and `REFRESH_REQUEST_TIMEOUT_MS=10000` remain centrally configurable.
- A Spring `401` permits one coordinated refresh and exactly one retry; infrastructure failures never delete a valid web session.
- All mutating BFF routes validate same-origin `Origin`, expected content type, and allowlisted method/path.
- Spring Boot remains the authority for credential validation, JWT validation, business authorization, and refresh-token rotation.
- Production startup rejects a missing or default `BFF_SHARED_SECRET`; the value is never exposed through `NEXT_PUBLIC_*` or baked into the frontend image.
- Do not release a long-lived mixed browser-token/BFF-token mode.
- Preserve unrelated user changes already present in `docker-compose.prod.yml`.
- Jenkins is the only supported deployment orchestrator; delete the root operations package `tools/` and all `kakeiboctl`, `kakeibo_ops`, and `tools/deploy.targets` guidance.
- Preserve frontend product routes under `frontend/src/app/tools/`; they are OCR/import features, not the retired operations package.

---

## File Map

### Backend

- `backend/src/main/java/com/example/kakeibo/api/contract/auth/BffAuthDtos.java`: private BFF request/response records.
- `backend/src/main/java/com/example/kakeibo/api/controller/BffAuthController.java`: shared-secret-protected register/login/Google/refresh/logout endpoints.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthApplicationService.java`: token result expiration timestamps.
- `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthService.java`: derive both expiration timestamps from issued JWTs.
- `backend/src/main/java/com/example/kakeibo/platform/config/SecurityConfig.java`: permit the controller to perform its own BFF-secret authentication.
- `backend/src/main/resources/application.yml`: `BFF_SHARED_SECRET` configuration.
- `backend/src/test/java/com/example/kakeibo/api/controller/BffAuthControllerTest.java`: private-contract and secret tests.
- Existing auth service/observability tests: adapt `AuthResult` construction while preserving the browser-facing `/auth/**` contract.

### Next.js server-only auth and BFF

- `frontend/src/auth/auth-types.ts`: `TokenSet`, `WebSession`, and result unions.
- `frontend/src/auth/config.ts`: validated server-only environment values.
- `frontend/src/auth/cookie.ts`: opaque ID generation, validation, cookie options.
- `frontend/src/auth/session-store.ts`: store and distributed-lock interfaces.
- `frontend/src/auth/memory-session-store.ts`: local/test implementation.
- `frontend/src/auth/redis-session-store.ts`: Redis session persistence, CAS token replacement, and owner-safe lock operations.
- `frontend/src/auth/session-service.ts`: create/read/touch/delete sessions and hash IDs.
- `frontend/src/auth/refresh-coordinator.ts`: process-local single-flight plus distributed coordination.
- `frontend/src/auth/token-service.ts`: proactive and forced refresh behavior.
- `frontend/src/backend/api-client.ts`: bounded Spring calls, bearer attachment, one 401 retry.
- `frontend/src/lib/bff-fetch.ts`: token-free browser fetch and shared 401/503 behavior.
- `frontend/src/app/api/auth/*/route.ts`: register/login/Google/logout/session-expired handlers.
- `frontend/src/app/api/bff/[...path]/route.ts`: allowlisted business proxy.
- `frontend/src/app/api/security.ts`: same-origin and content-type checks.

### Protected rendering and page migration

- `frontend/src/app/(public)/page.tsx`: existing login UI using BFF auth routes.
- `frontend/src/app/(protected)/layout.tsx`: server-side session gate and stable shell.
- `frontend/src/app/(protected)/loading.tsx`: content-only skeleton.
- Existing protected page directories move under `(protected)` without URL changes.
- `frontend/src/components/protected-shell.tsx`: reduce to token-agnostic `AppShell` UI.
- `frontend/src/lib/auth-client.ts`: delete after the last client-token consumer is migrated.

### Infrastructure and documentation

- `frontend/package.json` and lockfile: add `redis`.
- `docker-compose.yml` and `docker-compose.prod.yml`: Redis and BFF secrets/configuration consumed by Jenkins deployments.
- `docs/en/20_technical/frontend/frontend-and-navigation.md` and Vietnamese equivalent: document opaque sessions and BFF calls.
- `AGENTS.md` and bilingual operations docs: remove repository-local operations CLI guidance and document Jenkins ownership.
- Root `tools/`: delete the entire retired Python operations package.

---

### Task 1: Add the private Spring BFF token contract

**Files:**
- Create: `backend/src/main/java/com/example/kakeibo/api/contract/auth/BffAuthDtos.java`
- Create: `backend/src/main/java/com/example/kakeibo/api/controller/BffAuthController.java`
- Create: `backend/src/test/java/com/example/kakeibo/api/controller/BffAuthControllerTest.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthApplicationService.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/identity/application/AuthService.java`
- Modify: `backend/src/main/java/com/example/kakeibo/platform/config/SecurityConfig.java`
- Modify: `backend/src/main/resources/application.yml`
- Modify: `backend/src/test/java/com/example/kakeibo/contexts/identity/application/AuthServiceTest.java`
- Modify: `backend/src/test/java/com/example/kakeibo/platform/observability/MutationObservabilityMockMvcTest.java`

**Interfaces:**
- Produces: `POST /internal/bff/auth/{register,login,google,refresh,logout}` requiring `X-BFF-Secret`.
- Produces: `BffAuthResponse(userId, accessToken, refreshToken, accessTokenExpiresAt, refreshTokenExpiresAt, tokenType)` with epoch-millisecond expirations.
- Preserves: browser-facing `/auth/**` response without `refreshToken`.

- [ ] **Step 1: Write failing controller tests**

Create tests that construct the controller with secret `test-bff-secret` and assert both secret rejection and the complete server contract:

```java
@Test
void rejectsMissingBffSecret() throws Exception {
    mockMvc.perform(post("/internal/bff/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""{"email":"user@example.com","password":"password123"}"""))
        .andExpect(status().isUnauthorized());
}

@Test
void returnsCompleteTokenSetOnlyWithValidBffSecret() throws Exception {
    when(authApplicationService.login(any())).thenReturn(new AuthResult(
            UUID.fromString("00000000-0000-0000-0000-000000000001"),
            "access", "refresh", "Bearer",
            Instant.parse("2026-07-12T01:00:00Z"),
            Instant.parse("2026-07-19T00:00:00Z")));

    mockMvc.perform(post("/internal/bff/auth/login")
            .header("X-BFF-Secret", "test-bff-secret")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""{"email":"user@example.com","password":"password123"}"""))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").value("00000000-0000-0000-0000-000000000001"))
        .andExpect(jsonPath("$.accessToken").value("access"))
        .andExpect(jsonPath("$.refreshToken").value("refresh"))
        .andExpect(jsonPath("$.accessTokenExpiresAt").isNumber())
        .andExpect(jsonPath("$.refreshTokenExpiresAt").isNumber());
}
```

- [ ] **Step 2: Run the focused test and verify failure**

Run: `cd backend && ./gradlew test --tests '*BffAuthControllerTest'`

Expected: FAIL because `BffAuthController`, `BffAuthDtos`, and the expanded `AuthResult` do not exist.

- [ ] **Step 3: Expand the application token result and issue timestamps atomically**

Change the record to:

```java
public record AuthResult(
        UUID userId,
        String accessToken,
        String refreshToken,
        String tokenType,
        Instant accessTokenExpiresAt,
        Instant refreshTokenExpiresAt) {}
```

In `issueTokens`, parse both generated tokens and return their expirations:

```java
var accessClaims = jwtService.parseAccessClaims(access);
var refreshClaims = jwtService.parseRefreshClaims(refresh);
Instant accessExpiresAt = accessClaims.getExpiration().toInstant();
Instant refreshExpiresAt = refreshClaims.getExpiration().toInstant();
return new AuthResult(user.id(), access, refresh, "Bearer", accessExpiresAt, refreshExpiresAt);
```

- [ ] **Step 4: Implement the private DTO and controller**

Use explicit request records and constant-time secret comparison:

```java
public record BffAuthResponse(
        UUID userId,
        String accessToken,
        String refreshToken,
        long accessTokenExpiresAt,
        long refreshTokenExpiresAt,
        String tokenType) {}
```

```java
private void requireBffSecret(String supplied) {
    byte[] expected = bffSharedSecret.getBytes(StandardCharsets.UTF_8);
    byte[] actual = Optional.ofNullable(supplied).orElse("").getBytes(StandardCharsets.UTF_8);
    if (!MessageDigest.isEqual(expected, actual)) {
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid BFF credentials");
    }
}
```

Map all five operations to existing `AuthApplicationService` commands. `logout` accepts a refresh token body and returns `204`. Add `/internal/bff/auth/**` to permitted matchers because the controller authenticates the shared secret itself.

- [ ] **Step 5: Configure and verify compatibility**

Add:

```yaml
app:
  security:
    bff:
      shared-secret: ${BFF_SHARED_SECRET:change-me-dev-bff-secret}
```

Add a production startup validator, following `JwtSecretStartupValidator`, that rejects a blank value and `change-me-dev-bff-secret`. Update existing `new AuthResult(...)` test fixtures with fixed `UUID`/`Instant` values. Keep the existing assertion that `/auth/login` JSON has no `refreshToken`.

Run: `cd backend && ./gradlew test --tests '*BffAuthControllerTest' --tests '*AuthServiceTest' --tests '*MutationObservabilityMockMvcTest'`

Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add backend/src/main backend/src/test
git commit -m "feat(auth): add private bff token contract"
```

---

### Task 2: Introduce typed session configuration and the memory store

**Files:**
- Modify: `frontend/package.json`
- Modify: `frontend/package-lock.json`
- Create: `frontend/src/auth/auth-types.ts`
- Create: `frontend/src/auth/config.ts`
- Create: `frontend/src/auth/cookie.ts`
- Create: `frontend/src/auth/session-store.ts`
- Create: `frontend/src/auth/memory-session-store.ts`
- Create: `frontend/src/__tests__/auth-memory-session-store.test.ts`
- Create: `frontend/src/__tests__/auth-cookie.test.ts`

**Interfaces:**
- Produces: `TokenSet`, `WebSession`, `SessionStore`, and `RefreshLockStore`.
- Produces: `createSessionId()`, `isValidSessionId(value)`, `sessionCookieOptions()`.
- Produces: `MemorySessionStore` for deterministic unit tests and local use.

- [ ] **Step 1: Install the Redis client and write failing type/behavior tests**

Run: `cd frontend && npm install redis@^5`

Test session expiry and CAS behavior:

```ts
it("expires sessions and rejects stale token versions", async () => {
  const clock = { now: () => 1_000 };
  const store = new MemorySessionStore(clock);
  await store.create("sid", session({ refreshTokenExpiresAt: 2_000, tokenVersion: 0 }));
  expect(await store.replaceTokens("sid", 1, tokens())).toBe("version-conflict");
  clock.now = () => 2_001;
  expect(await store.get("sid")).toBeNull();
});
```

Test cookie constraints and ID validation:

```ts
it("creates a host-only production cookie", () => {
  expect(sessionCookieOptions("production")).toEqual(expect.objectContaining({
    httpOnly: true, secure: true, sameSite: "lax", path: "/",
  }));
  expect(sessionCookieOptions("production")).not.toHaveProperty("domain");
});
```

- [ ] **Step 2: Run tests and verify failure**

Run: `cd frontend && npm test -- auth-memory-session-store.test.ts auth-cookie.test.ts`

Expected: FAIL with unresolved `../auth/*` modules.

- [ ] **Step 3: Define exact shared types and interfaces**

```ts
export type TokenSet = {
  accessToken: string;
  refreshToken: string;
  accessTokenExpiresAt: number;
  refreshTokenExpiresAt: number;
  tokenType: "Bearer";
};

export type WebSession = TokenSet & {
  userId: string;
  tokenVersion: number;
  createdAt: number;
  lastSeenAt: number;
};

export interface SessionStore {
  create(sessionId: string, session: WebSession): Promise<void>;
  get(sessionId: string): Promise<WebSession | null>;
  replaceTokens(sessionId: string, expectedVersion: number, tokens: TokenSet):
    Promise<"updated" | "version-conflict" | "missing">;
  touch(sessionId: string): Promise<void>;
  delete(sessionId: string): Promise<void>;
}
```

Add owner-safe `acquire`, `extend`, and `release` methods to `RefreshLockStore` with millisecond leases.

- [ ] **Step 4: Implement cookie/config and memory semantics**

Use `randomBytes(32).toString("base64url")` for IDs and accept only `/^[A-Za-z0-9_-]{43}$/`. Add `import "server-only"` to configuration and token-bearing modules. The memory store must clone values on read/write, enforce refresh expiry on `get`, increment versions only on successful replacement, and use owner values for locks.

- [ ] **Step 5: Run focused verification**

Run: `cd frontend && npm test -- auth-memory-session-store.test.ts auth-cookie.test.ts && npm run lint`

Expected: focused tests PASS and TypeScript exits 0.

- [ ] **Step 6: Commit**

```bash
git add frontend/package.json frontend/package-lock.json frontend/src/auth frontend/src/__tests__/auth-memory-session-store.test.ts frontend/src/__tests__/auth-cookie.test.ts
git commit -m "feat(auth): add server session abstractions"
```

---

### Task 3: Implement Redis sessions, CAS replacement, and distributed locks

**Files:**
- Create: `frontend/src/auth/redis-client.ts`
- Create: `frontend/src/auth/redis-session-store.ts`
- Create: `frontend/src/__tests__/auth-redis-session-store.test.ts`
- Create: `frontend/vitest.redis.config.ts`

**Interfaces:**
- Implements: `SessionStore` and `RefreshLockStore` from Task 2.
- Produces: `getSessionStore()` selecting Redis in production and memory only when explicitly configured outside production.

- [ ] **Step 1: Write Redis integration tests**

Cover round-trip, TTL, stale CAS, successful CAS, owner-safe release, and two independent lock keys. Use `REDIS_TEST_URL`, flush only the generated test prefix, and skip with an explicit message when the variable is absent.

```ts
expect(await store.replaceTokens(id, 4, nextTokens)).toBe("version-conflict");
expect(await store.replaceTokens(id, 3, nextTokens)).toBe("updated");
expect((await store.get(id))?.tokenVersion).toBe(4);
expect(await locks.release(id, "wrong-owner")).toBe(false);
```

- [ ] **Step 2: Run against a local Redis and verify failure**

Run: `docker run --rm -d --name kakeibo-plan-redis -p 6380:6379 redis:7-alpine`

Run: `cd frontend && REDIS_TEST_URL=redis://127.0.0.1:6380 npm test -- --config vitest.redis.config.ts`

Expected: FAIL because `RedisSessionStore` is missing.

- [ ] **Step 3: Implement hashed keys and Lua atomic operations**

Session keys use `web-session:${sha256(sessionId)}`. Implement token replacement with one Lua script that checks `tokenVersion`, replaces the complete JSON payload, increments the version, and resets TTL to no later than refresh expiry. Implement lock release and extension with compare-owner Lua scripts:

```lua
if redis.call('GET', KEYS[1]) == ARGV[1] then
  return redis.call('DEL', KEYS[1])
end
return 0
```

Production startup must reject `SESSION_STORE_DRIVER=memory` and missing `REDIS_URL`.

- [ ] **Step 4: Run integration and type verification**

Run: `cd frontend && REDIS_TEST_URL=redis://127.0.0.1:6380 npm test -- --config vitest.redis.config.ts && npm run lint`

Expected: Redis tests PASS and TypeScript exits 0.

Run: `docker stop kakeibo-plan-redis`

- [ ] **Step 5: Commit**

```bash
git add frontend/src/auth frontend/src/__tests__/auth-redis-session-store.test.ts frontend/vitest.redis.config.ts
git commit -m "feat(auth): add redis web session store"
```

---

### Task 4: Coordinate refreshes and centralize Spring API calls

**Files:**
- Create: `frontend/src/auth/session-service.ts`
- Create: `frontend/src/auth/refresh-coordinator.ts`
- Create: `frontend/src/auth/token-service.ts`
- Create: `frontend/src/backend/api-client.ts`
- Create: `frontend/src/__tests__/refresh-coordinator.test.ts`
- Create: `frontend/src/__tests__/backend-api-client.test.ts`

**Interfaces:**
- Produces: `sessionService.create(userId, tokens)`, `read`, `touch`, and `delete`.
- Produces: `tokenService.getValidAccessToken(sessionId, { forceRefresh?: boolean })`.
- Produces: `backendFetch(sessionId, path, init)` returning a Spring `Response` or typed auth/infrastructure failure.

- [ ] **Step 1: Write failing single-flight tests**

Use deferred promises to prove ten callers for one session invoke refresh once, while two sessions invoke twice. Also assert failed refresh releases the local promise and distributed lock so a later call can succeed.

```ts
const results = await Promise.all(Array.from({ length: 10 }, () => coordinator.run("s1", refresh)));
expect(refresh).toHaveBeenCalledTimes(1);
expect(results).toEqual(Array(10).fill(updatedSession));
```

- [ ] **Step 2: Write failing API-client retry tests**

Assert valid-token no-refresh, proactive refresh inside 60 seconds, one refresh on `401`, no third backend call after a second `401`, session deletion on invalid refresh, and session retention on `503`/network error.

- [ ] **Step 3: Run focused tests and verify failure**

Run: `cd frontend && npm test -- refresh-coordinator.test.ts backend-api-client.test.ts`

Expected: FAIL with unresolved coordinator/client modules.

- [ ] **Step 4: Implement refresh coordination**

The coordinator sequence is fixed:

```ts
return localSingleFlight(sessionId, async () => {
  const owner = randomUUID();
  const acquired = await locks.acquire(sessionId, owner, lockLeaseMs);
  if (!acquired) return await waitForNewerSession(sessionId, observedVersion);
  try {
    const latest = await sessions.get(sessionId);
    if (latest && latest.tokenVersion > observedVersion && isUsable(latest)) return latest;
    return await refreshAndCompareAndSet(latest);
  } finally {
    await locks.release(sessionId, owner);
  }
});
```

Extend the lock while the bounded refresh request is active. Waiters use bounded backoff and reread the session; they never spin indefinitely.

- [ ] **Step 5: Implement the one-retry backend client**

Use `AbortSignal.timeout(BACKEND_REQUEST_TIMEOUT_MS)`. On initial `401`, force one coordinated refresh and repeat the original request once. Return `401` and delete the session only for invalid refresh or a second `401`; translate timeout/network/`502`/`503` into a recoverable `503` without deletion.

- [ ] **Step 6: Run verification**

Run: `cd frontend && npm test -- refresh-coordinator.test.ts backend-api-client.test.ts && npm run lint`

Expected: focused tests PASS and TypeScript exits 0.

- [ ] **Step 7: Commit**

```bash
git add frontend/src/auth frontend/src/backend frontend/src/__tests__/refresh-coordinator.test.ts frontend/src/__tests__/backend-api-client.test.ts
git commit -m "feat(auth): coordinate bff token refresh"
```

---

### Task 5: Add opaque-session auth Route Handlers

**Files:**
- Create: `frontend/src/app/api/security.ts`
- Create: `frontend/src/app/api/auth/register/route.ts`
- Create: `frontend/src/app/api/auth/login/route.ts`
- Create: `frontend/src/app/api/auth/google/route.ts`
- Create: `frontend/src/app/api/auth/logout/route.ts`
- Create: `frontend/src/app/api/auth/session/route.ts`
- Create: `frontend/src/app/api/auth/session-expired/route.ts`
- Create: `frontend/src/__tests__/bff-auth-routes.test.ts`
- Modify: `frontend/next.config.mjs`

**Interfaces:**
- Consumes: Spring private contract and `sessionService`.
- Produces: token-free browser auth endpoints and opaque session cookie.

- [ ] **Step 1: Write failing Route Handler tests**

Assert login calls the private Spring endpoint with `X-BFF-Secret`, sets the opaque cookie, and returns no token fields. Assert wrong-origin mutations return `403`; invalid credentials do not create a session; logout revokes the stored refresh token, deletes the session, and expires the cookie; session-expired only clears the cookie and redirects to `/`.

```ts
expect(body).toEqual({ authenticated: true });
expect(JSON.stringify(body)).not.toMatch(/accessToken|refreshToken/);
expect(response.headers.get("set-cookie")).toContain("HttpOnly");
```

- [ ] **Step 2: Run tests and verify failure**

Run: `cd frontend && npm test -- bff-auth-routes.test.ts`

Expected: FAIL because Route Handlers do not exist.

- [ ] **Step 3: Implement shared mutation security**

`assertSameOriginMutation(request, allowedOrigin)` compares parsed origins exactly and accepts only configured content types. It returns a standardized `403` or `415`; auth handlers call it before reading credentials.

- [ ] **Step 4: Implement auth handlers without token leakage**

Each successful login/register/Google handler creates a session from the private token response and sets the cookie. Return only `{ authenticated: true }`. Logout is best-effort toward Spring but always deletes the local session and cookie. The session endpoint returns `{ authenticated: true }` or `401`, never profile/token data.

Remove the catch-all `/api/:path*` rewrite from `next.config.mjs`; Route Handlers now own `/api` and Spring is called only through `INTERNAL_API_BASE_URL`.

- [ ] **Step 5: Run verification**

Run: `cd frontend && npm test -- bff-auth-routes.test.ts && npm run lint`

Expected: tests PASS and TypeScript exits 0.

- [ ] **Step 6: Commit**

```bash
git add frontend/src/app/api frontend/src/__tests__/bff-auth-routes.test.ts frontend/next.config.mjs
git commit -m "feat(auth): add opaque session routes"
```

---

### Task 6: Add the allowlisted business BFF proxy

**Files:**
- Create: `frontend/src/app/api/bff/proxy-policy.ts`
- Create: `frontend/src/app/api/bff/[...path]/route.ts`
- Create: `frontend/src/__tests__/bff-proxy.test.ts`

**Interfaces:**
- Consumes: `backendFetch` and opaque session cookie.
- Produces: same-origin `/api/bff/**` business surface with private/no-store responses.

- [ ] **Step 1: Write failing policy and proxy tests**

Use a table covering every currently used prefix and method. Explicitly reject `auth`, `internal`, `actuator`, encoded traversal, unknown prefixes, and wrong-origin mutations. Assert request body/query/content type pass through and hop-by-hop headers do not.

```ts
expect(isAllowed("GET", ["transactions"])).toBe(true);
expect(isAllowed("POST", ["auth", "refresh"])).toBe(false);
expect(isAllowed("GET", ["actuator", "health"])).toBe(false);
```

- [ ] **Step 2: Run tests and verify failure**

Run: `cd frontend && npm test -- bff-proxy.test.ts`

Expected: FAIL because the proxy policy and route are missing.

- [ ] **Step 3: Implement explicit policy and response normalization**

Define each allowed prefix with allowed methods; do not use a generic allow-all fallback. Read and validate the session cookie before proxying. Forward correlation ID, locale, content type, query, and body; drop `cookie`, browser `authorization`, `connection`, `host`, and response `set-cookie` headers. Set `Cache-Control: private, no-store`.

Return `401` for invalid session, `503` for recoverable infrastructure failure, and preserve Spring business status/error JSON otherwise.

- [ ] **Step 4: Run verification**

Run: `cd frontend && npm test -- bff-proxy.test.ts && npm run lint`

Expected: tests PASS and TypeScript exits 0.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/app/api/bff frontend/src/__tests__/bff-proxy.test.ts
git commit -m "feat(api): add allowlisted bff proxy"
```

---

### Task 7: Move authentication to a protected server layout

**Files:**
- Create: `frontend/src/app/(protected)/layout.tsx`
- Create: `frontend/src/app/(protected)/loading.tsx`
- Create: `frontend/src/components/app-shell.tsx`
- Create: `frontend/src/__tests__/protected-layout.test.tsx`
- Modify: `frontend/src/components/protected-shell.tsx`
- Modify: all protected page locations through `git mv` into `frontend/src/app/(protected)/...`

**Interfaces:**
- Consumes: `sessionService.read` and cookie helpers.
- Produces: one server verification boundary and token-agnostic `AppShell`.

- [ ] **Step 1: Write failing layout/shell tests**

Assert missing session redirects to `/`, stale cookie redirects to `/api/auth/session-expired`, valid session renders one shell, and loading-to-content rerender does not remount shell. Assert the shell source does not import `auth-client`, `refreshAuth`, or `getAccessToken`.

- [ ] **Step 2: Run tests and verify failure**

Run: `cd frontend && npm test -- protected-layout.test.tsx protected-shell.test.tsx`

Expected: FAIL because the server layout and token-free shell do not exist.

- [ ] **Step 3: Move routes under route groups**

Use `git mv` so URLs remain unchanged:

```bash
git mv frontend/src/app/dashboard frontend/src/app/'(protected)'/dashboard
git mv frontend/src/app/transactions frontend/src/app/'(protected)'/transactions
git mv frontend/src/app/accounts frontend/src/app/'(protected)'/accounts
git mv frontend/src/app/categories frontend/src/app/'(protected)'/categories
git mv frontend/src/app/budgets frontend/src/app/'(protected)'/budgets
git mv frontend/src/app/calendar frontend/src/app/'(protected)'/calendar
git mv frontend/src/app/profile frontend/src/app/'(protected)'/profile
git mv frontend/src/app/settings frontend/src/app/'(protected)'/settings
git mv frontend/src/app/tools frontend/src/app/'(protected)'/tools
git mv frontend/src/app/import frontend/src/app/'(protected)'/import
```

Update relative imports after each move; do not leave duplicate page routes.

- [ ] **Step 4: Implement server gate and stable UI shell**

The layout reads `__Host-kakeibo_session`, validates format, loads the server session, redirects before protected HTML on invalid state, and renders `<AppShell>{children}</AppShell>` only when valid. `loading.tsx` returns content skeleton markup compatible with the shell content slot.

Move navigation, sidebar state, logout button, and header rendering into `app-shell.tsx`. Remove `ShellStatus`, `LoadingShell`, `ServiceUnavailableShell`, refresh effects, profile fetch, and token imports. Keep infrastructure/page errors in content-level boundaries.

- [ ] **Step 5: Run verification**

Run: `cd frontend && npm test -- protected-layout.test.tsx protected-shell.test.tsx && npm run lint`

Expected: tests PASS, route imports type-check, and no session-checking view remains.

- [ ] **Step 6: Commit**

```bash
git add frontend/src/app frontend/src/components frontend/src/__tests__/protected-layout.test.tsx frontend/src/__tests__/protected-shell.test.tsx
git commit -m "refactor(frontend): verify sessions in protected layout"
```

---

### Task 8: Cut login and Dashboard over to BFF sessions

**Files:**
- Move: `frontend/src/app/page.tsx` to `frontend/src/app/(public)/page.tsx`
- Modify: `frontend/src/features/analytics/components/DashboardClient.tsx`
- Create: `frontend/src/lib/bff-fetch.ts`
- Modify: `frontend/src/__tests__/login.test.tsx`
- Modify: `frontend/src/__tests__/protected-shell.test.tsx`
- Create: `frontend/src/__tests__/bff-fetch.test.ts`

**Interfaces:**
- Produces: browser-safe `bffFetch(path, init)`.
- Removes from these surfaces: `persistAuth`, `refreshAuth`, `getAccessToken`, and bearer construction.

- [ ] **Step 1: Rewrite tests first**

Login tests must expect `/api/auth/login`, `/api/auth/register`, and `/api/auth/google`, token-free success JSON, and route replacement after success. Dashboard tests must assert requests target `/api/bff/**`, contain no `Authorization`, and preserve one shell from loading through success/error.

- [ ] **Step 2: Run tests and verify failure**

Run: `cd frontend && npm test -- login.test.tsx bff-fetch.test.ts dashboard-view-model.test.ts protected-shell.test.tsx`

Expected: FAIL because login/Dashboard still use browser token helpers.

- [ ] **Step 3: Implement token-free browser fetching**

`bffFetch` uses same-origin credentials, shared localization headers, and a module-level redirect guard so multiple simultaneous `401` responses trigger one `window.location.assign("/")`. It returns `503` unchanged for recovery UI and never calls refresh.

- [ ] **Step 4: Convert login and Dashboard**

Remove login-page session refresh on mount. Submit auth forms to BFF routes and route to the intended protected destination after `{ authenticated: true }`. Dashboard requests `/api/bff/users/me`, `/api/bff/reports/*`, `/api/bff/budgets`, `/api/bff/transactions`, and `/api/bff/categories` through `bffFetch`.

Render exactly one shell from the protected layout; `DashboardSkeleton` contains content only.

- [ ] **Step 5: Run verification**

Run: `cd frontend && npm test -- login.test.tsx bff-fetch.test.ts dashboard-view-model.test.ts protected-shell.test.tsx && npm run lint`

Expected: tests PASS and TypeScript exits 0.

- [ ] **Step 6: Commit**

```bash
git add frontend/src/app/'(public)' frontend/src/features/analytics frontend/src/lib/bff-fetch.ts frontend/src/__tests__
git commit -m "refactor(frontend): use bff sessions for login and dashboard"
```

---

### Task 9: Migrate core finance and settings pages

**Files:**
- Modify moved pages: `accounts`, `categories`, `budgets`, `calendar`, `profile`, and `settings` under `frontend/src/app/(protected)`.
- Modify associated tests under `frontend/src/__tests__`.

**Interfaces:**
- Consumes: `bffFetch`.
- Removes: memoized access tokens and manually built bearer headers.

- [ ] **Step 1: Add request-contract assertions**

For each page, mock fetch and assert every URL begins `/api/bff/`, credentials are same-origin, and headers contain no browser `Authorization`. Add `401` and `503` cases for at least one read and one mutation surface.

- [ ] **Step 2: Run affected tests and verify failure**

Run: `cd frontend && npm test -- profile-page.test.tsx ui-foundation.test.tsx`

Expected: at least the new request-contract assertions FAIL against existing direct helpers.

- [ ] **Step 3: Convert all six pages**

Delete `getAccessToken` imports and token memos. Replace `${API_BASE_URL}${path}` with `/api/bff${path}` through `bffFetch`. Preserve current error localization, notifications, request bodies, and response DTOs.

- [ ] **Step 4: Verify source and tests**

Run: `rg -n "getAccessToken|Authorization" frontend/src/app/'(protected)'/{accounts,categories,budgets,calendar,profile,settings}`

Expected: no matches.

Run: `cd frontend && npm test -- profile-page.test.tsx ui-foundation.test.tsx && npm run lint`

Expected: tests PASS and TypeScript exits 0.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/app/'(protected)'/{accounts,categories,budgets,calendar,profile,settings} frontend/src/__tests__
git commit -m "refactor(frontend): proxy finance settings through bff"
```

---

### Task 10: Migrate transaction workflows

**Files:**
- Modify: `frontend/src/app/(protected)/transactions/page.tsx`
- Modify: `frontend/src/app/(protected)/transactions/new/page.tsx`
- Modify: transaction import pages under `frontend/src/app/(protected)/transactions/import`.
- Modify/add transaction request tests under `frontend/src/__tests__`.

**Interfaces:**
- Consumes: `bffFetch`.
- Preserves: transaction CRUD/import response contracts and notification behavior.

- [ ] **Step 1: Add failing transaction request tests**

Cover list, create, update/delete, and import upload. Assert `/api/bff` URLs, absent bearer headers, preserved multipart bodies, and one browser redirect for concurrent `401` responses.

- [ ] **Step 2: Run tests and verify failure**

Run: `cd frontend && npm test -- transactions`

Expected: new request assertions FAIL while direct token calls remain.

- [ ] **Step 3: Convert transaction requests**

Remove token memos and manual `Headers` mutation. Route all calls through `bffFetch`. Do not set `Content-Type` manually for `FormData`; allow the browser boundary to be generated and allow the BFF proxy policy for multipart import endpoints.

- [ ] **Step 4: Verify**

Run: `rg -n "getAccessToken|Authorization" frontend/src/app/'(protected)'/transactions`

Expected: no matches.

Run: `cd frontend && npm test -- transactions && npm run lint`

Expected: tests PASS and TypeScript exits 0.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/app/'(protected)'/transactions frontend/src/__tests__
git commit -m "refactor(frontend): proxy transactions through bff"
```

---

### Task 11: Migrate tools, receipt OCR, and import workflows

**Files:**
- Modify: all pages under `frontend/src/app/(protected)/tools`.
- Modify: `frontend/src/app/(protected)/tools/receipt-ocr/api.ts`.
- Modify: `frontend/src/app/(protected)/import/page.tsx` if it performs protected requests.
- Modify: `frontend/src/__tests__/receipt-ocr-api.test.ts` and import-related tests.
- Delete: `frontend/src/lib/auth-client.ts` after the final consumer is removed.

**Interfaces:**
- Consumes: `bffFetch`.
- Completes: removal of browser token management.

- [ ] **Step 1: Rewrite OCR/import API tests**

Assert every request uses `/api/bff`, no token getter is accepted by helper signatures, multipart upload remains intact, and polling receives `401`/`503` semantics from `bffFetch`.

- [ ] **Step 2: Run tests and verify failure**

Run: `cd frontend && npm test -- receipt-ocr-api.test.ts receipt-ocr-status.test.ts`

Expected: FAIL because receipt OCR still calls `getAccessToken`.

- [ ] **Step 3: Convert tools and delete the legacy auth client**

Remove token-provider parameters, bearer headers, and direct API base URLs. Route calls through `/api/bff`. Delete `auth-client.ts` only after this command returns no importers:

```bash
rg -n 'from ["'"'].*auth-client["'"']' frontend/src --glob '!**/*.test.*'
```

- [ ] **Step 4: Run full frontend verification**

Run: `cd frontend && npm test && npm run lint && npm run build`

Expected: all tests PASS, TypeScript exits 0, and Next production build succeeds.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/app/'(protected)'/tools frontend/src/app/'(protected)'/import frontend/src/lib frontend/src/__tests__
git commit -m "refactor(frontend): remove browser token management"
```

---

### Task 12: Add Redis deployment, documentation, and final security audit

**Files:**
- Modify: `docker-compose.yml`
- Modify: `docker-compose.prod.yml`
- Modify: `frontend/Dockerfile` if runtime env validation requires no build-time secret.
- Modify: `docs/en/20_technical/frontend/frontend-and-navigation.md`
- Modify: `docs/vi/20_technical/frontend/frontend-and-navigation.md`
- Modify: relevant operations/security docs in both locales.
- Create: `frontend/src/__tests__/auth-source-audit.test.ts`

**Interfaces:**
- Produces: production Redis service/configuration and executable release gates.

- [ ] **Step 1: Write the source-audit test before infrastructure edits**

Walk client-marked files and fail if they contain/import `accessToken`, `refreshToken`, `getAccessToken`, `refreshAuth`, `authHeaders`, or an `Authorization: Bearer` construction. Separately allow token names only under `src/auth`, `src/backend`, server Route Handlers, and their tests.

- [ ] **Step 2: Run the audit and verify its initial result**

Run: `cd frontend && npm test -- auth-source-audit.test.ts`

Expected after Task 11: PASS. Any failure identifies an incomplete migration and must be fixed before continuing.

- [ ] **Step 3: Add Redis without overwriting unrelated compose changes**

Merge, rather than replace, the current dirty `docker-compose.prod.yml`. Add Redis 7 with health check, persistent production volume, `REDIS_URL`, `SESSION_STORE_DRIVER=redis`, `BFF_SHARED_SECRET`, refresh skew, and timeouts to frontend; add the same BFF secret to backend. Make frontend/backend depend on healthy Redis where supported.

Local compose uses Redis but may set `SESSION_STORE_DRIVER=memory` only when the developer explicitly chooses it. Do not bake `BFF_SHARED_SECRET` into the frontend image or any `NEXT_PUBLIC_*` variable.

- [ ] **Step 4: Update bilingual architecture and operations docs**

Replace statements claiming the frontend reads JWTs from local storage. Document the browser-cookie/BFF/Bearer flow, Redis requirement, secret rotation, logout behavior, `401` versus `503`, health checks, and the one-time login required at cutover.

- [ ] **Step 5: Run complete verification**

Run:

```bash
cd backend && ./gradlew test
cd ../frontend && npm test && npm run lint && npm run build
cd .. && docker compose config
docker compose -f docker-compose.prod.yml config
rg -n "getAccessToken|refreshAuth|authHeaders|Authorization|accessToken|refreshToken" frontend/src
```

Expected:

- Backend test suite PASS.
- Frontend tests, type-check, and build PASS.
- Both Compose configurations validate.
- Every token-related search match is manually classified as server-only/test-only; zero client component matches.
- `docker-compose.prod.yml` still contains the unrelated pre-existing user edits.

- [ ] **Step 6: Perform manual UX/security smoke tests**

With Redis, backend, and frontend running:

1. Login and verify browser storage contains no token and auth JSON contains no token.
2. Inspect cookie flags and confirm the cookie value is opaque.
3. Hard-reload `/dashboard`, `/transactions`, and `/accounts`; verify no full-screen session checker and no protected data before server verification.
4. Throttle the network; verify the shell remains stable and only content skeletons appear.
5. Stop Spring Boot; verify `503` recovery UI without logout.
6. Delete the Redis session; verify one redirect through session-expired handling and cookie removal.
7. Trigger concurrent protected requests near token expiry; verify one refresh in logs.
8. Send a cross-origin mutation and verify `403`.

- [ ] **Step 7: Commit**

```bash
git add docker-compose.yml docker-compose.prod.yml frontend/Dockerfile docs frontend/src/__tests__/auth-source-audit.test.ts
git commit -m "chore(auth): deploy and document bff sessions"
```

---

### Task 13: Retire the repository operations package for Jenkins

**Files:**
- Delete: `tools/` recursively, including Python source, tests, shell helpers, packaging files, and README files.
- Modify: `AGENTS.md`
- Modify: `.gitignore`
- Modify: `docs/en/20_technical/operations/deployment-observability-and-security.md`
- Modify: `docs/vi/20_technical/operations/deployment-observability-and-security.md`
- Modify: any additional tracked file found by the required source audit.

**Interfaces:**
- Produces: Jenkins-only deployment guidance with no repository-local operations CLI.
- Preserves: `frontend/src/app/tools/**` OCR/import product routes and their tests.

- [ ] **Step 1: Record the failing retirement audit**

Run:

```bash
test ! -d tools
rg -n "kakeiboctl|kakeibo_ops|tools/deploy\.targets|PYTHONPATH=tools|cd tools" . \
  --glob '!frontend/node_modules/**' --glob '!frontend/.next/**' --glob '!.git/**'
```

Expected before removal: `test` exits 1 and `rg` reports `AGENTS.md`, bilingual operations docs, and root `tools/` content.

- [ ] **Step 2: Delete the retired package and update repository guidance**

Delete every tracked file under root `tools/` with `apply_patch`. Remove the obsolete `tools/deploy.targets.yaml` ignore rules from `.gitignore`. Remove the root project-structure, setup, test, and deploy-target bullets for the operations package from `AGENTS.md`. Rewrite the operations sections in both locales so Jenkins owns build/deploy orchestration and the checked-in Compose files remain runtime manifests; do not invent Jenkins job names or credentials that are not present in the repository.

- [ ] **Step 3: Run the retirement audit and regression tests**

Run:

```bash
test ! -d tools
! rg -n "kakeiboctl|kakeibo_ops|tools/deploy\.targets|PYTHONPATH=tools|cd tools" . \
  --glob '!frontend/node_modules/**' --glob '!frontend/.next/**' --glob '!.git/**' \
  --glob '!docs/superpowers/**'
cd frontend && npm test && npm run lint
```

Expected: both source-audit commands exit 0, frontend tests PASS, and TypeScript exits 0. Matches inside the historical design/implementation documents are allowed only where they describe the removal requirement.

- [ ] **Step 4: Commit**

```bash
git add -A tools .gitignore AGENTS.md docs/en/20_technical/operations/deployment-observability-and-security.md docs/vi/20_technical/operations/deployment-observability-and-security.md
git commit -m "chore(ops): retire repository deploy tooling"
```

---

## Final Review Checklist

- [ ] Compare every design-spec goal and completion gate to Tasks 1-13.
- [ ] Confirm `/auth/**` remains backward compatible until the frontend cutover is deployed.
- [ ] Confirm the private BFF secret never enters a browser bundle or public environment variable.
- [ ] Confirm Redis lock ownership and CAS version tests cover refresh-token rotation races.
- [ ] Confirm all protected routes share one layout and no page creates its own auth shell.
- [ ] Confirm all mutations have explicit method/path/content-type/origin policy.
- [ ] Confirm no infrastructure failure path deletes a valid session.
- [ ] Confirm production Redis/session configuration survives restart and supports multiple Next instances.
- [ ] Confirm all required commands and manual smoke cases have recorded evidence before claiming completion.
- [ ] Confirm root `tools/` is absent, Jenkins is the documented deploy owner, and frontend `/tools/*` routes remain intact.
