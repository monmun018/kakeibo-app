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
- Server-verified protected layout with a persistent client AppShell

## Navigation Implementation Notes
- Grouped sidebar is the intended primary desktop navigation model.
- Mobile/tablet should reuse the same information architecture through a drawer.
- Deep navigation should support import history/detail paths.
- UI state persistence is intended for scroll, filters, and sidebar state.

## Auth Surface Notes
- `/` remains the entrypoint for sign-in and registration.
- Email/password login remains the baseline flow.
- Google Sign-In is an additive popup flow backed by Google Identity Services when `NEXT_PUBLIC_GOOGLE_CLIENT_ID` is configured.
- The browser authenticates with one opaque, HttpOnly session cookie. Next.js stores the backend-issued access/refresh token pair in Redis and is the only browser-facing API surface.
- Login, registration, Google auth, logout, and protected business requests use same-origin `/api/auth/**` and allowlisted `/api/bff/**` handlers. Client code never reads or stores JWTs.
- The protected server layout validates the Redis session before rendering AppShell. Navigation preserves that shell and changes only the content boundary.
- Locale is bootstrapped from the non-sensitive `kakeibo_locale` cookie during server rendering, so the initial HTML and `I18nProvider` use the same language without an EN-first effect.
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
