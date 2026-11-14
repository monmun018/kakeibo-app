"use client";

import { Button } from "../../../components/button";
import { useI18n } from "../../../components/i18n-provider";
import { toDateKey } from "../../../lib/date-utils";
import type { Account } from "../../accounts";
import type { Category } from "../../categories";
import {
  type CalendarTypeFilter,
  type CalendarViewMode,
  formatCalendarAmount,
  todayKey,
} from "../calendar-helpers";
import type { CalendarDayAggregate } from "../model";
import { CalendarDayCell } from "./CalendarDayCell";
import { CalendarWeekRow } from "./CalendarWeekRow";

export type CalendarFilterBarProps = {
  viewMode: CalendarViewMode;
  onViewModeChange: (mode: CalendarViewMode) => void;
  accountId: string;
  onAccountIdChange: (accountId: string) => void;
  type: CalendarTypeFilter;
  onTypeChange: (type: CalendarTypeFilter) => void;
  categoryId: string;
  onCategoryIdChange: (categoryId: string) => void;
  accounts: Account[];
  categoryOptions: Category[];
  onClearFilters: () => void;
  monthTotals: { income: number; expense: number; count: number };
  calendarCurrency?: string;
};

export function CalendarFilterBar({
  viewMode,
  onViewModeChange,
  accountId,
  onAccountIdChange,
  type,
  onTypeChange,
  categoryId,
  onCategoryIdChange,
  accounts,
  categoryOptions,
  onClearFilters,
  monthTotals,
  calendarCurrency,
}: CalendarFilterBarProps) {
  const { t } = useI18n();

  return (
    <div className="flex flex-wrap items-center justify-between gap-3 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-3 shadow-[var(--shadow-soft)]">
      <div className="flex flex-wrap items-center gap-2">
        <div className="inline-flex rounded-[10px] bg-[var(--color-bg-subtle)] p-0.5">
          {(["month", "week", "day"] as const).map((mode) => (
            <button
              key={mode}
              type="button"
              onClick={() => onViewModeChange(mode)}
              className={`rounded-[8px] px-2.5 py-1 text-xs font-semibold transition ${
                viewMode === mode
                  ? "bg-white text-[var(--color-text-strong)] shadow-xs"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
              }`}
            >
              {t(`calendar.view.${mode}`)}
            </button>
          ))}
        </div>

        <select
          value={accountId}
          onChange={(e) => onAccountIdChange(e.target.value)}
          className="h-9 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[13px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
        >
          <option value="">{t("calendar.filters.allAccounts")}</option>
          {accounts.map((acct) => (
            <option key={acct.id} value={acct.id}>
              {acct.name}
            </option>
          ))}
        </select>

        <select
          value={type}
          onChange={(e) => onTypeChange(e.target.value as CalendarTypeFilter)}
          className="h-9 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[13px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
        >
          <option value="">{t("calendar.filters.allTypes")}</option>
          <option value="expense">{t("calendar.type.expense")}</option>
          <option value="income">{t("calendar.type.income")}</option>
          <option value="transfer">{t("calendar.type.transfer")}</option>
        </select>

        <select
          value={categoryId}
          onChange={(e) => onCategoryIdChange(e.target.value)}
          disabled={type === "transfer"}
          className="h-9 rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-[13px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)] disabled:opacity-50"
        >
          <option value="">{t("calendar.filters.allCategories")}</option>
          {categoryOptions.map((cat) => (
            <option key={cat.id} value={cat.id}>
              {cat.name}
            </option>
          ))}
        </select>

        {(accountId || type || categoryId) && (
          <Button type="button" variant="ghost" size="sm" onClick={onClearFilters}>
            {t("calendar.filters.clear")}
          </Button>
        )}
      </div>

      <div className="ml-auto flex items-center gap-4 text-[13px] font-bold">
        {monthTotals.income > 0 ? (
          <span className="text-[var(--color-success-600)]">
            +{formatCalendarAmount(monthTotals.income, calendarCurrency)}
          </span>
        ) : null}
        {monthTotals.expense > 0 ? (
          <span className="text-[var(--color-error-700)]">
            -{formatCalendarAmount(monthTotals.expense, calendarCurrency)}
          </span>
        ) : null}
        <span className="text-[12px] font-medium text-[var(--color-text-muted)]">
          {monthTotals.count} {t("calendar.labels.txns")}
        </span>
      </div>
    </div>
  );
}

export type CalendarMonthSectionProps = {
  weekdayLabels: string[];
  monthLoading: boolean;
  gridDates: Date[];
  monthData: Record<string, CalendarDayAggregate>;
  currentMonth: Date;
  selectedDate: string;
  topExpenseDates: Set<string>;
  dragOverDate: string | null;
  setDragOverDate: (dateKey: string | null) => void;
  calendarCurrency?: string;
  locale: string;
  onSelectDay: (dateKey: string) => void;
  onAddWithDate: (dateKey: string) => void;
  onMoveTxnDate: (txnId: string, toDate: string) => Promise<boolean>;
};

export function CalendarMonthSection({
  weekdayLabels,
  monthLoading,
  gridDates,
  monthData,
  currentMonth,
  selectedDate,
  topExpenseDates,
  dragOverDate,
  setDragOverDate,
  calendarCurrency,
  locale,
  onSelectDay,
  onAddWithDate,
  onMoveTxnDate,
}: CalendarMonthSectionProps) {
  const { t } = useI18n();
  const currentTodayKey = todayKey();

  return (
    <section className="min-w-0 overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
      <div className="grid min-w-0 grid-cols-7 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/50 text-center">
        {weekdayLabels.map((name) => (
          <div
            key={name}
            className="py-2.5 text-[11px] font-bold uppercase tracking-[0.08em] text-[var(--color-text-muted)]"
          >
            {name}
          </div>
        ))}
      </div>

      {monthLoading ? (
        <div className="p-12 text-center text-[13px] text-[var(--color-text-muted)]">
          {t("calendar.loading.month")}
        </div>
      ) : (
        <div data-ui="calendar-month-grid" className="grid min-w-0 grid-cols-7">
          {gridDates.map((date, index) => {
            const dateKey = toDateKey(date);
            const agg = monthData[dateKey];
            const isCurrent = date.getMonth() === currentMonth.getMonth();
            const isSelected = dateKey === selectedDate;
            const isTodayDate = dateKey === currentTodayKey;
            const isTopExp = topExpenseDates.has(dateKey);
            const isIncomePos = (agg?.incomeTotal || 0) > (agg?.expenseTotal || 0);

            const totalCells = gridDates.length;
            const isFirstCol = index % 7 === 0;
            const isLastCol = index % 7 === 6;
            const isLastRow = index >= totalCells - 7;
            const isBottomLeft = isLastRow && isFirstCol;
            const isBottomRight = isLastRow && isLastCol;

            return (
              <CalendarDayCell
                key={dateKey}
                date={date}
                dateKey={dateKey}
                aggregate={agg}
                isCurrentMonth={isCurrent}
                isToday={isTodayDate}
                isSelected={isSelected}
                isTopExpense={isTopExp}
                isIncomePositive={isIncomePos}
                isDragOver={dragOverDate === dateKey}
                isBottomLeft={isBottomLeft}
                isBottomRight={isBottomRight}
                isLastRow={isLastRow}
                isLastCol={isLastCol}
                currency={calendarCurrency}
                locale={locale}
                ariaLabel={`${date.toLocaleDateString(locale, { month: "long", day: "numeric" })}, ${agg?.expenseCount ?? 0} ${t("calendar.type.expense")}, ${agg?.incomeCount ?? 0} ${t("calendar.type.income")}`}
                addLabel={t("nav.addTransaction")}
                onSelect={() => onSelectDay(dateKey)}
                onAdd={() => onAddWithDate(dateKey)}
                onDragOver={(e) => {
                  e.preventDefault();
                  setDragOverDate(dateKey);
                }}
                onDragLeave={() => setDragOverDate(null)}
                onDrop={async (e) => {
                  e.preventDefault();
                  setDragOverDate(null);
                  const raw = e.dataTransfer.getData("application/kakeibo-txn");
                  if (!raw) return;
                  try {
                    const payload = JSON.parse(raw);
                    if (payload?.id && payload?.fromDate !== dateKey) {
                      await onMoveTxnDate(payload.id, dateKey);
                    }
                  } catch {
                    // ignore invalid payloads
                  }
                }}
                onKeyDown={(e) => {
                  if (e.key === "Enter" || e.key === " ") {
                    e.preventDefault();
                    onSelectDay(dateKey);
                  }
                }}
              />
            );
          })}
        </div>
      )}
    </section>
  );
}

export type CalendarWeekSectionProps = {
  weekDates: Date[];
  weekAggregates: Array<{
    date: Date;
    key: string;
    income: number;
    expense: number;
    net: number;
    count: number;
  }>;
  weekTotals: { income: number; expense: number; count: number };
  weekNet: number;
  weekAvgExpense: number;
  weekMaxExpense: number;
  topExpenseDayKey: string | null;
  weekdayLabels: string[];
  selectedDate: string;
  calendarCurrency?: string;
  locale: string;
  onSelectDay: (dateKey: string) => void;
};

export function CalendarWeekSection({
  weekDates,
  weekAggregates,
  weekTotals,
  weekNet,
  weekAvgExpense,
  weekMaxExpense,
  topExpenseDayKey,
  weekdayLabels,
  selectedDate,
  calendarCurrency,
  locale,
  onSelectDay,
}: CalendarWeekSectionProps) {
  const { t } = useI18n();
  const currentTodayKey = todayKey();

  return (
    <section className="overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
      <header className="flex flex-wrap items-center justify-between gap-4 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/50 px-4 py-3 md:px-6">
        <div>
          <h3 className="title-md text-[var(--color-text-strong)]">
            {weekDates[0].toLocaleDateString(locale, { month: "short", day: "numeric" })} -{" "}
            {weekDates[6].toLocaleDateString(locale, { month: "short", day: "numeric" })}
          </h3>
          <p className="supporting-text mt-0.5 text-[var(--color-text-muted)]">
            {weekTotals.count} {t("calendar.labels.txns")} · {t("calendar.labels.net")}{" "}
            <span
              className={weekNet >= 0 ? "text-[var(--color-success-600)]" : "text-[var(--color-error-700)]"}
            >
              {weekNet >= 0 ? "+" : "-"}
              {formatCalendarAmount(Math.abs(weekNet), calendarCurrency)}
            </span>
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-4 text-[12px] font-bold">
          {weekTotals.income > 0 ? (
            <span className="text-[var(--color-success-600)]">
              +{formatCalendarAmount(weekTotals.income, calendarCurrency)}
            </span>
          ) : null}
          {weekTotals.expense > 0 ? (
            <span className="text-[var(--color-error-700)]">
              -{formatCalendarAmount(weekTotals.expense, calendarCurrency)}
            </span>
          ) : null}
          <span className="font-normal text-[var(--color-text-muted)]">
            Avg/day: -{formatCalendarAmount(weekAvgExpense, calendarCurrency)}
          </span>
        </div>
      </header>

      <div>
        {weekAggregates.map((day, idx) => {
          const weekdayLabel = weekdayLabels[day.date.getDay()];
          const isSelected = day.key === selectedDate;
          const isTodayDate = day.key === currentTodayKey;
          const barWidth =
            weekMaxExpense > 0 ? Math.min(100, Math.round((day.expense / weekMaxExpense) * 100)) : 0;
          const isTopExp = topExpenseDayKey === day.key;

          return (
            <CalendarWeekRow
              key={day.key}
              date={day.date}
              dateKey={day.key}
              weekdayLabel={weekdayLabel}
              income={day.income}
              expense={day.expense}
              count={day.count}
              barWidth={barWidth}
              showBar={weekMaxExpense > 0}
              isSelected={isSelected}
              isToday={isTodayDate}
              isTopExpense={isTopExp}
              isFirst={idx === 0}
              isLast={idx === weekAggregates.length - 1}
              hasDivider={idx > 0}
              txnsLabel={t("calendar.labels.txns")}
              currency={calendarCurrency}
              onSelect={() => onSelectDay(day.key)}
            />
          );
        })}
      </div>
    </section>
  );
}
