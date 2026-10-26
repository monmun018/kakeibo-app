# Finance Workflows Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Deliver card statements/payments, borrowing/lending and account reconciliation with correct ledger economics and usable UI.

**Architecture:** Extend the existing ledger with explicit principal/adjustment transaction kinds, excluding them from earned income and consumption. A user-scoped financial book owns card/loan/reconciliation aggregates and links operations to ledger transactions; a repository port persists its versioned state and operation receipts atomically. No secondary account-balance source is introduced.

**Tech Stack:** Java 25, Spring Boot 4, PostgreSQL/Flyway, Next.js/React/TypeScript, JUnit/Testcontainers/Vitest.

**Spec:** `docs/superpowers/specs/2026-10-26-finance-workflows-design.md`

## Global Constraints

- Preserve existing user data and unrelated nginx edits. Work only in the isolated feature worktree.
- One currency per obligation and matching owned active money accounts; no automatic interest calculation.
- Atomic principal/fee/audit/link writes; request-key hash conflicts and stale preview conflicts must be explicit.
- No automatic production-data reclassification. Historical conversion is explicit, one transaction at a time.
- Non-consumption kinds never enter income/expense budgets or monthly totals.
- UI uses existing components, notifications, accessible labels and all supported locales.
- New finance data must survive backup/restore, and account/transaction destructive edits must respect dependencies.

## Review Focus

- Same idempotency key with another payload must conflict rather than silently return another payment.
- Concurrent/stale payments or reconciliation must not duplicate cash or make loan principal negative.
- Pending/future entries must not be treated as posted balance at reconciliation or statement close.
- Editing or deleting a transaction after close/reconciliation must require reopening or mark the checkpoint stale.
- Restore/merge may remap account and transaction identities; finance links must remain valid or reject the restore atomically.

### Task 1: Complete ledger economic types

**Files:** transaction domain/application/persistence types; API transaction type mapper; monthly snapshot SQL; calendar; frontend transaction type presentation; tests.

**Interfaces:** `Transaction.recordFinancialEntry(...)` handles `ADJUSTMENT`, `LOAN_DRAWDOWN`, `LOAN_LENDING`, `LOAN_REPAYMENT`, `LOAN_COLLECTION`. Normal manual create/edit stays restricted to income/expense/transfer. Existing transaction repository/balance updater are reused.

- [ ] Write failing domain balance tests for signed adjustment and four principal types; mapper round-trip tests for readable new types; reporting tests excluding principal/adjustments.
- [ ] Run focused tests; Expected: RED for missing finance kinds/mapper support.
- [ ] Add minimal factories, storage/API mapping and explicit SQL/report classifications. Adjustment is signed; principal is positive, with direction determined by type.
- [ ] Run domain/mapper/reporting tests; Expected: PASS.
- [ ] Commit ledger foundation.

### Task 2: Financial book, operation receipts and reconciliation

**Files:** `contexts/ledger/finance/{domain,application,infrastructure}`; Flyway V46; `api/controller/FinanceController.java`; finance contracts; integration tests.

**Interfaces:** `FinanceRepository` loads/locks/saves versioned `FinanceBook`, loads owned wallet/transaction facts and operation receipts, links protected transactions. `FinanceService` owns `summary`, `previewReconciliation`, `reconcile` and `transfer`; commands use a stable command key, expected revision and request hash. All HTTP routes are under `/finance` and user comes from authenticated principal.

- [ ] Write failing reconciliation tests: posted 10,000, pending −500, actual 9,000 yields signed delta −1,000 and book 8,500; zero delta records checkpoint without money row; stale preview/key collision fail.
- [ ] Run test; Expected: RED before service exists.
- [ ] Implement schema, repository and service port using existing ledger aggregate/balance updater and rebuild event. Checkpoints contain ledger fingerprint, actual, expected, reason and adjustment link.
- [ ] Verify ownership, rollback and retries with real PostgreSQL integration; Expected: PASS.
- [ ] Commit reconciliation foundation and update #178.

### Task 3: Borrowing and lending

**Files:** finance domain/service/controller contracts and tests; net-worth integration.

**Interfaces:** create loan from opening principal or current disbursement; payment with principal and optional fee/interest; archive and reversal. Loan records expose id, direction, counterparty, currency, opening/remaining principal, dates, events and version. Net-worth exposes liability/receivable positions through a reporting port.

- [ ] Write failing tests: borrowing 100,000 adds cash and liability but no earned income; repayment 20,000 leaves 80,000; lending/collection symmetric; overpayment and concurrent stale payment rejected; archive requires zero.
- [ ] Run tests; Expected: RED for missing operations.
- [ ] Implement atomic ledger/event/operation behavior, including interest categories and payment reversal guards.
- [ ] Run unit and PostgreSQL service tests; Expected: PASS with no duplicate cash on replay.
- [ ] Commit loans and update #177.

### Task 4: Credit profiles and statements

**Files:** finance card domain/service/controller contracts and tests.

**Interfaces:** activate profile with closing/due days and current account preview; close/reopen statement; payment and deterministic credit allocation. Statements expose period, due date, original due, allocated paid, remaining, transaction members and stale status.

- [ ] Write failing tests for February/day 31, initial carry without double counting, partial/excess payment, credit allocation oldest due first, pending exclusion, reopening with released credit and duplicate close.
- [ ] Run tests; Expected: RED for missing profile/statement behavior.
- [ ] Implement state transitions using same account lock/operation receipt boundary. Keep legacy wallet balances; no balance duplication on activation or allocation.
- [ ] Run card/repository integration tests; Expected: PASS, transfers excluded from consumption.
- [ ] Commit cards and update #176.

### Task 5: Conversion, guards and portability

**Files:** finance historical conversion/reversal service; transaction/account pre-mutation integration; JSON backup writer/reader/executor; tests.

**Interfaces:** preview/commit selected regular transaction as card repayment, loan principal, internal transfer or signed adjustment; source locks remain authoritative. Finance backup snapshot travels as `finance.json` with supported schema version and validates links against account/transaction identity maps.

- [ ] Write failing tests for unchanged transaction identity after conversion, source-locked rejection, stale conversion, safe reversal, generic mutation/deletion guard, clean/merge backup round trip and old archive compatibility.
- [ ] Run tests; Expected: RED before integration.
- [ ] Implement reversible operation snapshots and protected-link checks. Closed statement member edits require explicit reopen; reconciliation staleness is computed from current fingerprint.
- [ ] Integrate finance snapshot in checksum, validation and restore; reject inconsistent links atomically.
- [ ] Run affected ledger/backup/API suites; Expected: PASS.
- [ ] Commit portability and guards.

### Task 6: User interface and complete verification

**Files:** `frontend/src/features/finance/*`, protected finance route, navigation/account links, transaction labels/edit handling, i18n and tests.

**Interfaces:** typed `finance/api.ts` matches backend JSON exactly; forms reuse command key until payload changes, preview/version confirmation before monetary commit. Hub exposes cards, loans, reconciliation/transfer and explicit historical conversion, with readable dates/money/errors.

- [ ] Write failing UI tests for new loan, partial card payment, reconciliation preview/confirm, stale response/retry and cancellation retaining safe state.
- [ ] Run tests; Expected: RED for missing screen/actions.
- [ ] Implement responsive forms/details and all supported translations; surface operations in navigation and account workflows.
- [ ] Run frontend tests/typecheck/build and backend full tests/format/build, inspect test skip/failure counts and review the diff; Expected: PASS, or explicit named infrastructure limitation requiring resolution.
- [ ] Get whole-branch independent review; fix Important/Critical findings with RED→GREEN tests.
- [ ] Commit, open linked PR closing #175/#176/#177/#178, attach PR, set Project In review, preserve #179–#182 Backlog.

## Implementation rulings

- User authorized implementation and substantial changes in their test environment; continue without another approval round for the technical plan.
- Explicit canonical transaction kinds encode principal/adjustment purposes, avoiding a second independently mutable direction/purpose flag.
- One integrated feature PR is acceptable if required to keep API, schema, reporting and restore internally coherent; do not merge partial economic semantics.
- Runtime commands use Java 25 and Node 24; npm cache is workspace-local to avoid modifying the user's global cache.
