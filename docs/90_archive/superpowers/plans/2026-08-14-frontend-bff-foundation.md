# Frontend BFF Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Production and test code objectives must be delegated through the Antigravity Worker Orchestrator; Codex remains the architect, diff reviewer, and deterministic verifier. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Restore a green parent baseline, then deliver issue #38 with one typed browser BFF transport, normalized non-localized errors, an explicit shrinking legacy inventory, and canonical frontend source-organization documentation.

**Architecture:** `bffRequest<T>()` becomes the single high-level browser transport over the existing `bffFetch()` URL/session guard. It owns request body preparation, response decoding, and transport error normalization; feature API modules will consume it in later child PRs while legacy consumers remain explicitly allowlisted. This plan stops after #38 is verified and ready to merge into `refactor/frontend-feature-boundaries`.

**Tech Stack:** Next.js 16.2.1, React 19.2.3, TypeScript 5.4.5, Vitest 4.1.8, Testing Library, Node.js `>=24.14.0 <25`.

## Global Constraints

- Work from a dedicated disposable worktree; never modify the detached main checkout.
- Use parent branch `refactor/frontend-feature-boundaries` as the base and PR target.
- Resolve the current baseline test failure before creating the #38 branch.
- Do not change backend endpoints, backend DTOs, BFF proxy policy, session semantics, navigation, or visible UX.
- Do not add npm dependencies, React Query, Redux, runtime response schemas, or a global cache.
- Preserve same-origin URL validation, `Accept-Language`, `credentials: "same-origin"`, and the guarded `401` redirect.
- `bffRequest` must remain translation-independent; translation occurs through the existing API error presenter.
- Screens, hooks, and presentation components must not call `bffRequest` directly; later feature API modules are its production consumers.
- Preserve current legacy consumers until their assigned migration PR; issue #38 may inventory them but may not partially move core screens.
- Every Antigravity objective must name prohibited changes, deterministic commands, and a stopping point. Worker success is not completion evidence.
- Codex must review actual Git status/diff and rerun every stated verification command independently.
- Use TDD for every behavior change: observe RED, implement the minimum, then observe GREEN.

---

## Delivery Topology

This plan contains two merge gates:

1. A focused prerequisite PR from `fix/frontend-auth-source-audit-path` into the parent branch.
2. The #38 PR from `refactor/frontend-bff-foundation` into the updated parent branch.

Do not create the #38 branch until the prerequisite PR is merged and the parent baseline is green. Plans for #39 through #42 are intentionally written only after their predecessor has merged, so their file paths and contracts are based on the actual updated parent tree.

## Planned File Map

### Prerequisite PR

- Modify `frontend/src/__tests__/auth-source-audit.test.ts`: follow the merged backend package ownership for refresh token persistence.

### Issue #38 PR

- Create `frontend/src/lib/bff-request.ts`: typed high-level BFF request, response decoding, and normalized request errors.
- Create `frontend/src/__tests__/bff-request.test.ts`: deterministic transport contract coverage.
- Modify `frontend/src/lib/api-error.ts`: keep the presenter compatible with normalized request errors without moving translation into transport.
- Modify `frontend/src/__tests__/api-error.test.ts`: verify localized presentation of normalized transport errors.
- Modify `frontend/src/i18n/translations.ts`: actionable `INVALID_RESPONSE` copy in English, Japanese, and Vietnamese.
- Create `frontend/src/__tests__/frontend-source-boundaries.test.ts`: lock the initial legacy transport inventory and reject new direct consumers.
- Create `docs/20_engineering/frontend/source-organization.md`: canonical route/feature/shared ownership rules.
- Modify `docs/20_engineering/frontend/frontend-and-navigation.md`: link to the canonical source-organization document and state the shared transport boundary.

---

### Task 0: Restore the parent test baseline

**Branch:** `fix/frontend-auth-source-audit-path`, created from the latest parent branch.

**Antigravity objective:** Update only the two stale refresh-token persistence source paths in the frontend source audit. Do not change production code, test assertions, migration assertions, or backend code. Stop after the focused test and full frontend test suite pass.

**Files:**

- Modify: `frontend/src/__tests__/auth-source-audit.test.ts:9-10`
- Verify: `backend/src/main/java/kakeibo/contexts/identity/auth/infrastructure/persistence/RefreshTokenEntity.java`
- Verify: `backend/src/main/java/kakeibo/contexts/identity/auth/infrastructure/persistence/RefreshTokenJpaRepository.java`

**Interfaces:**

- Consumes: merged backend package layout under `kakeibo.contexts.identity.auth.infrastructure.persistence`.
- Produces: a source audit that still verifies `token_hash`, `findByTokenHash`, absence of plaintext token persistence, and migration hashing.

- [ ] **Step 1: Reproduce the existing failure**

Run:

```bash
cd frontend
npm test -- src/__tests__/auth-source-audit.test.ts
```

Expected: FAIL with `ENOENT` for `kakeibo/contexts/identity/infrastructure/persistence/RefreshTokenEntity.java`.

- [ ] **Step 2: Update only the stale constants**

Replace the two constants with:

```ts
const REFRESH_TOKEN_ENTITY = path.join(
  REPOSITORY_ROOT,
  "backend/src/main/java/kakeibo/contexts/identity/auth/infrastructure/persistence/RefreshTokenEntity.java",
);
const REFRESH_TOKEN_REPOSITORY = path.join(
  REPOSITORY_ROOT,
  "backend/src/main/java/kakeibo/contexts/identity/auth/infrastructure/persistence/RefreshTokenJpaRepository.java",
);
```

Do not alter the assertions in `stores and looks up refresh grants only by domain-separated hash`.

- [ ] **Step 3: Verify the focused test is green**

Run:

```bash
cd frontend
npm test -- src/__tests__/auth-source-audit.test.ts
```

Expected: 9 tests pass, 0 fail.

- [ ] **Step 4: Verify the full baseline using the supported Node version**

Run:

```bash
node --version
npm run lint
npm test
git diff --check
```

Expected:

- Node reports a version from `v24.14.0` through the latest `v24.x`.
- TypeScript exits 0.
- Vitest reports 0 failed tests.
- `git diff --check` exits 0.

If Node is outside `>=24.14.0 <25`, stop and switch the worktree runtime before treating any full-suite result as authoritative.

- [ ] **Step 5: Review and commit the prerequisite**

Codex must inspect:

```bash
git status --short
git diff -- frontend/src/__tests__/auth-source-audit.test.ts
```

Expected: exactly one test file changed and only two path constants differ.

Commit:

```bash
git add frontend/src/__tests__/auth-source-audit.test.ts
git commit -m "test(auth): follow refresh token package move"
```

- [ ] **Step 6: Merge the prerequisite PR into the parent branch**

Push `fix/frontend-auth-source-audit-path`, open a PR targeting `refactor/frontend-feature-boundaries`, record focused/full verification, and merge only after review. Refresh the parent worktree and rerun `cd frontend && npm test` before creating the #38 branch.

---

### Task 1: Implement the typed BFF request contract

**Branch:** `refactor/frontend-bff-foundation`, created from the green parent branch after Task 0 merges.

**Antigravity objective:** Add a typed, translation-independent `bffRequest<T>()` over the existing `bffFetch()`. Support JSON, empty, text, blob, and FormData flows; preserve cancellation and programmer URL errors; normalize network, API, and invalid-response errors. Do not migrate production screens or feature APIs. Stop after the new focused tests pass.

**Files:**

- Create: `frontend/src/lib/bff-request.ts`
- Create: `frontend/src/__tests__/bff-request.test.ts`
- Read: `frontend/src/lib/bff-fetch.ts`
- Read: `frontend/src/lib/api-error.ts`

**Interfaces:**

- Consumes: `bffFetch(path: string, init?: RequestInit): Promise<Response>` and `parseApiError(payload: unknown): ParsedApiError`.
- Produces:

```ts
export type BffResponseType = "json" | "text" | "blob";

export type BffRequestOptions = Omit<RequestInit, "body"> &
  (
    | { json?: unknown; body?: never }
    | { body: BodyInit; json?: never }
  ) & {
    responseType?: BffResponseType;
  };

export class BffRequestError extends Error {
  readonly status?: number;
  readonly code: string;
  readonly serverMessage?: string;
  readonly details: Record<string, unknown>;
  readonly fields: ParsedApiError["fields"];
}

export async function bffRequest<T>(
  path: string,
  options?: BffRequestOptions,
): Promise<T>;
```

- [ ] **Step 1: Write the failing transport tests**

Create `bff-request.test.ts` with a hoisted `bffFetch` mock and these exact cases:

```ts
import { beforeEach, describe, expect, it, vi } from "vitest";

const bffFetch = vi.hoisted(() => vi.fn());
vi.mock("../lib/bff-fetch", () => ({ bffFetch }));

import { BffRequestError, bffRequest } from "../lib/bff-request";

describe("bffRequest", () => {
  beforeEach(() => bffFetch.mockReset());

  it("prefixes a relative feature path and returns canonical JSON", async () => {
    bffFetch.mockResolvedValue(new Response(JSON.stringify({ items: [1] }), {
      status: 200,
      headers: { "Content-Type": "application/json" },
    }));

    await expect(bffRequest<{ items: number[] }>("/transactions?page=0")).resolves.toEqual({ items: [1] });
    expect(bffFetch).toHaveBeenCalledWith("/api/bff/transactions?page=0", expect.any(Object));
  });

  it("normalizes an API error without localizing it", async () => {
    bffFetch.mockResolvedValue(new Response(JSON.stringify({
      error: {
        code: "VALIDATION_ERROR",
        message: "mutable wording",
        details: { fields: { amount: { messageKey: "apiErrors.validation.positive" } } },
      },
    }), { status: 422 }));

    await expect(bffRequest("/transactions")).rejects.toMatchObject({
      name: "BffRequestError",
      status: 422,
      code: "VALIDATION_ERROR",
      serverMessage: "mutable wording",
      fields: { amount: { messageKey: "apiErrors.validation.positive" } },
    });
  });

  it("uses stable codes for network and invalid successful JSON", async () => {
    bffFetch.mockRejectedValueOnce(new TypeError("Failed to fetch"));
    await expect(bffRequest("/accounts")).rejects.toMatchObject({ code: "NETWORK_ERROR" });

    bffFetch.mockResolvedValueOnce(new Response("not-json", { status: 200 }));
    await expect(bffRequest("/accounts")).rejects.toMatchObject({
      code: "INVALID_RESPONSE",
      status: 200,
    });
  });
});
```

Add focused cases for:

- JSON request body sets `Content-Type: application/json` and preserves caller headers.
- FormData body does not set `Content-Type`.
- `204` and an empty `200` return `undefined`.
- `responseType: "text"` returns response text.
- `responseType: "blob"` returns a Blob.
- an `AbortError` is rethrown unchanged.
- a relative path not beginning with `/`, a `//host` path, and encoded unsafe separators reject with `TypeError` rather than `NETWORK_ERROR`.
- a non-JSON error body produces code `UNKNOWN` with the original HTTP status.

- [ ] **Step 2: Run tests to prove RED**

Run:

```bash
cd frontend
npm test -- src/__tests__/bff-request.test.ts
```

Expected: FAIL because `../lib/bff-request` does not exist.

- [ ] **Step 3: Implement the minimal complete transport**

Create `bff-request.ts` around these exact helpers and contracts:

```ts
import { parseApiError, type ParsedApiError } from "./api-error";
import { bffFetch } from "./bff-fetch";

export type BffResponseType = "json" | "text" | "blob";

export type BffRequestOptions = Omit<RequestInit, "body"> &
  (
    | { json?: unknown; body?: never }
    | { body: BodyInit; json?: never }
  ) & {
    responseType?: BffResponseType;
  };

type ErrorInput = {
  status?: number;
  code: string;
  serverMessage?: string;
  details?: Record<string, unknown>;
  fields?: ParsedApiError["fields"];
};

export class BffRequestError extends Error {
  readonly status?: number;
  readonly code: string;
  readonly serverMessage?: string;
  readonly details: Record<string, unknown>;
  readonly fields: ParsedApiError["fields"];

  constructor(input: ErrorInput) {
    super(input.code);
    this.name = "BffRequestError";
    this.status = input.status;
    this.code = input.code;
    this.serverMessage = input.serverMessage;
    this.details = input.details ?? {};
    this.fields = input.fields ?? {};
  }
}

function featurePath(path: string) {
  if (!path.startsWith("/") || path.startsWith("//")) {
    throw new TypeError("bffRequest requires a relative path beginning with /");
  }
  return `/api/bff${path}`;
}

function isAbortError(reason: unknown) {
  return reason instanceof Error && reason.name === "AbortError";
}

function isBffUrlError(reason: unknown) {
  return reason instanceof TypeError && reason.message.includes("same-origin /api/ URLs");
}

async function errorPayload(response: Response): Promise<unknown> {
  const text = await response.text();
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

function responseError(response: Response, payload: unknown) {
  const parsed = parseApiError(payload);
  return new BffRequestError({
    status: response.status,
    code: parsed.code ?? "UNKNOWN",
    serverMessage: parsed.serverMessage,
    details: parsed.details,
    fields: parsed.fields,
  });
}
```

Implement `bffRequest<T>()` with this order:

1. Validate/prefix `path` before entering the fetch `try` block.
2. Clone caller headers.
3. When the `json` property is present, serialize it and set JSON content type only when absent.
4. Pass `body` unchanged for `FormData` and other `BodyInit` values.
5. Call `bffFetch` once.
6. Rethrow `AbortError` and existing BFF URL `TypeError`; map every other fetch rejection to `NETWORK_ERROR`.
7. For non-OK responses, read once through `errorPayload()` and throw `responseError()`.
8. Return `undefined as T` for `204`, `205`, or empty JSON/text bodies.
9. Decode `text` and `blob` only after the OK check.
10. Parse JSON exactly once; map parse failure to `BffRequestError({ status, code: "INVALID_RESPONSE" })`.

Do not modify `localizedBffFetch` or migrate any caller in this task.

- [ ] **Step 4: Run focused tests to prove GREEN**

Run:

```bash
cd frontend
npm test -- src/__tests__/bff-request.test.ts src/__tests__/bff-fetch.test.ts
```

Expected: both files pass with 0 failed tests. Existing `bffFetch` URL and `401` tests remain green.

- [ ] **Step 5: Review and commit the transport**

Codex reviews that only the new transport and test are changed, all response bodies are consumed once, and no raw server message is used as `Error.message`.

Commit:

```bash
git add frontend/src/lib/bff-request.ts frontend/src/__tests__/bff-request.test.ts
git commit -m "feat(frontend): add typed bff request transport"
```

---

### Task 2: Integrate normalized errors with localized presentation

**Antigravity objective:** Make the existing error presenter consume `BffRequestError` safely and add actionable `INVALID_RESPONSE` translations in all supported locales. Do not change existing stable error copy or expose `serverMessage`. Stop after API error and BFF request tests pass.

**Files:**

- Modify: `frontend/src/lib/api-error.ts`
- Modify: `frontend/src/__tests__/api-error.test.ts`
- Modify: `frontend/src/i18n/translations.ts`
- Read: `frontend/src/lib/bff-request.ts`

**Interfaces:**

- Consumes: `BffRequestError` structural fields `code`, `details`, `fields`, and `serverMessage`.
- Produces: `presentApiError(error, t)` with the same `{ title, description, code, details, fields }` presentation contract used today.

- [ ] **Step 1: Add failing presentation tests**

Extend `api-error.test.ts`:

```ts
import { BffRequestError } from "../lib/bff-request";

it("localizes normalized request errors without exposing server wording", () => {
  const error = new BffRequestError({
    status: 422,
    code: "VALIDATION_ERROR",
    serverMessage: "mutable server detail",
    details: {
      fields: {
        amount: { messageKey: "apiErrors.validation.positive" },
      },
    },
    fields: {
      amount: { messageKey: "apiErrors.validation.positive" },
    },
  });

  const presented = presentApiError(error, t);
  expect(presented.title).toBe("Some information needs attention");
  expect(presented.description).toBe("Amount: Must be greater than zero.");
  expect(presented.description).not.toContain("mutable server detail");
});
```

Add one assertion per locale that `apiErrors.codes.INVALID_RESPONSE.title` and `.description` resolve to localized copy rather than their translation keys.

- [ ] **Step 2: Run tests to prove RED**

Run:

```bash
cd frontend
npm test -- src/__tests__/api-error.test.ts
```

Expected: FAIL because the `INVALID_RESPONSE` translation keys do not exist. If the normalized field test also fails, preserve that RED evidence before implementation.

- [ ] **Step 3: Add actionable translations and structural parsing support**

Add these meanings under `apiErrors.codes`:

```text
en title: The server returned an unexpected response
en description: Your data may not be up to date. Please try again.
ja title: サーバーから予期しない応答が返されました
ja description: データが最新でない可能性があります。もう一度お試しください。
vi title: Máy chủ trả về phản hồi không mong đợi
vi description: Dữ liệu có thể chưa được cập nhật. Vui lòng thử lại.
```

Extend `ApiErrorPayload.error` and its top-level equivalent with optional normalized fields:

```ts
serverMessage?: string;
fields?: Record<string, unknown>;
```

Then change parsing to use the normalized values only as fallbacks for the existing backend shape:

```ts
const serverMessage =
  typeof body?.serverMessage === "string"
    ? body.serverMessage.trim()
    : typeof body?.message === "string"
      ? body.message.trim()
      : "";
const details = isRecord(body?.details) ? body.details : {};
const rawFields = isRecord(details.fields)
  ? details.fields
  : isRecord(body?.fields)
    ? body.fields
    : {};
```

Keep the existing `Object.fromEntries` field sanitization after `rawFields`; do not trust arbitrary normalized field objects as already-safe violations. Nested backend payload parsing remains unchanged, and `serverMessage` is never presentation copy.

- [ ] **Step 4: Verify error behavior**

Run:

```bash
cd frontend
npm test -- src/__tests__/api-error.test.ts src/__tests__/bff-request.test.ts
```

Expected: both files pass with 0 failed tests. Existing `ACCOUNT_HAS_TRANSACTIONS`, validation, auth, and network presentation assertions remain unchanged.

- [ ] **Step 5: Review and commit error integration**

Commit:

```bash
git add frontend/src/lib/api-error.ts frontend/src/__tests__/api-error.test.ts frontend/src/i18n/translations.ts
git commit -m "refactor(frontend): normalize bff error presentation"
```

---

### Task 3: Lock the shrinking legacy transport inventory

**Antigravity objective:** Add a source-boundary test that records the exact current production files implementing or directly consuming legacy BFF transport and fails on additions or stale allowlist entries. Also enforce that future `bffRequest` consumers live in feature API modules. Do not migrate existing consumers or rewrite their source tests. Stop after the new boundary test and existing source audits pass.

**Files:**

- Create: `frontend/src/__tests__/frontend-source-boundaries.test.ts`
- Read: `frontend/src/__tests__/core-pages-bff-source.test.ts`
- Read: `frontend/src/__tests__/auth-source-audit.test.ts`

**Interfaces:**

- Consumes: filesystem source tree under `frontend/src`.
- Produces: an exact `LEGACY_TRANSPORT_CONSUMERS` set and deterministic boundary violations.

- [ ] **Step 1: Write the boundary audit with an intentionally incomplete allowlist**

Build a test-local recursive `.ts/.tsx` walker excluding `__tests__`, then detect production source containing one of:

```ts
const LEGACY_PATTERNS = [
  /\blocalizedBffFetch\b/,
  /\bbffFetch\s*\(/,
  /async\s+function\s+request\s*</,
  /const\s+request\s*=\s*useCallback/,
  /\bfetch\s*\(\s*["'`]\/api\/bff/,
];
```

Exclude `lib/bff-fetch.ts`, `lib/bff-request.ts`, Next route handlers, server-only backend modules, and tests from the legacy consumer result.

Start with an empty `LEGACY_TRANSPORT_CONSUMERS` set and assert:

```ts
expect(actualLegacyConsumers).toEqual([...LEGACY_TRANSPORT_CONSUMERS].sort());
```

- [ ] **Step 2: Run the audit to capture RED evidence**

Run:

```bash
cd frontend
npm test -- src/__tests__/frontend-source-boundaries.test.ts
```

Expected: FAIL listing the current production legacy consumer paths.

- [ ] **Step 3: Add the exact initial allowlist**

Use this set and no additional entries:

```ts
const LEGACY_TRANSPORT_CONSUMERS = new Set([
  "app/(protected)/accounts/page.tsx",
  "app/(protected)/budgets/page.tsx",
  "app/(protected)/calendar/page.tsx",
  "app/(protected)/categories/page.tsx",
  "app/(protected)/profile/page.tsx",
  "app/(protected)/settings/page.tsx",
  "app/(protected)/tools/import-pdf/history/[fileId]/page.tsx",
  "app/(protected)/tools/import-pdf/history/page.tsx",
  "app/(protected)/tools/receipt-ocr/api.ts",
  "app/(protected)/transactions/new/page.tsx",
  "app/(protected)/transactions/page.tsx",
  "features/analytics/components/DashboardClient.tsx",
  "features/import-pdf/PdfImportFlow.tsx",
  "features/mail-import/api.ts",
]);
```

Add a second assertion that every allowlisted path is present in `actualLegacyConsumers`; this prevents stale exemptions after later migration PRs.

Add a production import audit for `bff-request`:

```ts
function isFeatureApiModule(relativePath: string) {
  return /^features\/[^/]+\/(?:api\.ts|api\/.*\.ts|[^/]*-api\.ts)$/.test(relativePath);
}
```

Any production file importing `lib/bff-request` must satisfy `isFeatureApiModule`. `lib/bff-request.ts` and tests are excluded. There are no production feature consumers in #38, so this assertion establishes the rule without migrating a screen.

Also assert:

- files under `components/ui` do not import from `features`;
- files under `lib` do not import from `features`.

- [ ] **Step 4: Verify source audits**

Run:

```bash
cd frontend
npm test -- src/__tests__/frontend-source-boundaries.test.ts src/__tests__/core-pages-bff-source.test.ts src/__tests__/auth-source-audit.test.ts
```

Expected: all selected tests pass. Existing core pages remain on `localizedBffFetch` and are not migrated in #38.

- [ ] **Step 5: Review and commit the boundary audit**

Codex must independently run the source scan used to derive the list and compare it with the test constant. Reject an implementation that hides directories, suppresses missing files, or allows arbitrary new entries.

Commit:

```bash
git add frontend/src/__tests__/frontend-source-boundaries.test.ts
git commit -m "test(frontend): lock feature transport boundaries"
```

---

### Task 4: Publish canonical source-organization documentation

**Antigravity objective:** Document the approved route, feature, public API, shared UI, lib, transport, and staged legacy rules in the canonical Vietnamese engineering docs. Do not describe future migrations as already complete. Stop after docs are linked and formatting/diff checks pass.

**Files:**

- Create: `docs/20_engineering/frontend/source-organization.md`
- Modify: `docs/20_engineering/frontend/frontend-and-navigation.md`
- Read: `docs/90_archive/superpowers/specs/2026-08-14-frontend-feature-boundaries-design.md`

**Interfaces:**

- Consumes: approved design terminology and boundaries.
- Produces: the canonical developer-facing source organization document referenced by existing frontend architecture notes.

- [ ] **Step 1: Create the source-organization document**

Write these concrete sections in Vietnamese:

1. Mục đích và phạm vi.
2. Source tree with `app`, `features`, `components/ui`, root application components, `auth`, `backend`, `hooks`, `i18n`, and `lib`.
3. Route boundary: page/layout/metadata/params/composition only.
4. Feature ownership: API DTO, mapper, model, screen, local orchestration, and business components.
5. Public feature API: `index.ts`, no deep imports, DTOs private by default.
6. Shared boundaries: `components/ui` is presentation-only; `lib` is technical-only.
7. BFF flow: `page → screen → controller/local state → feature API → bffRequest → bffFetch`.
8. Error and notification rules.
9. Migration state: explicit legacy allowlist starts in #38 and must reach zero in #42.
10. Verification commands and links to notification/data-table policies.

Use the exact target source tree and dependency rules from the design spec. State clearly that #38 establishes the target and guardrails; it does not claim core screens are already migrated.

- [ ] **Step 2: Link the canonical document**

In `frontend-and-navigation.md`:

- add a short “Tổ chức source” section linking `source-organization.md`;
- state that protected browser calls use feature API modules over shared `bffRequest`;
- add `source-organization.md` under related documents;
- leave auth, navigation, rapid capture, UI language, and notification guidance unchanged.

- [ ] **Step 3: Verify documentation diff**

Run:

```bash
git diff --check
rg -n "app.*FeatureScreen|bffRequest|public|allowlist|components/ui" docs/20_engineering/frontend/source-organization.md
```

Expected: `git diff --check` exits 0 and the search returns lines covering route composition, transport, public boundaries, migration inventory, and shared UI ownership.

- [ ] **Step 4: Commit documentation**

```bash
git add docs/20_engineering/frontend/source-organization.md docs/20_engineering/frontend/frontend-and-navigation.md
git commit -m "docs(frontend): define feature source conventions"
```

---

### Task 5: Verify and prepare the #38 child PR

**Antigravity use:** No new worker implementation objective. Codex performs deterministic verification and review directly.

**Files:**

- Verify every file changed by Tasks 1 through 4.
- Compare against `refactor/frontend-feature-boundaries`.

**Interfaces:**

- Consumes: all #38 commits.
- Produces: a reviewable child PR targeting the parent branch, with no core screen migration.

- [ ] **Step 1: Inspect scope and history**

Run:

```bash
git status --short --branch
git log --oneline --decorate refactor/frontend-feature-boundaries..HEAD
git diff --stat refactor/frontend-feature-boundaries...HEAD
git diff --check refactor/frontend-feature-boundaries...HEAD
```

Expected: only #38 transport, error presentation, boundary test, translations, and docs are present. No App Router screen, feature screen, backend, dependency lockfile, or runtime manifest changed.

- [ ] **Step 2: Run focused verification**

Run:

```bash
cd frontend
npm test -- src/__tests__/bff-request.test.ts src/__tests__/bff-fetch.test.ts src/__tests__/api-error.test.ts src/__tests__/frontend-source-boundaries.test.ts src/__tests__/core-pages-bff-source.test.ts src/__tests__/auth-source-audit.test.ts
```

Expected: all selected tests pass with 0 failures.

- [ ] **Step 3: Run full frontend gates**

Run:

```bash
node --version
npm run lint
npm test
npm run build
```

Expected:

- Node is in `>=24.14.0 <25`.
- TypeScript exits 0.
- Vitest reports 0 failed tests.
- Next production build exits 0.

After build, return to the repository root and run:

```bash
git status --short
git diff --check refactor/frontend-feature-boundaries...HEAD
```

If `frontend/next-env.d.ts` changed only because of build generation, restore that unstaged generated change before staging anything else and verify status again.

- [ ] **Step 4: Perform Codex requirements review**

Verify line by line:

- `bffRequest` is translation-independent.
- response body is consumed once in each path;
- `401` remains owned by `bffFetch`;
- FormData has no forced content type;
- abort and URL programming errors are not mapped to network errors;
- invalid successful JSON uses `INVALID_RESPONSE`;
- raw server wording is not user-facing;
- no production consumer migrated in #38;
- allowlist exactly matches current legacy files and cannot grow silently;
- docs describe target state and staged state separately.

- [ ] **Step 5: Push and open the child PR**

Push `refactor/frontend-bff-foundation` and open a draft PR with:

- base branch `refactor/frontend-feature-boundaries`;
- linked issue #38 and parent #34;
- summary of transport/error/boundary/docs changes;
- explicit statement that core screens remain legacy allowlisted;
- focused/full command results;
- Node version used;
- no backend, UX, migration, config, or dependency impact.

Do not merge the PR merely because Antigravity reports success. Merge only after Codex diff review, all required checks, and any GitHub review feedback are resolved.

## Stop Condition

Stop after the #38 PR is verified and ready for review/merge into the parent branch. Do not create the #39 branch or write its implementation plan until #38 has actually merged and the updated parent branch passes the full frontend gate.
