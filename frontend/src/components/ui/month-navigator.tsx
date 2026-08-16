"use client";

import { ChevronLeft, ChevronRight, Calendar } from "lucide-react";
import { useI18n } from "../i18n-provider";
import { cn } from "../../lib/cn";

type Props = {
  value: string; // YYYY-MM
  onChange: (value: string) => void;
  className?: string;
  ariaLabel?: string;
  max?: string;
};

export function MonthNavigator({
  value,
  onChange,
  className,
  ariaLabel = "Dashboard month",
  max,
}: Props) {
  const { lang } = useI18n();

  const [yearStr, monthStr] = (value || "").split("-");
  const year = parseInt(yearStr || `${new Date().getFullYear()}`, 10);
  const month = parseInt(monthStr || `${new Date().getMonth() + 1}`, 10);

  const currentDate = new Date(year, month - 1, 1);

  const formattedMonth = currentDate.toLocaleDateString(
    lang === "vi" ? "vi-VN" : lang === "ja" ? "ja-JP" : "en-US",
    {
      month: "long",
      year: "numeric",
    },
  );

  const handlePrev = () => {
    const prevDate = new Date(year, month - 2, 1);
    const newYear = prevDate.getFullYear();
    const newMonth = String(prevDate.getMonth() + 1).padStart(2, "0");
    onChange(`${newYear}-${newMonth}`);
  };

  const handleNext = () => {
    const nextDate = new Date(year, month, 1);
    const newYear = nextDate.getFullYear();
    const newMonth = String(nextDate.getMonth() + 1).padStart(2, "0");
    const nextVal = `${newYear}-${newMonth}`;
    if (max && nextVal > max) return;
    onChange(nextVal);
  };

  return (
    <div
      className={cn(
        "inline-flex shrink-0 items-center gap-0.5 rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-0.5 shadow-[var(--shadow-soft)] sm:gap-1 sm:p-1",
        className,
      )}
    >
      <button
        type="button"
        onClick={handlePrev}
        className="inline-flex h-7 w-7 items-center justify-center rounded-[8px] text-[var(--color-text-muted)] transition-colors hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] sm:h-8 sm:w-8"
        aria-label="Previous month"
      >
        <ChevronLeft className="h-4 w-4" />
      </button>

      <div className="relative inline-flex items-center px-1.5 py-0.5 sm:px-2 sm:py-1">
        <Calendar className="mr-1 h-3.5 w-3.5 shrink-0 text-[var(--color-text-muted)] sm:mr-1.5" />
        <span className="whitespace-nowrap text-xs font-semibold capitalize text-[var(--color-text-strong)] sm:text-sm">
          {formattedMonth}
        </span>
        <input
          type="month"
          value={value}
          max={max}
          onChange={(e) => {
            if (e.target.value) {
              if (max && e.target.value > max) return;
              onChange(e.target.value);
            }
          }}
          aria-label={ariaLabel}
          className="absolute inset-0 cursor-pointer opacity-0"
        />
      </div>

      <button
        type="button"
        onClick={handleNext}
        className="inline-flex h-7 w-7 items-center justify-center rounded-[8px] text-[var(--color-text-muted)] transition-colors hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] sm:h-8 sm:w-8"
        aria-label="Next month"
      >
        <ChevronRight className="h-4 w-4" />
      </button>
    </div>
  );
}
