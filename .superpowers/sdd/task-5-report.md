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
- Session-expired ignores redirect input, only expires the cookie, and redirects
  to `/` on the current origin.
- Auth/session helpers import `server-only` and contain no mutable test injection
  or module-global service state.

## Concerns

- The BFF intentionally sanitizes upstream errors to `{ authenticated: false }`;
  callers receive the safe upstream 4xx status but not Spring's private error body.
- Production deployment must set `APP_ORIGIN` to the exact public application
  origin (scheme, host, and non-default port when applicable); missing configuration
  fails auth mutations closed before credentials are read.
