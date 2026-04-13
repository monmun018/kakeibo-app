"use client";

import { CalendarDays, Wallet } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";
import { formatCurrencyAmount } from "../../../lib/money-format";
import { DashboardSummaryStatus } from "../types";

type DashboardSummaryStripProps = {
  monthLabel: string;
  currency: string;
  summaryStatus: DashboardSummaryStatus;
  primaryValue: number;
  loading: boolean;
};

function toneClass(tone: DashboardSummaryStatus["tone"]) {
  if (tone === "positive") return "bg-emerald-50 text-emerald-700";
  if (tone === "negative") return "bg-amber-50 text-amber-700";
  return "bg-slate-100 text-slate-700";
}

export function DashboardSummaryStrip({
  monthLabel,
  currency,
  summaryStatus,
  primaryValue,
  loading,
}: DashboardSummaryStripProps) {
  const { t } = useI18n();

  return (
    <section
      className="app-shell-frame sticky top-[76px] z-10 rounded-[24px] px-4 py-3 md:hidden"
      aria-label={t("dashboard.summaryStrip.label")}
    >
      <div className="flex items-center justify-between gap-3">
        <div className="min-w-0">
          <p className="eyebrow-label">{t("dashboard.summaryStrip.label")}</p>
          <div className="mt-2 flex items-center gap-2 text-sm text-slate-600">
            <CalendarDays className="h-4 w-4" />
            <span>{monthLabel}</span>
          </div>
        </div>
        <div className="text-right">
          <div
            className={`inline-flex items-center gap-2 rounded-full px-2.5 py-1 text-[11px] font-semibold ${toneClass(summaryStatus.tone)}`}
          >
            <Wallet className="h-3.5 w-3.5" />
            {loading ? "..." : summaryStatus.label}
          </div>
          <p className="mt-2 text-lg font-bold tracking-tight text-slate-950">
            {loading ? "..." : formatCurrencyAmount(primaryValue, currency)}
          </p>
        </div>
      </div>
    </section>
  );
}
