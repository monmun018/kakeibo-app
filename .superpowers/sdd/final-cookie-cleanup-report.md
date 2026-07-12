# Final invalid-session cookie cleanup report

## Outcome

Browser-side BFF `401` handling now uses the trusted `/api/auth/session-expired` route. The existing exactly-once guard, immediate reset when navigation throws, and timeout reset when navigation does not complete are unchanged. Explicit logout still posts to `/api/auth/logout` and navigates directly to `/` only after a successful response.

The existing session-expired route remains the single cookie-cleanup boundary: it expires `__Host-kakeibo_session`, applies `Cache-Control: private, no-store`, ignores request-controlled redirect parameters, and redirects only to the configured `APP_ORIGIN` root. When `APP_ORIGIN` is invalid it fails closed with `503` while still expiring the cookie.

## Regression coverage

- `frontend/src/__tests__/bff-fetch.test.ts` verifies concurrent `401` responses invoke exactly one session-expired navigation.
- The same suite verifies a thrown navigation immediately releases the latch and a canceled/fallback navigation can retry after the guard timeout.
- `frontend/src/__tests__/bff-auth-routes.test.ts` verifies session-expired cookie expiry, private no-store, trusted-origin root redirect, hostile `next`/request URL rejection, and invalid-origin fail-closed behavior.
- `frontend/src/__tests__/bff-proxy.test.ts` verifies Spring/upstream `Set-Cookie` is not forwarded by the BFF proxy.
- `frontend/src/__tests__/protected-shell.test.tsx` continues to cover explicit logout behavior.

## Verification evidence

All commands used Node `v24.14.0` from `/tmp/codex-node24/node-v24.14.0-linux-x64/bin` and set `REDIS_TEST_URL=redis://127.0.0.1:6380` where applicable.

- Focused auth/proxy/browser tests: 6 files, 165 tests passed.
- Full frontend suite with real Redis: 21 files, 306 tests passed.
- `npm run lint`: passed (`tsc --noEmit`).
- `npm run build`: passed; all 29 static pages generated and `/api/auth/session-expired` emitted as a dynamic route.
- `git diff --check`: passed.
- Source audit confirmed invalid-session navigation targets only `/api/auth/session-expired`, explicit login navigation remains `/`, the session-expired tests require `Max-Age=0` and trusted-origin redirect, and proxy tests require a null downstream `set-cookie` header.

## Scope and concerns

Only the browser navigation helper, BFF fetch wiring, directly affected browser test mocks, and this report changed. The endpoint implementation did not require modification because its cookie, cache, and redirect controls already met the requirement. The production build emitted only the existing stale `caniuse-lite` advisory; it did not fail the build. `redis-cli` is not installed in the environment, but the Redis-backed full test suite connected through the application client and passed.
