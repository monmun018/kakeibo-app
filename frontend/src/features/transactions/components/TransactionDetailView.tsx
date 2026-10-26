"use client";

import React from "react";
import Link from "next/link";
import { ArrowLeft, Edit3, Trash2 } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";
import { formatMoney } from "../../../lib/money-format";
import { parseDateKey } from "../../../lib/date-utils";
import {
  getTransactionTypeIcon,
  getTransactionAmountPrefix,
  getTransactionTone,
} from "../../../lib/transaction-type-icon";
import { cn } from "../../../lib/cn";
import type { Transaction, TransactionType } from "../model";
import { TransactionSourceBadge } from "./TransactionSourceBadge";
import { ConvertedTransferBadge } from "./ConvertedTransferBadge";

/**
 * Props for {@link TransactionDetailView}.
 */
export type TransactionDetailViewProps = {
  /** The transaction record to display in read-only mode. */
  transaction: Transaction;
  /** Resolver function to map account ID to human-readable account name. */
  accountName?: (id?: string) => string;
  /** Resolver function to map category ID to human-readable category name. */
  categoryName?: (id?: string) => string;
  /** Resolver function to map account ID to account currency. */
  accountCurrency?: (id?: string) => string;
  /** Explicit fallback currency override. */
  currency?: string;
  /** Optional locale override for date/amount formatting. */
  locale?: string;
  /** Callback triggered when the user requests navigation back to the collection view. */
  onBack?: () => void;
  /** Optional custom accessible label or text for the back navigation button. Defaults to `transactions.review.backToCollection`. */
  backLabel?: string;
  /** Callback triggered when the user explicitly requests editing this transaction. */
  onEdit?: (transaction: Transaction) => void;
  /** Callback triggered when the user explicitly requests deleting this transaction. */
  onDelete?: (transaction: Transaction) => void;
  /** Callback triggered when the user requests resetting fields back to original bank source. */
  onResetFromSource?: (transaction: Transaction) => void;
  /** Additional CSS classes for styling the container. */
  className?: string;
};

const toneStyles: Record<
  "income" | "expense" | "transfer",
  {
    iconWrapper: string;
    amount: string;
    badge: string;
  }
> = {
  income: {
    iconWrapper: "bg-[var(--color-success-50)] text-[var(--color-success-700)]",
    amount: "text-[var(--color-success-700)]",
    badge: "bg-[var(--color-success-50)] text-[var(--color-success-700)] border-[var(--color-success-200)]",
  },
  expense: {
    iconWrapper: "bg-[var(--color-error-50)] text-[var(--color-error-700)]",
    amount: "text-[var(--color-error-700)]",
    badge: "bg-[var(--color-error-50)] text-[var(--color-error-700)] border-[var(--color-error-200)]",
  },
  transfer: {
    iconWrapper: "bg-[var(--color-info-50)] text-[var(--color-info-700)]",
    amount: "text-[var(--color-info-700)]",
    badge: "bg-[var(--color-info-50)] text-[var(--color-info-700)] border-[var(--color-info-200)]",
  },
};

/**
 * Pure read-only view component displaying detailed information for a single transaction.
 * Does not perform mutations or API calls; exposes explicit edit, delete, and back action callbacks.
 */
export function TransactionDetailView({
  transaction,
  accountName,
  categoryName,
  accountCurrency,
  currency,
  locale: explicitLocale,
  onBack,
  backLabel,
  onEdit,
  onDelete,
  onResetFromSource,
  className,
}: TransactionDetailViewProps) {
  const { t, lang } = useI18n();
  const defaultLocale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";
  const locale = explicitLocale ?? defaultLocale;

  // Step 1: Resolve back label, currency and formatting metadata
  const resolvedBackLabel =
    backLabel ||
    t("transactions.review.backToCollection") ||
    t("transactions.review.back") ||
    "Quay lại danh sách";

  const resolvedCurrency =
    transaction.currency ||
    (accountCurrency ? accountCurrency(transaction.accountId) : undefined) ||
    currency ||
    "VND";

  const financial = !["income", "expense", "transfer"].includes(transaction.type);
  const TypeIcon = getTransactionTypeIcon(transaction.type);
  const tone = toneStyles[getTransactionTone(transaction.type)] || toneStyles.expense;

  // Step 2: Format primary title and signed amount
  const title =
    transaction.note?.trim() ||
    transaction.counterpartyName?.trim() ||
    (transaction.type === "transfer"
      ? `${accountName ? accountName(transaction.accountId) : "—"} → ${
          accountName ? accountName(transaction.toAccountId) : "—"
        }`
      : categoryName
        ? categoryName(transaction.categoryId)
        : "—");

  const amountSign = getTransactionAmountPrefix(transaction.type, transaction.amount);
  const formattedAmount = `${amountSign}${formatMoney(Math.abs(transaction.amount ?? 0), resolvedCurrency, {
    locale,
  })}`;

  // Step 3: Format transaction date using local calendar date semantics
  const formattedDate = transaction.txnDate
    ? (() => {
        try {
          const d = parseDateKey(transaction.txnDate);
          return d.toLocaleDateString(locale, {
            weekday: "long",
            year: "numeric",
            month: "long",
            day: "numeric",
          });
        } catch {
          const d = new Date(transaction.txnDate);
          if (Number.isNaN(d.getTime())) return transaction.txnDate;
          return d.toLocaleDateString(locale, {
            weekday: "long",
            year: "numeric",
            month: "long",
            day: "numeric",
          });
        }
      })()
    : "—";

  // Step 4: Resolve posting status label
  const statusLabel = transaction.postingStatus
    ? transaction.postingStatus === "POSTED"
      ? t("transactions.review.statusPosted") || "POSTED"
      : transaction.postingStatus === "PENDING"
        ? t("transactions.review.statusPending") || "PENDING"
        : transaction.postingStatus
    : null;

  return (
    <div className={cn("flex flex-col h-full", className)}>
      {/* Top Header with Back Button (if applicable) */}
      <div className="flex items-center justify-between pb-4 border-b border-[var(--color-border-subtle)]">
        <div className="flex items-center gap-2">
          {onBack ? (
            <button
              type="button"
              onClick={onBack}
              className="inline-flex items-center gap-1.5 rounded-[10px] p-2 text-sm font-semibold text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
              aria-label={resolvedBackLabel}
            >
              <ArrowLeft className="h-4 w-4" />
              <span className="text-xs sm:text-sm">{resolvedBackLabel}</span>
            </button>
          ) : (
            <h3 className="text-base font-bold text-[var(--color-text-strong)]">
              {t("transactions.review.title") || "Chi tiết giao dịch"}
            </h3>
          )}
        </div>
        <span
          className={cn(
            "inline-flex items-center gap-1.5 rounded-full px-2.5 py-0.5 text-xs font-semibold border",
            tone.badge,
          )}
        >
          <TypeIcon className="h-3.5 w-3.5" />
          {t(`transactions.types.${transaction.type}`)}
        </span>
      </div>

      {/* Main Detail Content Area */}
      <div className="flex-1 overflow-y-auto py-6 space-y-6">
        {/* Amount and Title Hero */}
        <div className="rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/30 p-5 text-center">
          <div
            className={cn(
              "mx-auto inline-flex h-12 w-12 items-center justify-center rounded-[14px] mb-3",
              tone.iconWrapper,
            )}
          >
            <TypeIcon className="h-6 w-6" strokeWidth={2.25} />
          </div>
          <p
            className="text-2xl sm:text-3xl font-extrabold tracking-tight tabular-nums"
            style={{ color: "inherit" }}
          >
            <span className={tone.amount}>{formattedAmount}</span>
          </p>
          <p className="mt-1 text-base font-semibold text-[var(--color-text-strong)]">{title}</p>
        </div>

        {/* Structured Field List */}
        <div className="rounded-[16px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] divide-y divide-[var(--color-border-subtle)] text-sm shadow-xs">
          {/* Date */}
          <div className="flex items-center justify-between px-4 py-3.5">
            <span className="font-medium text-[var(--color-text-muted)]">
              {t("transactions.review.date") || t("transactions.date")}
            </span>
            <span className="font-semibold text-[var(--color-text-strong)] text-right">{formattedDate}</span>
          </div>

          {/* Account */}
          <div className="flex items-center justify-between px-4 py-3.5">
            <span className="font-medium text-[var(--color-text-muted)]">
              {t("transactions.review.account") || t("transactions.account")}
            </span>
            <span className="font-semibold text-[var(--color-text-strong)] text-right">
              {accountName ? accountName(transaction.accountId) : transaction.accountId || "—"}
            </span>
          </div>

          {/* Destination Account (for Transfers) */}
          {transaction.type === "transfer" ? (
            <div className="flex items-center justify-between px-4 py-3.5">
              <span className="font-medium text-[var(--color-text-muted)]">
                {t("transactions.review.toAccount") || t("transactions.toAccount")}
              </span>
              <span className="font-semibold text-[var(--color-text-strong)] text-right">
                {accountName ? accountName(transaction.toAccountId) : transaction.toAccountId || "—"}
              </span>
            </div>
          ) : null}

          {/* Category (for Income / Expense) */}
          {transaction.type !== "transfer" ? (
            <div className="flex items-center justify-between px-4 py-3.5">
              <span className="font-medium text-[var(--color-text-muted)]">
                {t("transactions.review.category") || t("transactions.category")}
              </span>
              <span className="font-semibold text-[var(--color-text-strong)] text-right">
                {categoryName ? categoryName(transaction.categoryId) : transaction.categoryId || "—"}
              </span>
            </div>
          ) : null}

          {/* Counterparty (if present) */}
          {transaction.counterpartyName ? (
            <div className="flex items-center justify-between px-4 py-3.5">
              <span className="font-medium text-[var(--color-text-muted)]">
                {t("transactions.review.counterparty") || "Đối tác"}
              </span>
              <span className="font-semibold text-[var(--color-text-strong)] text-right">
                {transaction.counterpartyName}
              </span>
            </div>
          ) : null}

          {/* Note (if present) */}
          {transaction.note ? (
            <div className="flex flex-col gap-1 px-4 py-3.5">
              <span className="font-medium text-[var(--color-text-muted)]">
                {t("transactions.review.note") || t("transactions.note")}
              </span>
              <span className="font-normal text-[var(--color-text-strong)] whitespace-pre-wrap">
                {transaction.note}
              </span>
            </div>
          ) : null}

          {/* Source provenance (if present) */}
          {transaction.source?.providerKey && transaction.source?.mode ? (
            <div className="flex items-center justify-between px-4 py-3.5">
              <span className="font-medium text-[var(--color-text-muted)]">
                {t("transactions.source") || "Nguồn / 連携元"}
              </span>
              <TransactionSourceBadge source={transaction.source} />
            </div>
          ) : null}

          {/* Converted transfer provenance from deleted account (if present) */}
          {transaction.originKind === "account_deletion_transfer" ? (
            <div className="flex flex-col gap-1.5 px-4 py-3.5 bg-[var(--color-surface-muted)]/40">
              <div className="flex items-center justify-between">
                <span className="font-medium text-[var(--color-text-muted)]">
                  {t("transactions.convertedTransfer.detailOrigin") || "Nguồn gốc"}
                </span>
                <ConvertedTransferBadge
                  originKind={transaction.originKind}
                  originTransferDirection={transaction.originTransferDirection}
                  originAccountName={transaction.originAccountName}
                />
              </div>
              <p className="text-xs font-medium text-[var(--color-text-strong)]">
                {transaction.originTransferDirection === "in"
                  ? t("transactions.convertedTransfer.fromDeletedWallet", {
                      name: transaction.originAccountName || "—",
                    })
                  : t("transactions.convertedTransfer.toDeletedWallet", {
                      name: transaction.originAccountName || "—",
                    })}
              </p>
              <p className="text-[11px] text-[var(--color-text-muted)] italic">
                {t("transactions.convertedTransfer.excludedNotice")}
              </p>
            </div>
          ) : null}

          {/* Status (if present) */}
          {statusLabel ? (
            <div className="flex items-center justify-between px-4 py-3.5">
              <span className="font-medium text-[var(--color-text-muted)]">
                {t("transactions.review.status") || "Trạng thái"}
              </span>
              <span className="inline-flex items-center rounded-md bg-[var(--color-surface-muted)] px-2 py-0.5 text-xs font-semibold text-[var(--color-text-strong)]">
                {statusLabel}
              </span>
            </div>
          ) : null}
        </div>
      </div>

      {/* Explicit Actions Footer */}
      <div className="pt-4 border-t border-[var(--color-border-subtle)] flex items-center justify-end gap-3">
        {transaction.source?.resetAvailable && onResetFromSource ? (
          <button
            type="button"
            onClick={() => onResetFromSource(transaction)}
            className="inline-flex items-center justify-center gap-1.5 rounded-[12px] border border-[var(--color-warning-300)] bg-[var(--color-warning-50)] px-3.5 py-2.5 text-xs sm:text-sm font-semibold text-[var(--color-warning-800)] shadow-xs transition hover:bg-[var(--color-warning-100)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
          >
            {t("transactions.buttons.resetFromSource") || "銀行明細から復元"}
          </button>
        ) : null}

        {onDelete && !financial ? (
          <button
            type="button"
            onClick={() => onDelete(transaction)}
            className="inline-flex items-center justify-center gap-1.5 rounded-[12px] border border-[var(--color-error-300)] bg-[var(--color-surface-default)] px-4 py-2.5 text-sm font-semibold text-[var(--color-error-700)] shadow-xs transition hover:bg-[var(--color-error-50)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
          >
            <Trash2 className="h-4 w-4" />
            {t("transactions.buttons.delete") || "Xóa"}
          </button>
        ) : null}

        {financial ? (
          <Link href="/finance" className="text-sm font-semibold text-[var(--color-primary-800)] underline">
            {t("nav.finance")}
          </Link>
        ) : transaction.originKind === "account_deletion_transfer" ? (
          <span className="text-xs text-[var(--color-text-muted)] italic">
            {t("transactions.convertedTransfer.readOnlyNotice")}
          </span>
        ) : onEdit ? (
          <button
            type="button"
            onClick={() => onEdit(transaction)}
            className="inline-flex items-center justify-center gap-1.5 rounded-[12px] bg-[var(--color-primary-800)] px-4 py-2.5 text-sm font-semibold text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--color-primary-900)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
          >
            <Edit3 className="h-4 w-4" />
            {t("transactions.buttons.edit") || "Sửa"}
          </button>
        ) : null}
      </div>
    </div>
  );
}
