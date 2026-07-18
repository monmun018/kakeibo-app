# Phase 5 Import Workflow and Settings Cleanup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver a responsive four-step PDF import flow and an honest, visually consistent Tools and Settings experience without backend changes.

**Architecture:** A feature-local `PdfImportFlow` owns import state and preserves the existing BFF contracts while the route only supplies shell context. Settings keeps only supported preferences in local state and represents unsupported features as inert rows. Existing shared UI primitives provide consistent surfaces, actions, and async states across Tools and OCR.

**Tech Stack:** Next.js App Router, React, TypeScript, Tailwind CSS, Vitest, Testing Library.

## Global Constraints

- Do not change backend APIs or domain models.
- Preserve the PDF preview and commit request contracts exactly.
- Preserve legacy `/transactions/import/*` redirects.
- Mobile import review must not depend on a 920px table or horizontal scrolling.
- Keep unfinished Settings capabilities disabled with a `Coming soon` badge and no fake success action.
- Use existing shared UI primitives and semantic color tokens.

---

### Task 1: Dedicated PDF import workflow

**Files:**
- Create: `frontend/src/features/import-pdf/PdfImportFlow.tsx`
- Create: `frontend/src/__tests__/pdf-import-flow.test.tsx`
- Modify: `frontend/src/app/(protected)/tools/import-pdf/start/page.tsx`
- Modify: `frontend/src/app/(protected)/transactions/page.tsx`
- Modify: `frontend/src/__tests__/transactions-bff.test.tsx`

**Interfaces:**
- Consumes: `localizedBffFetch`, `/api/bff/accounts`, `/api/bff/categories`, `/api/bff/transactions/import/pdf/preview`, and `/api/bff/transactions/import/pdf/commit`.
- Produces: `PdfImportFlow(): JSX.Element` and a compatibility redirect from `/transactions?import=1` to `/tools/import-pdf/start`.

- [ ] **Step 1: Write failing flow and compatibility tests**

  Render `PdfImportFlow`, upload a PDF, assert the multipart preview body, navigate through Review/Resolve issues/Confirm, exclude a warned row, and assert the exact commit JSON. Render Transactions with `?import=1` and assert `router.replace("/tools/import-pdf/start")`.

- [ ] **Step 2: Run the focused tests and verify RED**

  Run `cd frontend && npm test -- src/__tests__/pdf-import-flow.test.tsx src/__tests__/transactions-bff.test.tsx`. Expected: failures because `PdfImportFlow` and the route redirect do not exist.

- [ ] **Step 3: Implement the minimal dedicated flow**

  Extract import types and requests from Transactions into `PdfImportFlow`. Render a four-item step indicator, mobile cards under `md`, desktop table from `md`, warning rows with exclusion actions, confirmation summary, and real result state. Replace the start placeholder with the feature and remove the old Transactions import modal/state.

- [ ] **Step 4: Run the focused tests and verify GREEN**

  Run the same focused command. Expected: all focused tests pass.

- [ ] **Step 5: Commit the import workflow**

  Commit as `feat(frontend): add responsive statement import flow`.

### Task 2: Truthful Settings capabilities

**Files:**
- Modify: `frontend/src/app/(protected)/settings/page.tsx`
- Modify: `frontend/src/lib/app-settings.ts`
- Modify: `frontend/src/__tests__/settings-page-bff.test.tsx`
- Create: `frontend/src/__tests__/settings-capabilities.test.tsx`

**Interfaces:**
- Consumes: real profile currency GET/PATCH, `setLang`, `applyThemeToDocument`, and `/profile`.
- Produces: `SettingRow` with active-link, active-control, and disabled Coming soon variants; simplified `AppSettings` containing only `preferredCurrency` and `theme`.

- [ ] **Step 1: Write failing Settings capability tests**

  Assert that unfinished rows carry `aria-disabled="true"` and `Coming soon`, have no toggle/button action, and the page source contains neither `localStorage.clear`, `downloadJson`, fake global Save, nor fake success calls. Assert currency, language, theme, and Profile navigation remain available.

- [ ] **Step 2: Run focused Settings tests and verify RED**

  Run `cd frontend && npm test -- src/__tests__/settings-page-bff.test.tsx src/__tests__/settings-capabilities.test.tsx`. Expected: failures on currently interactive fake capabilities.

- [ ] **Step 3: Implement minimal truthful Settings UI**

  Remove obsolete dialogs, toggles, handlers, and fake identity content. Keep supported preferences and profile/password links active. Render unsupported capabilities as non-interactive rows with a consistent Coming soon badge. Simplify local settings parsing while ignoring legacy nested keys.

- [ ] **Step 4: Run focused Settings tests and verify GREEN**

  Run the same focused command. Expected: all focused Settings tests pass.

- [ ] **Step 5: Commit Settings cleanup**

  Commit as `refactor(frontend): make settings capabilities explicit`.

### Task 3: Tools and Receipt OCR visual consistency

**Files:**
- Modify: `frontend/src/app/(protected)/tools/page.tsx`
- Modify: `frontend/src/app/(protected)/tools/import-pdf/page.tsx`
- Modify: `frontend/src/app/(protected)/tools/receipt-ocr/page.tsx`
- Modify: `frontend/src/i18n/translations.ts`
- Create: `frontend/src/__tests__/tools-presentation.test.tsx`

**Interfaces:**
- Consumes: `PageHeader`, `Surface`, `Button`, `EmptyState`, `LoadingState`, `ErrorState`, and existing Receipt OCR functions.
- Produces: localized Import & OCR presentation using semantic tokens, without altering OCR request or polling behavior.

- [ ] **Step 1: Write failing presentation tests**

  Assert that Tools exposes Import statement and Scan receipt entry points, PDF overview links to start/history, and OCR inbox uses shared state primitives while retaining upload/detail actions.

- [ ] **Step 2: Run focused presentation tests and verify RED**

  Run `cd frontend && npm test -- src/__tests__/tools-presentation.test.tsx`. Expected: failures on technical copy and ad-hoc OCR presentation.

- [ ] **Step 3: Apply the targeted presentation refactor**

  Replace cockpit/utility copy, raw slate/blue/rose outer-state styling, and ad-hoc buttons with localized consumer-finance copy, shared primitives, and semantic variables. Do not alter OCR requests, timers, status mapping, or detail form logic.

- [ ] **Step 4: Run focused presentation tests and verify GREEN**

  Run the same focused command. Expected: all presentation tests pass.

- [ ] **Step 5: Commit visual consistency work**

  Commit as `refactor(frontend): unify import and ocr presentation`.

### Task 4: Full verification and draft PR

**Files:**
- Modify only files required by review findings.

**Interfaces:**
- Consumes: all Phase 5 commits and the approved design.
- Produces: verified branch and draft pull request.

- [ ] **Step 1: Run complete frontend verification**

  Run `cd frontend && npm run lint`, `npm test`, and `npm run build`. Expected: exit code 0 for every command.

- [ ] **Step 2: Audit the diff against the design**

  Inspect `git diff origin/master...HEAD`, confirm no backend changes, no user-owned untracked files staged, exact import contracts remain, and unsupported Settings actions are inert.

- [ ] **Step 3: Request code review and address findings**

  Review the complete Phase 5 diff for requirement gaps, behavior regressions, accessibility, and over-abstraction. Fix Critical and Important findings and rerun relevant focused tests.

- [ ] **Step 4: Re-run fresh full verification**

  Repeat lint, full tests, and build after review changes. Expected: exit code 0 for every command.

- [ ] **Step 5: Push and open the draft PR**

  Push `feat/frontend-import-settings`, then create a draft PR targeting `master` with summary, test evidence, no backend/config impact, screenshot availability, and remaining API gaps.
