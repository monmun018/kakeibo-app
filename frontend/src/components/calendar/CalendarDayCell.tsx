"use client";

import { Plus } from "lucide-react";
import { formatNumberAmount } from "../../lib/money-format";

export type CalendarDayCellAggregate = {
  incomeTotal: number;
  expenseTotal: number;
  net: number;
  transferCount: number;
  transactionCount: number;
  topCategories?: {
    categoryId: string;
    categoryName: string;
    color?: string | null;
    amount: number;
  }[];
};

type CalendarDayCellProps = {
  date: Date;
  dateKey: string;
  aggregate?: CalendarDayCellAggregate;
  isCurrentMonth: boolean;
  isToday: boolean;
  isSelected: boolean;
  isTopExpense: boolean;
  isIncomePositive: boolean;
  isDragOver: boolean;
  txnsLabel: string;
  addLabel: string;
  onSelect: () => void;
  onAdd: () => void;
  onDragOver: (event: React.DragEvent<HTMLDivElement>) => void;
  onDragLeave: () => void;
  onDrop: (event: React.DragEvent<HTMLDivElement>) => void;
  onKeyDown: (event: React.KeyboardEvent<HTMLDivElement>) => void;
};

function formatAmount(value: number) {
  return formatNumberAmount(Number(value || 0));
}

export function CalendarDayCell({
  date,
  dateKey,
  aggregate,
  isCurrentMonth,
  isToday,
  isSelected,
  isTopExpense,
  isIncomePositive,
  isDragOver,
  txnsLabel,
  addLabel,
  onSelect,
  onAdd,
  onDragOver,
  onDragLeave,
  onDrop,
  onKeyDown,
}: CalendarDayCellProps) {
  const hasActivity = Boolean(aggregate && aggregate.transactionCount > 0);
  const net = aggregate?.net ?? 0;
  const netPositive = net > 0;
  const netNegative = net < 0;

  const backgroundClass = isSelected
    ? "bg-[var(--color-primary-100)]"
    : isTopExpense
      ? "bg-[var(--color-error-50)]/60 hover:bg-[var(--color-error-50)]"
      : isIncomePositive
        ? "bg-[var(--color-success-50)]/40 hover:bg-[var(--color-success-50)]"
        : "hover:bg-[var(--color-surface-muted)]";

  const ringClass = isSelected
    ? "ring-2 ring-inset ring-[var(--color-primary-500)] shadow-[var(--shadow-soft)]"
    : isDragOver
      ? "ring-2 ring-inset ring-[var(--color-primary-300)]"
      : "";

  const topCategories = aggregate?.topCategories ?? [];

  return (
    <div
      key={dateKey}
      role="button"
      tabIndex={0}
      aria-pressed={isSelected}
      onClick={onSelect}
      onDoubleClick={onAdd}
      onKeyDown={onKeyDown}
      onDragOver={onDragOver}
      onDragLeave={onDragLeave}
      onDrop={onDrop}
      className={`group relative min-h-[108px] border-b border-r border-[var(--color-border-subtle)] px-2 py-2 text-left transition ${backgroundClass} ${ringClass} ${
        isCurrentMonth ? "" : "opacity-40"
      }`}
    >
      <div className="flex items-start justify-between">
        <span
          className={`inline-flex h-7 min-w-7 items-center justify-center rounded-full px-1.5 text-[13px] font-bold tracking-[var(--tracking-medium)] ${
            isToday
              ? "bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-white shadow-[var(--shadow-button-primary)]"
              : "text-[var(--color-text-strong)]"
          }`}
        >
          {date.getDate()}
        </span>
        <button
          type="button"
          aria-label={addLabel}
          onClick={(event) => {
            event.stopPropagation();
            onAdd();
          }}
          className="inline-flex h-6 w-6 items-center justify-center rounded-full border border-[var(--color-border-default)] bg-white text-[var(--color-text-muted)] opacity-0 shadow-sm transition hover:border-[var(--color-primary-300)] hover:text-[var(--color-primary-700)] group-hover:opacity-100"
        >
          <Plus className="h-3 w-3" />
        </button>
      </div>

      {hasActivity ? (
        <div className="mt-2 space-y-1">
          <p
            className={`text-[12px] font-bold tabular-nums ${
              netPositive
                ? "text-[var(--color-success-600)]"
                : netNegative
                  ? "text-[var(--color-error-700)]"
                  : "text-[var(--color-text-muted)]"
            }`}
          >
            {netPositive ? "+" : netNegative ? "-" : ""}
            {formatAmount(Math.abs(net))}
          </p>
          <p className="text-[11px] font-medium text-[var(--color-text-muted)]">
            {aggregate!.transactionCount} {txnsLabel}
          </p>
          {topCategories.length > 0 ? (
            <div className="flex items-center gap-1 pt-0.5">
              {topCategories.slice(0, 3).map((cat) => (
                <span
                  key={cat.categoryId}
                  className="h-1.5 w-1.5 rounded-full"
                  style={{
                    backgroundColor: cat.color || "var(--color-primary-400)",
                  }}
                  aria-label={cat.categoryName}
                  title={cat.categoryName}
                />
              ))}
            </div>
          ) : null}
        </div>
      ) : null}
    </div>
  );
}
