# Shell and Navigation Redesign

## Goal

Implement Phase 1 of the Kakeibo UI/UX redesign brief. The phase removes the redundant global top header, reorganizes desktop navigation around user tasks, and gives mobile users persistent bottom navigation with direct data-entry actions.

The phase must preserve every existing route, API contract, protected-route behavior, CRUD flow, and legacy import redirect.

## Scope

### Desktop shell

- Keep the fixed collapsible sidebar.
- Remove the global top header, including the duplicated workspace and page labels.
- Let protected page content begin at the top of the viewport while retaining current horizontal sidebar offsets and readable content padding.
- Group sidebar destinations as follows:
  - Primary: Overview, Transactions, Calendar, Budgets, Accounts.
  - Secondary: Categories, Import & OCR.
  - Bottom utilities: Settings and Profile.
- Replace the user-facing `Tools` label with `Import & OCR`; keep the `/tools` route.
- Preserve the collapsed sidebar, active-route state, remembered nested tool routes, profile access, and logout behavior.

### Mobile shell

- Replace the top header and hamburger drawer as primary navigation with a fixed bottom navigation below the `lg` breakpoint.
- Render five actions: Home, Transactions, Add, Calendar, and More.
- Treat Add as a central action rather than a route tab.
- Add opens an accessible sheet with:
  - Add transaction -> `/transactions/new`.
  - Scan receipt -> `/tools/receipt-ocr`.
  - Import statement -> `/transactions?import=1`.
- More opens an accessible sheet with Accounts, Budgets, Categories, Import & OCR, Settings, and Profile.
- Remove the mobile drawer trigger and drawer from the rendered shell; every protected route remains reachable through the bottom navigation and More sheet.
- Add bottom padding based on the navigation height and safe-area inset so content and interactive controls are not obscured.

## Architecture

`frontend/src/lib/navigation.ts` remains the canonical source for route labels, active matching, desktop groups, and mobile slots. Phase 1 will align its model with the new information architecture instead of duplicating route lists in JSX.

`frontend/src/components/app-shell.tsx` continues to own the protected shell, desktop sidebar, persisted collapse state, route metadata, and logout. The obsolete top-header responsibility is removed.

Mobile navigation and its two sheets are implemented in a focused `MobileBottomNavigation` component so `app-shell.tsx` does not accumulate their interaction state and markup. Sheet behavior uses the existing Headless UI dependency so focus management, Escape handling, accessible titles, and overlays do not require a custom dialog framework.

No new state-management or UI library is introduced.

## Interaction and responsive behavior

- Desktop sidebar is visible at `lg` and above; mobile bottom navigation is visible below `lg`.
- Active state follows nested routes. A nested Add route may highlight Transactions while the Add button remains an action.
- Selecting a sheet destination closes the sheet through normal dialog dismissal/navigation behavior.
- Only one mobile sheet may be open at a time.
- The bottom navigation remains usable with long translated labels and device safe areas.
- Pages retain their own content-level headings and actions. Removing the shell header does not remove page-specific headers.
- Dark and light themes use existing semantic tokens.

## Accessibility

- Bottom navigation has an accessible navigation label and current-page state.
- Icon-only or visually compact controls have accessible names.
- Add and More sheets have accessible titles, focus management, overlay dismissal, and Escape dismissal.
- Active state is not conveyed by color alone.
- Tap targets remain suitable for routine mobile use.

## Testing

Follow test-driven development for behavior changes.

Regression coverage must prove:

- Navigation model exposes the required desktop and mobile destinations in the correct groups.
- The global workspace/page top header is not rendered.
- Desktop sidebar still collapses and preserves active state.
- Mobile bottom navigation renders the five required actions.
- Add sheet exposes all three correct destinations.
- More sheet exposes all required secondary destinations.
- Sheet keyboard/dismiss behavior remains accessible.
- Protected content retains a stable shell slot and is not hidden behind the bottom navigation.
- Logout and protected-session behavior remain unchanged.

Verification includes the actual frontend scripts: `npm run lint`, `npm test`, and `npm run build` when the environment supports the production build. Manual responsive checks target 390 x 844, 768 x 1024, and 1440 x 1000 when protected runtime access is available.

## Out of scope

- Dashboard hierarchy and analytics changes (Phase 2).
- Shared transaction, budget, and state-component consolidation (Phase 3).
- Calendar mobile-density changes (Phase 4).
- Import workflow restructuring and Settings cleanup (Phase 5).
- Backend, domain-model, database, API-contract, or route changes.
- Full visual-system or branding replacement.

## Completion criteria

Phase 1 is complete when desktop navigation matches the new hierarchy, mobile bottom navigation and both action sheets are functional and accessible, the redundant top header is gone globally, no route is lost, content is not obscured, and the frontend verification suite passes.
