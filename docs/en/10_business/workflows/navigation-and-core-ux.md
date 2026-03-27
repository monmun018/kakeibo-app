# Navigation And Core UX

## Purpose
- Describe the main information architecture and user-facing navigation behavior.

## Scope
- Covers navigation hierarchy, deep navigation expectations, and rapid transaction entry intent.
- Does not prescribe implementation details beyond what users should experience.

## Information Architecture

```text
Overview
  Dashboard

Ledger
  Transactions
  Accounts
  Categories
  Budgets
  Calendar

Tools
  Import PDF
  Receipt OCR
  Automation (future)

System
  Settings
  Profile
```

## UX Rules
- `Ledger` is the primary working area.
- Deep paths should remain understandable via breadcrumbs.
- Returning to a prior page should preserve useful context where possible.
- `New Transaction` should be visible near the active transaction workspace.

## Rapid Transaction Capture Intent
- Entry flow should prioritize speed and certainty.
- The user mental sequence is:
  1. amount
  2. category or transfer target
  3. account
  4. save and continue

## Current State
- Navigation structure and rapid-entry direction are designed.
- Some persistence and automation-related UX remains future or partial scope.

## Related Documents
- [calendar.md](calendar.md)
- [frontend-and-navigation.md](../../20_technical/frontend/frontend-and-navigation.md)
