# Phase 5 Import Workflow and Settings Cleanup Design

## Goal

Make statement import usable on mobile, present Import and OCR as coherent data-entry tools, and remove misleading Settings interactions while preserving every existing backend contract.

## Scope

- Move the active PDF import experience from the Transactions modal to `/tools/import-pdf/start`.
- Preserve `/transactions?import=1` as a compatibility entry point that forwards to the dedicated flow.
- Present preview rows as cards below `md` and as an operational table at `md` and above.
- Keep the existing preview and commit request bodies unchanged.
- Restyle the Tools landing, PDF overview/start, and Receipt OCR inbox with existing UI primitives and semantic tokens. Receipt OCR domain behavior and backend stay unchanged.
- Keep base currency, language, theme, and profile/password navigation active in Settings.
- Keep unfinished Settings capabilities visible but disabled with a `Coming soon` badge.
- Remove fake save/export/delete/premium/2FA/app-lock/notification behavior and stale local state supporting it.

## Import flow

`PdfImportFlow` owns the four presentation steps: Upload, Review, Resolve issues, and Confirm.

1. Upload loads accounts and categories, accepts a PDF, and sends the existing multipart preview request.
2. Review renders selectable preview items. The desktop table remains useful for comparison; the mobile card layout contains the same fields without horizontal scrolling.
3. Resolve issues renders parser warnings. A warning associated with a row can exclude that row from the selection. The UI does not claim to edit or repair parsed data because no such backend contract exists.
4. Confirm summarizes the import configuration and selected count before sending the existing commit JSON body.

Changing the file or preview configuration invalidates the previous preview. Back navigation retains current client state. A successful commit replaces the wizard with the real created/skipped/warning counts and links to Transactions and import history.

## Settings truthfulness

Settings is organized as Preferences, Notifications, Security, Data and account, and Information. Currency persists through `/api/bff/users/me`; theme and language intentionally persist locally. Change password and profile management link to the real Profile screen.

Notifications, 2FA, app lock, Premium, export, delete account, terms, and privacy remain discoverable but render as disabled rows with a `Coming soon` badge. They have no click handler, toggle, dialog, local state mutation, download, destructive storage call, or success notification. The global Save button is removed because supported settings save at the point of interaction.

`AppSettings` retains only `preferredCurrency` and `theme`. Loading a legacy payload reads these supported keys and ignores the obsolete nested fake-capability state.

## Error and loading behavior

- Import and OCR use shared `LoadingState`, `EmptyState`, and `ErrorState` where their presentation shapes match.
- Preview/commit errors stay attached to the import flow.
- Successful import and currency changes use notifications only after a real backend response.
- Disabled Settings rows expose `aria-disabled="true"` and are not keyboard or pointer actions.

## Testing

- A new import-flow test proves the preview and commit contracts, four-step navigation, warning-based exclusion, and mobile/desktop presentation hooks.
- Transactions tests prove the compatibility redirect and no longer exercise import state inside the ledger screen.
- Settings tests prove active currency behavior, local preference behavior, disabled Coming soon capabilities, and absence of fake operations.
- Source audits retain legacy route redirects and prevent direct non-BFF transport.
- Final verification runs frontend lint/typecheck, the full Vitest suite, and production build.

## Out of scope

- Backend or database changes.
- Editing parsed statement rows.
- Rebuilding Receipt OCR domain forms or polling logic.
- Implementing notification preferences, 2FA, app lock, Premium, export, deletion, terms, or privacy content.
