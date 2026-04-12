"use client";

import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import { useI18n } from "../../../components/i18n-provider";
import { ProtectedShell } from "../../../components/protected-shell";
import { AccountBalances } from "./AccountBalances";
import { BudgetProgressCard } from "./BudgetProgressCard";
import { DailyCashflowChart } from "./DailyCashflowChart";
import { DashboardFilters } from "./DashboardFilters";
import { DashboardSummaryStrip } from "./DashboardSummaryStrip";
import { KpiRow } from "./KpiRow";
import { RecentActivityPanel } from "./RecentActivityPanel";
import { UpcomingPanel } from "./UpcomingPanel";
import {
  AccountResponse,
  BudgetResponse,
  CalendarMonthResponse,
  CategoryResponse,
  createEmptyDashboardOverviewViewModel,
  formatMonthLabel,
  MonthlySummaryResponse,
  PageResponse,
  resolveAnchorMonth,
  resolveCurrentMonths,
  resolvePreviousMonths,
  TransactionResponse,
  buildDashboardOverviewViewModel,
} from "../dashboard-view-model";
import { CurrencyCode, DashboardOverviewViewModel, KPI, MonthPreset } from "../types";

type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = DEFAULT_API_BASE_URL.trim().replace(/\/+$/, "");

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

function asErrorMessage(result: PromiseSettledResult<unknown>, fallback: string) {
  if (result.status === "fulfilled") return null;
  if (result.reason instanceof Error && result.reason.message) return result.reason.message;
  return fallback;
}

function combineErrors(...messages: Array<string | null | undefined>) {
  return messages.find(Boolean) ?? null;
}

function buildLoadingKpis(t: (key: string) => string): KPI[] {
  return [
    { key: "balance", label: t("dashboard.cards.balance"), value: 0, deltaPct: 0, improvesWhen: "up" },
    { key: "income", label: t("calendar.type.income"), value: 0, deltaPct: 0, improvesWhen: "up" },
    { key: "expense", label: t("calendar.type.expense"), value: 0, deltaPct: 0, improvesWhen: "down" },
    { key: "net", label: t("dashboard.cards.remaining"), value: 0, deltaPct: 0, improvesWhen: "up" },
  ];
}

export function DashboardClient() {
  const { t } = useI18n();
  const [monthPreset, setMonthPreset] = useState<MonthPreset>("this_month");
  const [currency, setCurrency] = useState<CurrencyCode>("JPY");
  const [loading, setLoading] = useState(true);
  const anchorMonth = resolveAnchorMonth(monthPreset);
  const monthLabel = formatMonthLabel(anchorMonth);
  const emptyModel = useMemo(() => createEmptyDashboardOverviewViewModel(currency, monthLabel, t), [currency, monthLabel, t]);
  const [viewModel, setViewModel] = useState<DashboardOverviewViewModel>(emptyModel);
  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);

  useEffect(() => {
    let mounted = true;
    setLoading(true);
    setViewModel(createEmptyDashboardOverviewViewModel(currency, monthLabel, t));

    const currentMonths = resolveCurrentMonths(monthPreset);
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

    Promise.allSettled([
      Promise.all(currentMonths.map((month) => request<MonthlySummaryResponse>(`/reports/monthly-summary?month=${month}`))),
      Promise.all(previousMonths.map((month) => request<MonthlySummaryResponse>(`/reports/monthly-summary?month=${month}`))),
      Promise.all(currentMonths.map((month) => request<CalendarMonthResponse>(`/reports/calendar-month?month=${month}`))),
      request<AccountResponse[]>("/accounts"),
      request<CategoryResponse[]>("/categories"),
      request<BudgetResponse[]>(`/budgets?month=${anchorMonth}-01`),
      request<PageResponse<TransactionResponse>>("/transactions?page=0&size=12"),
    ])
      .then(([currentSummaryResult, previousSummaryResult, calendarResult, accountsResult, categoriesResult, budgetsResult, transactionsResult]) => {
        if (!mounted) return;

        setViewModel(
          buildDashboardOverviewViewModel({
            currency,
            monthLabel,
            t,
            currentSummaryResponses: currentSummaryResult.status === "fulfilled" ? currentSummaryResult.value : undefined,
            previousSummaryResponses: previousSummaryResult.status === "fulfilled" ? previousSummaryResult.value : undefined,
            calendarResponses: calendarResult.status === "fulfilled" ? calendarResult.value : undefined,
            accounts: accountsResult.status === "fulfilled" ? accountsResult.value : undefined,
            categories: categoriesResult.status === "fulfilled" ? categoriesResult.value : undefined,
            budgets: budgetsResult.status === "fulfilled" ? budgetsResult.value : undefined,
            transactions: transactionsResult.status === "fulfilled" ? transactionsResult.value.items || [] : undefined,
            errors: {
              moneyState: combineErrors(
                asErrorMessage(currentSummaryResult, t("dashboard.errors.loadReport")),
                asErrorMessage(previousSummaryResult, t("dashboard.errors.loadReport")),
                asErrorMessage(accountsResult, t("dashboard.errors.loadDashboardData")),
              ),
              spendingTrend: combineErrors(
                asErrorMessage(calendarResult, t("dashboard.errors.loadReport")),
                asErrorMessage(currentSummaryResult, t("dashboard.errors.loadReport")),
                asErrorMessage(previousSummaryResult, t("dashboard.errors.loadReport")),
              ),
              budgetProgress: asErrorMessage(budgetsResult, t("dashboard.errors.loadDashboardData")),
              reviewQueue:
                transactionsResult.status === "rejected" ? asErrorMessage(transactionsResult, t("dashboard.errors.loadDashboardData")) : null,
              optionalWidgets: asErrorMessage(accountsResult, t("dashboard.errors.loadDashboardData")),
            },
          }),
        );
      })
      .finally(() => {
        if (!mounted) return;
        setLoading(false);
      });

    return () => {
      mounted = false;
    };
  }, [anchorMonth, currency, monthLabel, monthPreset, t, token]);

  const netCard = viewModel.moneyState.kpis.find((item) => item.key === "net");
  const kpiItems = loading ? buildLoadingKpis(t) : viewModel.moneyState.kpis;

  return (
    <ProtectedShell title={t("nav.dashboard")} hideContentHeader>
      <div className="space-y-6">
        <section className="dashboard-panel px-5 py-5 md:px-6">
          <div className="flex flex-wrap items-start justify-between gap-5">
            <div className="max-w-2xl">
              <p className="eyebrow-label">{t("nav.dashboard")}</p>
              <div className="mt-2 flex flex-wrap items-center gap-3">
                <h1 className="text-[24px] font-semibold tracking-[-0.03em] text-slate-950 md:text-[28px]">{t("dashboard.heroTitle")}</h1>
                <span
                  className={`inline-flex rounded-full px-2.5 py-1 text-[11px] font-semibold ${
                    viewModel.moneyState.summaryStatus.tone === "positive"
                      ? "bg-emerald-50 text-emerald-700"
                      : viewModel.moneyState.summaryStatus.tone === "negative"
                        ? "bg-amber-50 text-amber-700"
                        : "bg-slate-100 text-slate-700"
                  }`}
                >
                  {loading ? "..." : viewModel.moneyState.summaryStatus.label}
                </span>
              </div>
              <p className="mt-3 max-w-2xl text-sm leading-6 text-slate-600">{t("dashboard.heroDescription")}</p>
            </div>

            <div className="flex flex-wrap items-center gap-3">
              <span className="inline-flex rounded-full border border-slate-200 bg-slate-50 px-3 py-2 text-xs font-semibold text-slate-700">
                {monthLabel}
              </span>
              <span className="inline-flex rounded-full border border-slate-200 bg-white px-3 py-2 text-xs font-semibold text-slate-700">
                {currency}
              </span>
              <Link
                href={viewModel.moneyState.primaryActionTarget}
                className="inline-flex items-center justify-center rounded-[14px] bg-[var(--brand)] px-5 py-3 text-sm font-semibold text-white transition hover:bg-[var(--brand-strong)]"
              >
                {t("dashboard.actions.addTransaction")}
              </Link>
            </div>
          </div>

          <div className="mt-5 border-t border-slate-200 pt-4">
            <DashboardFilters
              monthPreset={monthPreset}
              currency={currency}
              onMonthPresetChange={setMonthPreset}
              onCurrencyChange={setCurrency}
            />
          </div>
        </section>

        <DashboardSummaryStrip
          monthLabel={monthLabel}
          currency={currency}
          summaryStatus={viewModel.moneyState.summaryStatus}
          primaryValue={netCard?.value ?? 0}
          loading={loading}
        />

        {viewModel.moneyState.error ? (
          <section className="rounded-[18px] border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800">{viewModel.moneyState.error}</section>
        ) : null}

        {loading || kpiItems.length > 0 ? <KpiRow items={kpiItems} currency={currency} loading={loading} /> : null}

        {!loading && !viewModel.moneyState.hasAnyActivity ? (
          <section className="dashboard-panel px-8 py-10 text-center">
            <p className="eyebrow-label">{t("dashboard.empty.noActivityEyebrow")}</p>
            <h2 className="mt-3 text-2xl font-semibold text-slate-950">{t("dashboard.empty.noActivityTitle")}</h2>
            <p className="mx-auto mt-3 max-w-xl text-sm leading-6 text-slate-600">{t("dashboard.empty.noActivityDescription")}</p>
            <Link
              href="/transactions/new"
              className="mt-6 inline-flex items-center justify-center rounded-[14px] bg-[var(--brand)] px-5 py-3 text-sm font-semibold text-white transition hover:bg-[var(--brand-strong)]"
            >
              {t("dashboard.actions.addTransaction")}
            </Link>
          </section>
        ) : (
          <>
            <div className="grid gap-6 xl:grid-cols-[minmax(0,1.25fr)_minmax(320px,0.95fr)]">
              <DailyCashflowChart
                data={viewModel.spendingTrend.points}
                currency={currency}
                loading={loading}
                insight={viewModel.spendingTrend.insight}
                comparisonLabel={viewModel.spendingTrend.comparisonLabel}
                error={viewModel.spendingTrend.error}
              />
              <BudgetProgressCard
                items={viewModel.budgetProgress.items}
                currency={currency}
                loading={loading}
                error={viewModel.budgetProgress.error}
              />
            </div>

            <div className="grid gap-6 xl:grid-cols-[minmax(300px,0.82fr)_minmax(0,1.18fr)]">
              <UpcomingPanel />
              <RecentActivityPanel items={viewModel.reviewQueue.items} loading={loading} error={viewModel.reviewQueue.error} />
            </div>

            {viewModel.optionalWidgets.accounts.length > 0 || viewModel.optionalWidgets.error ? (
              <>
                <div className="hidden md:block">
                  <section className="space-y-4">
                    <div>
                      <p className="eyebrow-label">{t("dashboard.optional.sectionEyebrow")}</p>
                      <h2 className="mt-2 text-xl font-semibold text-slate-950">{t("dashboard.optional.title")}</h2>
                      <p className="mt-2 text-sm leading-6 text-slate-600">{t("dashboard.optional.description")}</p>
                    </div>
                    <AccountBalances
                      accounts={viewModel.optionalWidgets.accounts}
                      loading={loading}
                      error={viewModel.optionalWidgets.error}
                    />
                  </section>
                </div>

                <details className="dashboard-panel md:hidden">
                  <summary className="cursor-pointer list-none px-4 py-4">
                    <p className="eyebrow-label">{t("dashboard.optional.sectionEyebrow")}</p>
                    <h2 className="mt-2 text-lg font-semibold text-slate-950">{t("dashboard.optional.title")}</h2>
                    <p className="mt-1 text-sm leading-6 text-slate-600">{t("dashboard.optional.mobileSummary")}</p>
                  </summary>
                  <div className="px-4 pb-4">
                    <AccountBalances
                      accounts={viewModel.optionalWidgets.accounts}
                      loading={loading}
                      error={viewModel.optionalWidgets.error}
                    />
                  </div>
                </details>
              </>
            ) : null}
          </>
        )}
      </div>
    </ProtectedShell>
  );
}
