"use client";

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
  const isMobile = useDevice() === "mobile";
  const visibleSummaries = summarizeVisibleTransactions(transactions);

  return (
    <>
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-3 shadow-xs">
        <div className="flex flex-1 items-center gap-2.5 min-w-[260px] max-w-2xl">
          <div className="relative min-w-[160px] flex-1">
            <Search className="pointer-events-none absolute left-3.5 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--color-text-muted)]" />
            <input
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
              className={`h-10 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] pl-10 ${historyInput ? "pr-9" : "pr-3.5"} text-sm text-[var(--color-text-strong)] outline-none transition placeholder:text-[var(--color-text-muted)] focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]`}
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
          <button
            type="button"
            onClick={onOpenFilterModal}
            className="inline-flex h-10 shrink-0 items-center justify-center gap-2 rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 text-sm font-semibold text-[var(--color-text-base)] shadow-xs transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
          >
            <SlidersHorizontal className="h-4 w-4" />
            {t("transactions.buttons.filter")}
            {activeFilterCount > 0 ? (
              <span className="inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-[var(--color-primary-600)] px-1.5 text-[11px] font-bold leading-none text-white">
                {activeFilterCount}
              </span>
            ) : null}
          </button>
          <Link
            href="/tools/csv"
            aria-label={t("transactions.buttons.importCsv")}
            className="inline-flex h-10 shrink-0 items-center justify-center gap-2 rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3.5 text-sm font-semibold text-[var(--color-text-base)] shadow-xs transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
            title={t("transactions.buttons.importCsv")}
          >
            <Upload className="h-4 w-4" aria-hidden="true" />
            {isMobile ? null : <span>{t("transactions.buttons.importCsv")}</span>}
          </Link>
          <Link
            href="/tools/export"
            aria-label={t("transactions.buttons.exportData")}
            className="inline-flex h-10 shrink-0 items-center justify-center gap-2 rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3.5 text-sm font-semibold text-[var(--color-text-base)] shadow-xs transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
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
      </div>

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
            <div className="inline-flex items-center rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)] shadow-xs overflow-hidden transition hover:border-[var(--color-border-strong)]">
              <button
                type="button"
                onClick={onOpenFilterModal}
                className="inline-flex items-center pl-3 pr-2 py-1 hover:bg-[var(--color-surface-muted)] transition"
                title={t("transactions.filters.editFilter", {
                  name:
                    activeFilterChoice === "1m"
                      ? t("filters.last1Month")
                      : activeFilterChoice === "3m"
                        ? t("filters.last3Months")
                        : `${activeFrom || "…"} – ${activeTo || "…"}`,
                })}
              >
                {activeFilterChoice === "1m"
                  ? t("filters.last1Month")
                  : activeFilterChoice === "3m"
                    ? t("filters.last3Months")
                    : `${activeFrom || "…"} – ${activeTo || "…"}`}
              </button>
              <span className="w-px h-3.5 bg-[var(--color-border-default)] shrink-0" aria-hidden="true" />
              <button
                type="button"
                onClick={() => onRemoveFilter("date")}
                className="flex h-6 w-6 items-center justify-center text-[var(--color-text-muted)] hover:bg-red-500/10 hover:text-red-600 transition"
                aria-label={t("transactions.filters.removeFilter", {
                  name: t(
                    `filters.${activeFilterChoice === "1m" ? "last1Month" : activeFilterChoice === "3m" ? "last3Months" : "customRange"}`,
                  ),
                })}
                title={t("transactions.filters.removeFilter", {
                  name: t(
                    `filters.${activeFilterChoice === "1m" ? "last1Month" : activeFilterChoice === "3m" ? "last3Months" : "customRange"}`,
                  ),
                })}
              >
                <X className="h-3 w-3 stroke-[2.5]" />
              </button>
            </div>
          ) : null}
          {historyQuery.trim() ? (
            <div className="inline-flex items-center rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)] shadow-xs overflow-hidden transition hover:border-[var(--color-border-strong)]">
              <button
                type="button"
                onClick={() => {
                  const inputEl = document.querySelector<HTMLInputElement>(
                    'input[placeholder*="' + t("transactions.search.placeholder") + '"]',
                  );
                  inputEl?.focus();
                }}
                className="inline-flex items-center pl-3 pr-2 py-1 hover:bg-[var(--color-surface-muted)] transition"
                title={t("transactions.filters.editFilter", { name: historyQuery.trim() })}
              >
                {t("transactions.filters.searchQuery", { query: historyQuery.trim() })}
              </button>
              <span className="w-px h-3.5 bg-[var(--color-border-default)] shrink-0" aria-hidden="true" />
              <button
                type="button"
                onClick={() => onRemoveFilter("query")}
                className="flex h-6 w-6 items-center justify-center text-[var(--color-text-muted)] hover:bg-red-500/10 hover:text-red-600 transition"
                aria-label={t("transactions.filters.removeFilter", { name: historyQuery.trim() })}
                title={t("transactions.filters.removeFilter", { name: historyQuery.trim() })}
              >
                <X className="h-3 w-3 stroke-[2.5]" />
              </button>
            </div>
          ) : null}
          {activeType ? (
            <div className="inline-flex items-center rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)] shadow-xs overflow-hidden transition hover:border-[var(--color-border-strong)]">
              <button
                type="button"
                onClick={onOpenFilterModal}
                className="inline-flex items-center pl-3 pr-2 py-1 hover:bg-[var(--color-surface-muted)] transition"
                title={t("transactions.filters.editFilter", { name: t(`transactions.types.${activeType}`) })}
              >
                {t(`transactions.types.${activeType}`)}
              </button>
              <span className="w-px h-3.5 bg-[var(--color-border-default)] shrink-0" aria-hidden="true" />
              <button
                type="button"
                onClick={() => onRemoveFilter("type")}
                className="flex h-6 w-6 items-center justify-center text-[var(--color-text-muted)] hover:bg-red-500/10 hover:text-red-600 transition"
                aria-label={t("transactions.filters.removeFilter", {
                  name: t(`transactions.types.${activeType}`),
                })}
                title={t("transactions.filters.removeFilter", {
                  name: t(`transactions.types.${activeType}`),
                })}
              >
                <X className="h-3 w-3 stroke-[2.5]" />
              </button>
            </div>
          ) : null}
          {activeAccountId ? (
            <div className="inline-flex items-center rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)] shadow-xs overflow-hidden transition hover:border-[var(--color-border-strong)]">
              <button
                type="button"
                onClick={onOpenFilterModal}
                className="inline-flex items-center pl-3 pr-2 py-1 hover:bg-[var(--color-surface-muted)] transition"
                title={t("transactions.filters.editFilter", { name: accountName(activeAccountId) })}
              >
                {accountName(activeAccountId)}
              </button>
              <span className="w-px h-3.5 bg-[var(--color-border-default)] shrink-0" aria-hidden="true" />
              <button
                type="button"
                onClick={() => onRemoveFilter("account")}
                className="flex h-6 w-6 items-center justify-center text-[var(--color-text-muted)] hover:bg-red-500/10 hover:text-red-600 transition"
                aria-label={t("transactions.filters.removeFilter", { name: accountName(activeAccountId) })}
                title={t("transactions.filters.removeFilter", { name: accountName(activeAccountId) })}
              >
                <X className="h-3 w-3 stroke-[2.5]" />
              </button>
            </div>
          ) : null}
          {activeCategoryId && activeType !== "transfer" ? (
            <div className="inline-flex items-center rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-base)] shadow-xs overflow-hidden transition hover:border-[var(--color-border-strong)]">
              <button
                type="button"
                onClick={onOpenFilterModal}
                className="inline-flex items-center pl-3 pr-2 py-1 hover:bg-[var(--color-surface-muted)] transition"
                title={t("transactions.filters.editFilter", { name: categoryName(activeCategoryId) })}
              >
                {categoryName(activeCategoryId)}
              </button>
              <span className="w-px h-3.5 bg-[var(--color-border-default)] shrink-0" aria-hidden="true" />
              <button
                type="button"
                onClick={() => onRemoveFilter("category")}
                className="flex h-6 w-6 items-center justify-center text-[var(--color-text-muted)] hover:bg-red-500/10 hover:text-red-600 transition"
                aria-label={t("transactions.filters.removeFilter", { name: categoryName(activeCategoryId) })}
                title={t("transactions.filters.removeFilter", { name: categoryName(activeCategoryId) })}
              >
                <X className="h-3 w-3 stroke-[2.5]" />
              </button>
            </div>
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
