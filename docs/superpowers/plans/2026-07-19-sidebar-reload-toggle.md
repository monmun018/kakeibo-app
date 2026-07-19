# Sidebar Reload and Toggle Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Restore the saved desktop sidebar state without an expanded-state paint and provide an in-bounds ChatGPT-style brand/toggle interaction.

**Architecture:** Keep sidebar ownership in `AppShell`. Persist `sidebar-collapsed` to both local storage and a non-sensitive preference cookie, read the cookie in the protected server layout, and pass the initial state into the first render. Gate only the desktop layout for one hydration when migrating a legacy local-storage-only preference, keep transitions disabled until two frames after reveal, keep persistence best-effort, then make `SidebarBrand` render an expanded brand row or a compact brand-as-button trigger with localized tooltips.

**Tech Stack:** Next.js App Router, React, TypeScript, Tailwind CSS, Lucide React, Vitest, Testing Library.

## Global Constraints

- Keep `sidebar-collapsed` as the local-storage and cookie preference key.
- Do not change mobile bottom navigation, backend contracts, dependencies, migrations, or configuration.
- Keep toggle controls inside the sidebar boundary and preserve accessible labels and expanded state.

---

### Task 1: Saved-state restoration regression

**Files:**
- Modify: `frontend/src/__tests__/protected-shell.test.tsx`
- Create: `frontend/src/lib/sidebar-preference.ts`
- Modify: `frontend/src/app/(protected)/layout.tsx`
- Modify: `frontend/src/components/app-shell.tsx`
- Modify: `frontend/src/__tests__/protected-layout.test.tsx`

**Interfaces:**
- Consumes: `sidebar-collapsed` cookie and local-storage values `"0"` or `"1"`.
- Produces: `ProtectedLayout` passes `initialSidebarCollapsed`, while `AppShell` writes both stores from `toggleSidebar`.

- [ ] **Step 1: Write the failing test**

Cover both paths: supply `sidebar-collapsed=1` through the mocked server cookie store and assert the initial shell is collapsed; then test a missing cookie with `localStorage=1`, asserting the server shell is gated and hydration reveals the collapsed shell while creating the cookie.

- [ ] **Step 2: Run the focused test and verify RED**

Run: `cd frontend && npm test -- protected-layout.test.tsx protected-shell.test.tsx`

Expected: FAIL because the protected layout does not pass a server-readable sidebar preference into `AppShell`.

- [ ] **Step 3: Implement the minimal restoration fix**

Read the preference cookie in `ProtectedLayout`, pass `initialSidebarCollapsed` to `AppShell`, and write both stores from the toggle handler:

```tsx
const toggleSidebar = () => {
  const next = !sidebarCollapsed;
  localStorage.setItem(SIDEBAR_PREFERENCE_KEY, next ? "1" : "0");
  document.cookie = sidebarPreferenceCookie(next, window.location.protocol === "https:");
  setSidebarCollapsed(next);
};
```

- [ ] **Step 4: Run the focused test and verify GREEN**

Run: `cd frontend && npm test -- protected-layout.test.tsx protected-shell.test.tsx`

Expected: all tests in the file PASS.

### Task 2: In-bounds brand toggle and tooltip

**Files:**
- Modify: `frontend/src/__tests__/protected-shell.test.tsx`
- Modify: `frontend/src/components/app-shell.tsx`

**Interfaces:**
- Consumes: `collapsed`, `onToggle`, `expandLabel`, and `collapseLabel` in `SidebarBrand`.
- Produces: one accessible toggle button, a localized `role="tooltip"`, and compact brand/expand visuals controlled by hover and focus classes.

- [ ] **Step 1: Write the failing interaction test**

Assert the expanded toggle has a collapse tooltip. Click it, then assert the compact toggle contains both `sidebar-brand-mark` and `sidebar-expand-icon`, exposes an expand tooltip, and has no negative-right positioning class.

- [ ] **Step 2: Run the focused test and verify RED**

Run: `cd frontend && npm test -- protected-shell.test.tsx`

Expected: FAIL because the current toggle has only a native `title`, places the compact button at `-right-4`, and does not swap the brand visual.

- [ ] **Step 3: Implement the minimal brand/toggle UI**

Use `PanelLeftClose` and `PanelLeftOpen`. In compact mode, wrap `BrandMark` and the expand icon in one `group` button; fade the mark out and icon in using `group-hover` and `group-focus-visible`. Add a pointer-events-none tooltip beside the button. In expanded mode, keep the button in the brand row and place its tooltip below it.

- [ ] **Step 4: Run focused and full frontend verification**

Run:

```bash
cd frontend
npm test -- protected-shell.test.tsx
npm test
npm run lint
npm run build
```

Expected: all tests PASS, lint/type-check exits 0, and the production build exits 0.

- [ ] **Step 5: Inspect the desktop UI**

Run the local frontend, reload once with the sidebar collapsed, and verify no expanded-state flash, no toggle overflow, hover/focus icon swap, localized tooltip, and unchanged mobile bottom navigation.

- [ ] **Step 6: Commit and open a draft PR**

Commit with `fix(frontend): stabilize sidebar reload toggle`, push `fix/frontend-sidebar-reload-toggle`, and open a draft PR including summary, tests, and screenshots or manual UI verification notes.
