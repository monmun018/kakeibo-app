# Calendar Week View Redesign

**Date:** 2026-04-26
**Scope:** `frontend/src/app/calendar/page.tsx` + i18n keys
**Status:** Design approved, spec pending user review

---

## Problem

The current Calendar screen has three top-level views — Month, Week, Day — but only Month is designed to its task. Week reuses a compressed Month-cell layout (7 card grid) that is cramped and doesn't support the view's primary task: scanning a week's spending rhythm and comparing day-to-day. Day duplicates what the selected-day sidebar panel already shows.

---

## Direction

- **Month** = overview / monthly pattern (unchanged).
- **Week** = weekly rhythm scan and comparison. Redesign as 7 stacked rows with horizontal expense bars.
- **Day** = contextual detail, opened from Month or Week. Not a top-level view anymore.

Add/edit actions stay driven by the selected-day detail panel and the top-right primary Add button; Week is a read-mostly surface.

---

## Design

### 1. Top-level views

`ViewMode = "month" | "week"` — Day removed.

Segmented control shows 2 pills instead of 3 (same Transactions-style pill group, no visual changes to sizing/spacing).

**Migration:** `navigationState` may hold `viewMode === "day"` from pre-migration sessions. On mount, coerce unknown values to `"month"`. `selectedDate` is preserved, so the user's date context doesn't reset — only the layout changes from full-width Day to Month + sidebar panel.

### 2. Desktop Week layout

Layout matches Month's outer shell: `grid gap-4 xl:grid-cols-[minmax(0,1fr)_360px]`. Left column = the week overview; right column = `renderDayDetail()` (shared with Month).

**Left column structure:**

1. **Weekly summary strip** (~52px tall) — a bordered card (`rounded-[18px] border shadow-soft`) containing a flex row:
   - Week range label (e.g. "26 thg 4 — 2 thg 5") on the left, in `text-[13px] font-medium text-[var(--color-text-muted)]`
   - `{t("calendar.labels.income")} +{sum}` — success-600
   - `{t("calendar.labels.expense")} -{sum}` — error-700
   - `{t("calendar.labels.net")} ±{sum}` — color matches sign
   - `{t("calendar.week.avgPerDay")} {sum}` — muted (derived: expense total / 7)

   Zeroes are hidden (`> 0` guard) as in the Day detail strip. Matches the Month summary strip visually — same typography, same tokens.

2. **7 stacked day rows** inside a second bordered card (`rounded-[18px] border shadow-soft`, sibling of the summary, `divide-y border-subtle` separating rows — no card-per-row).

   **Each row** (~56px tall, `px-4 md:px-6 py-3`):
   ```
   ┌─────────────────────────────────────────────────────────────┐
   │  Mon  26  │  ▓▓▓▓▓▓▓▓▓▓░░░░░░░░░░░  │  -250k  +50k  3 gd   │
   └─────────────────────────────────────────────────────────────┘
   ```

   Columns (grid): `[weekday+date, 88px] [bar, flex-1] [amounts, auto]`

   - **Weekday + date**: two-line stack. Weekday top (`text-[11px] font-semibold uppercase tracking-[0.08em] text-muted`), date number bottom (`text-[18px] font-extrabold tracking-medium`). Today's date number gets `text-primary-700`.
   - **Bar**: 8px tall, `rounded-full bg-[var(--color-surface-muted)]`. Fill child: `h-full rounded-full bg-[var(--color-error-500)]/80`, `style={{ width: ${(dayExpense / weekMaxExpense) * 100}% }}`. If `weekMaxExpense === 0`, hide the bar entirely (no empty track). Bar fill animates width on render via `transition-[width] duration-300` — cheap polish.
   - **Amounts block**: right-aligned horizontal strip, `text-[13px] font-bold`, gap-3:
     - `-{formatAmount(expense)}` in `text-error-700` (hidden when 0)
     - `+{formatAmount(income)}` in `text-success-600` (hidden when 0)
     - `{count} {t("calendar.labels.txns")}` in `text-muted font-medium`
     - If this row is the **week's highest-expense day** (top-1 of the 7), prepend a `<TriangleAlert class="h-3.5 w-3.5 text-[var(--color-error-700)]" />` immediately before the `-expense` number. Ties: first occurrence wins (earliest day in the week).
   - **Row states**:
     - Today: `bg-[var(--color-primary-50)]/50` (subtle tint, half the panel selection strength)
     - Selected: `bg-[var(--color-primary-50)] ring-2 ring-inset ring-[var(--color-primary-300)]` — same treatment as Month's selected cell
     - Hover (non-selected): `bg-[var(--color-surface-muted)]`
   - **Interaction**: whole row is `<button>` → `setSelectedDate(toDateKey(date))`. No double-click-to-add (simpler; the top-right Add button is always reachable).

3. The right column (360px) renders `{renderDayDetail()}` — identical to Month's sidebar.

**Computed values** (added to the page component):
```ts
const weekAggregates = useMemo(() => {
  return weekDates.map((date) => {
    const key = toDateKey(date);
    const agg = monthData[key];
    return {
      date,
      key,
      income: agg?.incomeTotal ?? 0,
      expense: agg?.expenseTotal ?? 0,
      net: (agg?.incomeTotal ?? 0) - (agg?.expenseTotal ?? 0),
      count: agg?.transactionCount ?? 0,
    };
  });
}, [weekDates, monthData]);

const weekTotals = useMemo(
  () => weekAggregates.reduce(
    (acc, day) => ({
      income: acc.income + day.income,
      expense: acc.expense + day.expense,
      count: acc.count + day.count,
    }),
    { income: 0, expense: 0, count: 0 },
  ),
  [weekAggregates],
);

const weekMaxExpense = useMemo(
  () => weekAggregates.reduce((max, day) => Math.max(max, day.expense), 0),
  [weekAggregates],
);

const topExpenseDayKey = useMemo(() => {
  if (weekMaxExpense === 0) return null;
  const top = weekAggregates.find((day) => day.expense === weekMaxExpense);
  return top?.key ?? null;
}, [weekAggregates, weekMaxExpense]);
```

**Data availability:** `monthData` already holds aggregates keyed by `YYYY-MM-DD`. When the selected week spans two months (e.g. Sun 29/3 → Sat 4/4), rows for dates outside the currently-loaded month will fall back to the `?? 0` default. This is an accepted limitation — Week view doesn't trigger a cross-month fetch. Rows outside the current month render with normal styling (no opacity dim); zero aggregates just show "0 gd" with no bar. Users can navigate month with the chevrons to re-anchor.

### 3. Selected-day detail panel behavior

`renderDayDetail()` unchanged in content. Two small adjustments:

- **Bottom "Add" button stays** — reachable on mobile in the bottom-sheet version; on desktop it's redundant with the header button but harmless and preserves consistency.
- **Drag-to-move**: keep only in Month view's grid-cell drop targets. Week view rows don't accept drops (no drop handlers). The drag source (day-detail row's `draggable`) still works — you just can't drop within Week view. Cross-month-cell drops from the Week sidebar to a Month cell only happen if the user switches back to Month first, which is fine.

### 4. Responsive mobile behavior (`<md` / `<768px`)

On mobile, the 2-column grid collapses to single column. The right-column panel becomes a **bottom sheet**.

**Trigger to open bottom sheet:**
- Month view: tap a day cell
- Week view: tap a row

**Dismiss to close bottom sheet:**
- Tap backdrop
- Tap close `X` in sheet header
- ESC key
- Swipe down on drag handle (native Headless UI doesn't provide this; we'll skip swipe-to-dismiss in v1 and rely on backdrop/close button)

**Bottom sheet implementation:**
- Reuse `Dialog + Transition` from `@headlessui/react` (already imported for create/edit/delete modals)
- `Dialog.Panel` positioned `fixed inset-x-0 bottom-0`, `max-h-[85vh] overflow-y-auto`
- Rounded top only: `rounded-t-[18px]`, no bottom radius
- Slide-up transition: `translate-y-full → translate-y-0` (200ms ease-out)
- Header inside panel: 6px drag handle bar (visual only) centered at top, then `<header>` row from `renderDayDetail()` with close `X` button added on right
- Same `renderDayDetail()` content inside — zero duplication

**State:**
Introduce `const [dayPanelOpen, setDayPanelOpen] = useState(false)`. On mobile, tapping a cell/row calls `setSelectedDate(key)` + `setDayPanelOpen(true)`. On desktop, only `setSelectedDate(key)` (panel is always visible).

**Desktop/mobile switching:** detect via CSS, not JS. Desktop always renders inline panel; mobile always uses the Dialog-bottom-sheet wrapper. Use Tailwind's `hidden md:block` for the inline panel and `md:hidden` for the bottom-sheet trigger logic. Net: one JSX block renders as a sidebar at `≥md` and as a sheet below.

Actually, simpler: **always use the same JSX tree**, wrap `renderDayDetail()` with a conditional `<Dialog>` only on mobile. To avoid JS-detecting viewport, use two render paths with CSS:

```tsx
{/* Desktop: inline sidebar */}
<div className="hidden xl:block">{renderDayDetail()}</div>

{/* Mobile: triggered bottom sheet */}
<Transition show={dayPanelOpen} as={Fragment}>
  <Dialog onClose={() => setDayPanelOpen(false)} className="relative z-50 xl:hidden">
    {/* backdrop + bottom-sheet panel wrapping renderDayDetail() */}
  </Dialog>
</Transition>
```

This duplicates the mounting but not the content. `renderDayDetail()` is called twice but only one branch is visible at any viewport. For a single `<aside>` that's acceptable.

**Note on Month's xl:grid-cols:** current Month view uses `xl:grid-cols-[minmax(0,1fr)_360px]` — below `xl` (1280px), Month already drops to single column. The mobile breakpoint for the sheet is therefore `xl` to match, not `md`. Using `xl:hidden` / `hidden xl:block` throughout keeps Month/Week behavior consistent.

---

## Out of scope

- Overspend detection smarter than top-1 (thresholds, multi-day highlight, etc.) — explicitly deferred.
- Swipe-to-dismiss on bottom sheet — v2 polish.
- Week-level add/edit affordances (e.g. inline row-add) — explicitly rejected: Week is a read/compare surface.
- Cross-month data fetch when week spans a month boundary — accepted limitation.
- Week-level keyboard shortcuts — existing `J/K` navigation continues to work on `selectedDate` regardless of view.

---

## i18n keys

Add to `calendar.*` in all 3 locales (`en`, `ja`, `vi`) in `frontend/src/i18n/translations.ts`:

| Key | EN | VI | JA |
|-----|----|----|-----|
| `calendar.week.rangeLabel` | `{from} – {to}` | `{from} – {to}` | `{from} – {to}` |
| `calendar.week.avgPerDay` | `Daily avg` | `TB/ngày` | `日平均` |

`calendar.week.rangeLabel` is just formatting glue — since `t()` doesn't support interpolation, we'll compose the string inline with two `toLocaleDateString()` calls and an em-dash: `{start} – {end}`. The key is not actually needed; dropping it.

So only `calendar.week.avgPerDay` is added.

Remove (or keep as deprecated comment):
- `calendar.view.day` — string stays in translations so older saved state doesn't surface stale keys, but no longer referenced by UI.

---

## Files to modify

| File | Change |
|------|--------|
| `frontend/src/app/calendar/page.tsx` | `ViewMode` union → drop `"day"`. View toggle → 2 pills. Delete `viewMode === "day"` render branch. Rewrite `viewMode === "week"` branch with new summary strip + 7-row list. Add `weekAggregates` / `weekTotals` / `weekMaxExpense` / `topExpenseDayKey` memos. Add `dayPanelOpen` state + mobile `<Dialog>` bottom-sheet wrapper. Handle legacy saved `viewMode === "day"` on mount. |
| `frontend/src/i18n/translations.ts` | Add `calendar.week.avgPerDay` in en/ja/vi. |

No new files. `renderDayDetail()` stays in-page.

---

## Verification

```bash
cd frontend
npm run lint    # TS clean
npm test        # 21/21 passing
npm run dev     # http://localhost:3000/calendar
```

Manual checklist:
- [ ] Segmented control shows only Month / Week.
- [ ] If prior session had `viewMode === "day"`, page loads in Month view, no crash.
- [ ] Week view renders weekly summary strip (income / expense / net / avg).
- [ ] Week view shows 7 stacked rows; bars scale to weekly max.
- [ ] Top-1 expense day shows `TriangleAlert` icon.
- [ ] Today row has subtle primary-50/50 tint.
- [ ] Selected row has primary-50 bg + ring-2 primary-300.
- [ ] Clicking a row updates the sidebar (desktop) or opens bottom sheet (<xl).
- [ ] Bottom sheet slides up with Headless UI transition; backdrop + X dismiss.
- [ ] `renderDayDetail()` content identical in both month and week contexts.
- [ ] Dragging a txn row in Month still drops into month cells; Week rows ignore drops.
- [ ] `npm run lint` clean, `npm test` 21/21.
- [ ] VI copy: "TB/ngày" visible in week summary; no "Day" string in top-level toggle.
