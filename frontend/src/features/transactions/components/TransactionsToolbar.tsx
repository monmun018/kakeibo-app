"use client";

import { Button, buttonClassName } from "../../../components/ui/button";
import { TextField } from "../../../components/ui/field";
import { Surface } from "../../../components/ui/surface";
import { useRef } from "react";
import Link from "next/link";
import { Download, Search, SlidersHorizontal, Upload, X } from "lucide-react";
import { useDevice } from "../../../components/device-provider";
import { useI18n } from "../../../components/i18n-provider";
import { formatMoney } from "../../../lib/money-format";
import { summarizeVisibleTransactions } from "../transaction-list-presentation";
import type { Transaction, TransactionType } from "../model";

export type TransactionsToolbarProps = {
  historyInput: string;
  onHistoryInputChange: (value: string) => void;
  onSearchSubmit: () => void;
  onClearSearch: () => void;
  onOpenFilterModal: () => void;
  activeFilterCount: number;
  total: number;
  transactions: Transaction[];
  defaultLocale: string;
  hasActiveFilters: boolean;
  onResetAdvancedFilters: () => void;
  activeFilterChoice: "all" | "1m" | "3m" | "custom";
  activeFrom: string;
  activeTo: string;
  historyQuery: string;
  activeType: "" | TransactionType;
  activeAccountId: string;
  activeCategoryId: string;
  accountName: (id?: string) => string;
  categoryName: (id?: string) => string;
  onRemoveFilter: (filter: "date" | "query" | "type" | "account" | "category") => void;
  onClearAllFilters: () => void;
};

function ActiveFilterChip({
  label,
  editName = label,
  removeName = editName,
  onEdit,
  onRemove,
}: {
  label: string;
  editName?: string;
  removeName?: string;
  onEdit: () => void;
  onRemove: () => void;
}) {
  const { t } = useI18n();
  const removeLabel = t("transactions.filters.removeFilter", { name: removeName });
  return (
    <div className="inline-flex max-w-full items-center overflow-hidden rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)]">
      <button
        type="button"
        className="min-w-0 truncate py-2 pl-3 pr-2 hover:bg-[var(--color-surface-muted)] focus-visible:outline-2 focus-visible:-outline-offset-2"
        onClick={onEdit}
        title={t("transactions.filters.editFilter", { name: editName })}
      >
        {label}
      </button>
      <button
        type="button"
        onClick={onRemove}
        title={removeLabel}
        aria-label={removeLabel}
        className="flex size-9 shrink-0 items-center justify-center border-l border-[var(--color-border-subtle)] text-[var(--color-text-muted)] hover:bg-[var(--color-error-50)] hover:text-[var(--color-error-700)] focus-visible:outline-2 focus-visible:-outline-offset-2"
      >
        <X aria-hidden="true" className="size-3.5" />
      </button>
    </div>
  );
}

export function TransactionsToolbar({
  historyInput,
  onHistoryInputChange,
  onSearchSubmit,
  onClearSearch,
  onOpenFilterModal,
  activeFilterCount,
  total,
  transactions,
  defaultLocale,
  hasActiveFilters,
  onResetAdvancedFilters,
  activeFilterChoice,
  activeFrom,
  activeTo,
  historyQuery,
  activeType,
  activeAccountId,
  activeCategoryId,
  accountName,
  categoryName,
  onRemoveFilter,
  onClearAllFilters,
}: TransactionsToolbarProps) {
  const { t } = useI18n();
  const searchRef = useRef<HTMLInputElement>(null);
  const dateLabel =
    activeFilterChoice === "1m"
      ? t("filters.last1Month")
      : activeFilterChoice === "3m"
        ? t("filters.last3Months")
        : null;
  const isMobile = useDevice() === "mobile";
  const visibleSummaries = summarizeVisibleTransactions(transactions);

  return (
    <>
      <Surface padding="none" className="flex flex-wrap items-center justify-between gap-3 p-3 shadow-xs">
        <div className="flex min-w-0 max-w-2xl flex-1 flex-wrap items-center gap-2.5">
          <div className="relative min-w-0 basis-full sm:flex-1">
            <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--color-text-muted)]" />
            <TextField
              value={historyInput}
              onChange={(e) => {
                onHistoryInputChange(e.target.value);
                if (e.target.value === "") {
                  onClearSearch();
                }
              }}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  onSearchSubmit();
                }
              }}
              placeholder={t("transactions.search.placeholder")}
              ref={searchRef}
              className={historyInput ? "h-10 py-2 pl-10 pr-9" : "h-10 py-2 pl-10"}
            />
            {historyInput ? (
              <button
                type="button"
                onClick={onClearSearch}
                className="absolute right-2.5 top-1/2 -translate-y-1/2 flex h-6 w-6 items-center justify-center rounded-full text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition active:scale-95"
                title={t("transactions.buttons.clearSearch")}
                aria-label={t("transactions.buttons.clearSearch")}
              >
                <X className="h-3.5 w-3.5 stroke-[2.5]" />
              </button>
            ) : null}
          </div>
          <Button variant="secondary" type="button" onClick={onOpenFilterModal}>
            <SlidersHorizontal className="h-4 w-4" />
            {t("transactions.buttons.filter")}
            {activeFilterCount > 0 ? (
              <span className="inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-[var(--color-primary-600)] px-1.5 text-[11px] font-bold leading-none text-white">
                {activeFilterCount}
              </span>
            ) : null}
          </Button>
          <Link
            href="/tools/csv"
            aria-label={t("transactions.buttons.importCsv")}
            className={buttonClassName({ variant: "secondary", size: "md" })}
            title={t("transactions.buttons.importCsv")}
          >
            <Upload className="h-4 w-4" aria-hidden="true" />
            {isMobile ? null : <span>{t("transactions.buttons.importCsv")}</span>}
          </Link>
          <Link
            href="/tools/export"
            aria-label={t("transactions.buttons.exportData")}
            className={buttonClassName({ variant: "secondary", size: "md" })}
            title={t("transactions.buttons.exportData")}
          >
            <Download className="h-4 w-4" aria-hidden="true" />
            {isMobile ? null : <span>{t("transactions.buttons.exportData")}</span>}
          </Link>
        </div>

        <div
          data-testid="transaction-result-summary"
          className="flex flex-wrap items-center gap-x-5 gap-y-1 text-sm"
        >
          <span className="font-medium text-[var(--color-text-muted)]">
            {total} {t("transactions.list.countSuffix")}
          </span>
          {visibleSummaries.map((summary) => (
            <span key={summary.currency} className="inline-flex items-center gap-2 font-bold tabular-nums">
              {summary.income > 0 ? (
                <span className="text-[var(--color-success-600)]">
                  +{formatMoney(summary.income, summary.currency, { locale: defaultLocale })}
                </span>
              ) : null}
              {summary.expense > 0 ? (
                <span className="text-[var(--color-error-700)]">
                  -{formatMoney(summary.expense, summary.currency, { locale: defaultLocale })}
                </span>
              ) : null}
            </span>
          ))}
          {visibleSummaries.length > 0 ? (
            <span className="text-xs font-medium text-[var(--color-text-muted)]">
              {t("transactions.filters.scopeNotice")}
            </span>
          ) : null}
          {hasActiveFilters ? (
            <button
              type="button"
              onClick={onResetAdvancedFilters}
              className="font-semibold text-[var(--color-text-muted)] transition hover:text-[var(--color-text-base)] hover:underline"
            >
              {t("transactions.filters.reset")}
            </button>
          ) : null}
        </div>
      </Surface>

      {hasActiveFilters ? (
        <div
          data-testid="active-filter-chips"
          className="flex flex-wrap items-center gap-2"
          aria-label={t("transactions.filters.activeCount", { count: activeFilterCount })}
        >
          <span className="sr-only">
            {t("transactions.filters.activeCount", { count: activeFilterCount })}
          </span>
          {activeFilterChoice !== "all" || activeFrom || activeTo ? (
            <ActiveFilterChip
              label={dateLabel ?? `${activeFrom || "…"} – ${activeTo || "…"}`}
              removeName={dateLabel ?? t("filters.customRange")}
              onEdit={onOpenFilterModal}
              onRemove={() => onRemoveFilter("date")}
            />
          ) : null}
          {historyQuery.trim() ? (
            <ActiveFilterChip
              label={t("transactions.filters.searchQuery", { query: historyQuery.trim() })}
              editName={historyQuery.trim()}
              onEdit={() => searchRef.current?.focus()}
              onRemove={() => onRemoveFilter("query")}
            />
          ) : null}
          {activeType ? (
            <ActiveFilterChip
              label={t(`transactions.types.${activeType}`)}
              onEdit={onOpenFilterModal}
              onRemove={() => onRemoveFilter("type")}
            />
          ) : null}
          {activeAccountId ? (
            <ActiveFilterChip
              label={accountName(activeAccountId)}
              onEdit={onOpenFilterModal}
              onRemove={() => onRemoveFilter("account")}
            />
          ) : null}
          {activeCategoryId && activeType !== "transfer" ? (
            <ActiveFilterChip
              label={categoryName(activeCategoryId)}
              onEdit={onOpenFilterModal}
              onRemove={() => onRemoveFilter("category")}
            />
          ) : null}
          <button
            type="button"
            onClick={onClearAllFilters}
            className="inline-flex items-center rounded-full px-2 py-1 text-xs font-semibold text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)] hover:underline"
          >
            {t("transactions.filters.clearAll")}
          </button>
        </div>
      ) : null}
    </>
  );
}
