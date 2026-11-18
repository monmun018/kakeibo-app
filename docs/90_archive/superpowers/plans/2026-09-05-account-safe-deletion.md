# Account Safe Deletion, Archive, and Backup Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement safe account deletion, wallet archiving, pre-deletion backups, and counterpart transfer preservation in Kakeibo according to the design document.

**Architecture:** 
- **Archive:** Soft-state via `archived_at TIMESTAMPTZ` on `accounts`. Prevents new writes and mutations on archived accounts while preserving historical ledger invariants and total net worth.
- **Safe Deletion & Transfer Preservation:** Two deletion policies:
  - `PRESERVE_COUNTERPART`: Converts transfers involving the deleted wallet into one-sided `INCOME` (for receiver) or `EXPENSE` (for sender) on the surviving counterpart wallet with `origin_kind = 'account_deletion_transfer'`. Surviving wallet's balance delta remains identical (no balance drift, no dummy adjustment). Converted transactions are excluded from monthly income/expense totals, budget spending, and savings rate.
  - `DELETE_RELATED`: Hard deletes all related transfers, recalculates/reverses the counterpart wallet balance.
- **Idempotency & Operation Recovery:** `account_deletion_operations` records operation state, counts, and idempotency key within the same DB transaction to survive client timeout/network disconnects.
- **Reporting & Portability:** Excludes converted transfer origins from reporting aggregates and snapshots. Updates ZIP backup/restore schema to version 2.0 with full backward compatibility for 1.0 backups.

**Tech Stack:** Java 25, Spring Boot 4, PostgreSQL, Flyway, Next.js (App Router), TypeScript, Tailwind CSS, Headless UI, Vitest, JUnit 5.

**Spec:** [docs/10_product/roadmap/2026-09-05-account-deletion-archive-backup-design.md](../../../10_product/roadmap/2026-09-05-account-deletion-archive-backup-design.md)

## Global Constraints
- Every public Java class, interface, enum, record, and non-trivial method/constructor must have Javadoc.
- Break non-trivial business logic into numbered steps (`// Step 1: ...`).
- No magic numbers or string literals without descriptive constant/variable names.
- Flyway migrations must follow sequence from `V41` onwards. Never edit applied migrations.
- Frontend desktop sidebar/navigation labels stay at 14px; use `useNotification()` for transient feedback.
- Preserve 4-space indent for Java and 2-space for TypeScript.

---

## Tasks

### Task 1: Database Schema Migration for Archive, Operations, and Origin Columns
- Add `accounts.archived_at TIMESTAMPTZ NULL`.
- Add origin columns to `transactions`.
- Create `account_deletion_operations` table.
- Update `receipt_sessions` and `receipt_confirm_requests` FKs to `ON DELETE SET NULL`.

### Task 2: Account Archive and Unarchive Domain & Application Services
- Add `archivedAt` to `AccountEntity` and `WalletAccount`.
- Expose `/accounts/{id}/archive` and `/accounts/{id}/unarchive`.
- Support `status=active|archived|all` query filtering.

### Task 3: Invariant Guards against Archived Accounts
- Reject write mutations, transfers, and balance adjustments on archived accounts.
- Add `archived_at IS NULL` check in `JpaTransactionWriteFactRepository`.

### Task 4: Deletion Preview Calculation and Revision Generator
- Expose `GET /accounts/{id}/deletion-preview`.
- Calculate counterpart balances before/after and generate SHA-256 preview revision.

### Task 5: Transaction Origin Domain Model & Safe Deletion Command Service
- Implement `PRESERVE_COUNTERPART` and `DELETE_RELATED` policies in `AccountCommandService`.
- Lock affected accounts in deterministic UUID order (`SELECT ... FOR UPDATE`).
- Purge soft-deleted records without balance reversal.
- Persist operation receipt in `account_deletion_operations`.

### Task 6: Reporting Integration & Asynchronous Monthly Snapshot Rebuild
- Exclude `origin_kind = 'account_deletion_transfer'` from monthly snapshots and cashflow queries.
- Rebuild affected historical months asynchronously.

### Task 7: Backup and Restore Portability Updates (Schema 2.0)
- Update `JsonBackupWriter`, `JsonBackupReader`, and `BackupRestoreExecutor` for Schema 2.0 with backward compatibility for 1.0.

### Task 8: Frontend Account Queries, Mutations, and Tab Filtering
- Add active / archived / all tab filter in `AccountsScreen`.
- Add badges and contextual action menus for archived accounts.

### Task 9: Frontend Safe Deletion Modal Wizard & Pre-deletion Backup
- Multi-step safe deletion modal: Archive recommendation, preview & policy selection, backup prompt, wallet name confirmation.

### Task 10: Converted Transfer Badge & Historical Transaction Display
- Render origin badge on converted transactions and prevent editing in MVP.

### Task 11: End-to-End Verification & Code Quality
- Run spotless, backend tests, frontend lint and vitest suite.
