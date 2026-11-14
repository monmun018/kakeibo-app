"use client";

import { ChevronLeft, ChevronRight, Trash2 } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";
import { TransactionRow } from "../../../components/ui/transaction-row";
import { parseDateKey } from "../../../lib/date-utils";
import { formatMoney } from "../../../lib/money-format";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import type { Transaction } from "../model";
import { getPostingStatusLabel, summarizeVisibleTransactions } from "../transaction-list-presentation";
import { ConvertedTransferBadge } from "./ConvertedTransferBadge";
import { TransactionSourceBadge } from "./TransactionSourceBadge";

export type TransactionsFeedListProps = {
  groupedTransactions: Array<[string, Transaction[]]>;
  dateGroupLabel: (dateKey: string) => string;
  defaultLocale: string;
  accountName: (id?: string) => string;
  categoryName: (id?: string) => string;
  accountCurrency: (id?: string) => string;
  onActivateTransaction: (txn: Transaction) => void;
  onRequestDelete: (txn: Transaction) => void;
  total: number;
  page: number;
  totalPages: number;
  pageSize: number;
  loading: boolean;
  onPreviousPage: () => void;
  onNextPage: () => void;
};

export function TransactionsFeedList({
  groupedTransactions,
  dateGroupLabel,
  defaultLocale,
  accountName,
  categoryName,
  accountCurrency,
  onActivateTransaction,
  onRequestDelete,
  total,
  page,
  totalPages,
  pageSize,
  loading,
  onPreviousPage,
  onNextPage,
}: TransactionsFeedListProps) {
  const { t } = useI18n();

  return (
    <>
      <div className="overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
        {groupedTransactions.map(([dateKey, items], groupIndex) => (
          <section key={dateKey}>
            <div
              className={`flex items-center justify-between px-4 pb-2 pt-4 md:px-6 ${groupIndex > 0 ? "border-t border-[var(--color-border-subtle)]" : ""}`}
            >
              <div>
                <p className="label-lg text-[var(--color-text-muted)]">{dateGroupLabel(dateKey)}</p>
                <p className="supporting-text mt-0.5 text-[var(--color-text-muted)]">
                  {t("transactions.list.countLabel", { count: items.length })}
                </p>
              </div>
              <div className="flex flex-wrap justify-end gap-x-3 gap-y-1 text-[13px] font-bold">
                {summarizeVisibleTransactions(items).map((summary) => (
                  <span key={summary.currency} className="inline-flex items-center gap-2 tabular-nums">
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
              </div>
            </div>

            <div>
              {items.map((txn) => {
                const fromAcc = accountName(txn.accountId);
                const toAcc = accountName(txn.toAccountId);
                const transferDirection = `${fromAcc} → ${toAcc}`;
                const title =
                  txn.note?.trim() ||
                  txn.counterpartyName?.trim() ||
                  (txn.type === "transfer" ? transferDirection : categoryName(txn.categoryId));

                const postingStatusLabel = getPostingStatusLabel(txn.postingStatus, {
                  posted: t("transactions.review.statusPosted") || "Posted",
                  pending: t("transactions.review.statusPending") || "Pending",
                });

                const isConvertedTransfer = txn.originKind === "account_deletion_transfer";
                const originDirectionText = isConvertedTransfer
                  ? txn.originTransferDirection === "in"
                    ? t("transactions.convertedTransfer.fromDeletedWallet", {
                        name: txn.originAccountName || "—",
                      })
                    : t("transactions.convertedTransfer.toDeletedWallet", {
                        name: txn.originAccountName || "—",
                      })
                  : null;

                const subtitle =
                  txn.type === "transfer"
                    ? (title === transferDirection
                        ? [t("transactions.types.transfer"), postingStatusLabel]
                        : [t("transactions.types.transfer"), transferDirection, postingStatusLabel]
                      )
                        .filter(Boolean)
                        .join(" · ")
                    : isConvertedTransfer
                      ? [originDirectionText, accountName(txn.accountId), postingStatusLabel]
                          .filter(Boolean)
                          .join(" · ")
                      : [categoryName(txn.categoryId), accountName(txn.accountId), postingStatusLabel]
                          .filter(Boolean)
                          .join(" · ");

                const amountPrefix = txn.type === "income" ? "+" : txn.type === "transfer" ? "" : "-";
                const TypeIcon = getTransactionTypeIcon(txn.type);
                const itemCurrency = txn.currency || accountCurrency(txn.accountId) || "VND";
                const formattedSignedAmount = `${amountPrefix}${formatMoney(
                  Math.abs(txn.amount ?? 0),
                  itemCurrency,
                  { locale: defaultLocale },
                )}`;

                return (
                  <TransactionRow
                    key={txn.transactionId}
                    tone={txn.type}
                    leading={<TypeIcon className="h-5 w-5" strokeWidth={2.25} />}
                    title={title}
                    badge={
                      <div className="inline-flex items-center gap-1.5">
                        <TransactionSourceBadge source={txn.source} />
                        <ConvertedTransferBadge
                          originKind={txn.originKind}
                          originTransferDirection={txn.originTransferDirection}
                          originAccountName={txn.originAccountName}
                        />
                      </div>
                    }
                    subtitle={subtitle}
                    amount={formattedSignedAmount}
                    amountMeta={
                      txn.txnDate ? parseDateKey(txn.txnDate).toLocaleDateString(defaultLocale) : "—"
                    }
                    ariaLabel={t("transactions.review.openItem", {
                      title,
                      amount: formattedSignedAmount,
                    })}
                    onActivate={() => onActivateTransaction(txn)}
                    className="border-b border-[var(--color-border-subtle)] px-4 last:border-b-0 md:px-6"
                    actions={
                      <button
                        type="button"
                        onClick={() => onRequestDelete(txn)}
                        className="inline-flex h-8 w-8 items-center justify-center rounded-[8px] text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-error-700)]"
                        aria-label={t("transactions.buttons.delete")}
                      >
                        <Trash2 className="h-4 w-4" />
                      </button>
                    }
                  />
                );
              })}
            </div>
          </section>
        ))}
      </div>

      {total > 0 ? (
        <div className="flex items-center justify-center gap-3 rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-4 py-3">
          <button
            type="button"
            onClick={onPreviousPage}
            disabled={page === 0 || loading}
            aria-label={t("transactions.pagination.prev")}
            className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)] disabled:cursor-not-allowed disabled:opacity-40"
          >
            <ChevronLeft className="h-4 w-4" />
          </button>
          <span className="body-md min-w-[60px] text-center text-[var(--color-text-muted)]">
            {page + 1} / {totalPages}
          </span>
          <button
            type="button"
            onClick={onNextPage}
            disabled={loading || (page + 1) * pageSize >= total}
            aria-label={t("transactions.pagination.next")}
            className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)] disabled:cursor-not-allowed disabled:opacity-40"
          >
            <ChevronRight className="h-4 w-4" />
          </button>
        </div>
      ) : null}
    </>
  );
}
