"use client";

import { useI18n } from "../../../components/i18n-provider";
import { SelectField } from "../../../components/ui/field";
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
        <SelectField
          label={t("dashboard.controls.monthPreset")}
          aria-label={t("dashboard.controls.monthPreset")}
          value={monthPreset}
          onChange={(event) => onMonthPresetChange(event.target.value as MonthPreset)}
          controlClassName="py-2.5"
        >
            <option value="this_month">{t("dashboard.controls.thisMonth")}</option>
            <option value="last_month">{t("dashboard.controls.lastMonth")}</option>
            <option value="ytd">YTD</option>
        </SelectField>

        <SelectField
          label={t("transactions.currency")}
          aria-label={t("transactions.currency")}
          value={currency}
          onChange={(event) => onCurrencyChange(event.target.value as CurrencyCode)}
          controlClassName="py-2.5"
        >
            <option value="JPY">JPY</option>
            <option value="USD">USD</option>
            <option value="VND">VND</option>
        </SelectField>
      </div>
    </div>
  );
}
