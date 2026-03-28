"use client";

import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import { useI18n } from "../../../components/i18n-provider";
import { ProtectedShell } from "../../../components/protected-shell";
import { CurrencyCode, DashboardAnalyticsData, MonthPreset, TimeRange } from "../types";
import { DashboardFilters } from "./DashboardFilters";
import { KpiRow } from "./KpiRow";
import { DailyCashflowChart } from "./DailyCashflowChart";
import { CategoryDonut } from "./CategoryDonut";
import { AccountBalances } from "./AccountBalances";

type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };
type AccountResponse = { id: string; name: string; currency: string; balanceSnapshot: number };
type MonthlySummaryResponse = {
  summaries: Array<{
    currency: string;
    incomeTotal: number;
    expenseTotal: number;
    balance: number;
    byCategory: Array<{ categoryId: string; name: string; type: string; total: number }>;
  }>;
};
type CalendarMonthResponse = {
  month: string;
  days: Array<{
    date: string;
    incomeTotal: number;
    expenseTotal: number;
    net: number;
    transferCount: number;
    transactionCount: number;
  }>;
};

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = DEFAULT_API_BASE_URL.trim().replace(/\/+$/, "");

const EMPTY_DATA: DashboardAnalyticsData = {
  kpis: [],
  cashflow: [],
  categories: [],
  accounts: [],
};

function extractErrorMessage(payload: unknown): string {
  if (!payload) return "Request failed. The server did not return a response.";
  if (typeof payload === "string") return payload;
  if (typeof payload === "object") {
    const err = payload as ApiError;
    if (err.error) return [err.error.code, err.error.message].filter(Boolean).join(" — ") || "Request failed.";
    return [err.code, err.message].filter(Boolean).join(" — ") || "Request failed.";
  }
  return "Request failed.";
}

function toMonthKey(date: Date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}`;
}

function shiftMonth(month: string, delta: number) {
  const [year, numericMonth] = month.split("-").map(Number);
  const next = new Date(year, numericMonth - 1 + delta, 1);
  return toMonthKey(next);
}

function resolveAnchorMonth(preset: MonthPreset) {
  const now = new Date();
  if (preset === "last_month") {
    return toMonthKey(new Date(now.getFullYear(), now.getMonth() - 1, 1));
  }
  return toMonthKey(new Date(now.getFullYear(), now.getMonth(), 1));
}

function resolveCurrentMonths(range: TimeRange, preset: MonthPreset) {
  const anchor = resolveAnchorMonth(preset);
  if (preset === "ytd") {
    const [year, month] = anchor.split("-").map(Number);
    return Array.from({ length: month }, (_, index) => `${year}-${String(index + 1).padStart(2, "0")}`);
  }
  const span = range === "month" ? 1 : range === "3m" ? 3 : 6;
  return Array.from({ length: span }, (_, index) => shiftMonth(anchor, index - (span - 1)));
}

function resolvePreviousMonths(currentMonths: string[]) {
  return currentMonths.map((month) => shiftMonth(month, -currentMonths.length));
}

function normalizeNumber(value: number | string | null | undefined) {
  const parsed = Number(value ?? 0);
  return Number.isFinite(parsed) ? parsed : 0;
}

function buildKpis(
  current: MonthlySummaryResponse["summaries"][number] | undefined,
  previous: MonthlySummaryResponse["summaries"][number] | undefined,
  labels: { income: string; expense: string; net: string; balance: string },
) {
  const currentIncome = normalizeNumber(current?.incomeTotal);
  const currentExpense = normalizeNumber(current?.expenseTotal);
  const currentBalance = normalizeNumber(current?.balance);
  const currentNet = currentIncome - currentExpense;

  const previousIncome = normalizeNumber(previous?.incomeTotal);
  const previousExpense = normalizeNumber(previous?.expenseTotal);
  const previousBalance = normalizeNumber(previous?.balance);
  const previousNet = previousIncome - previousExpense;

  const delta = (currentValue: number, previousValue: number) => {
    if (previousValue === 0) return currentValue === 0 ? 0 : 100;
    return ((currentValue - previousValue) / Math.abs(previousValue)) * 100;
  };

  return [
    { key: "income", label: labels.income, value: currentIncome, deltaPct: delta(currentIncome, previousIncome) },
    { key: "expense", label: labels.expense, value: currentExpense, deltaPct: delta(currentExpense, previousExpense) },
    { key: "net", label: labels.net, value: currentNet, deltaPct: delta(currentNet, previousNet) },
    { key: "balance", label: labels.balance, value: currentBalance, deltaPct: delta(currentBalance, previousBalance) },
  ];
}

function aggregateSummaries(
  responses: MonthlySummaryResponse[],
  currency: CurrencyCode,
): MonthlySummaryResponse["summaries"][number] | undefined {
  const matching = responses
    .flatMap((response) => response.summaries || [])
    .filter((summary) => summary.currency === currency);
  if (matching.length === 0) return undefined;

  const categoryTotals = new Map<string, { categoryId: string; name: string; type: string; total: number }>();
  let incomeTotal = 0;
  let expenseTotal = 0;
  let balance = 0;

  matching.forEach((summary) => {
    incomeTotal += normalizeNumber(summary.incomeTotal);
    expenseTotal += normalizeNumber(summary.expenseTotal);
    balance += normalizeNumber(summary.balance);
    (summary.byCategory || []).forEach((category) => {
      const existing = categoryTotals.get(category.categoryId);
      const total = normalizeNumber(category.total);
      if (existing) {
        existing.total += total;
      } else {
        categoryTotals.set(category.categoryId, {
          categoryId: category.categoryId,
          name: category.name,
          type: category.type,
          total,
        });
      }
    });
  });

  return {
    currency,
    incomeTotal,
    expenseTotal,
    balance,
    byCategory: Array.from(categoryTotals.values()),
  };
}

function buildCashflow(responses: CalendarMonthResponse[]) {
  const rows = responses
    .flatMap((response) => response.days || [])
    .slice()
    .sort((a, b) => a.date.localeCompare(b.date));
  let cumulative = 0;
  return rows.map((row) => {
    const income = normalizeNumber(row.incomeTotal);
    const expense = normalizeNumber(row.expenseTotal);
    cumulative += normalizeNumber(row.net);
    return {
      date: row.date,
      income,
      expense,
      cumulative,
    };
  });
}

export function DashboardClient() {
  const { t } = useI18n();
  const [range, setRange] = useState<TimeRange>("month");
  const [monthPreset, setMonthPreset] = useState<MonthPreset>("this_month");
  const [currency, setCurrency] = useState<CurrencyCode>("JPY");
  const [activeCategoryId, setActiveCategoryId] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [data, setData] = useState<DashboardAnalyticsData>(EMPTY_DATA);
  const [error, setError] = useState<string | null>(null);
  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);

  useEffect(() => {
    let mounted = true;
    setLoading(true);
    setError(null);

    const currentMonths = resolveCurrentMonths(range, monthPreset);
    const previousMonths = resolvePreviousMonths(currentMonths);
    const request = async <T,>(path: string): Promise<T> => {
      const headers = new Headers();
      if (token) headers.set("Authorization", `Bearer ${token}`);
      const res = await fetch(`${API_BASE_URL}${path}`, { headers });
      const text = await res.text();
      let payload: unknown = null;
      try {
        payload = text ? JSON.parse(text) : null;
      } catch {
        payload = text;
      }
      if (!res.ok) throw new Error(extractErrorMessage(payload));
      return payload as T;
    };

    Promise.all([
      Promise.all(currentMonths.map((month) => request<MonthlySummaryResponse>(`/reports/monthly-summary?month=${month}`))),
      Promise.all(previousMonths.map((month) => request<MonthlySummaryResponse>(`/reports/monthly-summary?month=${month}`))),
      Promise.all(currentMonths.map((month) => request<CalendarMonthResponse>(`/reports/calendar-month?month=${month}`))),
      request<AccountResponse[]>("/accounts"),
    ])
      .then(([currentSummaryResponses, previousSummaryResponses, calendarResponses, accounts]) => {
        if (!mounted) return;
        const currentSummary = aggregateSummaries(currentSummaryResponses, currency);
        const previousSummary = aggregateSummaries(previousSummaryResponses, currency);
        const categories = (currentSummary?.byCategory || [])
          .filter((item) => item.type?.toLowerCase() === "expense")
          .sort((a, b) => normalizeNumber(b.total) - normalizeNumber(a.total))
          .map((item) => ({
            id: item.categoryId,
            name: item.name,
            amount: normalizeNumber(item.total),
          }));
        const accountBalances = (accounts || [])
          .filter((account) => account.currency === currency)
          .map((account) => ({
            id: account.id,
            name: account.name,
            balance: normalizeNumber(account.balanceSnapshot),
            currency: account.currency,
          }));
        const result: DashboardAnalyticsData = {
          kpis: buildKpis(currentSummary, previousSummary, {
            income: t("calendar.type.income"),
            expense: t("calendar.type.expense"),
            net: t("dashboard.cards.net"),
            balance: t("dashboard.cards.balance"),
          }),
          cashflow: buildCashflow(calendarResponses),
          categories,
          accounts: accountBalances,
        };

        setData(result);
        if (activeCategoryId && !result.categories.some((item) => item.id === activeCategoryId)) {
          setActiveCategoryId(null);
        }
      })
      .catch((err: Error) => {
        if (!mounted) return;
        setData({
          ...EMPTY_DATA,
          kpis: buildKpis(undefined, undefined, {
            income: t("calendar.type.income"),
            expense: t("calendar.type.expense"),
            net: t("dashboard.cards.net"),
            balance: t("dashboard.cards.balance"),
          }),
        });
        setError(err.message || t("dashboard.errors.loadDashboardData"));
      })
      .finally(() => {
        if (!mounted) return;
        setLoading(false);
      });

    return () => {
      mounted = false;
    };
  }, [range, monthPreset, currency, token, t]);

  const hasData = data.cashflow.length > 0 && data.categories.length > 0;

  return (
    <ProtectedShell title={t("nav.dashboard")} description={t("dashboard.heroDescription")}>
      <div className="space-y-6">
        <section className="app-card overflow-hidden px-5 py-5 md:px-6 md:py-6">
          <div className="grid gap-6 lg:grid-cols-[minmax(0,1.2fr)_320px]">
            <div className="space-y-3">
              <p className="eyebrow-label">{t("navGroups.overview")}</p>
              <div className="space-y-2">
                <h1 className="text-2xl font-bold tracking-tight text-slate-950 md:text-3xl">{t("dashboard.heroTitle")}</h1>
                <p className="max-w-2xl text-sm leading-6 text-slate-600 md:text-base">{t("dashboard.heroDescription")}</p>
              </div>
            </div>
            <div className="app-card-subtle px-4 py-4">
              <p className="eyebrow-label">{t("dashboard.signalsTitle")}</p>
              <ul className="mt-3 space-y-3 text-sm text-slate-600">
                <li className="rounded-2xl border border-white/70 bg-white/75 px-3 py-3">{t("dashboard.signal1")}</li>
                <li className="rounded-2xl border border-white/70 bg-white/75 px-3 py-3">{t("dashboard.signal2")}</li>
                <li className="rounded-2xl border border-white/70 bg-white/75 px-3 py-3">{t("dashboard.signal3")}</li>
              </ul>
            </div>
          </div>
        </section>

        {error ? <section className="rounded-2xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-700 shadow-sm">{error}</section> : null}

        <DashboardFilters
          monthPreset={monthPreset}
          currency={currency}
          onMonthPresetChange={setMonthPreset}
          onCurrencyChange={setCurrency}
        />

        <KpiRow items={data.kpis} currency={currency} loading={loading} />

        {!loading && !hasData ? (
          <section className="app-card px-8 py-10 text-center">
            <p className="eyebrow-label">{t("dashboard.empty.noActivityEyebrow")}</p>
            <h2 className="mt-3 text-2xl font-semibold text-slate-950">{t("dashboard.empty.noActivityTitle")}</h2>
            <p className="mx-auto mt-3 max-w-xl text-sm leading-6 text-slate-600">{t("dashboard.empty.noActivityDescription")}</p>
            <Link
              href="/transactions/new"
              className="mt-6 inline-flex items-center justify-center rounded-2xl bg-[var(--brand)] px-5 py-3 text-sm font-semibold text-white shadow-[0_14px_28px_rgba(40,84,232,0.24)] transition hover:bg-[var(--brand-strong)]"
            >
              {t("dashboard.empty.addTransaction")}
            </Link>
          </section>
        ) : (
          <>
            <DailyCashflowChart data={data.cashflow} currency={currency} range={range} onRangeChange={setRange} loading={loading} />

            <CategoryDonut
              categories={data.categories}
              currency={currency}
              activeCategoryId={activeCategoryId}
              onSelectCategory={(id) => setActiveCategoryId((prev) => (prev === id ? null : id))}
              onClear={() => setActiveCategoryId(null)}
              loading={loading}
            />

            <AccountBalances accounts={data.accounts} loading={loading} />
          </>
        )}
      </div>
    </ProtectedShell>
  );
}
