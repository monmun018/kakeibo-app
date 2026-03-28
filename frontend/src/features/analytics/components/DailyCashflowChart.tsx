"use client";

import { useI18n } from "../../../components/i18n-provider";
import {
  Bar,
  CartesianGrid,
  ComposedChart,
  Legend,
  Line,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { DailyCashflowPoint, TimeRange } from "../types";
import { Skeleton } from "../../../components/skeleton";
import { formatCurrencyAmount } from "../../../lib/money-format";

type DailyCashflowChartProps = {
  data: DailyCashflowPoint[];
  currency: string;
  range: TimeRange;
  onRangeChange: (range: TimeRange) => void;
  loading: boolean;
};

function formatMoney(value: number, currency: string) {
  return formatCurrencyAmount(value, currency);
}

function formatDateLabel(raw: string) {
  const date = new Date(raw);
  return `${date.getMonth() + 1}/${date.getDate()}`;
}

export function DailyCashflowChart({ data, currency, range, onRangeChange, loading }: DailyCashflowChartProps) {
  const { t } = useI18n();
  return (
    <article className="app-card px-4 py-4 md:px-5" aria-label={t("dashboard.dailyCashflow")}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <p className="eyebrow-label">{t("dashboard.sections.trend")}</p>
          <h2 className="mt-2 text-xl font-semibold text-slate-950">{t("dashboard.dailyCashflow")}</h2>
          <p className="mt-1 text-sm text-slate-500">{t("dashboard.dailyCashflowDescription")}</p>
        </div>
        <div className="inline-flex rounded-2xl border border-[color:var(--border-soft)] bg-white/80 p-1.5" role="tablist" aria-label={t("filters.time")}>
          {([
            ["month", t("dashboard.monthShort")],
            ["3m", "3M"],
            ["6m", "6M"],
          ] as const).map(([key, label]) => {
            const active = range === key;
            return (
              <button
                key={key}
                type="button"
                role="tab"
                aria-selected={active}
                onClick={() => onRangeChange(key)}
                className={`rounded-xl px-3 py-2 text-sm font-semibold transition-[background-color,transform,filter] duration-200 ease-out focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--brand)] active:translate-y-px active:scale-[0.985] active:duration-100 ${
                  active ? "bg-[var(--brand)] text-white shadow-[0_10px_24px_rgba(40,84,232,0.18)]" : "text-slate-600 hover:bg-slate-100"
                }`}
              >
                {label}
              </button>
            );
          })}
        </div>
      </div>

      <div className="mt-4 h-[360px] min-h-[360px] min-w-0">
        {loading ? (
          <div className="grid h-full gap-3">
            <Skeleton className="h-8 w-56" />
            <Skeleton className="h-full w-full" />
          </div>
        ) : (
          <ResponsiveContainer width="100%" height="100%" minWidth={0} minHeight={320}>
            <ComposedChart data={data} margin={{ left: 4, right: 12, top: 8, bottom: 8 }}>
              <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
              <XAxis
                dataKey="date"
                minTickGap={20}
                tickLine={false}
                axisLine={false}
                tickFormatter={formatDateLabel}
                tick={{ fill: "#64748b", fontSize: 12 }}
              />
              <YAxis
                tickLine={false}
                axisLine={false}
                tick={{ fill: "#64748b", fontSize: 12 }}
                tickFormatter={(value) =>
                  new Intl.NumberFormat(undefined, { notation: "compact", maximumFractionDigits: 1 }).format(Number(value || 0))
                }
              />
              <Tooltip
                formatter={(value: number | string | undefined, name: string | undefined) => [
                  formatMoney(Number(value || 0), currency),
                  name ?? "",
                ]}
                labelFormatter={(value) => `${t("dashboard.date")}: ${value}`}
                contentStyle={{ borderRadius: 16, borderColor: "#dbe4f0", boxShadow: "0 16px 36px rgba(15,23,42,0.12)" }}
              />
              <Legend />
              <Bar dataKey="income" name={t("calendar.type.income")} fill="#22c55e" radius={[4, 4, 0, 0]} barSize={8} />
              <Bar dataKey="expense" name={t("calendar.type.expense")} fill="#ef4444" radius={[4, 4, 0, 0]} barSize={8} />
              <Line type="monotone" dataKey="cumulative" name={t("dashboard.cumulative")} stroke="#2563eb" strokeWidth={2.5} dot={false} />
            </ComposedChart>
          </ResponsiveContainer>
        )}
      </div>
    </article>
  );
}
