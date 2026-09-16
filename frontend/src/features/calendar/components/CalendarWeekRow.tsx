"use client";

import { TriangleAlert } from "lucide-react";
import { formatMoney, formatNumberAmount } from "../../../lib/money-format";

type CalendarWeekRowProps = {
  date: Date;
  dateKey: string;
  weekdayLabel: string;
  income: number;
  expense: number;
  count: number;
  barWidth: number;
  showBar: boolean;
  isSelected: boolean;
  isToday: boolean;
  isTopExpense: boolean;
  isFirst: boolean;
  isLast: boolean;
  hasDivider: boolean;
  txnsLabel: string;
  currency?: string;
  onSelect: () => void;
};

function formatAmount(value: number, currency?: string) {
  return currency ? formatMoney(Number(value || 0), currency) : formatNumberAmount(Number(value || 0));
}

export function CalendarWeekRow({
  date,
  weekdayLabel,
  income,
  expense,
  count,
  barWidth,
  showBar,
  isSelected,
  isToday,
  isTopExpense,
  isFirst,
  isLast,
  hasDivider,
  txnsLabel,
  currency,
  onSelect,
}: CalendarWeekRowProps) {
  return (
    <button
      type="button"
      onClick={onSelect}
      aria-pressed={isSelected}
      className={`grid w-full grid-cols-[88px,minmax(0,1fr),auto] items-center gap-4 px-4 py-3 text-left transition md:px-6 ${
        hasDivider ? "border-t border-[var(--color-border-subtle)]" : ""
      } ${isFirst ? "rounded-t-[18px]" : ""} ${isLast ? "rounded-b-[18px]" : ""} ${
        isSelected
          ? "bg-[var(--color-primary-100)] ring-2 ring-inset ring-[var(--color-primary-500)]"
          : isToday
            ? "bg-[var(--color-primary-50)]/50 hover:bg-[var(--color-primary-50)]"
            : "hover:bg-[var(--color-surface-muted)]"
      }`}
    >
      <div className="flex flex-col">
        <span className="text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]">
          {weekdayLabel}
        </span>
        <span
          className={`mt-0.5 text-[18px] font-extrabold tracking-[var(--tracking-medium)] ${
            isToday ? "text-[var(--color-primary-700)]" : "text-[var(--color-text-strong)]"
          }`}
        >
          {date.getDate()}
        </span>
      </div>

      {showBar ? (
        <div className="h-2 w-full overflow-hidden rounded-full bg-[var(--color-surface-muted)]">
          <div
            className="h-full rounded-full bg-[var(--color-error-500)]/80 transition-[width] duration-300"
            style={{ width: `${barWidth}%` }}
          />
        </div>
      ) : (
        <div />
      )}

      <div className="flex items-center justify-end gap-3 text-[13px] font-bold">
        {isTopExpense ? (
          <TriangleAlert className="h-3.5 w-3.5 text-[var(--color-error-700)]" aria-hidden />
        ) : null}
        {expense > 0 ? <span className="text-[var(--color-error-700)]">-{formatAmount(expense, currency)}</span> : null}
        {income > 0 ? <span className="text-[var(--color-success-600)]">+{formatAmount(income, currency)}</span> : null}
        <span className="font-medium text-[var(--color-text-muted)]">
          {count} {txnsLabel}
        </span>
      </div>
    </button>
  );
}
