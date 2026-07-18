# Shell and Navigation Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deliver Phase 1 of the Kakeibo redesign with task-oriented desktop navigation, a header-free shell, and persistent accessible mobile navigation.

**Architecture:** Keep `navigation.ts` as the route and grouping source of truth. Keep desktop shell ownership in `app-shell.tsx`, but move mobile bottom navigation and its Headless UI sheets into a focused component. Preserve all existing routes and business behavior.

**Tech Stack:** Next.js 16 App Router, React 19, TypeScript, Tailwind CSS, Headless UI, Lucide React, Vitest, Testing Library.

## Global Constraints

- Work only on Phase 1; Dashboard, shared-row, Calendar, import-workflow, and Settings cleanup remain out of scope.
- Do not change backend code, API contracts, domain models, route paths, or legacy redirects.
- Keep desktop sidebar labels at 14px and use existing semantic CSS tokens.
- Mobile navigation is visible below `lg`; desktop sidebar is visible at `lg` and above.
- Add routes are `/transactions/new`, `/tools/receipt-ocr`, and `/transactions?import=1`.
- More routes are `/accounts`, `/budgets`, `/categories`, `/tools`, `/settings`, and `/profile`.
- Follow red-green-refactor: production changes follow a test that failed for the intended reason.

---

### Task 1: Canonical navigation information architecture

**Files:**
- Create: `frontend/src/__tests__/navigation.test.ts`
- Modify: `frontend/src/lib/navigation.ts`
- Modify: `frontend/src/i18n/translations.ts`

**Interfaces:**
- Produces: `primaryDesktopNavItems: NavItem[]`, `secondaryDesktopNavItems: NavItem[]`, `utilityDesktopNavItems: NavItem[]`, `primaryMobileNavItems: NavItem[]`, `moreMobileNavItems: NavItem[]`, and `mobileAddItems: ActionNavItem[]`.
- Produces: translation keys for Home, Add, More, Import & OCR, Import statement, Scan receipt, and sheet titles in English, Japanese, and Vietnamese.

- [ ] **Step 1: Write the failing navigation-model tests**

```ts
import { describe, expect, it } from "vitest";
import {
  mobileAddItems,
  moreMobileNavItems,
  primaryDesktopNavItems,
  primaryMobileNavItems,
  secondaryDesktopNavItems,
  utilityDesktopNavItems,
} from "../lib/navigation";

describe("navigation information architecture", () => {
  it("groups desktop routes by user task", () => {
    expect(primaryDesktopNavItems.map(({ id }) => id)).toEqual([
      "dashboard", "transactions", "calendar", "budgets", "accounts",
    ]);
    expect(secondaryDesktopNavItems.map(({ id }) => id)).toEqual(["categories", "tools"]);
    expect(utilityDesktopNavItems.map(({ id }) => id)).toEqual(["settings", "profile"]);
  });

  it("exposes the mobile tabs, add actions, and more destinations", () => {
    expect(primaryMobileNavItems.map(({ id }) => id)).toEqual(["dashboard", "transactions", "calendar"]);
    expect(mobileAddItems.map(({ href }) => href)).toEqual([
      "/transactions/new", "/tools/receipt-ocr", "/transactions?import=1",
    ]);
    expect(moreMobileNavItems.map(({ id }) => id)).toEqual([
      "accounts", "budgets", "categories", "tools", "settings", "profile",
    ]);
  });
});
```

- [ ] **Step 2: Run the test and verify RED**

Run: `cd frontend && npm test -- src/__tests__/navigation.test.ts`

Expected: FAIL because the new exports and group ordering do not exist.

- [ ] **Step 3: Implement the canonical model and translations**

Define action items separately from route-matching nav items:

```ts
export type ActionNavItem = Pick<NavItem, "id" | "href" | "labelKey" | "icon">;

export const mobileAddItems: ActionNavItem[] = [
  { id: "add-transaction", href: "/transactions/new", labelKey: "nav.newTransaction", icon: "newTransaction" },
  { id: "scan-receipt", href: "/tools/receipt-ocr", labelKey: "nav.scanReceipt", icon: "receiptOcr" },
  { id: "import-statement", href: "/transactions?import=1", labelKey: "nav.importStatement", icon: "importPdf" },
];
```

Represent `tools` as the single desktop/mobile `Import & OCR` landing destination, keep its child routes in the model for route resolution, and export the arrays in the exact tested order. Add `profile` to the canonical model rather than maintaining a separate shell-only link constant.

- [ ] **Step 4: Run the focused test and verify GREEN**

Run: `cd frontend && npm test -- src/__tests__/navigation.test.ts`

Expected: 2 tests pass.

- [ ] **Step 5: Commit the navigation slice**

```bash
git add frontend/src/__tests__/navigation.test.ts frontend/src/lib/navigation.ts frontend/src/i18n/translations.ts
git commit -m "feat(frontend): align navigation information architecture"
```

### Task 2: Accessible mobile bottom navigation

**Files:**
- Create: `frontend/src/components/mobile-bottom-navigation.tsx`
- Create: `frontend/src/__tests__/mobile-bottom-navigation.test.tsx`

**Interfaces:**
- Consumes: navigation arrays and `isNavItemActive` from Task 1 plus `useI18n()`.
- Produces: `MobileBottomNavigation({ pathname }: { pathname: string }): JSX.Element`.

- [ ] **Step 1: Write failing component behavior tests**

```tsx
render(<I18nProvider><MobileBottomNavigation pathname="/transactions" /></I18nProvider>);
expect(screen.getByRole("navigation", { name: /mobile navigation/i })).toBeInTheDocument();
expect(screen.getByRole("link", { name: /transactions/i })).toHaveAttribute("aria-current", "page");
await user.click(screen.getByRole("button", { name: /^add$/i }));
expect(screen.getByRole("dialog", { name: /add data/i })).toBeInTheDocument();
expect(screen.getByRole("link", { name: /add transaction/i })).toHaveAttribute("href", "/transactions/new");
expect(screen.getByRole("link", { name: /scan receipt/i })).toHaveAttribute("href", "/tools/receipt-ocr");
expect(screen.getByRole("link", { name: /import statement/i })).toHaveAttribute("href", "/transactions?import=1");
```

Add a second test that opens More, asserts all six links, presses Escape, and confirms the dialog closes.

- [ ] **Step 2: Run the test and verify RED**

Run: `cd frontend && npm test -- src/__tests__/mobile-bottom-navigation.test.tsx`

Expected: FAIL because `MobileBottomNavigation` does not exist.

- [ ] **Step 3: Implement the navigation and sheets**

Use one state value so the sheets are mutually exclusive:

```ts
const [openSheet, setOpenSheet] = useState<"add" | "more" | null>(null);
```

Render a fixed `lg:hidden` navigation with Home, Transactions, Add, Calendar, and More. Use Headless UI `Dialog` and `Transition` for a bottom sheet with an overlay, `Dialog.Title`, safe-area padding, focus handling, Escape dismissal, and semantic-token styling. Link clicks call `setOpenSheet(null)`.

- [ ] **Step 4: Run focused tests and verify GREEN**

Run: `cd frontend && npm test -- src/__tests__/mobile-bottom-navigation.test.tsx`

Expected: all component tests pass without accessibility warnings.

- [ ] **Step 5: Commit the mobile navigation slice**

```bash
git add frontend/src/components/mobile-bottom-navigation.tsx frontend/src/__tests__/mobile-bottom-navigation.test.tsx
git commit -m "feat(frontend): add mobile bottom navigation"
```

### Task 3: Integrate the header-free responsive shell

**Files:**
- Modify: `frontend/src/components/app-shell.tsx`
- Modify: `frontend/src/__tests__/protected-shell.test.tsx`
- Modify: `frontend/src/__tests__/protected-layout.test.tsx` only if its stable-shell assertion needs an accessible query update.

**Interfaces:**
- Consumes: grouped desktop navigation arrays from Task 1 and `MobileBottomNavigation` from Task 2.
- Preserves: `AppShell`, `AppShellContent`, `useAppShellPage`, collapse persistence, logout, route scroll reset, and the `app-shell` test slot.

- [ ] **Step 1: Replace obsolete header/drawer expectations with failing shell tests**

Add assertions equivalent to:

```tsx
expect(screen.queryByText("Workspace")).not.toBeInTheDocument();
expect(screen.queryByRole("button", { name: /toggle navigation/i })).not.toBeInTheDocument();
expect(screen.getByRole("navigation", { name: /mobile navigation/i })).toBeInTheDocument();
expect(screen.getByRole("navigation", { name: /primary/i })).toBeInTheDocument();
expect(screen.getByRole("navigation", { name: /secondary/i })).toBeInTheDocument();
```

Replace the drawer test with an integration test that opens Add and More from the rendered `AppShell`. Add a source/class assertion proving the main content uses `top-0` and reserves mobile bottom-navigation space.

- [ ] **Step 2: Run the focused shell test and verify RED**

Run: `cd frontend && npm test -- src/__tests__/protected-shell.test.tsx`

Expected: FAIL because the old top header and drawer still render and the mobile navigation is not integrated.

- [ ] **Step 3: Implement the minimal shell integration**

- Delete `TopHeader`, mobile drawer state, drawer markup, and unused page-title/breadcrumb wiring.
- Make `Sidebar` desktop-only and render separate primary and secondary `nav` groups with translated accessible labels/headings.
- Render Settings and Profile at the sidebar bottom using the canonical utility items.
- Render `MobileBottomNavigation pathname={pathname}` beside the desktop sidebar.
- Change `AppShellContent` from `top-[72px]` to `top-0`, keep `lg:left-[var(--sidebar-width)]`, and reserve `4.5rem + env(safe-area-inset-bottom)` at the bottom below `lg`.
- Keep logout, collapse state, active matching, page metadata publishing, and route scroll reset intact.

- [ ] **Step 4: Run focused shell and navigation tests and verify GREEN**

Run: `cd frontend && npm test -- src/__tests__/navigation.test.ts src/__tests__/mobile-bottom-navigation.test.tsx src/__tests__/protected-shell.test.tsx src/__tests__/protected-layout.test.tsx`

Expected: all focused tests pass.

- [ ] **Step 5: Commit the shell integration**

```bash
git add frontend/src/components/app-shell.tsx frontend/src/__tests__/protected-shell.test.tsx frontend/src/__tests__/protected-layout.test.tsx
git commit -m "feat(frontend): redesign responsive app shell"
```

### Task 4: Phase 1 regression verification

**Files:**
- Modify only files required to fix regressions introduced by Tasks 1-3.

**Interfaces:**
- Validates the completed Phase 1 deliverable; produces no new feature API.

- [ ] **Step 1: Run TypeScript validation**

Run: `cd frontend && npm run lint`

Expected: exit 0 with no TypeScript errors.

- [ ] **Step 2: Run the full frontend test suite**

Run: `cd frontend && npm test`

Expected: all previously passing tests and the new Phase 1 tests pass.

- [ ] **Step 3: Run the production build**

Run: `cd frontend && npm run build`

Expected: exit 0. If the configured Node engine or restricted runtime prevents the build, record the exact environmental blocker without changing application behavior to bypass it.

- [ ] **Step 4: Review the final diff and scope**

Run: `git diff master...HEAD --check` and `git status --short`.

Expected: no whitespace errors; only Phase 1 code/tests/docs are tracked; existing untracked user files remain untouched.

- [ ] **Step 5: Commit any verification-only repairs**

```bash
git add frontend/src/lib/navigation.ts frontend/src/i18n/translations.ts frontend/src/components/mobile-bottom-navigation.tsx frontend/src/components/app-shell.tsx frontend/src/__tests__/navigation.test.ts frontend/src/__tests__/mobile-bottom-navigation.test.tsx frontend/src/__tests__/protected-shell.test.tsx frontend/src/__tests__/protected-layout.test.tsx
git commit -m "fix(frontend): resolve shell navigation regressions"
```

Skip this commit when verification required no repair.
