"use client";

import { KPI } from "../types";
import { Skeleton } from "../../../components/skeleton";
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

function formatDelta(deltaPct: number) {
  const sign = deltaPct > 0 ? "+" : "";
  return `${sign}${deltaPct.toFixed(1)}% vs prev`;
}

export function KpiRow({ items, currency, loading }: KpiRowProps) {
  return (
    <section className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4" aria-label="KPI summary">
      {items.map((item) => (
        <article key={item.key} className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <p className="text-sm font-semibold uppercase tracking-wide text-slate-500">{item.label}</p>
          {loading ? (
            <>
              <Skeleton className="mt-3 h-8 w-32" />
              <Skeleton className="mt-3 h-5 w-24" />
            </>
          ) : (
            <>
              <p className="mt-2 text-2xl font-bold text-slate-900">{formatMoney(item.value, currency)}</p>
              <span className={`mt-3 inline-flex rounded-full px-2.5 py-1 text-xs font-semibold ${deltaClass(item.deltaPct)}`}>
                {formatDelta(item.deltaPct)}
              </span>
            </>
          )}
        </article>
      ))}
    </section>
  );
}
