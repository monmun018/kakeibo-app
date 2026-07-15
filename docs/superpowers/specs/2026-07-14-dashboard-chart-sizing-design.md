# Dashboard Chart Sizing Design

## Problem

The Dashboard cashflow and category charts render Recharts `ResponsiveContainer`
with percentage width and percentage height. Recharts 3.7 initializes an
unmeasured responsive container at `-1` by `-1`, so the first render emits a
console warning before `ResizeObserver` reports the real dimensions.

## Design

Keep the existing responsive widths and visual heights. Pass the existing fixed
wrapper height directly to each `ResponsiveContainer`: `320` for cashflow and
`180` for categories. Set `minWidth={0}` explicitly and keep the wrappers
shrinkable with `min-w-0` so charts continue to fit grid and flex layouts.

This follows the working `DailyCashflowChart` pattern. It avoids guessed initial
dimensions, delayed rendering, DOM measurement code, and layout shifts.

## Testing

Extend the Dashboard component test's Recharts mock to expose responsive sizing
props. The regression test must load real Dashboard data and assert that both
responsive chart containers use numeric heights, percentage widths, and zero
minimum width. Run the targeted test first in RED state, then run the complete
frontend test suite, type check, and production build after the fix.

## Scope

Only Dashboard chart sizing and its regression coverage change. Chart data,
styles, labels, API calls, and other analytics components remain unchanged.
