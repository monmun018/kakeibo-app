"use client";

import { useI18n } from "../../../components/i18n-provider";
import { CurrencyCode, MonthPreset } from "../types";

type DashboardFiltersProps = {
  monthPreset: MonthPreset;
  currency: CurrencyCode;
  onMonthPresetChange: (value: MonthPreset) => void;
  onCurrencyChange: (value: CurrencyCode) => void;
};

export function DashboardFilters({
  monthPreset,
  currency,
  onMonthPresetChange,
  onCurrencyChange,
}: DashboardFiltersProps) {
  const { t } = useI18n();
  return (
    <section className="app-card sticky top-[92px] z-20 px-4 py-4 md:px-5" aria-label={t("dashboard.controls.filtersTitle")}>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
        <div>
          <p className="eyebrow-label">{t("dashboard.controls.filtersTitle")}</p>
          <p className="mt-1 text-sm font-semibold text-slate-900">{t("dashboard.controls.filtersDescription")}</p>
        </div>
      </div>
      <div className="grid gap-3 md:grid-cols-2">
        <label className="space-y-1">
          <span className="text-xs font-semibold uppercase tracking-[0.18em] text-slate-500">{t("dashboard.controls.monthPreset")}</span>
          <select
            aria-label={t("dashboard.controls.monthPreset")}
            value={monthPreset}
            onChange={(event) => onMonthPresetChange(event.target.value as MonthPreset)}
            className="w-full rounded-2xl border border-[color:var(--border-soft)] bg-white/90 px-4 py-3 text-sm text-slate-900 outline-none transition focus:border-[var(--brand)] focus:ring-4 focus:ring-[var(--brand-soft)]"
          >
            <option value="this_month">{t("dashboard.controls.thisMonth")}</option>
            <option value="last_month">{t("dashboard.controls.lastMonth")}</option>
            <option value="ytd">YTD</option>
          </select>
        </label>

        <label className="space-y-1">
          <span className="text-xs font-semibold uppercase tracking-[0.18em] text-slate-500">{t("transactions.currency")}</span>
          <select
            aria-label={t("transactions.currency")}
            value={currency}
            onChange={(event) => onCurrencyChange(event.target.value as CurrencyCode)}
            className="w-full rounded-2xl border border-[color:var(--border-soft)] bg-white/90 px-4 py-3 text-sm text-slate-900 outline-none transition focus:border-[var(--brand)] focus:ring-4 focus:ring-[var(--brand-soft)]"
          >
            <option value="JPY">JPY</option>
            <option value="USD">USD</option>
            <option value="VND">VND</option>
          </select>
        </label>
      </div>
    </section>
  );
}
