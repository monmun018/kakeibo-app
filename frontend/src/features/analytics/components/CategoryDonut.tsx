"use client";

import { BookOpen, Car, CircleHelp, Gamepad2, Heart, ReceiptText, Utensils } from "lucide-react";
import type { LucideIcon } from "lucide-react";
import { useMemo, useState } from "react";
import { Cell, Pie, PieChart, Tooltip } from "recharts";
import { useI18n } from "../../../components/i18n-provider";
import { Skeleton } from "../../../components/skeleton";
import { formatCurrencyAmount } from "../../../lib/money-format";
import { CategoryBreakdown } from "../types";

type CategoryDonutProps = {
  categories: CategoryBreakdown[];
  currency: string;
  activeCategoryId: string | null;
  onSelectCategory: (id: string) => void;
  onClear: () => void;
  loading: boolean;
};

const CATEGORY_COLORS: Record<string, string> = {
  "cat-food": "#f97316",
  "cat-transport": "#0ea5e9",
  "cat-bills": "#22c55e",
  "cat-shopping": "#a855f7",
  "cat-entertainment": "#eab308",
  "cat-health": "#ef4444",
};

const CATEGORY_ICONS: Record<string, LucideIcon> = {
  "cat-food": Utensils,
  "cat-transport": Car,
  "cat-bills": ReceiptText,
  "cat-shopping": BookOpen,
  "cat-entertainment": Gamepad2,
  "cat-health": Heart,
};

function formatMoney(value: number, currency: string) {
  return formatCurrencyAmount(value, currency);
}

function getColor(id: string, index: number) {
  if (CATEGORY_COLORS[id]) return CATEGORY_COLORS[id];
  const fallback = ["#f97316", "#0ea5e9", "#22c55e", "#a855f7", "#eab308", "#ef4444"];
  return fallback[index % fallback.length];
}

type TooltipPayloadRow = {
  payload?: CategoryBreakdown;
  value?: number;
};

function DonutTooltip({
  active,
  payload,
  currency,
  total,
}: {
  active?: boolean;
  payload?: TooltipPayloadRow[];
  currency: string;
  total: number;
}) {
  if (!active || !payload?.length) return null;
  const entry = payload[0];
  const item = entry.payload;
  if (!item) return null;

  const Icon = CATEGORY_ICONS[item.id] ?? CircleHelp;
  const amount = Number(entry.value ?? item.amount ?? 0);
  const pct = total > 0 ? (amount / total) * 100 : 0;

  return (
    <div className="rounded-lg border border-slate-200 bg-white px-3 py-2 shadow-md">
      <p className="inline-flex items-center gap-2 text-xs font-semibold text-slate-700">
        <Icon className="h-3.5 w-3.5" />
        <span>{item.name}</span>
      </p>
      <p className="text-sm font-bold text-slate-900">{formatMoney(amount, currency)}</p>
      <p className="text-xs text-slate-500">{pct.toFixed(1)}%</p>
    </div>
  );
}

export function CategoryDonut({ categories, currency, activeCategoryId, onSelectCategory, onClear, loading }: CategoryDonutProps) {
  const { t } = useI18n();
  const [hoveredCategoryId, setHoveredCategoryId] = useState<string | null>(null);

  const total = categories.reduce((acc, row) => acc + row.amount, 0);
  const focusedCategoryId = hoveredCategoryId ?? activeCategoryId;
  const selected = categories.find((row) => row.id === activeCategoryId) ?? null;

  const sortedRows = useMemo(
    () =>
      [...categories]
        .sort((a, b) => b.amount - a.amount)
        .map((row) => ({
          ...row,
          pct: total > 0 ? (row.amount / total) * 100 : 0,
        })),
    [categories, total],
  );

  return (
    <article className="app-card px-4 py-4 md:px-5" aria-label={t("dashboard.spendingByCategory")}>
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="eyebrow-label">{t("dashboard.sections.pressurePoints")}</p>
          <h2 className="mt-2 text-xl font-semibold text-slate-950">
            {selected ? `${t("dashboard.spendingByCategory")} - ${selected.name}` : t("dashboard.spendingByCategory")}
          </h2>
          <p className="mt-1 text-sm text-slate-500">{t("dashboard.spendingByCategoryDescription")}</p>
          <p className="mt-2 text-xs font-medium text-slate-500">
            {t("dashboard.totalPrefix")}: {formatMoney(total, currency)}
          </p>
        </div>
        {activeCategoryId ? (
          <button
            type="button"
            onClick={onClear}
            className="rounded-2xl border border-slate-200 px-3 py-2 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          >
            {t("dashboard.clear")}
          </button>
        ) : null}
      </div>

      {loading ? (
        <div className="mt-4 flex gap-3">
          <Skeleton className="h-[300px] min-w-0 flex-1 rounded-lg" />
          <Skeleton className="h-[300px] min-w-0 flex-1 rounded-lg" />
        </div>
      ) : (
        <div className="mt-4 flex flex-col gap-4 xl:flex-row">
          <div className="flex h-[300px] min-w-0 flex-1 items-center justify-center rounded-[28px] border border-[color:var(--border-soft)] bg-[linear-gradient(180deg,rgba(255,255,255,0.85),rgba(248,250,252,0.96))]">
            <PieChart width={300} height={300}>
              <Pie
                data={categories}
                dataKey="amount"
                nameKey="name"
                cx={150}
                cy={150}
                innerRadius={74}
                outerRadius={118}
                isAnimationActive={false}
                onClick={(entry) => onSelectCategory(entry.id)}
                onMouseEnter={(_, index) => setHoveredCategoryId(categories[index]?.id ?? null)}
                onMouseLeave={() => setHoveredCategoryId(null)}
                stroke="#ffffff"
                strokeWidth={2}
              >
                {categories.map((row, index) => {
                  const color = getColor(row.id, index);
                  const isFocused = focusedCategoryId ? focusedCategoryId === row.id : true;
                  return (
                    <Cell
                      key={row.id}
                      fill={color}
                      fillOpacity={isFocused ? 1 : 0.3}
                      stroke={focusedCategoryId === row.id ? "#0f172a" : "#ffffff"}
                      strokeWidth={focusedCategoryId === row.id ? 2.5 : 2}
                      cursor="pointer"
                    />
                  );
                })}
              </Pie>
              <text x={150} y={142} textAnchor="middle" className="fill-slate-500 text-xs font-semibold">
                {selected ? selected.name : t("dashboard.total")}
              </text>
              <text x={150} y={164} textAnchor="middle" className="fill-slate-900 text-base font-bold">
                {formatMoney(selected ? selected.amount : total, currency)}
              </text>
              <Tooltip isAnimationActive={false} content={<DonutTooltip currency={currency} total={total} />} />
            </PieChart>
          </div>

          <div className="h-[300px] min-w-0 flex-1 overflow-hidden rounded-[28px] border border-[color:var(--border-soft)] bg-white/88">
            <div className="grid grid-cols-[minmax(0,1fr)_auto_auto] bg-slate-50/80 px-3 py-3 text-[11px] font-semibold uppercase tracking-wide text-slate-500">
              <span>{t("dashboard.category")}</span>
              <span className="text-right">{t("dashboard.amount")}</span>
              <span className="text-right">%</span>
            </div>
            <div className="h-[calc(300px-33px)] overflow-y-auto">
              {sortedRows.map((row, index) => {
                const color = getColor(row.id, index);
                const isFocused = focusedCategoryId ? focusedCategoryId === row.id : true;
                const isSelected = activeCategoryId === row.id;
                return (
                  <button
                    key={row.id}
                    type="button"
                    onClick={() => onSelectCategory(row.id)}
                    onMouseEnter={() => setHoveredCategoryId(row.id)}
                    onMouseLeave={() => setHoveredCategoryId(null)}
                    aria-pressed={isSelected}
                    className={`grid w-full grid-cols-[minmax(0,1fr)_auto_auto] items-center gap-2 px-3 py-2.5 text-sm transition ${
                      isFocused ? "bg-slate-50/80 text-slate-800" : "text-slate-400"
                    } ${isSelected ? "ring-1 ring-inset ring-[var(--brand)]" : ""}`}
                  >
                    <span className="inline-flex min-w-0 items-center gap-2 text-left">
                      <span className="h-2.5 w-2.5 shrink-0 rounded-full" style={{ backgroundColor: color }} />
                      <span className="truncate font-medium">{row.name}</span>
                    </span>
                    <span className="text-right text-xs font-semibold">{formatMoney(row.amount, currency)}</span>
                    <span className="text-right text-xs font-semibold">{row.pct.toFixed(1)}%</span>
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}
    </article>
  );
}
