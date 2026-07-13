# Dashboard Chart Sizing Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Prevent the Dashboard Recharts size warning without changing chart layout or responsiveness.

**Architecture:** Keep the two Dashboard charts responsive in width and give each `ResponsiveContainer` the numeric height already defined by its wrapper. Verify the component contract through the existing Dashboard integration test and its Recharts mock.

**Tech Stack:** Next.js, React, TypeScript, Recharts 3.7, Vitest, Testing Library.

## Global Constraints

- Keep cashflow height at `320` pixels and category height at `180` pixels.
- Keep chart width responsive at `100%`.
- Do not change data loading, chart data, labels, or styling.
- Implement through a failing regression test first.

---

### Task 1: Make Dashboard chart dimensions valid on the initial render

**Files:**
- Modify: `frontend/src/__tests__/protected-shell.test.tsx`
- Modify: `frontend/src/features/analytics/components/DashboardClient.tsx`

**Interfaces:**
- Consumes: `ResponsiveContainer` props from Recharts and existing Dashboard BFF fixtures.
- Produces: cashflow sizing `{ width: "100%", height: 320, minWidth: 0 }` and category sizing `{ width: "100%", height: 180, minWidth: 0 }`.

- [ ] **Step 1: Expose chart sizing in the Recharts test mock**

Render each mocked responsive container with `data-chart-width`, `data-chart-height`, and `data-chart-min-width` attributes derived from its props.

- [ ] **Step 2: Add the failing regression assertion**

Load the Dashboard BFF fixtures, wait for the Dashboard to render, and assert the two mocked responsive containers have numeric heights `320` and `180`, width `100%`, and minimum width `0`.

- [ ] **Step 3: Run the targeted test and confirm RED**

Run `npm test -- src/__tests__/protected-shell.test.tsx`. Expect the new sizing assertion to fail because the current containers pass `height="100%"` and omit `minWidth`.

- [ ] **Step 4: Implement the minimal chart fix**

Set cashflow to `<ResponsiveContainer width="100%" height={320} minWidth={0}>`. Add `min-w-0` to the category chart wrapper and set category sizing to `<ResponsiveContainer width="100%" height={180} minWidth={0}>`.

- [ ] **Step 5: Run verification and confirm GREEN**

Run the targeted test, full `npm test`, `npm run lint`, and `npm run build`. All commands must exit successfully with no Dashboard chart sizing warning.

- [ ] **Step 6: Commit and publish**

Commit as `fix(frontend): stabilize dashboard chart sizing`, push `fix/frontend-dashboard-chart-size`, and open a draft PR targeting `master` with root cause and verification details.
