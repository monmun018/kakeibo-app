"use client";

import { ArrowLeftRight, Plus, Trash2 } from "lucide-react";
import { useMemo } from "react";
import { Button } from "../../../components/button";
import { formatMoney, formatNumberAmount } from "../../../lib/money-format";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import { EmptyState, LoadingState } from "../../../components/ui/empty-state";
import { TransactionRow } from "../../../components/ui/transaction-row";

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
};

function formatAmount(value: number, currency?: string) {
  return currency ? formatMoney(Number(value || 0), currency) : formatNumberAmount(Number(value || 0));
}

type Group = {
  key: string;
  label: string;
  total: number;
  items: DayDetailItem[];
};

function buildGroups(items: DayDetailItem[], uncategorizedLabel: string, transferLabel: string): Group[] {
  const map = new Map<string, Group>();
  for (const item of items) {
    let key: string;
    let label: string;
    if (item.type === "transfer") {
      key = "__transfer__";
      label = transferLabel;
    } else {
      key = item.categoryId || "__uncategorized__";
      label = item.categoryName || uncategorizedLabel;
    }
    const existing = map.get(key);
    const absAmount = Math.abs(item.amount);
    const signedTotal = item.type === "income" ? absAmount : item.type === "expense" ? -absAmount : 0;
    if (existing) {
      existing.total += signedTotal;
      existing.items.push(item);
    } else {
      map.set(key, { key, label, total: signedTotal, items: [item] });
    }
  }
  return Array.from(map.values()).sort((a, b) => Math.abs(b.total) - Math.abs(a.total));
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
}: DayDetailPanelProps) {
  const hasSummary = income > 0 || expense > 0 || transferCount > 0;
  const groups = useMemo(
    () => buildGroups(items, labels.uncategorized, labels.transferLabel),
    [items, labels.uncategorized, labels.transferLabel],
  );

  return (
    <aside className="overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
      <header className="flex flex-wrap items-center justify-between gap-x-8 gap-y-2 border-b border-[var(--color-border-subtle)] px-4 py-3 md:px-6">
        <div className="flex items-baseline gap-3">
          <h3 className="title-md text-[var(--color-text-strong)]">
            {selectedDate.toLocaleDateString(locale, { weekday: "long", day: "numeric", month: "short" })}
          </h3>
          <span className="supporting-text text-[var(--color-text-muted)]">
            {items.length} {labels.txns}
          </span>
        </div>
        {hasSummary ? (
          <div className="label-md flex flex-wrap items-center gap-3">
            {income > 0 ? (
              <span className="text-[var(--color-success-600)]">+{formatAmount(income, currency)}</span>
            ) : null}
            {expense > 0 ? (
              <span className="text-[var(--color-error-700)]">-{formatAmount(expense, currency)}</span>
            ) : null}
            {transferCount > 0 ? (
              <span className="inline-flex items-center gap-1 text-[var(--color-info-700)]">
                <ArrowLeftRight className="h-3.5 w-3.5" strokeWidth={2.25} />
                {transferCount}
              </span>
            ) : null}
            {income > 0 || expense > 0 ? (
              <span className="text-[var(--color-text-muted)]">
                · {labels.net}{" "}
                <span
                  className={net >= 0 ? "text-[var(--color-success-600)]" : "text-[var(--color-error-700)]"}
                >
                  {net >= 0 ? "+" : "-"}
                  {formatAmount(Math.abs(net), currency)}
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
            <button
              type="button"
              onClick={onAdd}
              className="label-lg inline-flex h-10 items-center gap-2 rounded-[12px] bg-[var(--color-primary-800)] px-4 text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--color-primary-900)]"
            >
              <Plus className="h-4 w-4" />
              {labels.addLabel}
            </button>
          }
        />
      ) : (
        <div>
          {groups.map((group, groupIdx) => (
            <section
              key={group.key}
              className={groupIdx > 0 ? "border-t border-[var(--color-border-subtle)]" : ""}
            >
              <header className="flex items-baseline justify-between bg-[var(--color-surface-muted)]/40 px-4 py-2 md:px-6">
                <p className="label-sm uppercase tracking-[var(--tracking-label)] text-[var(--color-text-muted)]">
                  {group.label}
                </p>
                <p
                  className={`label-md tabular-nums ${
                    group.total > 0
                      ? "text-[var(--color-success-600)]"
                      : group.total < 0
                        ? "text-[var(--color-error-700)]"
                        : "text-[var(--color-text-muted)]"
                  }`}
                >
                  {group.total > 0 ? "+" : group.total < 0 ? "-" : ""}
                  {formatAmount(Math.abs(group.total), currency)}
                </p>
              </header>
              <div>
                {group.items.map((item, itemIdx) => {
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
                  const formattedAmount = `${amountPrefix}${formatAmount(Math.abs(item.amount), itemCurrency)}`;
                  return (
                    <TransactionRow
                      key={item.id}
                      tone={item.type}
                      draggable
                      onDragStart={(event) => onDragStart(event as React.DragEvent<HTMLDivElement>, item)}
                      ariaLabel={`${title}, ${formattedAmount}`}
                      onActivate={() => (onSelect ?? onEdit)?.(item)}
                      leading={<TypeIcon className="h-4 w-4" strokeWidth={2.25} />}
                      title={title}
                      subtitle={subtitle}
                      amount={formattedAmount}
                      amountMeta={item.currency}
                      className={`px-4 md:px-6 ${itemIdx > 0 ? "border-t border-[var(--color-border-subtle)]" : ""}`}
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
                  );
                })}
              </div>
            </section>
          ))}
        </div>
      )}

      <div className="border-t border-[var(--color-border-subtle)] px-4 py-3 md:px-6">
        <Button type="button" variant="secondary" size="sm" fullWidth onClick={onAdd}>
          <Plus className="mr-1 h-4 w-4" />
          {labels.addLabel}
        </Button>
      </div>
    </aside>
  );
}
