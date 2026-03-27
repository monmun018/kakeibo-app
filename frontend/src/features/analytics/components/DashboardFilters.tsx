"use client";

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
  return (
    <section className="sticky top-0 z-20 rounded-xl border border-slate-200 bg-white/95 p-4 shadow-sm backdrop-blur" aria-label="Dashboard filters">
      <div className="grid gap-3 md:grid-cols-2">
        <label className="space-y-1">
          <span className="text-xs font-semibold uppercase tracking-wide text-slate-500">Month preset</span>
          <select
            aria-label="Month preset"
            value={monthPreset}
            onChange={(event) => onMonthPresetChange(event.target.value as MonthPreset)}
            className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-900 outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
          >
            <option value="this_month">This month</option>
            <option value="last_month">Last month</option>
            <option value="ytd">YTD</option>
          </select>
        </label>

        <label className="space-y-1">
          <span className="text-xs font-semibold uppercase tracking-wide text-slate-500">Currency</span>
          <select
            aria-label="Currency"
            value={currency}
            onChange={(event) => onCurrencyChange(event.target.value as CurrencyCode)}
            className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-900 outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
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
