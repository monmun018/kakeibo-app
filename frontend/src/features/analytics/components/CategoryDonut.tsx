"use client";

import { BookOpen, Car, CircleHelp, Gamepad2, Heart, ReceiptText, Utensils } from "lucide-react";
import type { LucideIcon } from "lucide-react";
import { useMemo, useState } from "react";
import { Cell, Pie, PieChart, Tooltip } from "recharts";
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
    <article className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm" aria-label="Spending by category">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="text-base font-semibold text-slate-900">
            {selected ? `Spending by category - ${selected.name}` : "Spending by category"}
          </h2>
          <p className="text-sm text-slate-500">Click a category to filter the dashboard.</p>
          <p className="mt-1 text-xs font-medium text-slate-500">
            Total: {formatMoney(total, currency)}
          </p>
        </div>
        {activeCategoryId ? (
          <button
            type="button"
            onClick={onClear}
            className="rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-50"
          >
            Clear
          </button>
        ) : null}
      </div>

      {loading ? (
        <div className="mt-4 flex gap-3">
          <Skeleton className="h-[300px] min-w-0 flex-1 rounded-lg" />
          <Skeleton className="h-[300px] min-w-0 flex-1 rounded-lg" />
        </div>
      ) : (
        <div className="mt-4 flex gap-3">
          <div className="flex h-[300px] min-w-0 flex-1 items-center justify-center rounded-lg border border-slate-200">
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
                {selected ? selected.name : "Total"}
              </text>
              <text x={150} y={164} textAnchor="middle" className="fill-slate-900 text-base font-bold">
                {formatMoney(selected ? selected.amount : total, currency)}
              </text>
              <Tooltip isAnimationActive={false} content={<DonutTooltip currency={currency} total={total} />} />
            </PieChart>
          </div>

          <div className="h-[300px] min-w-0 flex-1 overflow-hidden rounded-lg border border-slate-200">
            <div className="grid grid-cols-[minmax(0,1fr)_auto_auto] bg-slate-50 px-2 py-2 text-[11px] font-semibold uppercase tracking-wide text-slate-500">
              <span>Category</span>
              <span className="text-right">Amount</span>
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
                    className={`grid w-full grid-cols-[minmax(0,1fr)_auto_auto] items-center gap-2 px-2 py-2 text-sm transition ${
                      isFocused ? "bg-slate-50 text-slate-800" : "text-slate-400"
                    } ${isSelected ? "ring-1 ring-inset ring-slate-300" : ""}`}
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
