"use client";

import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import { ArrowRight, Plus } from "lucide-react";
import { useI18n } from "../../../components/i18n-provider";
import { ProtectedShell } from "../../../components/protected-shell";
import { formatCurrencyAmount } from "../../../lib/money-format";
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
    if (err.error)
      return [err.error.code, err.error.message].filter(Boolean).join(" — ") || "Request failed.";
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
  const emptyModel = useMemo(
    () => createEmptyDashboardOverviewViewModel(currency, monthLabel, t),
    [currency, monthLabel, t],
  );
  const [viewModel, setViewModel] = useState<DashboardOverviewViewModel>(emptyModel);
  const token = useMemo(
    () => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""),
    [],
  );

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
      Promise.all(
        currentMonths.map((month) =>
          request<MonthlySummaryResponse>(`/reports/monthly-summary?month=${month}`),
        ),
      ),
      Promise.all(
        previousMonths.map((month) =>
          request<MonthlySummaryResponse>(`/reports/monthly-summary?month=${month}`),
        ),
      ),
      Promise.all(
        currentMonths.map((month) =>
          request<CalendarMonthResponse>(`/reports/calendar-month?month=${month}`),
        ),
      ),
      request<AccountResponse[]>("/accounts"),
      request<CategoryResponse[]>("/categories"),
      request<BudgetResponse[]>(`/budgets?month=${anchorMonth}-01`),
      request<PageResponse<TransactionResponse>>("/transactions?page=0&size=12"),
    ])
      .then(
        ([
          currentSummaryResult,
          previousSummaryResult,
          calendarResult,
          accountsResult,
          categoriesResult,
          budgetsResult,
          transactionsResult,
        ]) => {
          if (!mounted) return;

          setViewModel(
            buildDashboardOverviewViewModel({
              currency,
              monthLabel,
              t,
              currentSummaryResponses:
                currentSummaryResult.status === "fulfilled" ? currentSummaryResult.value : undefined,
              previousSummaryResponses:
                previousSummaryResult.status === "fulfilled" ? previousSummaryResult.value : undefined,
              calendarResponses: calendarResult.status === "fulfilled" ? calendarResult.value : undefined,
              accounts: accountsResult.status === "fulfilled" ? accountsResult.value : undefined,
              categories: categoriesResult.status === "fulfilled" ? categoriesResult.value : undefined,
              budgets: budgetsResult.status === "fulfilled" ? budgetsResult.value : undefined,
              transactions:
                transactionsResult.status === "fulfilled" ? transactionsResult.value.items || [] : undefined,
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
                  transactionsResult.status === "rejected"
                    ? asErrorMessage(transactionsResult, t("dashboard.errors.loadDashboardData"))
                    : null,
                optionalWidgets: asErrorMessage(accountsResult, t("dashboard.errors.loadDashboardData")),
              },
            }),
          );
        },
      )
      .finally(() => {
        if (!mounted) return;
        setLoading(false);
      });

    return () => {
      mounted = false;
    };
  }, [anchorMonth, currency, monthLabel, monthPreset, t, token]);

  const kpiItems = loading ? buildLoadingKpis(t) : viewModel.moneyState.kpis;
  const netCard = kpiItems.find((item) => item.key === "net");
  const balanceCard = kpiItems.find((item) => item.key === "balance");
  const incomeCard = kpiItems.find((item) => item.key === "income");
  const expenseCard = kpiItems.find((item) => item.key === "expense");
  const heroAccounts = viewModel.optionalWidgets.accounts.slice(0, 4);
  const summaryToneClass =
    viewModel.moneyState.summaryStatus.tone === "positive"
      ? "bg-emerald-50 text-emerald-700"
      : viewModel.moneyState.summaryStatus.tone === "negative"
        ? "bg-amber-50 text-amber-700"
        : "bg-white/15 text-white";

  return (
    <ProtectedShell title={t("nav.dashboard")} hideContentHeader>
      <div className="space-y-6">
        <section className="app-hero-shell relative overflow-hidden rounded-[34px] px-5 py-6 text-white md:px-7 md:py-7">
          <div
            className="absolute -right-10 top-[-64px] h-[220px] w-[220px] rounded-full bg-white/10"
            aria-hidden="true"
          />
          <div
            className="absolute bottom-[-52px] right-[88px] h-[140px] w-[140px] rounded-full bg-white/5"
            aria-hidden="true"
          />

          <div className="relative flex flex-col gap-6">
            <div className="flex flex-wrap items-start justify-between gap-5">
              <div className="max-w-3xl">
                <p className="text-[12px] font-semibold uppercase tracking-[0.22em] text-white/70">
                  {t("nav.dashboard")}
                </p>
                <div className="mt-3 flex flex-wrap items-center gap-3">
                  <h1 className="text-[28px] font-extrabold tracking-[-0.05em] text-white md:text-[36px]">
                    {t("dashboard.heroTitle")}
                  </h1>
                  <span
                    className={`inline-flex rounded-full px-3 py-1.5 text-[11px] font-semibold ${summaryToneClass}`}
                  >
                    {loading ? "..." : viewModel.moneyState.summaryStatus.label}
                  </span>
                </div>
                <p className="mt-3 max-w-2xl text-sm leading-6 text-white/76 md:text-[15px]">
                  {t("dashboard.heroDescription")}
                </p>
              </div>

              <div className="flex flex-wrap items-center gap-3">
                <span className="app-soft-chip border-white/10 bg-white/12 text-white">{monthLabel}</span>
                <span className="app-soft-chip border-white/10 bg-white text-[var(--color-text-strong)]">
                  {currency}
                </span>
                <Link
                  href={viewModel.moneyState.primaryActionTarget}
                  className="inline-flex items-center justify-center gap-2 rounded-full bg-white px-5 py-3 text-sm font-bold text-[var(--color-primary-900)] shadow-[0_14px_30px_rgba(5,16,13,0.18)] transition hover:bg-white/95"
                >
                  <Plus className="h-4 w-4" />
                  {t("dashboard.actions.addTransaction")}
                </Link>
              </div>
            </div>

            <div className="grid gap-4 lg:grid-cols-[minmax(0,1.15fr)_minmax(320px,0.85fr)]">
              <div>
                <p className="text-[11px] font-semibold uppercase tracking-[0.22em] text-white/60">
                  {t("dashboard.cards.balance")}
                </p>
                <div className="mt-2 text-[38px] font-extrabold tracking-[-0.05em] md:text-[48px]">
                  {loading
                    ? "..."
                    : balanceCard?.value !== undefined
                      ? formatCurrencyAmount(balanceCard.value, currency)
                      : "..."}
                </div>
                <div className="mt-4 grid gap-3 md:grid-cols-3">
                  {[
                    {
                      label: t("calendar.type.income"),
                      value: incomeCard?.value ?? 0,
                      tone: "text-emerald-200",
                    },
                    {
                      label: t("calendar.type.expense"),
                      value: expenseCard?.value ?? 0,
                      tone: "text-rose-100",
                    },
                    {
                      label: t("dashboard.cards.remaining"),
                      value: netCard?.value ?? 0,
                      tone: "text-amber-100",
                    },
                  ].map((item) => (
                    <div key={item.label} className="app-stat-chip rounded-[20px] px-4 py-3">
                      <p className="text-[10px] font-semibold uppercase tracking-[0.18em] text-white/60">
                        {item.label}
                      </p>
                      <p className={`mt-2 text-lg font-bold tracking-[-0.03em] ${item.tone}`}>
                        {loading ? "..." : formatCurrencyAmount(item.value, currency)}
                      </p>
                    </div>
                  ))}
                </div>
              </div>

              <div className="rounded-[28px] border border-white/12 bg-white/10 p-4 backdrop-blur-sm">
                <div className="flex items-center justify-between gap-3">
                  <div>
                    <p className="text-[11px] font-semibold uppercase tracking-[0.22em] text-white/60">
                      {t("dashboard.controls.filtersTitle")}
                    </p>
                    <p className="mt-2 text-lg font-semibold tracking-[-0.03em] text-white">
                      {t("dashboard.summaryStrip.label")}
                    </p>
                  </div>
                  <Link
                    href="/accounts"
                    className="inline-flex items-center gap-1 text-xs font-semibold text-white/80 transition hover:text-white"
                  >
                    {t("nav.accounts")}
                    <ArrowRight className="h-3.5 w-3.5" />
                  </Link>
                </div>
                <div className="mt-4 rounded-[24px] bg-white/88 p-4 text-[var(--color-text-strong)]">
                  <DashboardFilters
                    monthPreset={monthPreset}
                    currency={currency}
                    onMonthPresetChange={setMonthPreset}
                    onCurrencyChange={setCurrency}
                  />
                </div>
              </div>
            </div>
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
          <section className="rounded-[18px] border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800">
            {viewModel.moneyState.error}
          </section>
        ) : null}

        <section className="app-section-card px-5 py-5">
          <div className="flex items-center justify-between gap-3">
            <div>
              <p className="eyebrow-label">{t("dashboard.optional.sectionEyebrow")}</p>
              <h2 className="mt-2 text-[20px] font-bold tracking-[-0.03em] text-[var(--color-text-strong)]">
                {t("dashboard.labels.accountBalances")}
              </h2>
            </div>
            <Link
              href="/accounts"
              className="inline-flex items-center gap-2 rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2 text-sm font-semibold text-[var(--color-text-base)] transition hover:bg-white"
            >
              {t("nav.accounts")}
              <ArrowRight className="h-4 w-4" />
            </Link>
          </div>

          <div className="mt-4 flex gap-3 overflow-x-auto pb-1">
            {loading && heroAccounts.length === 0
              ? Array.from({ length: 4 }).map((_, index) => (
                  <div
                    key={index}
                    className="h-[108px] min-w-[180px] rounded-[20px] bg-[var(--color-surface-muted)]"
                  />
                ))
              : heroAccounts.map((account) => (
                  <div
                    key={account.id}
                    className="min-w-[180px] rounded-[22px] border border-[var(--color-border-default)] bg-white px-4 py-4 shadow-[var(--shadow-soft)]"
                  >
                    <p className="truncate text-sm font-semibold text-[var(--color-text-base)]">
                      {account.name}
                    </p>
                    <p className="mt-3 text-[24px] font-extrabold tracking-[-0.04em] text-[var(--color-text-strong)]">
                      {formatCurrencyAmount(account.balance, account.currency)}
                    </p>
                    <p className="mt-2 text-xs text-[var(--color-text-muted)]">{account.currency}</p>
                  </div>
                ))}
            {!loading ? (
              <Link
                href="/accounts"
                className="app-empty-card flex min-w-[160px] items-center justify-center px-4 py-4 text-center text-sm font-semibold text-[var(--color-text-base)] transition hover:bg-white"
              >
                {t("dashboard.actions.viewTransactions")}
              </Link>
            ) : null}
          </div>
        </section>

        {loading || kpiItems.length > 0 ? (
          <KpiRow items={kpiItems} currency={currency} loading={loading} />
        ) : null}

        {!loading && !viewModel.moneyState.hasAnyActivity ? (
          <section className="app-empty-card px-8 py-10 text-center">
            <p className="eyebrow-label">{t("dashboard.empty.noActivityEyebrow")}</p>
            <h2 className="mt-3 text-2xl font-semibold text-slate-950">
              {t("dashboard.empty.noActivityTitle")}
            </h2>
            <p className="mx-auto mt-3 max-w-xl text-sm leading-6 text-slate-600">
              {t("dashboard.empty.noActivityDescription")}
            </p>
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
              <RecentActivityPanel
                items={viewModel.reviewQueue.items}
                loading={loading}
                error={viewModel.reviewQueue.error}
              />
            </div>

            {viewModel.optionalWidgets.accounts.length > 0 || viewModel.optionalWidgets.error ? (
              <>
                <div className="hidden md:block">
                  <section className="space-y-4">
                    <div>
                      <p className="eyebrow-label">{t("dashboard.optional.sectionEyebrow")}</p>
                      <h2 className="mt-2 text-xl font-semibold text-slate-950">
                        {t("dashboard.optional.title")}
                      </h2>
                      <p className="mt-2 text-sm leading-6 text-slate-600">
                        {t("dashboard.optional.description")}
                      </p>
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
                    <h2 className="mt-2 text-lg font-semibold text-slate-950">
                      {t("dashboard.optional.title")}
                    </h2>
                    <p className="mt-1 text-sm leading-6 text-slate-600">
                      {t("dashboard.optional.mobileSummary")}
                    </p>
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
