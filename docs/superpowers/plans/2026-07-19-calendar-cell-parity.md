# Calendar Cell Desktop and Mobile Parity Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Render the established compact mobile finance summary in Calendar Month cells at every breakpoint.

**Architecture:** Keep `CalendarDayCell` as the only interactive cell boundary and replace its duplicated breakpoint-specific markup with one responsive tree. Extract `CalendarCellActivitySummary` to own the shared expense, income, and transfer display rules while leaving the desktop-only add button in the parent cell.

**Tech Stack:** Next.js App Router, React, TypeScript, Tailwind CSS, Vitest, Testing Library.

## Global Constraints

- Change only the Calendar Month day-cell presentation.
- Keep selection, today styling, current-month opacity, keyboard, double-click add, drag/drop, and day-detail behavior unchanged.
- Keep the per-cell add button desktop-only.
- Do not change Calendar APIs, persistence, translations, filters, Week view, Day view, or transaction mutations.
- Responsive differences are limited to size, spacing, and the desktop-only add button.

---

### Task 1: Establish the shared calendar-cell contract

**Files:**
- Modify: `frontend/src/__tests__/calendar-day-cell.test.tsx`
- Create: `frontend/src/components/calendar/CalendarCellActivitySummary.tsx`
- Modify: `frontend/src/components/calendar/CalendarDayCell.tsx`

**Interfaces:**
- Consumes: `CalendarDayCellAggregate`, `locale: string`, and `currency?: string`.
- Produces: `CalendarCellActivitySummary({ aggregate, locale, currency })` and a single `data-ui="calendar-day-content"` presentation tree.

- [ ] **Step 1: Write the failing shared-presentation test**

Replace the mixed-day responsive assertions with a shared-tree contract:

```tsx
const content = container.querySelector('[data-ui="calendar-day-content"]') as HTMLElement;

expect(content).toHaveTextContent("↓3 ¥4.8k");
expect(content).toHaveTextContent("↑2 ¥1.5k");
expect(container.querySelector('[data-ui="calendar-day-mobile"]')).not.toBeInTheDocument();
expect(container.querySelector('[data-ui="calendar-day-desktop"]')).not.toBeInTheDocument();
expect(content).not.toHaveTextContent("-3,300");
expect(content).not.toHaveTextContent("5 transactions");
expect(within(content).queryByLabelText("Food")).not.toBeInTheDocument();
expect(within(content).getByRole("button", { name: "Add transaction" })).toHaveClass("hidden", "md:inline-flex");
```

Keep the existing empty, expense-only, income-only, transfer, and interaction tests, but query `calendar-day-content` instead of the mobile wrapper.

- [ ] **Step 2: Run the focused test and verify RED**

Run:

```bash
cd frontend && npm test -- src/__tests__/calendar-day-cell.test.tsx
```

Expected: FAIL because `calendar-day-content` does not exist and the legacy desktop wrapper still renders net, transaction text, and category dots.

- [ ] **Step 3: Create the activity-summary primitive**

Create `CalendarCellActivitySummary.tsx` with this public contract:

```tsx
type CalendarCellActivitySummaryProps = {
  aggregate?: CalendarDayCellAggregate;
  locale: string;
  currency?: string;
};

export function CalendarCellActivitySummary({
  aggregate,
  locale,
  currency,
}: CalendarCellActivitySummaryProps) {
  // Render the existing expense, income, mixed-day, and transfer rules.
}
```

Use shared responsive classes: mobile `text-[9px]` and `space-y-px`; desktop `md:text-[12px]` and `md:space-y-1`. Keep every row non-wrapping, truncatable, bold, and tabular.

- [ ] **Step 4: Replace split day-cell markup with one responsive tree**

In `CalendarDayCell.tsx`, remove the legacy amount formatter and desktop-only net/category calculations. Render:

```tsx
<div data-ui="calendar-day-content" className="min-w-0 overflow-hidden px-1 py-1.5 md:px-2 md:py-2">
  <div className="flex items-start justify-between">
    <span className={`${dayNumberClass} h-6 min-w-6 px-1 text-[11px] md:h-7 md:min-w-7 md:px-1.5 md:text-[13px]`}>
      {date.getDate()}
    </span>
    {/* existing desktop-only add button */}
  </div>
  <CalendarCellActivitySummary aggregate={aggregate} locale={locale} currency={currency} />
</div>
```

Remove `txnsLabel` from `CalendarDayCellProps` and its Calendar page call because the shared presentation no longer renders it. Keep `topCategories`, `net`, and `transactionCount` in `CalendarDayCellAggregate` because they remain part of the API aggregate.

- [ ] **Step 5: Run focused tests and verify GREEN**

Run:

```bash
cd frontend && npm test -- src/__tests__/calendar-day-cell.test.tsx
cd frontend && npm run lint
```

Expected: both commands pass with no TypeScript errors.

- [ ] **Step 6: Commit the tested implementation**

```bash
git add frontend/src/components/calendar/CalendarCellActivitySummary.tsx frontend/src/components/calendar/CalendarDayCell.tsx frontend/src/__tests__/calendar-day-cell.test.tsx 'frontend/src/app/(protected)/calendar/page.tsx'
git commit -m "feat(frontend): unify calendar cell summaries"
```

### Task 2: Verify and publish PEA-13

**Files:**
- Verify: all files changed from Task 1 plus the design and plan documents.

**Interfaces:**
- Consumes: the completed shared Calendar Month cell presentation.
- Produces: a pushed feature branch and draft pull request targeting `master`.

- [ ] **Step 1: Run full frontend verification**

```bash
cd frontend && npm run lint
cd frontend && npm test
cd frontend && npm run build
git diff --check origin/master...HEAD
```

Expected: every command exits successfully. If `next-env.d.ts` changes during build, restore that generated noise before committing or pushing.

- [ ] **Step 2: Inspect the final scope**

```bash
git status --short --branch
git log --oneline origin/master..HEAD
git diff --stat origin/master...HEAD
```

Expected: only PEA-13 design, plan, component, test, and Calendar page integration files differ from `master`.

- [ ] **Step 3: Push and create the draft PR**

```bash
git push -u origin feat/frontend-calendar-cell-parity
gh pr create --draft --base master --head feat/frontend-calendar-cell-parity --title "feat(frontend): unify calendar cell summaries" --body-file <temporary-pr-body>
```

The PR body must link PEA-13, describe the shared primitive and removed desktop-only presentation, and list focused tests, full tests, lint, and build results.

