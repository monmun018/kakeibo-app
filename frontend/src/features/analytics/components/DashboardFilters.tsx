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
    <div className="grid gap-3 md:grid-cols-[minmax(220px,1fr)_180px]" aria-label={t("dashboard.controls.filtersTitle")}>
      <div className="grid gap-3 sm:grid-cols-2">
        <label className="space-y-1">
          <span className="text-[11px] font-semibold uppercase tracking-[0.18em] text-slate-500">{t("dashboard.controls.monthPreset")}</span>
          <select
            aria-label={t("dashboard.controls.monthPreset")}
            value={monthPreset}
            onChange={(event) => onMonthPresetChange(event.target.value as MonthPreset)}
            className="w-full rounded-[14px] border border-slate-200 bg-white px-4 py-2.5 text-sm font-medium text-slate-900 outline-none transition focus:border-[var(--brand)] focus:ring-4 focus:ring-[var(--brand-soft)]"
          >
            <option value="this_month">{t("dashboard.controls.thisMonth")}</option>
            <option value="last_month">{t("dashboard.controls.lastMonth")}</option>
            <option value="ytd">YTD</option>
          </select>
        </label>

        <label className="space-y-1">
          <span className="text-[11px] font-semibold uppercase tracking-[0.18em] text-slate-500">{t("transactions.currency")}</span>
          <select
            aria-label={t("transactions.currency")}
            value={currency}
            onChange={(event) => onCurrencyChange(event.target.value as CurrencyCode)}
            className="w-full rounded-[14px] border border-slate-200 bg-white px-4 py-2.5 text-sm font-medium text-slate-900 outline-none transition focus:border-[var(--brand)] focus:ring-4 focus:ring-[var(--brand-soft)]"
          >
            <option value="JPY">JPY</option>
            <option value="USD">USD</option>
            <option value="VND">VND</option>
          </select>
        </label>
      </div>
    </div>
  );
}
