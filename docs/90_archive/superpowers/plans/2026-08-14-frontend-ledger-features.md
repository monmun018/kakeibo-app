# Frontend Ledger Features Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans task-by-task. Every production/test implementation objective must run through the Antigravity Worker Orchestrator. Codex owns scope, actual diff review, deterministic verification, commits, PR publication, and merge decisions.

**Goal:** Deliver issue #39 by moving Accounts, Categories, Transactions, and rapid transaction capture from page-owned implementations into explicit feature boundaries over the shared `bffRequest` transport, without changing user-visible behavior or backend contracts.

**Architecture:** App Router pages become thin server route boundaries that render public feature screens from `features/<feature>/index.ts`. Each feature owns private API DTOs, explicit DTO-to-model mapping, mutation payloads, and UI orchestration. Transactions consumes only the public `AccountOption` and `CategoryOption` contracts. The backend's canonical list contracts are authoritative: accounts and categories return arrays, while transactions returns `{ items, page, size, total }`; legacy `array | items | data` fallbacks are removed.

**Base:** `refactor/frontend-feature-boundaries` at `364cbe3df39d6d7dfe2dee8684afa243c1bedd4e` after PR #55.

**Tech stack:** Next.js 16.2.7, React 19.2.3, TypeScript 5.4.5, Vitest 4.1.8, Testing Library, Node.js `>=24.14.0 <25`.

## Global constraints

- Create `refactor/frontend-ledger-features` from the latest green parent branch; child PR targets `refactor/frontend-feature-boundaries`.
- Use a dedicated linked worktree. Do not modify the detached main checkout.
- Preserve every route, query string, HTTP method, mutation body, notification, validation message, dialog, filter, pagination, localStorage key, scroll restoration rule, responsive layout, and visual class unless a path-only import change is required.
- Do not change backend code, backend DTOs, BFF proxy policy, dependencies, lockfiles, translations, runtime manifests, or configuration.
- Do not add React Query, Redux, generic repositories, runtime schemas, or feature folders with no concrete owner.
- Only `features/*/api.ts` may import `lib/bff-request`; screens/components/hooks never call transport directly.
- Feature API paths are relative (for example `/accounts`), and identifiers must be encoded before interpolation.
- Transport remains translation-independent. Screens convert caught normalized errors through `extractErrorMessage(error, t)` at the presentation boundary.
- Account/category DTOs are arrays. Transaction pages are canonical `{ items, page, size, total }`. Reject implementations that retain `Array.isArray(...)`, `.data`, optional `.items`, or page fallback normalization in these three features.
- Backend DTOs stay private to each `api.ts`. Public `index.ts` exports intentional feature models, narrow cross-feature options, screens, and API functions only when another feature genuinely needs them.
- Cross-feature code uses the repository's existing relative imports and stops at the public feature folder entrypoint (`features/accounts`, `features/categories`, or `features/transactions`); no deep feature imports. Do not add a `@/*` path alias or change `tsconfig` in this issue.
- Use TDD for behavior changes. Worker success is not completion evidence. Codex reviews `git status`, actual diffs, and reruns every stated command with Node 24.
- After each objective, run an independent Antigravity review. Fix Critical/Important findings before committing.

## Target file map

### Accounts

- Create `frontend/src/features/accounts/model.ts`
- Create `frontend/src/features/accounts/api.ts`
- Create `frontend/src/features/accounts/AccountsScreen.tsx`
- Create `frontend/src/features/accounts/index.ts`
- Replace `frontend/src/app/(protected)/accounts/page.tsx` with a thin route

### Categories

- Create `frontend/src/features/categories/model.ts`
- Create `frontend/src/features/categories/api.ts`
- Create `frontend/src/features/categories/CategoriesScreen.tsx`
- Create `frontend/src/features/categories/index.ts`
- Replace `frontend/src/app/(protected)/categories/page.tsx` with a thin route

### Transactions

- Create `frontend/src/features/transactions/model.ts`
- Create `frontend/src/features/transactions/api.ts`
- Create `frontend/src/features/transactions/TransactionsScreen.tsx`
- Create `frontend/src/features/transactions/NewTransactionScreen.tsx`
- Move `frontend/src/components/transaction-form-fields.tsx` to `frontend/src/features/transactions/components/TransactionFormFields.tsx`
- Move `frontend/src/components/transactions-filter.tsx` to `frontend/src/features/transactions/components/TransactionsFilter.tsx`
- Create `frontend/src/features/transactions/index.ts`
- Replace transaction list/new pages with thin routes
- Update Calendar to consume transaction form contracts through the transactions public entrypoint

### Tests and guards

- Create `frontend/src/__tests__/ledger-feature-api.test.ts`
- Create `frontend/src/__tests__/ledger-feature-boundaries.test.ts`
- Modify `frontend/src/__tests__/transactions-bff.test.tsx`
- Modify `frontend/src/__tests__/core-pages-bff-source.test.ts`
- Modify `frontend/src/__tests__/shared-ui-adoption.test.ts`
- Modify `frontend/src/__tests__/frontend-source-boundaries.test.ts`

---

## Task 1: Establish typed ledger feature APIs and public models

**Antigravity objective:** Add private canonical DTO mapping and typed API functions for Accounts, Categories, and Transactions. Write focused tests first. Do not move screens/pages or alter the legacy allowlist in this task.

### Public contracts

`features/accounts/model.ts`:

```ts
export type AccountType = "cash" | "bank" | "card" | "ewallet";

export type Account = {
  id: string;
  name: string;
  type: AccountType;
  currency: string;
  startingBalance?: number;
  startingBalanceAt?: string;
  currentBalance?: number;
  icon?: string;
  color?: string;
  createdAt?: string;
  updatedAt?: string;
};

export type AccountOption = Pick<Account, "id" | "name" | "currency" | "icon" | "color">;

export type AccountUpsertInput = {
  name: string;
  type: AccountType;
  currency: string;
  startingBalance: number;
  icon: string;
  color: string;
};
```

`features/categories/model.ts`:

```ts
export type CategoryType = "income" | "expense";

export type Category = {
  id: string;
  name: string;
  type: CategoryType;
  parentId?: string;
  sortOrder?: number;
  icon?: string;
  color?: string;
};

export type CategoryOption = Pick<Category, "id" | "name" | "type" | "icon" | "color">;

export type CategoryCreateInput = {
  name: string;
  type: CategoryType;
  parentId?: string | null;
  icon: string;
  color: string;
};

export type CategoryUpdateInput = Partial<CategoryCreateInput> & { sortOrder?: number };
```

`features/transactions/model.ts` owns `TransactionType`, canonical `Transaction`, `TransactionPage`, list query, and mutation input. Preserve the existing field names: `transactionId`, `type`, `amount`, `currency`, `txnDate`, `accountId`, `toAccountId`, `categoryId`, `counterpartyName`, `note`, and `postingStatus`.

### API functions

- Accounts: `listAccounts`, `listAccountOptions`, `createAccount`, `updateAccount`, `deleteAccount`.
- Categories: `listCategories`, `listCategoryOptions`, `createCategory`, `updateCategory`, `deleteCategory`.
- Transactions: `listTransactions`, `createTransaction`, `updateTransaction`, `deleteTransaction`.
- `listTransactions` builds `URLSearchParams` in the preserved order: `page`, `size`, optional `from`, `to`, `accountId`, `categoryId`, `type`.
- Mutation functions use the `json` option of `bffRequest`; no caller manually stringifies JSON.
- Account/category/transaction DTO types and mapper functions remain private inside their API modules. Mappers explicitly select canonical fields and strip backend-only fields such as `userId`.

- [ ] **Step 1: Add RED API contract tests**

Mock `../lib/bff-request` with a hoisted `bffRequest` mock. Test canonical array/page mapping, option narrowing, exact relative paths/query order, encoded IDs, mutation methods, and `json` payloads. Include negative assertions that API source contains no `localizedBffFetch`, response `.data`, optional `.items`, or `Array.isArray` fallback.

- [ ] **Step 2: Run RED**

```bash
cd frontend
npm test -- src/__tests__/ledger-feature-api.test.ts
```

Expected: failure because feature APIs do not exist.

- [ ] **Step 3: Implement minimal models/APIs/index exports**

Create the three model/API modules. Initial `index.ts` files export models and API functions only; screen exports are added when screens move.

- [ ] **Step 4: Verify**

```bash
cd frontend
npm test -- src/__tests__/ledger-feature-api.test.ts src/__tests__/bff-request.test.ts src/__tests__/frontend-source-boundaries.test.ts
npm run lint
```

Expected: all pass; boundary audit recognizes exactly three production `bffRequest` importers and all are feature API modules. Legacy allowlist remains 14.

- [ ] **Step 5: Review and commit**

```bash
git add frontend/src/features/accounts frontend/src/features/categories frontend/src/features/transactions/model.ts frontend/src/features/transactions/api.ts frontend/src/features/transactions/index.ts frontend/src/__tests__/ledger-feature-api.test.ts
git commit -m "feat(frontend): add ledger feature api boundaries"
```

---

## Task 2: Move Accounts into feature ownership

**Antigravity objective:** Mechanically move the Accounts page UI into `AccountsScreen`, replace page-owned request/parsing with the Accounts API, and make the route thin. Preserve UI/behavior exactly.

- [ ] **Step 1: Add RED boundary assertions**

Create/extend `ledger-feature-boundaries.test.ts` to require:

- the account page imports `AccountsScreen` only from the public `features/accounts` folder entrypoint and contains no `"use client"`, BFF path, transport, state hook, DTO, or mutation body;
- `AccountsScreen.tsx` is client-owned and contains no transport import/call;
- `features/accounts/api.ts` is the only account feature module importing `bff-request`;
- no deep import from outside `features/accounts`.

- [ ] **Step 2: Move the screen and replace API calls**

- Copy the current page component into `features/accounts/AccountsScreen.tsx`, rename the export, and fix imports.
- Replace the local generic `request<T>()` and response fallback with `listAccounts`, `createAccount`, `updateAccount`, and `deleteAccount`.
- Convert caught request errors with `extractErrorMessage(error, t)`; keep existing section-scoped inline error behavior and notifications.
- Export `AccountsScreen` from the feature public entrypoint.
- Replace the App Router page with a tiny render-only wrapper.

- [ ] **Step 3: Shrink guards**

- Remove `app/(protected)/accounts/page.tsx` from `LEGACY_TRANSPORT_CONSUMERS`.
- Change the explicit inventory size from 14 to 13.
- Remove Accounts from the legacy page cases in `core-pages-bff-source.test.ts`; route it through the new thin-route assertions.

- [ ] **Step 4: Verify and commit**

```bash
cd frontend
npm test -- src/__tests__/ledger-feature-api.test.ts src/__tests__/ledger-feature-boundaries.test.ts src/__tests__/core-pages-bff-source.test.ts src/__tests__/frontend-source-boundaries.test.ts
npm run lint
```

```bash
git commit -m "refactor(frontend): move accounts into feature ownership"
```

---

## Task 3: Move Categories into feature ownership

**Antigravity objective:** Move the Categories UI and reorder orchestration into the Categories feature, route every mutation through its API module, and keep drag/sort behavior unchanged.

- [ ] **Step 1: Extend RED boundaries for Categories**

Require a thin category page, public `CategoriesScreen` import, no screen transport access, and no deep feature imports.

- [ ] **Step 2: Move screen and calls**

- Create `CategoriesScreen.tsx` from the existing page and rename the export.
- Replace list/create/update/delete calls with feature API functions.
- Keep `Promise.all` ordering updates, but call `updateCategory(id, { sortOrder })`.
- Keep form state, drag state, icon picker, notifications, confirmations, and responsive DOM/classes unchanged.
- Use `extractErrorMessage(error, t)` for request failures.
- Export the screen publicly and replace the route page with a thin wrapper.

- [ ] **Step 3: Shrink guards**

- Remove Categories from the legacy inventory and change size 13 to 12.
- Move Categories from legacy core-page source assertions to thin-route assertions.

- [ ] **Step 4: Verify and commit**

```bash
cd frontend
npm test -- src/__tests__/ledger-feature-api.test.ts src/__tests__/ledger-feature-boundaries.test.ts src/__tests__/core-pages-bff-source.test.ts src/__tests__/frontend-source-boundaries.test.ts
npm run lint
```

```bash
git commit -m "refactor(frontend): move categories into feature ownership"
```

---

## Task 4: Move transaction form ownership and publish narrow contracts

**Antigravity objective:** Move the transaction-specific form component out of root application components, expose only the form component/types through the transactions public entrypoint, and update Calendar through that public boundary. Do not migrate Calendar behavior or transport.

- [ ] **Step 1: Add RED ownership assertions**

Require root `components/transaction-form-fields.tsx` to be absent, the feature-owned replacement to exist, Calendar and the rapid-capture page to import only from the public `features/transactions` folder entrypoint, and no deep import into the transaction feature.

- [ ] **Step 2: Move mechanically**

- Move the file to `features/transactions/components/TransactionFormFields.tsx`.
- Fix its shared component/lib imports without changing markup, effects, keyboard behavior, types, or classes.
- Make the form component consume public `AccountOption` and `CategoryOption` types from the Accounts/Categories entrypoints instead of retaining duplicate `TransactionFormAccount` or `TransactionFormCategory` shapes.
- Import `TransactionType` from the transaction model; do not redeclare it in the component.
- Export `TransactionFormFields`, `TransactionFormModel`, `TransactionFormErrors`, and `TransactionFormFieldKey` from the component through `features/transactions/index.ts`; export `TransactionType` from the transaction model.
- Update Calendar and the current rapid-capture page to import from the public `features/transactions` folder entrypoint using their existing relative-import convention.

- [ ] **Step 3: Verify and commit**

```bash
cd frontend
npm test -- src/__tests__/ledger-feature-boundaries.test.ts src/__tests__/calendar-mobile-page.test.tsx src/__tests__/transactions-bff.test.tsx src/__tests__/frontend-source-boundaries.test.ts
npm run lint
```

```bash
git commit -m "refactor(frontend): move transaction form into feature"
```

---

## Task 5: Move Transactions and rapid capture into feature ownership

**Antigravity objective:** Move list/editor and rapid-capture screens plus their internal filter into Transactions, replace all page-owned request/fallback logic with feature APIs and public account/category option APIs, and preserve every existing transaction regression test.

- [ ] **Step 1: Update tests to RED**

Update `transactions-bff.test.tsx` and `ledger-feature-boundaries.test.ts` so they require:

- both transaction pages are thin and import screens only from the public `features/transactions` folder entrypoint;
- `TransactionsScreen` and `NewTransactionScreen` own client state but no transport;
- exact browser BFF URLs/methods/bodies remain unchanged through rendered route tests;
- transaction screens import account/category options only through public feature entrypoints;
- root `components/transactions-filter.tsx` is absent and the internal feature component exists;
- legacy import redirects remain unchanged.

- [ ] **Step 2: Move components/screens mechanically**

- Move the list page implementation into `TransactionsScreen.tsx`; preserve its Suspense boundary, query/localStorage order, pagination, scroll restoration, filtering, dialogs, summaries, and presentation.
- Move the rapid-capture page implementation into `NewTransactionScreen.tsx`; preserve URL date seed, focus behavior, validation, recent capture trail, notification behavior, and DOM/classes.
- Move `transactions-filter.tsx` into the feature's internal components folder.

- [ ] **Step 3: Replace data access**

- Load references through public `listAccountOptions` and `listCategoryOptions` imports.
- Load the canonical transaction page through `listTransactions`; use `page.items` and `page.total` directly.
- Route create/update/delete through transaction API functions with the exact existing command payloads.
- Remove local `request<T>`, `ApiListResponse`, `PageResponse`, `.data`, `Array.isArray`, `occurredAt` response fallback, and direct transport imports.
- Convert caught request errors through `extractErrorMessage(error, t)`.
- Export both screens publicly and replace both App Router pages with render-only wrappers.

- [ ] **Step 4: Shrink/update guards**

- Remove transaction list/new pages from the legacy inventory and change size 12 to 10.
- Update `shared-ui-adoption.test.ts` to inspect `features/transactions/TransactionsScreen.tsx`.
- Update transaction source audits to inspect thin routes, feature screens, and feature API boundaries rather than `localizedBffFetch` in pages.

- [ ] **Step 5: Verify and commit**

```bash
cd frontend
npm test -- src/__tests__/transactions-bff.test.tsx src/__tests__/ledger-feature-api.test.ts src/__tests__/ledger-feature-boundaries.test.ts src/__tests__/shared-ui-adoption.test.ts src/__tests__/frontend-source-boundaries.test.ts src/__tests__/core-pages-bff-source.test.ts
npm run lint
```

```bash
git commit -m "refactor(frontend): move transactions into feature ownership"
```

---

## Task 6: Verify and prepare issue #39 child PR

**Codex-only integration gate; no new implementation worker objective.**

- [ ] **Step 1: Inspect scope/history**

```bash
git status --short --branch
git log --oneline refactor/frontend-feature-boundaries..HEAD
git diff --stat refactor/frontend-feature-boundaries...HEAD
git diff --check refactor/frontend-feature-boundaries...HEAD
```

Expected: only ledger feature ownership, thin pages, moved transaction components, related tests/guards. No backend, package, lockfile, translation, navigation, CSS policy, config, or runtime manifest changes.

- [ ] **Step 2: Prove source boundaries**

```bash
cd frontend
npm test -- src/__tests__/ledger-feature-api.test.ts src/__tests__/ledger-feature-boundaries.test.ts src/__tests__/transactions-bff.test.tsx src/__tests__/core-pages-bff-source.test.ts src/__tests__/frontend-source-boundaries.test.ts src/__tests__/shared-ui-adoption.test.ts
```

Review requirements line by line:

- all four route pages are thin;
- three feature APIs are the only new `bffRequest` importers;
- screens/components have no transport/parser ownership;
- canonical array/page contracts have no legacy fallback;
- Transactions imports Account/Category options only from public entrypoints;
- Calendar imports transaction form contracts only from the transaction public entrypoint;
- legacy allowlist is exactly 10 and cannot grow silently;
- exact UX URLs/methods/bodies and redirects remain covered.

- [ ] **Step 3: Full Node 24 gates**

```bash
node --version
npm run lint
npm test
npm run build
```

Expected: Node is `v24.14.0` or newer `v24.x`, type-check/tests/build pass. Restore only generated `frontend/next-env.d.ts` drift after build, then recheck clean status.

- [ ] **Step 4: Final independent review**

Run an Antigravity review of the complete child diff against the refreshed remote parent. Resolve Critical/Important findings and rerun affected/full gates.

- [ ] **Step 5: Publish child PR**

Push `refactor/frontend-ledger-features`; open a draft PR targeting `refactor/frontend-feature-boundaries` with issue #39, parent #34/PR #53, parent base SHA, removed allowlist entries (4), focused/full results, Node version, and explicit no-backend/no-UX/no-dependency impact. Mark ready and squash-merge only after Codex self-review, mergeability check, and all available checks are green.

## Stop condition

Stop after PR #39 is merged into the parent and the refreshed parent passes full frontend gates. Only then write the #40 implementation plan or create its branch.
