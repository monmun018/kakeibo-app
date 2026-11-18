# Frontend Boundary Cleanup Design

## Context

Issues #39, #40 and #41 have moved the core ledger, calendar, budget, receipt and PDF import flows behind feature-owned screens and API modules. The remaining legacy transport consumers are profile, settings, analytics dashboard and mail import.

## Goal

Complete the page-centric to feature-first migration without changing user-visible behavior. After this issue, browser feature code uses the shared typed `bffRequest` transport only through feature API modules, and the legacy transport allowlist is empty.

## Decisions

- Create `features/profile` and `features/settings` only because those screens own server-backed use cases; keep their existing UI and inline error boundaries.
- Add `features/analytics/api.ts` and typed dashboard contracts; keep dashboard presentation components in `features/analytics/components`.
- Refactor `features/mail-import/api.ts` to use `bffRequest` for mail-import and reference endpoints. Reuse public account/category option contracts instead of duplicating response types or normalizing multiple response shapes.
- Keep `lib/bff-fetch.ts` for the shared low-level transport and compatibility only where it is required by the BFF implementation; remove production consumers from pages/components.
- Keep route files as composition-only wrappers importing each feature through its public `index.ts`.
- Do not change endpoints, payload keys, notification behavior, redirect routes, or the existing UX.

## Boundaries and acceptance criteria

- `profile`, `settings`, `analytics`, and `mail-import` have feature-owned transport boundaries.
- `frontend-source-boundaries.test.ts` locks `LEGACY_TRANSPORT_CONSUMERS` to an empty set.
- No production page/component contains `localizedBffFetch`, `bffFetch`, a duplicated generic `request<T>()`, or response-shape fallback for these flows.
- No `components/ui` or `lib` module imports a feature or owns feature business rules.
- Existing profile/password, base-currency, dashboard, mail-import candidate and onboarding behavior remains intact.
- `npm run lint`, `npm test`, and `npm run build` pass.

## Out of scope

- Backend/API contract changes.
- New settings/profile capabilities.
- Redesigning dashboard or mail-import UX.
- Removing the low-level transport modules still required by the BFF infrastructure.
