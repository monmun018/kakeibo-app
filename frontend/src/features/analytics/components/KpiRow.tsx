"use client";

import { KPI } from "../types";
import { Skeleton } from "../../../components/skeleton";
import { useI18n } from "../../../components/i18n-provider";
import { formatCurrencyAmount } from "../../../lib/money-format";

type KpiRowProps = {
  items: KPI[];
  currency: string;
  loading: boolean;
};

function formatMoney(value: number, currency: string) {
  return formatCurrencyAmount(value, currency);
}

function deltaClass(deltaPct: number) {
  if (deltaPct > 0) return "text-emerald-700 bg-emerald-50";
  if (deltaPct < 0) return "text-rose-700 bg-rose-50";
  return "text-slate-700 bg-slate-100";
}

function formatDelta(deltaPct: number, suffix: string) {
  const sign = deltaPct > 0 ? "+" : "";
  return suffix.replace("%s", `${sign}${deltaPct.toFixed(1)}%`);
}

export function KpiRow({ items, currency, loading }: KpiRowProps) {
  const { t } = useI18n();
  return (
    <section className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4" aria-label={t("dashboard.heroTitle")}>
      {items.map((item) => (
        <article key={item.key} className="app-card px-4 py-4 md:px-5">
          <p className="eyebrow-label">{item.label}</p>
          {loading ? (
            <>
              <Skeleton className="mt-3 h-8 w-32" />
              <Skeleton className="mt-3 h-5 w-24" />
            </>
          ) : (
            <>
              <p className="mt-3 text-3xl font-bold tracking-tight text-slate-950">{formatMoney(item.value, currency)}</p>
              <div className="mt-4 flex items-center justify-between gap-3">
                <span className={`inline-flex rounded-full px-2.5 py-1 text-xs font-semibold ${deltaClass(item.deltaPct)}`}>
                  {formatDelta(item.deltaPct, t("dashboard.cards.deltaVsPrev"))}
                </span>
                <span className="h-px flex-1 bg-slate-200" />
              </div>
            </>
          )}
        </article>
      ))}
    </section>
  );
}
