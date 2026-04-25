"use client";

import Link from "next/link";
import { ArrowRight, CircleAlert, ReceiptText } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";
import { Skeleton } from "../../../components/skeleton";
import { formatCurrencyAmount } from "../../../lib/money-format";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import { RecentActivityItem } from "../types";

type RecentActivityPanelProps = {
  items: RecentActivityItem[];
  loading: boolean;
  error?: string | null;
};

function amountClass(type: RecentActivityItem["type"]) {
  if (type === "income") return "text-[var(--color-success-700)]";
  if (type === "expense") return "text-[var(--color-text-strong)]";
  return "text-[var(--color-info-700)]";
}

function iconToneClass(type: RecentActivityItem["type"]) {
  if (type === "income") return "bg-[var(--color-success-50)] text-[var(--color-success-700)]";
  if (type === "transfer") return "bg-[var(--color-info-50)] text-[var(--color-info-700)]";
  return "bg-[var(--color-error-50)] text-[var(--color-error-700)]";
}

function typeLabel(type: RecentActivityItem["type"], t: (key: string) => string) {
  if (type === "income") return t("calendar.type.income");
  if (type === "expense") return t("calendar.type.expense");
  return t("calendar.type.transfer");
}

function formatDate(date: string) {
  const parsed = new Date(date);
  if (Number.isNaN(parsed.getTime())) return date;
  return parsed.toLocaleDateString(undefined, { month: "short", day: "numeric" });
}

export function RecentActivityPanel({ items, loading, error }: RecentActivityPanelProps) {
  const { t } = useI18n();

  return (
    <article className="app-section-card px-4 py-4" aria-label={t("dashboard.recent.title")}>
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="eyebrow-label">{t("dashboard.sections.review")}</p>
          <h2 className="headline-sm mt-2 text-[var(--color-text-strong)]">{t("dashboard.recent.title")}</h2>
          <p className="body-lg mt-2 text-[var(--color-text-muted)]">{t("dashboard.recent.description")}</p>
        </div>
        <Link
          href="/transactions"
          className="label-lg inline-flex items-center gap-2 rounded-[14px] border border-slate-200 bg-slate-50 px-3 py-2 text-slate-700 transition hover:bg-slate-100"
        >
          {t("dashboard.actions.viewTransactions")}
          <ArrowRight className="h-4 w-4" />
        </Link>
      </div>

      {error ? (
        <div className="body-md mt-5 rounded-[18px] border border-rose-200 bg-rose-50 px-4 py-3 text-rose-700">
          {error}
        </div>
      ) : loading ? (
        <div className="mt-5 space-y-3">
          {Array.from({ length: 5 }).map((_, index) => (
            <div
              key={index}
              className="rounded-[18px] border border-[var(--color-border-default)] bg-white p-4"
            >
              <Skeleton className="h-5 w-48" />
              <Skeleton className="mt-3 h-4 w-64" />
            </div>
          ))}
        </div>
      ) : items.length === 0 ? (
        <div className="app-empty-card mt-4 px-4 py-5 text-center">
          <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl bg-slate-100 text-slate-500">
            <ReceiptText className="h-5 w-5" />
          </div>
          <h3 className="title-lg mt-4 text-slate-900">{t("dashboard.recent.emptyTitle")}</h3>
          <p className="body-lg mt-2 text-slate-600">{t("dashboard.recent.emptyDescription")}</p>
          <Link
            href="/transactions/new"
            className="label-lg mt-5 inline-flex items-center justify-center rounded-[14px] bg-[var(--brand)] px-4 py-2.5 text-white transition hover:bg-[var(--brand-strong)]"
          >
            {t("dashboard.actions.addTransaction")}
          </Link>
        </div>
      ) : (
        <div className="mt-5 divide-y divide-[var(--color-border-subtle)] rounded-[14px] border border-[var(--color-border-subtle)] bg-white">
          {items.map((item) => {
            const TypeIcon = getTransactionTypeIcon(item.type);
            return (
              <Link
                key={item.transactionId}
                href={item.primaryActionTarget}
                className="flex items-center gap-3 px-3.5 py-3 transition hover:bg-[var(--color-surface-muted)]"
              >
                <span
                  className={`inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-[12px] ${iconToneClass(item.type)}`}
                  aria-label={typeLabel(item.type, t)}
                >
                  <TypeIcon className="h-5 w-5" strokeWidth={2.25} />
                </span>
                <div className="min-w-0 flex-1">
                  <p className="title-sm truncate text-[var(--color-text-strong)]">
                    {item.categoryName ?? t("dashboard.recent.uncategorized")}
                  </p>
                  <p className="body-sm mt-0.5 truncate text-[var(--color-text-muted)]">
                    {item.accountName} · {formatDate(item.txnDate)}
                    {item.note ? ` · ${item.note}` : ""}
                  </p>
                  {item.reviewLabel ? (
                    <span className="label-md mt-1.5 inline-flex items-center gap-1 rounded-full bg-[var(--color-accent-50)] px-2 py-0.5 text-[var(--color-accent-900)]">
                      <CircleAlert className="h-3 w-3" />
                      {item.reviewLabel}
                    </span>
                  ) : null}
                </div>
                <p className={`title-md shrink-0 ${amountClass(item.type)}`}>
                  {formatCurrencyAmount(item.amount, item.currency)}
                </p>
              </Link>
            );
          })}
        </div>
      )}
    </article>
  );
}
