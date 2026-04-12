"use client";

import Link from "next/link";
import { AlertTriangle, ArrowRight, CheckCircle2, WalletCards } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";
import { Skeleton } from "../../../components/skeleton";
import { formatCurrencyAmount } from "../../../lib/money-format";
import { BudgetProgressItem } from "../types";

type BudgetProgressCardProps = {
  items: BudgetProgressItem[];
  currency: string;
  loading: boolean;
  error?: string | null;
};

function formatMoney(value: number, currency: string) {
  return formatCurrencyAmount(value, currency);
}

function statusConfig(status: BudgetProgressItem["status"], t: (key: string) => string) {
  if (status === "over") {
    return {
      label: t("dashboard.budget.status.over"),
      tone: "text-rose-700 bg-rose-50 border-rose-100",
      bar: "bg-rose-500",
      Icon: AlertTriangle,
    };
  }
  if (status === "warning") {
    return {
      label: t("dashboard.budget.status.warning"),
      tone: "text-amber-700 bg-amber-50 border-amber-100",
      bar: "bg-amber-500",
      Icon: AlertTriangle,
    };
  }
  return {
    label: t("dashboard.budget.status.healthy"),
    tone: "text-emerald-700 bg-emerald-50 border-emerald-100",
    bar: "bg-emerald-500",
    Icon: CheckCircle2,
  };
}

export function BudgetProgressCard({ items, currency, loading, error }: BudgetProgressCardProps) {
  const { t } = useI18n();
  return (
    <article className="dashboard-panel px-5 py-5" aria-label={t("dashboard.budget.title")}>
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="eyebrow-label">{t("dashboard.sections.pressurePoints")}</p>
          <h2 className="mt-2 text-lg font-semibold tracking-tight text-slate-950">{t("dashboard.budget.title")}</h2>
          <p className="mt-2 text-sm leading-6 text-slate-600">{t("dashboard.budget.description")}</p>
        </div>
        <Link
          href="/budgets"
          className="inline-flex items-center gap-2 rounded-[14px] border border-slate-200 bg-slate-50 px-3 py-2 text-sm font-semibold text-slate-700 transition hover:bg-slate-100"
        >
          {t("dashboard.actions.manageBudgets")}
          <ArrowRight className="h-4 w-4" />
        </Link>
      </div>

      {error ? (
        <div className="mt-5 rounded-[18px] border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700">{error}</div>
      ) : loading ? (
        <div className="mt-5 space-y-3">
          {Array.from({ length: 4 }).map((_, index) => (
            <div key={index} className="rounded-[18px] border border-slate-200 p-4">
              <Skeleton className="h-5 w-40" />
              <Skeleton className="mt-3 h-4 w-56" />
              <Skeleton className="mt-4 h-2.5 w-full" />
            </div>
          ))}
        </div>
      ) : items.length === 0 ? (
        <div className="mt-5 rounded-[18px] border border-dashed border-slate-300 bg-slate-50 px-5 py-6 text-center">
          <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl bg-slate-100 text-slate-500">
            <WalletCards className="h-5 w-5" />
          </div>
          <h3 className="mt-4 text-base font-semibold text-slate-900">{t("dashboard.budget.emptyTitle")}</h3>
          <p className="mt-2 text-sm leading-6 text-slate-600">{t("dashboard.budget.emptyDescription")}</p>
          <Link
            href="/budgets"
            className="mt-5 inline-flex items-center justify-center rounded-[14px] bg-[var(--brand)] px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-[var(--brand-strong)]"
          >
            {t("dashboard.actions.manageBudgets")}
          </Link>
        </div>
      ) : (
        <div className="mt-5 space-y-3">
          {items.map((item) => {
            const config = statusConfig(item.status, t);
            const width = Math.min(100, Math.max(4, item.percentage));
            return (
              <Link
                key={item.categoryId}
                href="/budgets"
                className="block rounded-[18px] border border-slate-200 bg-white p-4 transition hover:border-slate-300 hover:bg-slate-50"
              >
                <div className="flex items-start justify-between gap-4">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-semibold text-slate-900">{item.name}</p>
                    <p className="mt-1 text-xs text-slate-600">
                      {formatMoney(item.spent, currency)} / {formatMoney(item.budget, currency)}
                    </p>
                  </div>
                  <span className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px] font-semibold ${config.tone}`}>
                    <config.Icon className="h-3.5 w-3.5" />
                    {config.label}
                  </span>
                </div>

                <div className="mt-4 h-2.5 rounded-full bg-slate-100">
                  <div className={`h-2.5 rounded-full ${config.bar}`} style={{ width: `${width}%` }} />
                </div>

                <div className="mt-3 flex items-center justify-between gap-3 text-xs font-medium text-slate-600">
                  <span>{t("dashboard.budget.usedLabel",)}</span>
                  <span>
                    {item.remaining >= 0 ? t("dashboard.budget.remaining") : t("dashboard.budget.overBy")}{" "}
                    {formatMoney(Math.abs(item.remaining), currency)}
                  </span>
                </div>
              </Link>
            );
          })}
        </div>
      )}
    </article>
  );
}
