"use client";

import { useI18n } from "../../../components/i18n-provider";
import {
  Bar,
  CartesianGrid,
  ComposedChart,
  Line,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import Link from "next/link";
import { ArrowRight } from "lucide-react";
import { DailyCashflowPoint, DashboardInsight } from "../types";
import { Skeleton } from "../../../components/skeleton";
import { formatCurrencyAmount } from "../../../lib/money-format";

type DailyCashflowChartProps = {
  data: DailyCashflowPoint[];
  currency: string;
  loading: boolean;
  insight: DashboardInsight | null;
  comparisonLabel: string | null;
  error?: string | null;
};

function formatMoney(value: number, currency: string) {
  return formatCurrencyAmount(value, currency);
}

function formatDateLabel(raw: string) {
  const date = new Date(raw);
  return `${date.getMonth() + 1}/${date.getDate()}`;
}

function insightClass(tone: DashboardInsight["tone"]) {
  if (tone === "positive") return "border-emerald-200 bg-emerald-50 text-emerald-800";
  if (tone === "negative") return "border-amber-200 bg-amber-50 text-amber-800";
  return "border-slate-200 bg-slate-50 text-slate-700";
}

export function DailyCashflowChart({
  data,
  currency,
  loading,
  insight,
  comparisonLabel,
  error,
}: DailyCashflowChartProps) {
  const { t } = useI18n();
  return (
    <article className="dashboard-panel px-4 py-4" aria-label={t("dashboard.sections.trend")}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <p className="eyebrow-label">{t("dashboard.sections.trend")}</p>
          <h2 className="headline-sm mt-2 text-slate-950">{t("dashboard.trend.title")}</h2>
          <p className="body-lg mt-2 text-slate-600">{t("dashboard.trend.description")}</p>
        </div>
        <Link
          href="/calendar"
          className="label-lg inline-flex items-center gap-2 rounded-[14px] border border-slate-200 bg-slate-50 px-3 py-2 text-slate-700 transition hover:bg-slate-100"
        >
          {t("nav.calendar")}
          <ArrowRight className="h-4 w-4" />
        </Link>
      </div>

      {error ? (
        <div className="body-md mt-5 rounded-[18px] border border-rose-200 bg-rose-50 px-4 py-3 text-rose-700">
          {error}
        </div>
      ) : null}

      {!error && !loading && (insight || comparisonLabel) ? (
        <div className="mt-4 flex flex-wrap items-center gap-2">
          {insight ? (
            <div className={`label-lg rounded-full border px-3 py-1.5 ${insightClass(insight.tone)}`}>
              {insight.label}
            </div>
          ) : null}
          {comparisonLabel ? (
            <div className="label-lg rounded-full border border-slate-200 bg-slate-50 px-3 py-1.5 text-slate-700">
              {comparisonLabel}
            </div>
          ) : null}
        </div>
      ) : null}

      <div className="mt-3 h-[320px] min-h-[320px] min-w-0">
        {error ? (
          <div className="body-lg flex h-full items-center justify-center rounded-[18px] border border-dashed border-slate-300 bg-slate-50 px-6 text-center text-slate-600">
            {t("dashboard.errors.loadReport")}
          </div>
        ) : loading ? (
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
                  new Intl.NumberFormat(undefined, { notation: "compact", maximumFractionDigits: 1 }).format(
                    Number(value || 0),
                  )
                }
              />
              <Tooltip
                formatter={(value: number | string | undefined, name: string | undefined) => [
                  formatMoney(Number(value || 0), currency),
                  name ?? "",
                ]}
                labelFormatter={(value) => `${t("dashboard.labels.date")}: ${value}`}
                contentStyle={{
                  borderRadius: 16,
                  borderColor: "#dbe4f0",
                  boxShadow: "0 16px 36px rgba(15,23,42,0.12)",
                }}
              />
              <Bar
                dataKey="income"
                name={t("calendar.type.income")}
                fill="#22c55e"
                radius={[4, 4, 0, 0]}
                barSize={8}
              />
              <Bar
                dataKey="expense"
                name={t("calendar.type.expense")}
                fill="#ef4444"
                radius={[4, 4, 0, 0]}
                barSize={8}
              />
              <Line
                type="monotone"
                dataKey="cumulative"
                name={t("dashboard.labels.cumulative")}
                stroke="#2563eb"
                strokeWidth={2.5}
                dot={false}
              />
            </ComposedChart>
          </ResponsiveContainer>
        )}
      </div>
    </article>
  );
}
