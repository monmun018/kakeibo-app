"use client";

import { Popover, Transition } from "@headlessui/react";
import { Calendar, ChevronDown, ChevronLeft, ChevronRight } from "lucide-react";
import { Fragment, useMemo, useState } from "react";
import { cn } from "../../lib/cn";
import { useI18n } from "../i18n-provider";

type Props = {
  value: string; // YYYY-MM
  onChange: (value: string) => void;
  className?: string;
  ariaLabel?: string;
  max?: string;
};

type MonthYearPickerPanelProps = {
  currentYear: number;
  currentMonthIdx: number;
  monthShortNames: string[];
  onPick: (year: number, monthIdx: number) => void;
  locale: string;
  max?: string;
};

function MonthYearPickerPanel({
  currentYear,
  currentMonthIdx,
  monthShortNames,
  onPick,
  locale,
  max,
}: MonthYearPickerPanelProps) {
  const [viewYear, setViewYear] = useState(currentYear);
  const today = new Date();
  const thisYear = today.getFullYear();
  const thisMonthIdx = today.getMonth();
  const yearLabel = new Date(viewYear, 0, 1).toLocaleDateString(locale, { year: "numeric" });

  return (
    <div className="p-3">
      <div className="mb-2.5 flex items-center justify-between">
        <button
          type="button"
          aria-label={String(viewYear - 1)}
          onClick={() => setViewYear((y) => y - 1)}
          className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
        >
          <ChevronLeft className="h-4 w-4" />
        </button>
        <p className="text-[14px] font-bold text-[var(--color-text-strong)]">
          {yearLabel}
        </p>
        <button
          type="button"
          aria-label={String(viewYear + 1)}
          onClick={() => setViewYear((y) => y + 1)}
          className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
        >
          <ChevronRight className="h-4 w-4" />
        </button>
      </div>

      <div className="grid grid-cols-3 gap-1.5">
        {monthShortNames.map((name, idx) => {
          const monthKey = `${viewYear}-${String(idx + 1).padStart(2, "0")}`;
          const isSelected = viewYear === currentYear && idx === currentMonthIdx;
          const isThisMonth = viewYear === thisYear && idx === thisMonthIdx;
          const isDisabled = Boolean(max && monthKey > max);

          return (
            <button
              key={name}
              type="button"
              disabled={isDisabled}
              onClick={() => onPick(viewYear, idx)}
              className={cn(
                "inline-flex h-10 items-center justify-center rounded-[10px] text-[13px] font-semibold transition",
                isSelected
                  ? "bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-white shadow-[var(--shadow-button-primary)]"
                  : isThisMonth
                    ? "border border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)] dark:border-[var(--color-primary-700)] dark:bg-[var(--color-primary-950)] dark:text-[var(--color-primary-200)]"
                    : "text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]",
                isDisabled && "cursor-not-allowed opacity-40 hover:bg-transparent",
              )}
            >
              {name}
            </button>
          );
        })}
      </div>
    </div>
  );
}

export function MonthNavigator({
  value,
  onChange,
  className,
  ariaLabel = "Dashboard month",
  max,
}: Props) {
  const { lang } = useI18n();
  const locale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";

  const [yearStr, monthStr] = (value || "").split("-");
  const year = parseInt(yearStr || `${new Date().getFullYear()}`, 10);
  const month = parseInt(monthStr || `${new Date().getMonth() + 1}`, 10);

  const currentDate = new Date(year, month - 1, 1);

  const formattedMonth = currentDate.toLocaleDateString(locale, {
    month: "long",
    year: "numeric",
  });

  const monthShortNames = useMemo(() => {
    const formatter = new Intl.DateTimeFormat(locale, { month: "short" });
    return Array.from({ length: 12 }, (_, i) => formatter.format(new Date(2026, i, 1)));
  }, [locale]);

  return (
    <Popover className={cn("relative inline-flex shrink-0", className)}>
      {({ close }) => (
        <>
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
            className="sr-only"
            tabIndex={-1}
          />
          <Popover.Button
            className="inline-flex h-9 sm:h-10 items-center gap-1.5 rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-2.5 sm:px-3 text-xs sm:text-sm font-semibold capitalize text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)] focus:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
          >
            <Calendar className="h-3.5 w-3.5 shrink-0 text-[var(--color-text-muted)] sm:h-4 sm:w-4" />
            <span className="whitespace-nowrap">{formattedMonth}</span>
            <ChevronDown className="h-3.5 w-3.5 shrink-0 text-[var(--color-text-muted)]" />
          </Popover.Button>

          <Transition
            as={Fragment}
            enter="transition ease-out duration-100"
            enterFrom="transform opacity-0 scale-95"
            enterTo="transform opacity-100 scale-100"
            leave="transition ease-in duration-75"
            leaveFrom="transform opacity-100 scale-100"
            leaveTo="transform opacity-0 scale-95"
          >
            <Popover.Panel className="absolute left-1/2 z-30 mt-2 w-72 -translate-x-1/2 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-raised)]">
              <MonthYearPickerPanel
                currentYear={year}
                currentMonthIdx={month - 1}
                monthShortNames={monthShortNames}
                locale={locale}
                max={max}
                onPick={(pickedYear, pickedMonthIdx) => {
                  const newMonth = String(pickedMonthIdx + 1).padStart(2, "0");
                  const nextVal = `${pickedYear}-${newMonth}`;
                  if (max && nextVal > max) return;
                  onChange(nextVal);
                  close();
                }}
              />
            </Popover.Panel>
          </Transition>
        </>
      )}
    </Popover>
  );
}
