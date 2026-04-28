# Rule Index

## Purpose
- Provide a small, stable index for repository-wide rule documents.
- Help engineers and AI coding agents find the right source of truth quickly.

## Frontend Rules

### Visual Language
- [frontend-ui-ux-language-policy.md](./frontend-ui-ux-language-policy.md)
  - Source of truth for screen-level UI language, hierarchy, component fit, and anti-patterns.
  - Read this first before changing user-facing layout or visual structure.

### Notifications
- [frontend-notification-policy.md](./frontend-notification-policy.md)
  - Source of truth for toast vs inline feedback.
  - Use together with the UI/UX policy when changing save, delete, import, or validation flows.

### Data Tables
- [frontend-data-table-policy.md](./frontend-data-table-policy.md)
  - Source of truth for when to use tables, table controls, sorting/filtering, bulk actions, inline edits, export, and responsive table behavior.
  - Use together with the UI/UX policy before changing transaction review, import/OCR review, budgets, reports, or other table-like screens.

## Git Rules

### Commit Messages
- [commit-message-policy.md](./commit-message-policy.md)
  - Source of truth for commit format and wording.

### Branch Names
- [branch-naming-policy.md](./branch-naming-policy.md)
  - Source of truth for branch naming.

## Related Technical Docs
- Color system:
  - [docs/vi/20_technical/frontend/color-system.md](../vi/20_technical/frontend/color-system.md)
  - [docs/en/20_technical/frontend/color-system.md](../en/20_technical/frontend/color-system.md)
- Frontend/navigation implementation notes:
  - [docs/vi/20_technical/frontend/frontend-and-navigation.md](../vi/20_technical/frontend/frontend-and-navigation.md)
  - [docs/en/20_technical/frontend/frontend-and-navigation.md](../en/20_technical/frontend/frontend-and-navigation.md)

## Suggested Reading Order For AI Agents
1. Read this index.
2. Read the most relevant rule document.
3. Read the related technical doc only if implementation details are needed.
4. Prefer policy documents over old notes when they conflict.
