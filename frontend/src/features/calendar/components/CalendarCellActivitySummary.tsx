"use client";

import { formatCompactCurrency } from "../../../lib/compact-currency";
import type { CalendarDayCellAggregate } from "./CalendarDayCell";

type CalendarCellActivitySummaryProps = {
  aggregate?: CalendarDayCellAggregate;
  currency?: string;
  locale?: string;
};

export function CalendarCellActivitySummary({
  aggregate,
  currency,
  locale,
}: CalendarCellActivitySummaryProps) {
  const incomeCount = aggregate?.incomeCount ?? 0;
  const expenseCount = aggregate?.expenseCount ?? 0;
  const transferCount = aggregate?.transferCount ?? 0;
  const hasIncome = incomeCount > 0;
  const hasExpense = expenseCount > 0;

  if (!hasIncome && !hasExpense && transferCount === 0) return null;

  return (
    <div className="mt-0.5 min-w-0 space-y-px text-[9px] font-bold leading-[1.25] tabular-nums tracking-[-0.02em] md:mt-2 md:space-y-1 md:text-[12px] md:leading-[1.3]">
      {hasExpense ? (
        <p className="overflow-hidden text-ellipsis whitespace-nowrap text-[var(--color-error-700)]">
          ↓ {formatCompactCurrency(aggregate?.expenseTotal ?? 0, currency, locale)}
        </p>
      ) : null}
      {hasIncome ? (
        <p className="overflow-hidden text-ellipsis whitespace-nowrap text-[var(--color-success-600)]">
          ↑ {formatCompactCurrency(aggregate?.incomeTotal ?? 0, currency, locale)}
        </p>
      ) : null}
      {transferCount > 0 ? (
        <p className="overflow-hidden text-ellipsis whitespace-nowrap text-[var(--color-info-700)]">
          ↔
        </p>
      ) : null}
    </div>
  );
}
