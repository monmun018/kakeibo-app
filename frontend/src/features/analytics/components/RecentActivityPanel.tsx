"use client";

import Link from "next/link";
import { ArrowRight, CircleAlert, ReceiptText } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";
import { Skeleton } from "../../../components/skeleton";
import { formatCurrencyAmount } from "../../../lib/money-format";
import { RecentActivityItem } from "../types";

type RecentActivityPanelProps = {
  items: RecentActivityItem[];
  loading: boolean;
  error?: string | null;
};

function amountClass(type: RecentActivityItem["type"]) {
  if (type === "income") return "text-emerald-700";
  if (type === "expense") return "text-slate-950";
  return "text-sky-700";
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
    <article className="app-section-card px-5 py-5" aria-label={t("dashboard.recent.title")}>
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="eyebrow-label">{t("dashboard.sections.review")}</p>
          <h2 className="mt-2 text-lg font-semibold tracking-tight text-slate-950">
            {t("dashboard.recent.title")}
          </h2>
          <p className="mt-2 text-sm leading-6 text-slate-600">{t("dashboard.recent.description")}</p>
        </div>
        <Link
          href="/transactions"
          className="inline-flex items-center gap-2 rounded-[14px] border border-slate-200 bg-slate-50 px-3 py-2 text-sm font-semibold text-slate-700 transition hover:bg-slate-100"
        >
          {t("dashboard.actions.viewTransactions")}
          <ArrowRight className="h-4 w-4" />
        </Link>
      </div>

      {error ? (
        <div className="mt-5 rounded-[18px] border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">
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
        <div className="app-empty-card mt-5 px-5 py-6 text-center">
          <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl bg-slate-100 text-slate-500">
            <ReceiptText className="h-5 w-5" />
          </div>
          <h3 className="mt-4 text-base font-semibold text-slate-900">{t("dashboard.recent.emptyTitle")}</h3>
          <p className="mt-2 text-sm leading-6 text-slate-600">{t("dashboard.recent.emptyDescription")}</p>
          <Link
            href="/transactions/new"
            className="mt-5 inline-flex items-center justify-center rounded-[14px] bg-[var(--brand)] px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-[var(--brand-strong)]"
          >
            {t("dashboard.actions.addTransaction")}
          </Link>
        </div>
      ) : (
        <div className="mt-5 space-y-3">
          {items.map((item) => (
            <Link
              key={item.transactionId}
              href={item.primaryActionTarget}
              className="block rounded-[20px] border border-[var(--color-border-default)] bg-white p-4 transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
            >
              <div className="flex items-start justify-between gap-4">
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="inline-flex rounded-full bg-slate-100 px-2.5 py-1 text-[11px] font-semibold text-slate-700">
                      {typeLabel(item.type, t)}
                    </span>
                    {item.reviewLabel ? (
                      <span className="inline-flex items-center gap-1 rounded-full bg-amber-50 px-2.5 py-1 text-[11px] font-semibold text-amber-700">
                        <CircleAlert className="h-3.5 w-3.5" />
                        {item.reviewLabel}
                      </span>
                    ) : null}
                  </div>
                  <p className="mt-3 text-sm font-semibold text-slate-900">
                    {item.categoryName ?? t("dashboard.recent.uncategorized")} · {item.accountName}
                  </p>
                  <p className="mt-1 text-xs text-slate-600">
                    {formatDate(item.txnDate)}
                    {item.note ? ` · ${item.note}` : ""}
                  </p>
                </div>
                <div className="text-right">
                  <p className={`shrink-0 text-sm font-bold ${amountClass(item.type)}`}>
                    {formatCurrencyAmount(item.amount, item.currency)}
                  </p>
                  <span className="mt-3 inline-flex rounded-full border border-slate-200 bg-slate-50 px-2.5 py-1 text-[11px] font-semibold text-slate-700">
                    {t("dashboard.actions.viewTransactions")}
                  </span>
                </div>
              </div>
            </Link>
          ))}
        </div>
      )}
    </article>
  );
}
