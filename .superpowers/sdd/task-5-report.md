# Task 5 Report: Opaque-session auth Route Handlers

## Status

Implemented the token-free browser auth surface for register, login, Google login,
logout, session status, and stale-session cookie cleanup. Removed the broad Next.js
`/api/:path*` rewrite.

## RED evidence

1. Initial focused run:
   - Command: `cd frontend && npm test -- bff-auth-routes.test.ts`
   - Result: failed before collecting tests because
     `../app/api/auth/login/route` and the other Route Handlers did not exist.
2. Registration mapping regression:
   - Command: `cd frontend && npm test -- bff-auth-routes.test.ts`
   - Result: 1 failed / 10; the route forwarded UI-only `firstName`, `lastName`,
     and `phone` instead of Spring's private `name` contract.

## GREEN evidence

- Focused: `cd frontend && npm test -- bff-auth-routes.test.ts`
  - 1 file passed, 15 tests passed.
- Full frontend: `cd frontend && npm test`
  - 13 files passed, 1 skipped; 103 tests passed, 5 skipped.
- TypeScript: `cd frontend && npm run lint`
  - `tsc --noEmit`, exit 0.
- Production build: `cd frontend && npm run build`
  - compiled, type checked, generated 28/28 static pages, and emitted all six
    auth handlers as dynamic routes; exit 0.
- Diff hygiene: `git diff --check`
  - exit 0.

## Coverage and implementation notes

- Same-origin and JSON content-type checks run before body parsing or Spring fetch.
- Same-origin validation uses the configured trusted `APP_ORIGIN`, not the
  attacker-influenced incoming request URL.
- Register, login, and Google success responses expose only
  `{ authenticated: true }`; private token sets are stored server-side.
- Registration maps product `firstName`/`lastName` to private `name`.
- Private errors are sanitized and never forwarded to the browser.
- Login, Google, and register requests explicitly allowlist their private DTO fields;
  malformed or expired private token bootstraps are rejected before persistence.
- Session cookies use `__Host-kakeibo_session`, `HttpOnly`, `Secure`,
  `SameSite=Lax`, `Path=/`, and no `Domain`.
- Logout sends the stored refresh token to private Spring, then deletes the local
  session and expires the cookie even when Spring or session-store operations fail.
- Session status exposes only the authentication boolean.
- Session-expired ignores redirect input, expires the cookie, and redirects only
  to `/` on the strictly validated configured application origin.
- Auth/session helpers import `server-only` and contain no mutable test injection
  or module-global service state.

## Concerns

- The BFF intentionally sanitizes upstream errors to `{ authenticated: false }`;
  callers receive the safe upstream 4xx status but not Spring's private error body.
- Production deployment must set `APP_ORIGIN` to the exact public application
  origin (scheme, host, and non-default port when applicable); missing configuration
  fails auth mutations closed before credentials are read.

## Reviewer follow-up

All follow-up findings were addressed in a second TDD cycle:

- **RED:** `cd frontend && npm test -- bff-auth-routes.test.ts` produced 25
  failures out of 28 tests. Failures demonstrated missing no-store headers,
  request-URL-derived session-expired redirects, permissive/missing APP_ORIGIN
  handling, uncaught session creation/read errors, and missing cache assertions.
- **GREEN focused:** `cd frontend && npm test -- bff-auth-routes.test.ts`
  passed 28/28 tests.
- **GREEN full suite:** `cd frontend && npm test` passed 121 tests with 5
  skipped across 13 passed files and 1 skipped file.
- **TypeScript:** `cd frontend && npm run lint` (`tsc --noEmit`) exited 0.
- **Production build:** `cd frontend && npm run build` compiled, type checked,
  generated 28/28 static pages, and emitted all auth handlers as dynamic routes.

Follow-up behavior:

- `APP_ORIGIN` accepts an exact HTTP(S) origin with an optional single trailing
  slash, normalizing that slash. Missing, malformed, credential-bearing,
  path-bearing, query-bearing, fragment-bearing, non-HTTP(S), and double-slash
  values fail closed with sanitized `503` responses.
- Session-expired redirects only to the validated configured origin root and is
  unaffected by hostile request URLs, Host values, or query parameters. Invalid
  configuration returns `503` while still expiring the opaque cookie.
- Every auth/session response now carries `Cache-Control: private, no-store`,
  including validation errors, upstream errors, success/Set-Cookie responses,
  logout, session status, and session-expired redirect/error responses.
- Session creation and session status store failures return sanitized recoverable
  `503` responses without cookies or token leakage. Logout remains best-effort and
  expires its browser cookie through read/delete failures.
