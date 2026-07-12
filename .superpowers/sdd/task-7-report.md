# Task 7 report: protected server layout

## Outcome

- Moved every protected route into `src/app/(protected)` with `git mv`; public URLs, including `/tools/*`, are unchanged.
- Added the sole server auth gate in `(protected)/layout.tsx` using the opaque `__Host-kakeibo_session` cookie and `sessionService.read`.
- Missing cookies redirect to `/`; malformed or stale cookies redirect to `/api/auth/session-expired`; session-store failures render a recoverable content-slot error without clearing the cookie or logging out.
- Extracted one token-agnostic `AppShell`. `ProtectedShell` is now a compatibility boundary for per-page metadata and content layout, so it does not mount navigation/header/sidebar.
- Logout posts to `/api/auth/logout` and navigates to `/` without browser token APIs.

## RED evidence

Command:

`cd frontend && npm test -- protected-layout.test.tsx protected-shell.test.tsx`

Observed before implementation:

- `protected-layout.test.tsx` failed during import resolution because `src/app/(protected)/layout.tsx` did not exist.
- `protected-shell.test.tsx` remained green (6 tests), confirming the failure was the missing feature.

## GREEN evidence

Focused command after implementation:

`cd frontend && npm test -- protected-layout.test.tsx protected-shell.test.tsx`

Observed after the final error-boundary cycle: 2 files passed, 13 tests passed. Coverage includes redirect distinctions, Redis recovery, one stable shell across loading/content replacement, content-slot errors, token-free source checks, route existence, navigation state, and BFF logout.

Integration evidence before final commit:

- `npm test`: 15 files passed, 1 skipped; 204 tests passed, 5 skipped.
- `npm run lint`: TypeScript completed with exit code 0.
- `npm run build`: Next.js production build completed and listed all protected public URLs as dynamic routes.
- `git diff --check`: exit code 0.
- Source audit found no `auth-client`, `refreshAuth`, `getAccessToken`, `ShellStatus`, `LoadingShell`, or `ServiceUnavailableShell` in `app-shell.tsx` or the protected layout.

## Notes

- Page business requests intentionally retain their current browser-token compatibility for Tasks 8-11.
- The build emits the existing stale `caniuse-lite` advisory; it does not fail the build.
