# Capability Map

## Purpose
- Provide a concise list of current product capabilities.
- Separate delivered capabilities from partially delivered or provisional ones.

## Scope
- Focuses on user-visible features and product behavior.
- Does not document technical implementation detail.

## Delivered Core Capabilities

### Identity and User
- Register, log in, refresh token.
- Forgot password and reset password.
- Read and update current profile.

### Accounts
- Create, update, and delete accounts.
- Display current balance snapshot.
- Configure icon and color.

### Categories
- Create, update, list, and delete income/expense categories.
- Style categories with icon and color.

### Transactions
- Create income and expense entries.
- Create transfers between accounts.
- Update and delete entries.
- List transactions with filtering.
- Review transactions in calendar-oriented views.

### Budgets
- Set monthly budgets by category.
- View spent, remaining, and utilization percentage.

### Reporting
- Monthly summary by currency and category.
- Calendar month and calendar day reporting.

### Import
- Preview supported PDF rows before commit.
- Commit selected imported rows into the ledger.
- View import history and details.

## Partially Delivered or Limited Capabilities

### Dashboard
- Analytics dashboard exists but still uses mock/beta behavior in the current codebase.

### Receipt OCR
- End-to-end flow exists conceptually and partially in code.
- Production readiness is not complete yet.

### PDF Import Profiles
- Suica support is the clearest implemented parser profile.
- Pasmo and Icoca remain incomplete.

### Navigation Enhancements
- Scalable IA and grouped navigation are designed.
- Some planned tools and navigation persistence behavior are still partial.

## Future Scope
- Household sharing and richer roles.
- Recurring transactions.
- Savings goals.
- Mobile app integration.
- Advanced analytics.
- Advanced OCR quality improvements.
- Automation under Tools.

## Related Documents
- [domain-overview.md](../domain-overview.md)
- [roadmap-and-future-scope.md](roadmap-and-future-scope.md)
- [product-gaps-and-known-limitations.md](../business-rules/product-gaps-and-known-limitations.md)
