# Branch Naming Policy

## Purpose
- Keep branch names predictable across backend, frontend, OCR, docs, and ops work.
- Make Git history, pull requests, and release triage easier to scan.

## Default Base Branch
- Create normal work branches from `master`.
- Create `hotfix/*` branches from the currently deployed production commit or from `master` if production is aligned with `master`.

## Naming Format
- Use `<type>/<scope>-<short-description>`.
- Keep everything lowercase.
- Use kebab-case only.
- Use ASCII only. Do not use spaces, underscores, or Vietnamese accents.
- Keep the description short and specific, usually 2 to 5 words.

## Allowed Types
- `feat`
  - New user-facing capability or materially new system behavior.
- `fix`
  - Bug fix or regression fix.
- `refactor`
  - Structural improvement without intended behavior change.
- `chore`
  - Tooling, dependency, config, cleanup, or maintenance work.
- `docs`
  - Documentation-only changes.
- `test`
  - Test-only additions or repairs.
- `hotfix`
  - Urgent production fix with priority higher than normal sprint work.
- `spike`
  - Time-boxed investigation or prototype branch that may not ship directly.

## Scope Rules
- Use the smallest meaningful scope, such as `frontend`, `backend`, `receipt-ocr`, `api`, `docs`, `infra`, `auth`, or `ledger`.
- If one change spans multiple areas, choose the main delivery surface instead of listing many scopes.
- Do not use personal names in branch names.

## Recommended Examples
- `feat/frontend-budget-editor`
- `fix/backend-jwt-startup-validation`
- `refactor/receipt-ocr-audit-trail`
- `docs/branch-naming-policy`
- `chore/infra-compose-debug`
- `test/api-transaction-import`
- `hotfix/backend-login-timeout`
- `spike/frontend-calendar-performance`

## Avoid
- `quy/fix-ui`
- `feature/new-budget-page`
- `fix/bug`
- `frontend-ocr-change`
- `feat/frontend/add budget page`
- `feat/front_end-budget`

## Pull Request Alignment
- Keep one branch focused on one deliverable.
- The branch `type` should usually align with the Conventional Commit type used for the final squash or main PR commits.
- If the work changes direction materially, rename the branch before opening or updating the PR.

## Quick Rule
- If you are unsure, start with `feat`, `fix`, or `chore`, use one clear scope, and describe the change in short kebab-case.
