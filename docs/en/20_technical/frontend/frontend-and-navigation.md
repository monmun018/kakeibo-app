# Frontend And Navigation

## Purpose
- Consolidate frontend stack and navigation implementation notes.

## Scope
- Covers frontend architecture, navigation model, and rapid-mode implementation intent.
- Does not duplicate business workflow semantics beyond what implementation needs.

## Frontend Stack
- Next.js App Router
- TypeScript
- Tailwind CSS
- Protected-shell style application layout

## Navigation Implementation Notes
- Grouped sidebar is the intended primary desktop navigation model.
- Mobile/tablet should reuse the same information architecture through a drawer.
- Deep navigation should support import history/detail paths.
- UI state persistence is intended for scroll, filters, and sidebar state.

## Auth Surface Notes
- `/` remains the entrypoint for sign-in and registration.
- Email/password login remains the baseline flow.
- Google Sign-In is an additive popup flow backed by Google Identity Services when `NEXT_PUBLIC_GOOGLE_CLIENT_ID` is configured.
- Google sign-in sends the Google ID token to a Next.js Route Handler. Spring validates it and issues the application's JWT pair only to the server-side BFF.
- The browser receives only an opaque, `HttpOnly`, `SameSite=Lax` session cookie. Tokens are never returned in browser auth JSON and are never stored in `localStorage`, `sessionStorage`, or browser globals.
- Protected browser requests use same-origin `/api/bff/*` routes. Next.js loads the Redis session, refreshes near-expiry access tokens with single-flight coordination, and calls Spring with `Authorization: Bearer ...` on the private service network.
- Mutating BFF and auth requests enforce an exact `Origin` match against `APP_ORIGIN`. A missing/expired session returns `401` and triggers one login redirect; a backend, Redis, or refresh infrastructure outage returns `503` and preserves the session for recovery.
- Logout deletes the Redis session and expires the opaque cookie. Local UI preferences are unrelated to authentication and may remain in browser storage.
- Profile security UI should distinguish between:
  - password-backed users who can change their password
  - Google-only users who need an initial "set password" action instead

## Rapid Capture Direction
- `transactions/new` rapid mode is an intended frontend interaction model.
- Batch mode can remain as a fallback during transition.

## UX Guideline Notes
- Button interactions should include at least default, hover, pressed, disabled, loading, and success feedback where relevant.
- Motion and feedback should support certainty in financial actions rather than add noise.
- Screen-level visual language, hierarchy, and component fit should follow:
  - [../../../rule/frontend-ui-ux-language-policy.md](../../../rule/frontend-ui-ux-language-policy.md)
- Notifications follow a toast-first policy: use `NotificationProvider` / `useNotification()` for transient success and informational feedback.
- Inline alerts should be reserved for validation errors, section-local load/save failures, and persistent recovery states such as undo actions that must remain attached to the current surface.

## Need Confirmation
- Whether the rapid mode plan is still the active direction for the current frontend branch.

## Related Documents
- [navigation-and-core-ux.md](../../10_business/workflows/navigation-and-core-ux.md)
- [calendar.md](../../10_business/workflows/calendar.md)
- [color-system.md](./color-system.md)
- [../../../rule/README.md](../../../rule/README.md)
