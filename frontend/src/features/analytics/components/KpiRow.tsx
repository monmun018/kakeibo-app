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

function deltaClass(deltaPct: number, improvesWhen: "up" | "down") {
  if (deltaPct === 0) return "text-slate-700 bg-slate-100";
  const isPositive = deltaPct > 0;
  const isGood = improvesWhen === "up" ? isPositive : !isPositive;
  if (isGood) return "text-emerald-700 bg-emerald-50";
  if (!isGood) return "text-rose-700 bg-rose-50";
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
        <article
          key={item.key}
          className={`app-section-card px-4 py-4 md:px-5 ${item.key === "net" ? "border-[rgba(87,200,169,0.72)] bg-[linear-gradient(180deg,#ffffff_0%,#f2fbf8_100%)]" : ""}`}
        >
          <p className="text-[11px] font-semibold uppercase tracking-[0.18em] text-[var(--color-text-muted)]">
            {item.label}
          </p>
          {loading ? (
            <>
              <Skeleton className="mt-3 h-8 w-32" />
              <Skeleton className="mt-3 h-5 w-24" />
            </>
          ) : (
            <>
              <p className="mt-3 text-[30px] font-extrabold tracking-tight text-[var(--color-text-strong)]">
                {formatMoney(item.value, currency)}
              </p>
              <p
                className={`mt-3 inline-flex rounded-full px-2.5 py-1 text-xs font-semibold ${deltaClass(item.deltaPct, item.improvesWhen)}`}
              >
                {formatDelta(item.deltaPct, t("dashboard.cards.deltaVsPrev"))}
              </p>
            </>
          )}
        </article>
      ))}
    </section>
  );
}
