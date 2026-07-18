# Calendar Mobile Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make Calendar Month readable at 390px with exact compact income, expense, and transfer activity while preserving desktop behavior and the mobile day-detail sheet.

**Architecture:** Extend the existing calendar-month aggregate additively with income/expense counts calculated in the current backend aggregation pass. Keep responsive presentation in `CalendarDayCell`, keep currency selection and translated accessible labeling in the Calendar route, and test behavior at the handler, component, and route boundaries.

**Tech Stack:** Java 21, Spring Boot 3, JUnit 5, Mockito, Next.js App Router, React, TypeScript, Tailwind CSS, Vitest, Testing Library.

## Global Constraints

- No database migration, new endpoint, extra calendar request, domain entity, state-management dependency, or mock screen.
- Mobile is below `md`; the existing presentation remains at `md` and above.
- Exact mobile rules: expense-only shows amount and count; income-only shows count without amount; mixed shows both counts and amounts; transfers show `↔count`; empty shows only the day.
- Mobile hides net, category dots, transaction noun, and per-cell add button.
- Desktop add, select, keyboard, double-click, drag/drop, and day-detail behavior remain unchanged.
- Currency comes from the selected account, then a common account currency, otherwise no symbol.

---

### Task 1: Add exact income and expense counts to calendar-month

**Files:**
- Create: `backend/src/test/java/com/example/kakeibo/contexts/transactions/application/CalendarMonthQueryHandlerTest.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/transactions/application/CalendarMonthQueryHandler.java`
- Modify: `backend/src/main/java/com/example/kakeibo/contexts/transactions/application/CalendarDayAggregateResult.java`
- Modify: `backend/src/main/java/com/example/kakeibo/api/contract/reporting/ReportingDtos.java`
- Modify: `backend/src/main/java/com/example/kakeibo/api/controller/ReportingController.java`

**Interfaces:**
- Consumes: `TransactionReadPort.findForCalendar(...)` and the existing filtered `ReadTransactionRow` list.
- Produces: `CalendarDayAggregateResult.incomeCount(): long`, `expenseCount(): long`, serialized as `incomeCount` and `expenseCount` in each calendar-month day.

- [ ] **Step 1: Write the failing handler test**

Create a Mockito test with two income rows, three expense rows, and two transfer rows on one day:

```java
CalendarMonthResult result = handler.handle(userId, YearMonth.of(2026, 7), null, null, null);
CalendarDayAggregateResult day = result.days().getFirst();

assertThat(day.incomeCount()).isEqualTo(2);
assertThat(day.expenseCount()).isEqualTo(3);
assertThat(day.transferCount()).isEqualTo(2);
assertThat(day.transactionCount()).isEqualTo(7);
```

Stub `findForCalendar` with `TransactionReadPort.ReadTransactionRow` values and `reportingCategoryPort.listByUser(userId)` with an empty list. Verify the same account/category/type filter values are forwarded to the read port in a second filtered test.

- [ ] **Step 2: Run the focused test and verify RED**

Run:

```bash
cd backend && ./gradlew test --tests '*CalendarMonthQueryHandlerTest'
```

Expected: compilation fails because `incomeCount()` and `expenseCount()` do not exist.

- [ ] **Step 3: Implement the additive count contract**

Add fields after `transferCount` in both application and API records:

```java
long transferCount,
long incomeCount,
long expenseCount,
int transactionCount,
```

Increment counts in the existing switch:

```java
case INCOME -> {
    income = income.add(tx.amount());
    incomeCount++;
}
case EXPENSE -> {
    expense = expense.add(tx.amount().abs());
    expenseCount++;
    // existing category accumulation remains unchanged
}
```

Pass `day.incomeCount()` and `day.expenseCount()` through `ReportingController.toResponse`.

- [ ] **Step 4: Run focused and backend full tests**

Run:

```bash
cd backend && ./gradlew test --tests '*CalendarMonthQueryHandlerTest'
cd backend && ./gradlew test
```

Expected: both commands pass.

- [ ] **Step 5: Commit the backend contract**

```bash
git add backend/src/main backend/src/test/java/com/example/kakeibo/contexts/transactions/application/CalendarMonthQueryHandlerTest.java
git commit -m "feat(api): expose calendar transaction counts"
```

### Task 2: Build compact calendar amount and responsive day-cell presentation

**Files:**
- Create: `frontend/src/lib/calendar-compact-amount.ts`
- Create: `frontend/src/__tests__/calendar-day-cell.test.tsx`
- Modify: `frontend/src/components/calendar/CalendarDayCell.tsx`

**Interfaces:**
- Produces: `formatCalendarCompactAmount(value: number, locale: string, currency?: string): string`.
- Extends: `CalendarDayCellAggregate` with `incomeCount` and `expenseCount`; `CalendarDayCellProps` with `locale`, optional `currency`, and `ariaLabel`.

- [ ] **Step 1: Write failing formatter and day-cell tests**

Test deterministic formatting:

```ts
expect(formatCalendarCompactAmount(980, "ja-JP", "JPY")).toBe("￥980");
expect(formatCalendarCompactAmount(4800, "en-US", "JPY")).toBe("¥4.8k");
expect(formatCalendarCompactAmount(120000, "en-US", "JPY")).toBe("¥120k");
expect(formatCalendarCompactAmount(1_500_000, "en-US")).toBe("1.5m");
```

Render empty, expense-only, income-only, mixed, and transfer aggregates. Assert `data-ui="calendar-day-mobile"` contains exactly the approved rows, while `data-ui="calendar-day-desktop"` retains net, transaction label, category dots, and the add button with `hidden md:inline-flex`.

Test click, Enter, Space, double-click, drag-over, drag-leave, and drop callbacks on the outer `role="button"` cell.

- [ ] **Step 2: Run the focused test and verify RED**

Run:

```bash
cd frontend && npm test -- src/__tests__/calendar-day-cell.test.tsx
```

Expected: import and prop-contract failures because the formatter and responsive fields do not exist.

- [ ] **Step 3: Implement the formatter**

Use one decimal only when needed and lowercase suffixes:

```ts
export function formatCalendarCompactAmount(value: number, locale: string, currency?: string) {
  const absolute = Math.abs(Number(value) || 0);
  const divisor = absolute >= 1_000_000 ? 1_000_000 : absolute >= 1_000 ? 1_000 : 1;
  const suffix = divisor === 1_000_000 ? "m" : divisor === 1_000 ? "k" : "";
  const scaled = absolute / divisor;
  const number = new Intl.NumberFormat(locale, {
    minimumFractionDigits: 0,
    maximumFractionDigits: divisor === 1 ? 0 : 1,
  }).format(scaled);
  return `${currencySymbol(locale, currency)}${number}${suffix}`;
}
```

Implement `currencySymbol` through `Intl.NumberFormat(...).formatToParts(0)` and return an empty string for an absent or invalid currency.

- [ ] **Step 4: Implement responsive day-cell content**

Keep the outer cell and its event handlers. Use:

```tsx
<div data-ui="calendar-day-mobile" className="min-w-0 overflow-hidden px-1 py-1.5 md:hidden">
  {/* day number plus approved activity rows */}
</div>
<div data-ui="calendar-day-desktop" className="hidden md:block">
  {/* existing desktop content */}
</div>
```

Use `min-h-11`, `whitespace-nowrap`, `overflow-hidden`, and `text-ellipsis` on mobile. Use semantic colors for expense, income, and transfer. Do not add a mobile action button.

- [ ] **Step 5: Run focused tests and frontend typecheck**

Run:

```bash
cd frontend && npm test -- src/__tests__/calendar-day-cell.test.tsx
cd frontend && npm run lint
```

Expected: both commands pass.

- [ ] **Step 6: Commit the responsive cell**

```bash
git add frontend/src/lib/calendar-compact-amount.ts frontend/src/components/calendar/CalendarDayCell.tsx frontend/src/__tests__/calendar-day-cell.test.tsx
git commit -m "feat(frontend): compact calendar mobile cells"
```

### Task 3: Integrate counts, currency, accessibility, and bottom-sheet regression

**Files:**
- Create: `frontend/src/__tests__/calendar-mobile-page.test.tsx`
- Modify: `frontend/src/app/(protected)/calendar/page.tsx`

**Interfaces:**
- Consumes: the additive calendar-month fields and responsive `CalendarDayCell` props from Tasks 1 and 2.
- Produces: route-owned `calendarCurrency` and localized per-day accessible labels; preserves `selectDay` opening the non-`xl` dialog.

- [ ] **Step 1: Write the failing page regression test**

Mock the protected shell as a pass-through, provide `matchMedia` with `matches: false`, and stub BFF responses for accounts, categories, calendar-month, and calendar-day. Include a mixed day with exact counts:

```ts
{
  date: "2026-07-12",
  incomeTotal: 1500,
  expenseTotal: 4800,
  net: -3300,
  incomeCount: 2,
  expenseCount: 3,
  transferCount: 0,
  transactionCount: 5,
  topCategories: [],
}
```

Click the day cell and assert a Headless UI dialog appears with the complete day detail. Assert the cell has a localized `aria-label`, and the source grid/card uses `min-w-0` without a horizontal scrolling wrapper.

- [ ] **Step 2: Run the focused test and verify RED**

Run:

```bash
cd frontend && npm test -- src/__tests__/calendar-mobile-page.test.tsx
```

Expected: the route does not yet pass counts/currency/accessibility props and the responsive layout contract is absent.

- [ ] **Step 3: Integrate the additive response and currency rule**

Extend the route aggregate type, then compute:

```ts
const calendarCurrency = useMemo(() => {
  if (accountId) return accounts.find((account) => account.id === accountId)?.currency;
  const currencies = new Set(accounts.map((account) => account.currency).filter(Boolean));
  return currencies.size === 1 ? currencies.values().next().value : undefined;
}, [accountId, accounts]);
```

Pass `locale`, `currency={calendarCurrency}`, and a translated date/count/amount `ariaLabel` into every `CalendarDayCell`. Use existing `calendar.type.*` translations instead of adding untranslated English copy.

- [ ] **Step 4: Harden the 390px layout**

Add `min-w-0` to the Month grid containers, center compact weekday headings below `md`, and ensure all mobile cell children can shrink. Preserve the existing seven-column grid and `xl` day-detail aside.

- [ ] **Step 5: Run focused and full frontend tests**

Run:

```bash
cd frontend && npm test -- src/__tests__/calendar-mobile-page.test.tsx src/__tests__/calendar-day-cell.test.tsx src/__tests__/day-detail-panel.test.tsx
cd frontend && npm run lint
cd frontend && npm test
```

Expected: focused tests, typecheck, and full tests pass.

- [ ] **Step 6: Commit integration**

```bash
git add 'frontend/src/app/(protected)/calendar/page.tsx' frontend/src/__tests__/calendar-mobile-page.test.tsx
git commit -m "test(frontend): preserve calendar mobile detail flow"
```

### Task 4: Full verification and draft PR

**Files:**
- Verify all changed files from Tasks 1 through 3.

**Interfaces:**
- Consumes: completed Phase 4 implementation.
- Produces: pushed branch and draft pull request targeting `master`.

- [ ] **Step 1: Run clean verification**

```bash
cd backend && ./gradlew test
cd frontend && npm run lint
cd frontend && npm test
cd frontend && npm run build
git diff --check
```

Expected: every command passes; production build generates all application routes.

- [ ] **Step 2: Inspect scope and workspace**

```bash
git status --short --branch
git log --oneline origin/master..HEAD
git diff --stat origin/master...HEAD
```

Expected: only Phase 4 commits differ; `.superpowers/brainstorm/` and `docs/current-ui-summary.md` remain untouched and untracked.

- [ ] **Step 3: Push and create a draft PR**

Push `feat/frontend-calendar-mobile` and open a draft PR targeting `master`. Include summary, additive API impact, validation results, screenshots when an authenticated runtime is available, and the runtime limitation otherwise.

