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
import { isUiDemoMode } from "../../../lib/ui-demo-mode";
import { demoAccounts, demoTransactions, formatVnd } from "../../../lib/ui-demo-data";
import { Surface } from "../../../components/ui/surface";
import { EmptyState } from "../../../components/ui/empty-state";
import { Button } from "../../../components/button";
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
  if (isUiDemoMode()) {
    const income = demoTransactions.filter((tx) => tx.type === "income").reduce((sum, tx) => sum + tx.amount, 0);
    const expense = demoTransactions.filter((tx) => tx.type === "expense").reduce((sum, tx) => sum + tx.amount, 0);
    const balance = demoAccounts.reduce((sum, acc) => sum + acc.currentBalance, 0);

    return (
      <ProtectedShell title={t("nav.dashboard")} hideContentHeader>
        <div className="space-y-5">
          <section className="app-hero-shell relative overflow-hidden rounded-[18px] px-4 py-5 text-white md:px-5 md:py-6">
            <div className="absolute -right-10 top-[-64px] h-[220px] w-[220px] rounded-full bg-white/10" aria-hidden="true" />
            <div className="absolute bottom-[-52px] right-[88px] h-[140px] w-[140px] rounded-full bg-white/5" aria-hidden="true" />
            <div className="relative flex flex-col gap-5">
              <div className="flex flex-wrap items-start justify-between gap-5">
                <div className="max-w-3xl">
                  <p className="eyebrow-label text-white/70">{t("nav.dashboard")}</p>
                  <h1 className="headline-lg md:display-sm mt-3 text-white">{t("dashboard.heroTitle")}</h1>
                  <p className="body-lg mt-3 max-w-2xl text-white/76">{t("dashboard.heroDescription")}</p>
                </div>

                <div className="flex flex-wrap items-center gap-3">
                  <a href="/transactions/new" className="inline-flex">
                    <Button variant="secondary">+ {t("dashboard.actions.addTransaction")}</Button>
                  </a>
                  <a href="/transactions" className="inline-flex">
                    <Button variant="secondary">{t("dashboard.actions.viewTransactions")}</Button>
                  </a>
                </div>
              </div>

              <div className="grid gap-3 md:grid-cols-3">
                <div className="app-stat-chip rounded-[16px] px-4 py-3">
                  <p className="eyebrow-label text-white/70">{t("dashboard.cards.balance")}</p>
                  <p className="display-sm mt-2 text-white">{formatVnd(balance)}đ</p>
                </div>
                <div className="app-stat-chip rounded-[16px] px-4 py-3">
                  <p className="eyebrow-label text-white/70">{t("calendar.type.income")}</p>
                  <p className="display-sm mt-2 text-white">+{formatVnd(income)}đ</p>
                </div>
                <div className="app-stat-chip rounded-[16px] px-4 py-3">
                  <p className="eyebrow-label text-white/70">{t("calendar.type.expense")}</p>
                  <p className="display-sm mt-2 text-white">-{formatVnd(expense)}đ</p>
                </div>
              </div>
            </div>
          </section>

          <div className="grid gap-4 lg:grid-cols-2">
            <Surface padding="md">
              <p className="eyebrow-label">{t("dashboard.sections.review")}</p>
              <h2 className="headline-sm mt-2 text-[var(--color-text-strong)]">{t("dashboard.recent.title")}</h2>
              <p className="body-md mt-2 text-[var(--color-text-muted)]">{t("dashboard.recent.description")}</p>
              <div className="mt-4 grid gap-2">
                {demoTransactions.slice(0, 4).map((tx) => (
                  <div key={tx.id} className="flex items-center justify-between gap-3 rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-4 py-3">
                    <div className="min-w-0">
                      <p className="title-sm truncate text-[var(--color-text-strong)]">{tx.title}</p>
                      <p className="body-sm truncate text-[var(--color-text-muted)]">{tx.subtitle}</p>
                    </div>
                    <p className="title-sm shrink-0 text-[var(--color-text-strong)]">{formatVnd(tx.amount)}đ</p>
                  </div>
                ))}
              </div>
            </Surface>

            <Surface padding="md">
              <p className="eyebrow-label">{t("dashboard.sections.balancePosture")}</p>
              <h2 className="headline-sm mt-2 text-[var(--color-text-strong)]">{t("dashboard.labels.accountBalances")}</h2>
              <p className="body-md mt-2 text-[var(--color-text-muted)]">{t("dashboard.labels.currentDistribution")}</p>
              <div className="mt-4 grid gap-2">
                {demoAccounts.map((acc) => (
                  <div key={acc.id} className="flex items-center justify-between gap-3 rounded-[14px] border border-[var(--color-border-subtle)] bg-white px-4 py-3 shadow-[var(--shadow-soft)]">
                    <div className="min-w-0">
                      <p className="title-sm truncate text-[var(--color-text-strong)]">{acc.name}</p>
                      <p className="body-sm text-[var(--color-text-muted)]">{acc.currency}</p>
                    </div>
                    <p className="title-sm shrink-0 text-[var(--color-text-strong)]">{formatVnd(acc.currentBalance)}đ</p>
                  </div>
                ))}
              </div>
            </Surface>
          </div>

          <EmptyState
            title="Demo mode enabled"
            description="Backend logic is intentionally disabled. Set NEXT_PUBLIC_UI_DEMO_MODE=0 to re-enable live data."
          />
        </div>
      </ProtectedShell>
    );
  }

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
      <div className="space-y-5">
        <section className="app-hero-shell relative overflow-hidden rounded-[18px] px-4 py-5 text-white md:px-5 md:py-6">
          <div
            className="absolute -right-10 top-[-64px] h-[220px] w-[220px] rounded-full bg-white/10"
            aria-hidden="true"
          />
          <div
            className="absolute bottom-[-52px] right-[88px] h-[140px] w-[140px] rounded-full bg-white/5"
            aria-hidden="true"
          />

          <div className="relative flex flex-col gap-5">
            <div className="flex flex-wrap items-start justify-between gap-5">
              <div className="max-w-3xl">
                <p className="eyebrow-label text-white/70">{t("nav.dashboard")}</p>
                <div className="mt-3 flex flex-wrap items-center gap-3">
                  <h1 className="headline-lg md:display-sm text-white">{t("dashboard.heroTitle")}</h1>
                  <span className={`label-md inline-flex rounded-full px-3 py-1.5 ${summaryToneClass}`}>
                    {loading ? "..." : viewModel.moneyState.summaryStatus.label}
                  </span>
                </div>
                <p className="body-lg mt-3 max-w-2xl text-white/76">{t("dashboard.heroDescription")}</p>
              </div>

              <div className="flex flex-wrap items-center gap-3">
                <span className="app-soft-chip label-md border-white/10 bg-white/12 text-white">
                  {monthLabel}
                </span>
                <span className="app-soft-chip label-md border-white/10 bg-white text-[var(--color-text-strong)]">
                  {currency}
                </span>
                <Link
                  href={viewModel.moneyState.primaryActionTarget}
                  className="label-lg inline-flex items-center justify-center gap-2 rounded-full bg-white px-5 py-3 text-[var(--color-primary-900)] shadow-[0_14px_30px_rgba(5,16,13,0.18)] transition hover:bg-white/95"
                >
                  <Plus className="h-4 w-4" />
                  {t("dashboard.actions.addTransaction")}
                </Link>
              </div>
            </div>

            <div className="grid gap-3 lg:grid-cols-[minmax(0,1.15fr)_minmax(320px,0.85fr)]">
              <div>
                <p className="eyebrow-label text-white/60">{t("dashboard.cards.balance")}</p>
                <div className="display-lg mt-2 md:text-[48px]">
                  {loading
                    ? "..."
                    : balanceCard?.value !== undefined
                      ? formatCurrencyAmount(balanceCard.value, currency)
                      : "..."}
                </div>
                <div className="mt-3 grid gap-3 md:grid-cols-3">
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
                    <div key={item.label} className="app-stat-chip rounded-[12px] px-3 py-2.5">
                      <p className="label-sm text-white/60">{item.label}</p>
                      <p className={`title-lg mt-2 ${item.tone}`}>
                        {loading ? "..." : formatCurrencyAmount(item.value, currency)}
                      </p>
                    </div>
                  ))}
                </div>
              </div>

              <div className="rounded-[16px] border border-white/12 bg-white/10 p-3 backdrop-blur-sm">
                <div className="flex items-center justify-between gap-3">
                  <div>
                    <p className="eyebrow-label text-white/60">{t("dashboard.controls.filtersTitle")}</p>
                    <p className="headline-sm mt-2 text-white">{t("dashboard.summaryStrip.label")}</p>
                  </div>
                  <Link
                    href="/accounts"
                    className="label-md inline-flex items-center gap-1 text-white/80 transition hover:text-white"
                  >
                    {t("nav.accounts")}
                    <ArrowRight className="h-3.5 w-3.5" />
                  </Link>
                </div>
                <div className="mt-3 rounded-[14px] bg-white/88 p-3 text-[var(--color-text-strong)]">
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
          <section className="body-md rounded-[18px] border border-amber-200 bg-amber-50 px-4 py-3 text-amber-800">
            {viewModel.moneyState.error}
          </section>
        ) : null}

        <section className="app-section-card px-4 py-4">
          <div className="flex items-center justify-between gap-3">
            <div>
              <p className="eyebrow-label">{t("dashboard.optional.sectionEyebrow")}</p>
              <h2 className="headline-md mt-2 text-[var(--color-text-strong)]">
                {t("dashboard.labels.accountBalances")}
              </h2>
            </div>
            <Link
              href="/accounts"
              className="label-lg inline-flex items-center gap-2 rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-2 text-[var(--color-text-base)] transition hover:bg-white"
            >
              {t("nav.accounts")}
              <ArrowRight className="h-4 w-4" />
            </Link>
          </div>

          <div className="mt-3 flex gap-2.5 overflow-x-auto pb-1">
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
                    className="min-w-[168px] rounded-[14px] border border-[var(--color-border-default)] bg-white px-3 py-3 shadow-[var(--shadow-soft)]"
                  >
                    <p className="title-sm truncate text-[var(--color-text-base)]">{account.name}</p>
                    <p className="headline-lg mt-3 text-[var(--color-text-strong)]">
                      {formatCurrencyAmount(account.balance, account.currency)}
                    </p>
                    <p className="body-sm mt-2 text-[var(--color-text-muted)]">{account.currency}</p>
                  </div>
                ))}
            {!loading ? (
              <Link
                href="/accounts"
                className="app-empty-card label-lg flex min-w-[144px] items-center justify-center px-3 py-3 text-center text-[var(--color-text-base)] transition hover:bg-white"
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
          <section className="app-empty-card px-6 py-8 text-center">
            <p className="eyebrow-label">{t("dashboard.empty.noActivityEyebrow")}</p>
            <h2 className="headline-lg mt-3 text-slate-950">{t("dashboard.empty.noActivityTitle")}</h2>
            <p className="body-lg mx-auto mt-3 max-w-xl text-slate-600">
              {t("dashboard.empty.noActivityDescription")}
            </p>
            <Link
              href="/transactions/new"
              className="label-lg mt-6 inline-flex items-center justify-center rounded-[14px] bg-[var(--brand)] px-5 py-3 text-white transition hover:bg-[var(--brand-strong)]"
            >
              {t("dashboard.actions.addTransaction")}
            </Link>
          </section>
        ) : (
          <>
            <div className="grid gap-5 xl:grid-cols-[minmax(0,1.25fr)_minmax(320px,0.95fr)]">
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

            <div className="grid gap-5 xl:grid-cols-[minmax(300px,0.82fr)_minmax(0,1.18fr)]">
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
                      <h2 className="headline-md mt-2 text-slate-950">{t("dashboard.optional.title")}</h2>
                      <p className="body-lg mt-2 text-slate-600">{t("dashboard.optional.description")}</p>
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
                    <h2 className="headline-sm mt-2 text-slate-950">{t("dashboard.optional.title")}</h2>
                    <p className="body-lg mt-1 text-slate-600">{t("dashboard.optional.mobileSummary")}</p>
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
