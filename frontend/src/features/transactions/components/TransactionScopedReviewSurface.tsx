"use client";

import React, { Fragment, useMemo, useState } from "react";
import { Dialog, Transition } from "@headlessui/react";
import { ArrowLeftRight, ArrowRight, X } from "lucide-react";
import Link from "next/link";
import { useI18n } from "../../../components/i18n-provider";
import { formatMoney } from "../../../lib/money-format";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import { TransactionRow } from "../../../components/ui/transaction-row";
import { EmptyState, ErrorState, LoadingState } from "../../../components/ui/empty-state";
import { TransactionDetailView } from "./TransactionDetailView";
import { TransactionSourceBadge } from "./TransactionSourceBadge";
import { ConvertedTransferBadge } from "./ConvertedTransferBadge";
import type { Transaction } from "../model";

/**
 * Props for {@link TransactionScopedReviewSurface}.
 */
export type TransactionScopedReviewSurfaceProps = {
  /** Whether the review surface dialog is visible. */
  isOpen: boolean;
  /** Callback to close the review surface dialog. */
  onClose: () => void;
  /** Optional title for the collection scope (e.g. date label, category name). */
  title?: React.ReactNode;
  /** Optional subtitle or scope description (e.g. transaction count, date range). */
  description?: React.ReactNode;
  /** List of transactions in the active review scope. */
  transactions?: Transaction[];
  /** Controlled selected transaction to display in detail view. */
  selectedTransaction?: Transaction | null;
  /** Controlled selected transaction ID to display in detail view. */
  selectedTransactionId?: string | null;
  /** Callback when a transaction is selected or deselected for detailed review. */
  onSelectTransaction?: (transaction: Transaction | null) => void;
  /** Optional custom accessible label or text for the detail back action button. */
  backLabel?: string;
  /** Callback triggered when the user explicitly requests editing a transaction. */
  onEdit?: (transaction: Transaction) => void;
  /** Transaction currently being edited inside this review surface. */
  editingTransaction?: Transaction | null;
  /** Form content rendered in place of detail content while editing. */
  editContent?: React.ReactNode;
  /** Callback triggered when the user explicitly requests deleting a transaction. */
  onDelete?: (transaction: Transaction) => void;
  /** Resolver function to map account ID to human-readable account name. */
  accountName?: (id?: string) => string;
  /** Resolver function to map category ID to human-readable category name. */
  categoryName?: (id?: string) => string;
  /** Resolver function to map account ID to account currency. */
  accountCurrency?: (id?: string) => string;
  /** Explicit fallback currency override. */
  currency?: string;
  /** Optional locale override. */
  locale?: string;
  /** Whether the collection data is currently loading. */
  isLoading?: boolean;
  /** Whether the collection query encountered an error. */
  isError?: boolean;
  /** Optional custom error message to display in error state. */
  errorMessage?: string | null;
  /** Callback to retry loading when in error state. */
  onRetry?: () => void;
  /** Total server-side transaction count for partial result comparison. */
  totalCount?: number;
  /** Explicit flag indicating whether the current result is partial. */
  isPartialResult?: boolean;
  /** Optional URL destination to view all matching transactions. */
  viewAllHref?: string;
  /** Optional custom label for the view-all action. */
  viewAllLabel?: string;
  /** Optional callback for the view-all action. */
  onViewAll?: () => void;
};

/**
 * Responsive drawer and fullscreen dialog surface for reviewing transactions.
 * Presentation modes:
 * - Desktop: right-side drawer panel with independent scrolling.
 * - Mobile/Narrow: fullscreen dialog with sticky header and independent scrolling.
 *
 * Supports collection feed browsing and in-place navigation to read-only transaction details
 * without opening nested dialogs.
 */
export function TransactionScopedReviewSurface({
  isOpen,
  onClose,
  title,
  description,
  transactions = [],
  selectedTransaction,
  selectedTransactionId,
  onSelectTransaction,
  backLabel,
  onEdit,
  editingTransaction,
  editContent,
  onDelete,
  accountName,
  categoryName,
  accountCurrency,
  currency,
  locale: explicitLocale,
  isLoading = false,
  isError = false,
  errorMessage,
  onRetry,
  totalCount,
  isPartialResult = false,
  viewAllHref,
  viewAllLabel,
  onViewAll,
}: TransactionScopedReviewSurfaceProps) {
  const { t, lang } = useI18n();
  const defaultLocale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";
  const locale = explicitLocale ?? defaultLocale;

  // Step 1: Manage local selection state for uncontrolled or mixed usage
  const [internalSelectedTxn, setInternalSelectedTxn] = useState<Transaction | null>(() => {
    if (selectedTransaction !== undefined) {
      return selectedTransaction;
    }
    if (selectedTransactionId) {
      return transactions.find((txn) => txn.transactionId === selectedTransactionId) || null;
    }
    return null;
  });

  // Track if selection is strictly controlled by parent callback
  const isControlled = selectedTransaction !== undefined && onSelectTransaction !== undefined;

  // Sync internal state when controlled or initial selection prop changes, or when dialog closes
  const [prevSync, setPrevSync] = useState({
    isOpen,
    selectedTransaction,
    selectedTransactionId,
    transactions,
  });

  if (
    prevSync.isOpen !== isOpen ||
    prevSync.selectedTransaction !== selectedTransaction ||
    prevSync.selectedTransactionId !== selectedTransactionId ||
    prevSync.transactions !== transactions
  ) {
    setPrevSync({
      isOpen,
      selectedTransaction,
      selectedTransactionId,
      transactions,
    });
    if (!isOpen) {
      if (selectedTransaction !== undefined) {
        setInternalSelectedTxn(selectedTransaction);
      } else if (selectedTransactionId !== undefined) {
        const match = selectedTransactionId
          ? transactions.find((txn) => txn.transactionId === selectedTransactionId) || null
          : null;
        setInternalSelectedTxn(match);
      } else {
        setInternalSelectedTxn(null);
      }
    } else if (selectedTransaction !== undefined) {
      setInternalSelectedTxn(selectedTransaction);
    } else if (selectedTransactionId !== undefined) {
      const match = selectedTransactionId
        ? transactions.find((txn) => txn.transactionId === selectedTransactionId) || null
        : null;
      setInternalSelectedTxn(match);
    }
  }

  const activeTransaction = isControlled ? selectedTransaction : internalSelectedTxn;
  const isEditing = Boolean(editingTransaction && editContent);

  // Step 2: Handle transaction selection and back navigation
  const handleSelect = (txn: Transaction) => {
    if (onSelectTransaction) {
      onSelectTransaction(txn);
    }
    setInternalSelectedTxn(txn);
  };

  const handleBackToCollection = () => {
    if (onSelectTransaction) {
      onSelectTransaction(null);
    }
    setInternalSelectedTxn(null);
  };

  // Step 3: Compute summary totals grouped by currency for collection view
  const summaryByCurrency = useMemo(() => {
    const map = new Map<string, { income: number; expense: number }>();
    for (const txn of transactions) {
      if (txn.originKind === "account_deletion_transfer") continue;
      const itemCurrency =
        txn.currency || (accountCurrency ? accountCurrency(txn.accountId) : undefined) || currency || "VND";
      let entry = map.get(itemCurrency);
      if (!entry) {
        entry = { income: 0, expense: 0 };
        map.set(itemCurrency, entry);
      }
      if (txn.type === "income") {
        entry.income += txn.amount ?? 0;
      } else if (txn.type === "expense") {
        entry.expense += txn.amount ?? 0;
      }
    }
    return Array.from(map.entries())
      .map(([curr, totals]) => ({
        currency: curr,
        ...totals,
        net: totals.income - totals.expense,
      }))
      .filter((entry) => entry.income > 0 || entry.expense > 0);
  }, [transactions, accountCurrency, currency]);

  const isPartial = isPartialResult || (totalCount !== undefined && totalCount > transactions.length);
  const reportedTotal = totalCount ?? transactions.length;
  const countText = isPartial
    ? t("transactions.review.partialCount", { count: transactions.length, total: reportedTotal })
    : `${transactions.length} ${t("transactions.list.countSuffix") || "giao dịch"}`;

  return (
    <Transition show={isOpen} as={Fragment}>
      <Dialog onClose={onClose} className="relative z-50">
        {/* Backdrop Overlay */}
        <Transition.Child
          as={Fragment}
          enter="transition-opacity ease-out duration-300"
          enterFrom="opacity-0"
          enterTo="opacity-100"
          leave="transition-opacity ease-in duration-200"
          leaveFrom="opacity-100"
          leaveTo="opacity-0"
        >
          <div className="fixed inset-0 bg-black/40 backdrop-blur-xs" aria-hidden="true" />
        </Transition.Child>

        <div className="fixed inset-0 overflow-hidden">
          <div className="absolute inset-0 overflow-hidden">
            <div className="pointer-events-none fixed inset-y-0 right-0 flex max-w-full pl-0 md:pl-10">
              <Transition.Child
                as={Fragment}
                enter="transform transition ease-out duration-300"
                enterFrom="translate-x-full"
                enterTo="translate-x-0"
                leave="transform transition ease-in duration-200"
                leaveFrom="translate-x-0"
                leaveTo="translate-x-full"
              >
                <Dialog.Panel className="pointer-events-auto flex h-full w-screen max-w-full md:max-w-md lg:max-w-lg flex-col bg-[var(--color-surface-default)] shadow-2xl border-l border-[var(--color-border-subtle)]">
                  {/* Sticky Header with Close Button */}
                  <div className="sticky top-0 z-10 flex items-center justify-between border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-4 py-3.5 sm:px-6">
                    <div className="min-w-0 flex-1">
                      <Dialog.Title className="truncate text-base sm:text-lg font-bold text-[var(--color-text-strong)]">
                        {isEditing
                          ? t("transactions.review.edit") || "Edit transaction"
                          : activeTransaction
                          ? t("transactions.review.title") || "Chi tiết giao dịch"
                          : title || t("nav.transactions")}
                      </Dialog.Title>
                      {description && !activeTransaction ? (
                        <p className="truncate text-xs sm:text-sm text-[var(--color-text-muted)] mt-0.5">
                          {description}
                        </p>
                      ) : null}
                    </div>

                    <button
                      type="button"
                      onClick={onClose}
                      className="ml-3 inline-flex h-9 w-9 items-center justify-center rounded-[10px] text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
                      aria-label={t("common.close") || "Close"}
                    >
                      <X className="h-5 w-5" />
                    </button>
                  </div>

                  {/* Independently Scrollable Body Area */}
                  <div className="flex-1 overflow-y-auto px-4 py-4 sm:px-6">
                    {isEditing ? (
                      editContent
                    ) : activeTransaction ? (
                      /* Detail View */
                      <TransactionDetailView
                        transaction={activeTransaction}
                        accountName={accountName}
                        categoryName={categoryName}
                        accountCurrency={accountCurrency}
                        currency={currency}
                        locale={locale}
                        backLabel={backLabel}
                        onBack={transactions.length > 0 ? handleBackToCollection : undefined}
                        onEdit={onEdit}
                        onDelete={onDelete}
                      />
                    ) : isLoading ? (
                      /* Loading State */
                      <div className="py-12">
                        <LoadingState label={t("common.loading") || "Đang tải…"} />
                      </div>
                    ) : isError || Boolean(errorMessage) ? (
                      /* Recoverable Error State */
                      <div className="py-12">
                        <ErrorState
                          title={
                            errorMessage ||
                            t("transactions.errors.loadTransactions") ||
                            "Không thể tải danh sách giao dịch"
                          }
                          action={
                            onRetry ? (
                              <button
                                type="button"
                                onClick={onRetry}
                                className="label-md inline-flex items-center gap-1.5 rounded-[10px] bg-[var(--color-primary-800)] px-4 py-2 text-[var(--color-text-inverse)] hover:bg-[var(--color-primary-900)] transition shadow-[var(--shadow-button-primary)] cursor-pointer"
                              >
                                {t("common.retry") || "Thử lại"}
                              </button>
                            ) : null
                          }
                        />
                      </div>
                    ) : transactions.length === 0 ? (
                      /* Empty State */
                      <div className="py-12">
                        <EmptyState
                          title={t("transactions.noData") || "Chưa có giao dịch"}
                          description={t("transactions.description") || ""}
                        />
                      </div>
                    ) : (
                      /* Collection View */
                      <div className="space-y-4">
                        {/* Collection Summary Totals */}
                        <div
                          data-ui="review-summary"
                          className="flex flex-wrap items-center justify-between gap-2 rounded-[14px] bg-[var(--color-surface-muted)]/50 p-3 text-xs sm:text-sm"
                        >
                          <span className="font-semibold text-[var(--color-text-muted)]">{countText}</span>
                          {summaryByCurrency.length > 0 && (
                            <div className="flex flex-wrap items-center gap-3 font-bold">
                              {summaryByCurrency.map((entry) => (
                                <div key={entry.currency} className="flex items-center gap-2">
                                  <span className="rounded-full bg-[var(--color-surface-default)] px-1.5 py-0.5 text-[10px] font-bold tracking-wide text-[var(--color-text-muted)]">
                                    {entry.currency}
                                  </span>
                                  {entry.income > 0 && (
                                    <span className="text-[var(--color-success-600)]">
                                      +{formatMoney(entry.income, entry.currency, { locale })}
                                    </span>
                                  )}
                                  {entry.expense > 0 && (
                                    <span className="text-[var(--color-error-700)]">
                                      -{formatMoney(entry.expense, entry.currency, { locale })}
                                    </span>
                                  )}
                                  {summaryByCurrency.length === 1 && (
                                    <span className="text-[var(--color-text-muted)]">
                                      · {t("calendar.labels.net") || "Net"}{" "}
                                      <span
                                        className={
                                          entry.net >= 0
                                            ? "text-[var(--color-success-600)]"
                                            : "text-[var(--color-error-700)]"
                                        }
                                      >
                                        {entry.net >= 0 ? "+" : "-"}
                                        {formatMoney(Math.abs(entry.net), entry.currency, { locale })}
                                      </span>
                                    </span>
                                  )}
                                </div>
                              ))}
                            </div>
                          )}
                        </div>

                        {/* Transaction Feed */}
                        <div className="overflow-hidden rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] divide-y divide-[var(--color-border-subtle)] shadow-xs">
                          {transactions.map((txn) => {
                            const itemTitle =
                              txn.note?.trim() ||
                              txn.counterpartyName?.trim() ||
                              (txn.type === "transfer"
                                ? `${accountName ? accountName(txn.accountId) : "—"} → ${
                                    accountName ? accountName(txn.toAccountId) : "—"
                                  }`
                                : categoryName
                                  ? categoryName(txn.categoryId)
                                  : "—");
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

                            const itemSubtitle =
                              txn.type === "transfer"
                                ? `${t("transactions.types.transfer")} · ${
                                    accountName ? accountName(txn.accountId) : "—"
                                  }`
                                : isConvertedTransfer
                                  ? `${originDirectionText} · ${accountName ? accountName(txn.accountId) : "—"}`
                                  : `${categoryName ? categoryName(txn.categoryId) : "—"} · ${
                                      accountName ? accountName(txn.accountId) : "—"
                                    }`;
                            const amountPrefix =
                              txn.type === "income" ? "+" : txn.type === "transfer" ? "" : "-";
                            const TypeIcon = getTransactionTypeIcon(txn.type);
                            const itemCurrency =
                              txn.currency ||
                              (accountCurrency ? accountCurrency(txn.accountId) : undefined) ||
                              currency ||
                              "VND";
                            const formattedSignedAmount = `${amountPrefix}${formatMoney(
                              Math.abs(txn.amount ?? 0),
                              itemCurrency,
                              { locale },
                            )}`;

                            return (
                              <TransactionRow
                                key={txn.transactionId}
                                tone={txn.type}
                                leading={<TypeIcon className="h-4 w-4" strokeWidth={2.25} />}
                                title={itemTitle}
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
                                subtitle={itemSubtitle}
                                amount={formattedSignedAmount}
                                amountMeta={txn.txnDate || "—"}
                                ariaLabel={t("transactions.review.openItem", {
                                  title: itemTitle,
                                  amount: formattedSignedAmount,
                                })}
                                onActivate={() => handleSelect(txn)}
                                density="compact"
                              />
                            );
                          })}
                        </div>

                        {/* View All Action */}
                        {(viewAllHref || onViewAll) && (
                          <div className="pt-1">
                            {viewAllHref ? (
                              <Link
                                href={viewAllHref}
                                className="flex items-center justify-center gap-2 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 py-2.5 text-sm font-semibold text-[var(--color-primary-800)] hover:bg-[var(--color-surface-muted)] transition shadow-xs"
                              >
                                <span>
                                  {viewAllLabel ||
                                    t("transactions.review.viewAll") ||
                                    t("common.viewAll") ||
                                    "Xem tất cả"}
                                </span>
                                <ArrowRight className="h-4 w-4" />
                              </Link>
                            ) : (
                              <button
                                type="button"
                                onClick={onViewAll}
                                className="flex items-center justify-center gap-2 w-full rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 py-2.5 text-sm font-semibold text-[var(--color-primary-800)] hover:bg-[var(--color-surface-muted)] transition shadow-xs cursor-pointer"
                              >
                                <span>
                                  {viewAllLabel ||
                                    t("transactions.review.viewAll") ||
                                    t("common.viewAll") ||
                                    "Xem tất cả"}
                                </span>
                                <ArrowRight className="h-4 w-4" />
                              </button>
                            )}
                          </div>
                        )}
                      </div>
                    )}
                  </div>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </div>
      </Dialog>
    </Transition>
  );
}
