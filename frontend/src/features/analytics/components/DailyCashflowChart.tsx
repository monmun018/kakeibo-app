"use client";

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
  return (
    <article className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm" aria-label="Daily cashflow chart">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-base font-semibold text-slate-900">Daily Cashflow</h2>
          <p className="text-sm text-slate-500">Bars: income/expense, Line: cumulative net.</p>
        </div>
        <div className="inline-flex rounded-lg border border-slate-200 bg-slate-50 p-1" role="tablist" aria-label="Time range">
          {([
            ["month", "Month"],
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
                className={`rounded-md px-3 py-1.5 text-sm font-semibold transition-[background-color,transform,filter] duration-200 ease-out focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-500 active:translate-y-px active:scale-[0.985] active:duration-100 ${
                  active ? "bg-slate-900 text-white" : "text-slate-600 hover:bg-slate-100"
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
                labelFormatter={(value) => `Date: ${value}`}
                contentStyle={{ borderRadius: 12, borderColor: "#cbd5e1" }}
              />
              <Legend />
              <Bar dataKey="income" name="Income" fill="#22c55e" radius={[4, 4, 0, 0]} barSize={8} />
              <Bar dataKey="expense" name="Expense" fill="#ef4444" radius={[4, 4, 0, 0]} barSize={8} />
              <Line type="monotone" dataKey="cumulative" name="Cumulative" stroke="#2563eb" strokeWidth={2.5} dot={false} />
            </ComposedChart>
          </ResponsiveContainer>
        )}
      </div>
    </article>
  );
}
