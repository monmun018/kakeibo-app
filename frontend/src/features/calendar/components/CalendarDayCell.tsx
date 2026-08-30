"use client";

import { Plus } from "lucide-react";
import { CalendarCellActivitySummary } from "./CalendarCellActivitySummary";

export type CalendarDayCellAggregate = {
  incomeTotal: number;
  expenseTotal: number;
  net: number;
  transferCount: number;
  incomeCount: number;
  expenseCount: number;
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
  currency?: string;
  locale?: string;
  ariaLabel: string;
  addLabel: string;
  isBottomLeft?: boolean;
  isBottomRight?: boolean;
  isLastRow?: boolean;
  isLastCol?: boolean;
  onSelect: () => void;
  onAdd: () => void;
  onDragOver: (event: React.DragEvent<HTMLDivElement>) => void;
  onDragLeave: () => void;
  onDrop: (event: React.DragEvent<HTMLDivElement>) => void;
  onKeyDown: (event: React.KeyboardEvent<HTMLDivElement>) => void;
};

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
  currency,
  locale,
  ariaLabel,
  addLabel,
  isBottomLeft = false,
  isBottomRight = false,
  isLastRow = false,
  isLastCol = false,
  onSelect,
  onAdd,
  onDragOver,
  onDragLeave,
  onDrop,
  onKeyDown,
}: CalendarDayCellProps) {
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

  const cornerClass = isBottomLeft
    ? "rounded-bl-[17px]"
    : isBottomRight
      ? "rounded-br-[17px]"
      : "";

  const borderClass = `${isLastRow ? "border-b-0" : "border-b"} ${isLastCol ? "border-r-0" : "border-r"} border-[var(--color-border-subtle)]`;

  const dayNumberClass = `inline-flex items-center justify-center rounded-full font-bold tracking-[var(--tracking-medium)] ${
    isToday
      ? "bg-[var(--color-primary-800)] text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)]"
      : "text-[var(--color-text-strong)]"
  }`;

  return (
    <div
      key={dateKey}
      role="button"
      tabIndex={0}
      aria-pressed={isSelected}
      aria-label={ariaLabel}
      onClick={onSelect}
      onDoubleClick={onAdd}
      onKeyDown={onKeyDown}
      onDragOver={onDragOver}
      onDragLeave={onDragLeave}
      onDrop={onDrop}
      className={`group relative min-h-[64px] min-w-0 overflow-hidden text-left transition md:min-h-[108px] ${borderClass} ${cornerClass} ${backgroundClass} ${ringClass} ${
        isCurrentMonth ? "" : "opacity-40"
      }`}
    >
      <div data-ui="calendar-day-content" className="min-w-0 overflow-hidden px-1 py-1.5 md:px-2 md:py-2">
        <div className="flex items-start justify-between">
          <span
            className={`${dayNumberClass} h-6 min-w-6 px-1 text-[11px] md:h-7 md:min-w-7 md:px-1.5 md:text-[13px]`}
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
            className="hidden h-6 w-6 items-center justify-center rounded-full border border-[var(--color-border-default)] bg-white text-[var(--color-text-muted)] opacity-0 shadow-sm transition hover:border-[var(--color-primary-300)] hover:text-[var(--color-primary-700)] group-hover:opacity-100 md:inline-flex"
          >
            <Plus className="h-3 w-3" />
          </button>
        </div>
        <CalendarCellActivitySummary aggregate={aggregate} currency={currency} locale={locale} />
      </div>
    </div>
  );
}
