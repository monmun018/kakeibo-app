# Task 10 report: transaction workflows through token-free BFF

## Status

Complete. Protected transaction list/edit/delete, rapid create, and the embedded PDF preview/commit workflow now use `localizedBffFetch` with same-origin `/api/bff/**` paths. Legacy `/transactions/import/**` pages remain redirects to `/tools/import-pdf/**`; product-tool implementation was not changed because it belongs to Task 11.

## Inventory and allowlist alignment

- `GET /api/bff/accounts`
- `GET /api/bff/categories`
- `GET /api/bff/transactions?page=...&size=...&from=...&to=...&type=...`
- `POST /api/bff/transactions` with JSON
- `PATCH /api/bff/transactions/{id}` with JSON
- `POST /api/bff/transactions/{id}/delete` with JSON
- `POST /api/bff/transactions/import/pdf/preview` with browser-generated multipart `FormData`
- `POST /api/bff/transactions/import/pdf/commit` with JSON

Every path/method/media type matches `frontend/src/app/api/bff/proxy-policy.ts`. No manual `Content-Type` is set for `FormData`; JSON requests retain `application/json`.

## TDD evidence

### RED

Command:

```text
cd frontend && npm test -- transactions-bff
```

Observed before production edits:

```text
Test Files  1 failed (1)
Tests       7 failed (7)
Duration    6.23s
```

Failures were the expected legacy-transport failures: rendered calls used direct `/api/...` URLs, request-contract assertions could not observe `/api/bff/...`, and both source-audit cases found `getAccessToken`, `Authorization`, direct base URL constants, and `localizedFetch`.

### GREEN (focused)

Final command:

```text
cd frontend && npm test -- transactions
```

Observed:

```text
Test Files  1 passed (1)
Tests       11 passed (11)
Duration    1.52s
```

The 11 tests cover rendered list/reference/query requests, rapid create, edit, delete, multipart PDF preview, concurrent transaction 401 redirect coalescing, recoverable in-page 503 handling, mixed-transport source audits, and all four legacy import redirect contracts.

## Full verification

```text
cd frontend && npm run lint
```

Result: exit 0 (`tsc --noEmit`).

```text
cd frontend && npm test
```

Result: 19 passed test files, 1 skipped; 260 passed tests, 5 skipped; exit 0.

```text
cd frontend && npm run build
```

Result: Next.js production build compiled, type-checked, generated 28/28 static pages, and exited 0. Non-blocking warning: local `caniuse-lite` data is six months old.

```text
rg -n "getAccessToken|Authorization|API_BASE_URL|NEXT_PUBLIC_API_BASE_URL|localizedFetch|\\bfetch\\s*\\(" frontend/src/app/'(protected)'/transactions
git diff --check
```

Result: source audit returned no matches; diff check exited 0.

## Self-review

- Preserved list filters, pagination query construction, reference normalization, response parsing, CRUD methods and bodies, localized errors, and notifications.
- Confirmed no bearer header is created and all browser requests stay same-origin.
- Confirmed multipart preview passes the original `FormData` object and omits both `Content-Type` and `Authorization`.
- Confirmed shared BFF navigation initiates one redirect for concurrent 401 responses; 503 stays rendered as a recoverable page error without a new redirect.
- Confirmed legacy import routing is unchanged and no Task 11 product-tool files were edited.

## Concerns

- The embedded legacy PDF import modal remains in the transaction list page and is therefore in scope here; the newer `/tools/import-pdf/**` workflow is intentionally untouched.
- Build emits only the existing stale Browserslist-data warning.
