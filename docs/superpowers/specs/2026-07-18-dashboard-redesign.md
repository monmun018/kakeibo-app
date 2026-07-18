# Phase 2 Dashboard Redesign

## Goal

Turn the dashboard into an actionable monthly financial overview. The screen should answer, in order: where the month stands, what needs attention, how spending is progressing, which categories dominate, which budgets are at risk, and what happened recently.

## Scope

- Redesign only the existing `/dashboard` experience.
- Keep all existing routes, API contracts, authentication behavior, and the seven dashboard requests.
- Do not introduce mock data, AI-generated insights, unusual-spending claims, or an Upcoming placeholder.
- Do not consolidate the older analytics component set; shared-component cleanup remains Phase 3.
- Keep all user-facing dashboard copy localized in English, Japanese, and Vietnamese.

## Information Architecture

1. Header: localized page title, selected month, and one primary “Add transaction” action.
2. Financial status: a dominant “Net this month” value, with supporting Income, Expense, Net worth, and Budget status facts. It must not look like four equal KPI cards.
3. Attention: at most three trustworthy items, prioritizing over-budget categories, then near-limit categories, then a summary of uncategorized recent expenses.
4. Spending pace: cumulative expense from the first day of the selected month through the returned range, with exact month-elapsed and budget-used ratios. No ideal or forecast line.
5. Category ranking: horizontal top-five expense categories with amount and share of total categorized spending. This replaces the donut chart.
6. Budget overview: at most five budgets ordered Over, Warning, Healthy, then by descending usage.
7. Recent transactions: at most six compact rows with localized labels and an explicit uncategorized state.

## Data and Interaction

- The default selected month is the current local month.
- A native month input can select past months and cannot select a future month.
- Changing the month reloads monthly summary, cashflow, and budgets while retaining the same request count per load. Profile, net worth, transactions, and categories use the same endpoints as today.
- Cashflow range is the selected month’s first through last day, capped at today for the current month.
- Recent uncategorized attention copy must say “recent” because only six transactions are fetched.
- Budget status thresholds are Over when remaining is negative or usage exceeds 100%; Warning at 80% or above; otherwise Healthy.
- Empty datasets render calm, section-specific empty states. A failed dashboard load renders the existing recoverable page-level error state.

## Responsive and Visual Rules

- Use one dominant financial panel rather than equal KPI cards.
- Stack all content in the required semantic order on narrow screens.
- On large screens, Spending pace may sit beside Category ranking and Budget overview beside Recent transactions without changing DOM order.
- Use a numeric `ResponsiveContainer` height for the spending chart to preserve valid initial Recharts dimensions.
- Use existing design tokens and typography utilities; no new visual dependency.

## Acceptance Criteria

- The Dashboard contains the seven sections in the specified order.
- No account strip, receipt-scan header action, donut chart, or Upcoming placeholder is rendered.
- Attention contains zero to three evidence-backed items.
- Spending data is cumulative expense, not daily income/expense or cumulative net.
- Category ranking and budget risk ordering are deterministic and tested.
- The month control produces exact monthly request bounds and prevents future selection.
- Dashboard content is usable at mobile and desktop breakpoints.
- Frontend tests, type-check, and production build pass.
