# Domain Overview

## Purpose
- Summarize the product domain in business language.
- Define the main bounded business areas without going into code-level design.

## Scope
- Covers current product areas in the repository.
- Excludes low-level API, package, persistence, and deployment details.

## Core Product Goal
Kakeibo is a household budget application focused on recording money movement clearly, reviewing spending patterns, and helping users maintain confidence in their ledger.

## Main Business Areas

### Identity and User Access
- Register, log in, refresh tokens, reset password.
- Manage the current user profile.
- Provide the ownership boundary for all user-scoped data.

### Accounts
- Represent cash, bank accounts, e-wallets, cards, and similar wallets.
- Hold presentation attributes such as icon and color.
- Surface a read-friendly balance snapshot to users.

### Categories
- Organize income and expense entries.
- Support user-defined labels and optional parent-child structure.

### Transactions
- Record income, expense, transfer, opening balance, and adjustment flows.
- Act as the business source of truth for money movement.
- Support history, filtering, and calendar-based review.

### Budgets
- Define monthly budget targets by category.
- Compare target vs actual spending.

### Reporting
- Show monthly summary, category totals, and calendar views.
- Present read-optimized summaries derived from ledger data.

### Import
- Let users preview and confirm transactions extracted from supported PDFs.
- Current parser support is partial and still evolving.

### Receipt OCR
- Let users upload receipt images, review parsed draft data, and confirm final ledger entries.
- Current implementation exists but is not yet production-ready.

## Domain Relationships
- A user owns accounts, categories, budgets, transactions, imports, and receipts.
- Transactions reference one account and optionally one category.
- Transfers create a paired outflow/inflow between two accounts.
- Budgets compare category spending against a monthly target.
- Reporting reads from ledger-oriented transaction data and snapshots.

## Current Product Boundaries
- Household sharing and advanced roles are future scope.
- Savings goals and richer analytics are future scope.
- Notifications exist as roadmap scope, not as a delivered product capability today.

## Related Documents
- [capability-map.md](use-cases/capability-map.md)
- [ledger-rules.md](business-rules/ledger-rules.md)
- [domain-terms.md](glossary/domain-terms.md)
