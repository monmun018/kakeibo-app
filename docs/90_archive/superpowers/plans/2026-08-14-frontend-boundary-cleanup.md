# Frontend Boundary Cleanup Plan

## Preconditions

- Parent branch includes merged PRs #39, #40 and #41.
- Work is implemented in child branch `refactor/frontend-boundary-cleanup`, targeting `refactor/frontend-feature-boundaries`.

## Sequence

1. Move profile page state, API calls, models and screen rendering into `features/profile`; leave a thin route wrapper.
2. Move settings server interaction and screen composition into `features/settings`; preserve local app settings/theme behavior and notification/error UX.
3. Extract analytics dashboard API calls and canonical typed contracts into `features/analytics/api.ts` and model files; keep rendering in the analytics feature and expose a public entrypoint for the route.
4. Replace mail-import transport helpers with `bffRequest`, reuse public account/category option contracts, and remove array/object response fallback from the mail-import feature.
5. Update source-boundary guardrails and documentation; set the legacy transport allowlist to zero and add focused regression assertions for the migrated boundaries.
6. Run focused tests, full tests, TypeScript lint, and production build. Restore generated `frontend/next-env.d.ts` if Next changes it.

## Stopping rules

- Preserve existing endpoint paths and request payloads exactly.
- Do not alter backend code or unrelated UX.
- If a response contract is ambiguous, keep the existing canonical contract and stop for review rather than inventing a generic fallback.
