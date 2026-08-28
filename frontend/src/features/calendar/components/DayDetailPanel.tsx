"use client";

import { ArrowLeftRight, Plus, Trash2 } from "lucide-react";
import { useMemo } from "react";
import { Button } from "../../../components/button";
import { formatMoney, formatNumberAmount } from "../../../lib/money-format";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import { EmptyState, LoadingState } from "../../../components/ui/empty-state";
import { TransactionRow } from "../../../components/ui/transaction-row";
import { cn } from "../../../lib/cn";

export type DayDetailItem = {
  id: string;
  type: "income" | "expense" | "transfer";
  accountId: string;
  accountName: string;
  toAccountId?: string;
  toAccountName?: string;
  categoryId?: string;
  categoryName?: string;
  amount: number;
  currency: string;
  txnDate: string;
  note?: string;
  postingStatus?: string;
};

type DayDetailPanelProps = {
  selectedDate: Date;
  locale: string;
  items: DayDetailItem[];
  income: number;
  expense: number;
  transferCount: number;
  net: number;
  loading: boolean;
  currency?: string;
  labels: {
    income: string;
    expense: string;
    transfer: string;
    net: string;
    txns: string;
    uncategorized: string;
    noTransactions: string;
    loading: string;
    hint: string;
    addLabel: string;
    editLabel: string;
    deleteLabel: string;
    transferLabel: string;
    dragToAnother: string;
  };
  onAdd: () => void;
  onSelect?: (item: DayDetailItem) => void;
  onEdit?: (item: DayDetailItem) => void;
  onDeleteRequest: (item: DayDetailItem) => void;
  onDragStart: (event: React.DragEvent<HTMLDivElement>, item: DayDetailItem) => void;
  className?: string;
};

function formatAmount(value: number, currency?: string, locale?: string) {
  return currency
    ? formatMoney(Number(value || 0), currency, { locale })
    : formatNumberAmount(Number(value || 0), { locale });
}

type CurrencySummary = {
  currency: string;
  income: number;
  expense: number;
  net: number;
};

function buildCurrencySummaries(items: DayDetailItem[], fallbackCurrency?: string): CurrencySummary[] {
  const map = new Map<string, CurrencySummary>();
  for (const item of items) {
    const itemCurrency = item.currency || fallbackCurrency || "VND";
    const existing = map.get(itemCurrency);
    if (item.type === "transfer") continue;
    const absAmount = Math.abs(item.amount);
    if (existing) {
      if (item.type === "income") existing.income += absAmount;
      if (item.type === "expense") existing.expense += absAmount;
    } else {
      map.set(itemCurrency, {
        currency: itemCurrency,
        income: item.type === "income" ? absAmount : 0,
        expense: item.type === "expense" ? absAmount : 0,
        net: 0,
      });
    }
  }
  return Array.from(map.values()).map((summary) => ({ ...summary, net: summary.income - summary.expense }));
}

export function DayDetailPanel({
  selectedDate,
  locale,
  items,
  income,
  expense,
  transferCount,
  net,
  loading,
  currency,
  labels,
  onAdd,
  onSelect,
  onEdit,
  onDeleteRequest,
  onDragStart,
  className,
}: DayDetailPanelProps) {
  const orderedItems = useMemo(
    () =>
      items
        .map((item, index) => ({ item, index }))
        .sort((a, b) => a.item.txnDate.localeCompare(b.item.txnDate) || a.index - b.index)
        .map(({ item }) => item),
    [items],
  );
  const currencySummaries = useMemo(() => buildCurrencySummaries(items, currency), [items, currency]);
  const hasSummary = currencySummaries.length > 0 || income > 0 || expense > 0 || transferCount > 0;
  const fallbackSummary =
    currencySummaries.length === 0 && (income > 0 || expense > 0)
      ? [{ currency: currency || "VND", income, expense, net }]
      : currencySummaries;
  const canShowNet =
    fallbackSummary.length === 1 && (fallbackSummary[0].income > 0 || fallbackSummary[0].expense > 0);

  return (
    <aside
      className={cn(
        "flex min-h-0 max-h-[calc(100dvh-2rem)] flex-col overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]",
        className,
      )}
    >
      <header className="sticky top-0 z-10 flex shrink-0 flex-wrap items-center justify-between gap-x-8 gap-y-2 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-4 py-3 md:px-6">
        <div className="flex items-baseline gap-3">
          <h3 className="title-md text-[var(--color-text-strong)]">
            {selectedDate.toLocaleDateString(locale, { weekday: "long", day: "numeric", month: "short" })}
          </h3>
          <span className="supporting-text text-[var(--color-text-muted)]">
            {items.length} {labels.txns}
          </span>
        </div>
        {hasSummary ? (
          <div data-ui="day-detail-summary" className="label-md flex flex-wrap items-center gap-3">
            {fallbackSummary.map((summary) => (
              <span key={summary.currency} className="inline-flex items-center gap-1.5">
                <span className="rounded-full bg-[var(--color-surface-muted)] px-1.5 py-0.5 text-[10px] font-bold tracking-wide text-[var(--color-text-muted)]">
                  {summary.currency}
                </span>
                {summary.income > 0 ? (
                  <span className="text-[var(--color-success-600)]">
                    +{formatAmount(summary.income, summary.currency, locale)}
                  </span>
                ) : null}
                {summary.expense > 0 ? (
                  <span className="text-[var(--color-error-700)]">
                    -{formatAmount(summary.expense, summary.currency, locale)}
                  </span>
                ) : null}
              </span>
            ))}
            {transferCount > 0 ? (
              <span className="inline-flex items-center gap-1 text-[var(--color-info-700)]">
                <ArrowLeftRight className="h-3.5 w-3.5" strokeWidth={2.25} />
                {transferCount}
              </span>
            ) : null}
            {canShowNet ? (
              <span className="text-[var(--color-text-muted)]">
                · {labels.net}{" "}
                <span
                  className={
                    fallbackSummary[0].net >= 0
                      ? "text-[var(--color-success-600)]"
                      : "text-[var(--color-error-700)]"
                  }
                >
                  {fallbackSummary[0].net >= 0 ? "+" : "-"}
                  {formatAmount(Math.abs(fallbackSummary[0].net), fallbackSummary[0].currency, locale)}
                </span>
              </span>
            ) : null}
          </div>
        ) : null}
      </header>

      {loading ? (
        <LoadingState variant="compact" label={labels.loading} />
      ) : items.length === 0 ? (
        <EmptyState
          variant="compact"
          title={labels.noTransactions}
          description={labels.hint}
          action={
            <Button
              type="button"
              variant="secondary"
              size="sm"
              onClick={onAdd}
            >
              <Plus className="mr-1 h-4 w-4" />
              {labels.addLabel}
            </Button>
          }
        />
      ) : (
        <div data-ui="day-detail-feed" className="min-h-0 flex-1 overflow-y-auto">
          {orderedItems.map((item, itemIdx) => {
            const amountPrefix = item.type === "income" ? "+" : item.type === "transfer" ? "" : "-";
            const TypeIcon = getTransactionTypeIcon(item.type);
            const title =
              item.note?.trim() ||
              (item.type === "transfer"
                ? item.toAccountName
                  ? `${item.accountName} → ${item.toAccountName}`
                  : labels.transferLabel
                : item.categoryName || labels.uncategorized);
            const subtitle =
              item.type === "transfer"
                ? item.note?.trim()
                  ? `${labels.transferLabel} · ${item.accountName}`
                  : `${labels.transferLabel} · ${item.accountName}`
                : `${item.categoryName || labels.uncategorized} · ${item.accountName}`;
            const itemCurrency = item.currency || currency;
            const formattedAmount = `${amountPrefix}${formatAmount(Math.abs(item.amount), itemCurrency, locale)}`;
            return (
              <div
                key={item.id}
                data-ui="day-detail-item"
                className={itemIdx > 0 ? "border-t border-[var(--color-border-subtle)]" : ""}
              >
                <TransactionRow
                  tone={item.type}
                  draggable
                  onDragStart={(event) => onDragStart(event as React.DragEvent<HTMLDivElement>, item)}
                  ariaLabel={`${title}, ${formattedAmount}`}
                  onActivate={() => (onSelect ?? onEdit)?.(item)}
                  leading={<TypeIcon className="h-4 w-4" strokeWidth={2.25} />}
                  title={title}
                  subtitle={subtitle}
                  amount={formattedAmount}
                  amountMeta={itemCurrency}
                  className="px-4 md:px-6"
                  actions={
                    <button
                      type="button"
                      onClick={() => onDeleteRequest(item)}
                      className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] opacity-100 transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-error-700)] md:opacity-0 md:group-hover:opacity-100 cursor-pointer"
                      aria-label={labels.deleteLabel}
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  }
                />
              </div>
            );
          })}
        </div>
      )}

      <div className="shrink-0 border-t border-[var(--color-border-subtle)] px-4 py-3 md:px-6">
        <Button type="button" variant="secondary" size="sm" fullWidth onClick={onAdd}>
          <Plus className="mr-1 h-4 w-4" />
          {labels.addLabel}
        </Button>
      </div>
    </aside>
  );
}
