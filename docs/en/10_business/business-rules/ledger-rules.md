# Ledger Rules

## Purpose
- Capture the important business semantics of money movement.
- Keep business invariants separate from implementation detail.

## Scope
- Applies to accounts, transactions, balances, reporting, and import/OCR confirmation behavior.

## Core Rules

### Transactions are the source of truth
- Money movement is represented by ledger transactions.
- Read-friendly balance snapshots are derived views, not the primary business record.

### Opening balance
- A new account may be initialized with an opening balance.
- This is treated as a ledger event, not a manual mutation of a balance field.

### Manual balance change
- Manual correction should be represented as an adjustment transaction.
- The system should avoid silent direct balance edits without audit trail.

### Transfer semantics
- A transfer is a paired movement between two accounts owned by the same user.
- It must not be treated as income or expense.

### Account ownership and currency
- Accounts are user-scoped.
- Transactions and imports must respect account currency compatibility.

### Category direction
- Income categories should not be used for expense entries.
- Expense categories should not be used for income entries.

### Exactly-once sensitive flows
- Confirm-like operations such as receipt draft confirmation or command submission should avoid duplicate financial creation.
- Idempotency and transaction safety are required where user retries are likely.

### Deletion constraints
- Accounts and categories with existing ledger usage should not be removed casually.
- The product favors data integrity and auditability over destructive convenience.

## Known Caveats
- Some legacy or transitional flows still rely on projections and operational checks rather than a fully closed invariant loop.
- Receipt OCR and import flows do not yet meet the same architectural quality bar as the main ledger contexts.

## Related Documents
- [domain-overview.md](../domain-overview.md)
- [product-gaps-and-known-limitations.md](product-gaps-and-known-limitations.md)
- [ledger-and-transactions-design.md](../../20_technical/backend/ledger-and-transactions-design.md)
