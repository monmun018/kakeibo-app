# Domain Terms

## Purpose
- Provide a shared vocabulary for product and engineering discussions.

## Scope
- Terms are defined at product/domain level, not code level.

## Terms

### Account
- A wallet-like container representing where money is stored or moved from/to.

### Category
- A user-managed label describing the business meaning of income or expense.

### Transaction
- A single money movement recorded in the ledger.

### Transfer
- A movement between two accounts that is not income or expense.

### Opening Balance
- The initial balance represented as a ledger event for a newly created account.

### Adjustment
- A corrective ledger transaction used to align an account with the intended real-world balance.

### Balance Snapshot
- A read-friendly current balance view derived from ledger data.

### Budget
- A target amount for a category over a period, currently focused on monthly use.

### Import Preview
- A parsed but uncommitted view of rows extracted from an uploaded PDF.

### Receipt Draft
- A parsed but editable draft produced from receipt OCR before final confirmation.

### Idempotency
- Protection against creating duplicate financial records when the same confirm-like action is retried.

## Related Documents
- [domain-overview.md](../domain-overview.md)
- [ledger-rules.md](../business-rules/ledger-rules.md)
