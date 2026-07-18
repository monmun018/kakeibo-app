"use client";

import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import { AlertTriangle, ArrowRight, CircleAlert, Plus, Tags } from "lucide-react";
import { Area, AreaChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { Skeleton } from "../../../components/skeleton";
import { useI18n } from "../../../components/i18n-provider";
import { bffFetch } from "../../../lib/bff-fetch";
import { formatCompactAmount, formatCurrencyAmount, formatNumberAmount } from "../../../lib/money-format";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import { apiRequestError, extractErrorMessage, type Translate } from "../../../lib/api-error";
import {
  buildAttentionItems,
  buildBudgetRisks,
  buildCategoryRanking,
  buildCumulativeExpense,
  getMonthRange,
  type DashboardBudgetStatus,
} from "../dashboard-overview-model";

type ApiListResponse<T> = { items?: T[] };
type PageResponse<T> = { items: T[]; page: number; size: number; total: number };
type UserProfile = { name?: string | null; baseCurrency?: string | null };
type NetWorthResponse = { baseCurrency: string; total: number; accounts: unknown[] };
type MonthlySummaryResponse = {
  baseCurrency: string;
  totalIncomeInBase: number;
  totalExpenseInBase: number;
  summaries: Array<{
    currency: string;
    incomeTotal: number;
    expenseTotal: number;
    balance: number;
    byCategory: Array<{ categoryId: string; name: string; type: "income" | "expense"; total: number }>;
  }>;
};
type CashflowRangeResponse = {
  baseCurrency: string;
  days: Array<{ date: string; income: number; expense: number; net: number }>;
};
type BudgetResponse = {
  id: string;
  categoryId: string;
  categoryName: string;
  amount: number;
  spent: number;
  remaining: number;
  percentage: number;
};
type CategoryResponse = { id: string; name: string; type: "income" | "expense"; color?: string | null };
type TransactionResponse = {
  transactionId: string;
  type: "income" | "expense" | "transfer";
  amount: number;
  currency: string;
  txnDate: string;
  accountId: string;
  toAccountId?: string | null;
  categoryId?: string | null;
  note?: string | null;
};
type DashboardData = {
  profile: UserProfile;
  netWorth: NetWorthResponse;
  monthly: MonthlySummaryResponse;
  cashflow: CashflowRangeResponse;
  budgets: BudgetResponse[];
  transactions: TransactionResponse[];
  categories: CategoryResponse[];
};

function toMonthKey(date: Date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}`;
}

function finite(value: number | string | null | undefined) {
  const parsed = Number(value ?? 0);
  return Number.isFinite(parsed) ? parsed : 0;
}

function friendlyDate(raw: string, locale: string) {
  const date = new Date(`${raw}T00:00:00`);
  return Number.isNaN(date.getTime()) ? raw : date.toLocaleDateString(locale, { month: "short", day: "numeric" });
}

function amount(value: number, currency: string) {
  try {
    return formatCurrencyAmount(value, currency);
  } catch {
    return `${formatNumberAmount(value)} ${currency}`;
  }
}

async function request<T>(path: string, t: Translate): Promise<T> {
  let response: Response;
  try {
    response = await bffFetch(`/api/bff${path}`);
  } catch {
    throw apiRequestError({ error: { code: "NETWORK_ERROR" } }, t);
  }
  let payload: unknown;
  try {
    const text = await response.text();
    payload = text ? JSON.parse(text) : null;
  } catch {
    throw apiRequestError({ error: { code: "UNKNOWN" } }, t);
  }
  if (!response.ok) throw new Error(extractErrorMessage(payload ?? { error: { code: "UNKNOWN" } }, t));
  if (payload === null || typeof payload !== "object") throw apiRequestError({ error: { code: "UNKNOWN" } }, t);
  return payload as T;
}

function Card({ children, className = "", ...props }: React.HTMLAttributes<HTMLElement>) {
  return (
    <section
      className={`rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)] ${className}`}
      {...props}
    >
      {children}
    </section>
  );
}

function SectionHeader({ title, description, action }: { title: string; description: string; action?: React.ReactNode }) {
  return (
    <div className="flex items-start justify-between gap-3">
      <div>
        <h2 className="title-lg text-[var(--color-text-strong)]">{title}</h2>
        <p className="body-sm mt-1 text-[var(--color-text-muted)]">{description}</p>
      </div>
      {action}
    </div>
  );
}

function DashboardHeader({ name, month, maxMonth, onMonthChange, t }: {
  name?: string | null;
  month: string;
  maxMonth: string;
  onMonthChange: (month: string) => void;
  t: Translate;
}) {
  return (
    <header data-dashboard-section="header" className="flex flex-wrap items-end justify-between gap-4 border-b border-[var(--color-border-subtle)] pb-5">
      <div>
        <p className="label-md text-[var(--color-primary-700)]">{t("dashboardOverview.eyebrow")}</p>
        <h1 className="headline-lg mt-2 text-[var(--color-text-strong)]">
          {name?.trim() ? t("dashboardOverview.greeting", { name: name.trim() }) : t("dashboardOverview.title")}
        </h1>
        <p className="body-md mt-2 max-w-2xl text-[var(--color-text-muted)]">{t("dashboardOverview.description")}</p>
      </div>
      <div className="flex flex-wrap items-center gap-2">
        <label className="sr-only" htmlFor="dashboard-month">{t("dashboardOverview.monthLabel")}</label>
        <input
          id="dashboard-month"
          type="month"
          value={month}
          max={maxMonth}
          onChange={(event) => event.target.value && event.target.value <= maxMonth && onMonthChange(event.target.value)}
          className="h-10 rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-3 text-sm font-semibold text-[var(--color-text-strong)]"
        />
        <Link href="/transactions/new" className="label-lg inline-flex h-10 items-center gap-2 rounded-[12px] bg-[var(--color-primary-700)] px-4 text-white transition hover:bg-[var(--color-primary-800)]">
          <Plus className="h-4 w-4" /> {t("dashboardOverview.addTransaction")}
        </Link>
      </div>
    </header>
  );
}

function FinancialStatus({ data, currency, t }: { data: DashboardData; currency: string; t: Translate }) {
  const income = finite(data.monthly.totalIncomeInBase);
  const expense = finite(data.monthly.totalExpenseInBase);
  const net = income - expense;
  const risky = buildBudgetRisks(data.budgets).filter((budget) => budget.status !== "healthy").length;
  const facts = [
    [t("dashboardOverview.income"), `+${amount(income, currency)}`, "text-[var(--color-success-700)]"],
    [t("dashboardOverview.expense"), `-${amount(expense, currency)}`, "text-[var(--color-error-700)]"],
    [t("dashboardOverview.netWorth"), amount(finite(data.netWorth.total), currency), "text-[var(--color-text-strong)]"],
    [t("dashboardOverview.budgetStatus"), risky ? t("dashboardOverview.budgetNeedsAttention", { count: risky }) : t("dashboardOverview.budgetHealthy"), risky ? "text-[var(--color-accent-900)]" : "text-[var(--color-success-700)]"],
  ];
  return (
    <Card data-dashboard-section="financial-status" className="overflow-hidden">
      <div className="grid lg:grid-cols-[minmax(0,1.15fr)_minmax(0,1fr)]">
        <div className="bg-[linear-gradient(135deg,var(--color-primary-800),var(--color-primary-600))] px-5 py-6 text-white sm:px-6">
          <h2 className="label-lg text-white/75">{t("dashboardOverview.financialStatus")}</h2>
          <p className="body-sm mt-5 text-white/75">{t("dashboardOverview.netThisMonth")}</p>
          <p className="mt-2 break-words text-[32px] font-extrabold leading-tight sm:text-[40px]">
            {net > 0 ? "+" : ""}{amount(net, currency)}
          </p>
          <p className="body-sm mt-3 text-white/75">{net >= 0 ? t("dashboardOverview.positiveNet") : t("dashboardOverview.negativeNet")}</p>
        </div>
        <dl className="grid grid-cols-2 divide-x divide-y divide-[var(--color-border-subtle)] lg:divide-y-0">
          {facts.map(([label, value, color]) => (
            <div key={label} className="min-w-0 px-4 py-5">
              <dt className="supporting-text text-[var(--color-text-muted)]">{label}</dt>
              <dd className={`title-sm mt-2 break-words ${color}`}>{value}</dd>
            </div>
          ))}
        </dl>
      </div>
    </Card>
  );
}

function Attention({ data, t }: { data: DashboardData; t: Translate }) {
  const items = buildAttentionItems(data.budgets, data.transactions);
  return (
    <Card data-dashboard-section="attention" className="px-4 py-4 sm:px-5">
      <SectionHeader title={t("dashboardOverview.attention")} description={t("dashboardOverview.attentionDescription")} />
      {items.length === 0 ? <Empty label={t("dashboardOverview.noAttention")} /> : (
        <div className="mt-4 grid gap-3 md:grid-cols-3">
          {items.map((item) => (
            <Link key={item.kind === "budget" ? item.budgetId : "uncategorized"} data-testid="attention-item" href={item.kind === "budget" ? "/budgets" : "/transactions"} className="flex items-start gap-3 rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-3 transition hover:border-[var(--color-border-default)]">
              {item.kind === "budget" ? <AlertTriangle className={`mt-0.5 h-5 w-5 shrink-0 ${item.status === "over" ? "text-[var(--color-error-700)]" : "text-[var(--color-accent-900)]"}`} /> : <Tags className="mt-0.5 h-5 w-5 shrink-0 text-[var(--color-primary-700)]" />}
              <div className="min-w-0">
                <p className="title-sm text-[var(--color-text-strong)]">{item.kind === "budget" ? item.categoryName : t("dashboardOverview.uncategorizedAttentionTitle")}</p>
                <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                  {item.kind === "budget" ? t(item.status === "over" ? "dashboardOverview.overBudgetAttention" : "dashboardOverview.warningBudgetAttention", { percentage: Math.round(item.percentage) }) : t("dashboardOverview.uncategorizedAttention", { count: item.count })}
                </p>
              </div>
            </Link>
          ))}
        </div>
      )}
    </Card>
  );
}

function SpendingPace({ data, month, currency, locale, now, t }: { data: DashboardData; month: string; currency: string; locale: string; now: Date; t: Translate }) {
  const points = buildCumulativeExpense(data.cashflow.days ?? []);
  const budgetTotal = data.budgets.reduce((sum, budget) => sum + Math.max(0, finite(budget.amount)), 0);
  const spent = finite(data.monthly.totalExpenseInBase);
  const budgetUsed = budgetTotal > 0 ? Math.round((spent / budgetTotal) * 100) : null;
  const [year, monthNumber] = month.split("-").map(Number);
  const totalDays = new Date(year, monthNumber, 0).getDate();
  const elapsed = month === toMonthKey(now) ? Math.round((now.getDate() / totalDays) * 100) : 100;
  return (
    <Card data-dashboard-section="spending-pace" className="min-w-0 px-4 py-4 sm:px-5">
      <SectionHeader title={t("dashboardOverview.spendingPace")} description={t("dashboardOverview.spendingPaceDescription")} />
      <div className="mt-4 flex flex-wrap gap-2">
        <span className="label-md rounded-full bg-[var(--color-primary-50)] px-3 py-1.5 text-[var(--color-primary-800)]">{t("dashboardOverview.monthElapsed", { percentage: elapsed })}</span>
        <span className="label-md rounded-full bg-[var(--color-surface-muted)] px-3 py-1.5 text-[var(--color-text-muted)]">{budgetUsed === null ? t("dashboardOverview.noBudgetRatio") : t("dashboardOverview.budgetUsed", { percentage: budgetUsed })}</span>
      </div>
      {points.length === 0 ? <Empty label={t("dashboardOverview.noSpendingData")} /> : (
        <div className="mt-4 h-[300px] min-w-0">
          <ResponsiveContainer width="100%" height={300} minWidth={0}>
            <AreaChart data={points} margin={{ left: 4, right: 16, top: 8, bottom: 8 }}>
              <defs><linearGradient id="expenseCumulativeFill" x1="0" x2="0" y1="0" y2="1"><stop offset="5%" stopColor="var(--color-primary-600)" stopOpacity={0.26} /><stop offset="95%" stopColor="var(--color-primary-600)" stopOpacity={0.02} /></linearGradient></defs>
              <CartesianGrid stroke="var(--color-border-subtle)" strokeDasharray="3 3" />
              <XAxis dataKey="date" tickLine={false} axisLine={false} minTickGap={18} tickFormatter={(value) => friendlyDate(String(value), locale)} tick={{ fill: "var(--color-text-muted)", fontSize: 12 }} />
              <YAxis tickLine={false} axisLine={false} tick={{ fill: "var(--color-text-muted)", fontSize: 12 }} tickFormatter={(value) => formatCompactAmount(Number(value || 0))} />
              <Tooltip formatter={(value: number | string | undefined) => [amount(Number(value || 0), currency), t("dashboardOverview.cumulativeExpense")]} labelFormatter={(value) => friendlyDate(String(value), locale)} />
              <Area type="monotone" dataKey="expense" name={t("dashboardOverview.cumulativeExpense")} stroke="var(--color-primary-700)" fill="url(#expenseCumulativeFill)" strokeWidth={2.5} />
            </AreaChart>
          </ResponsiveContainer>
        </div>
      )}
    </Card>
  );
}

function CategoryRanking({ data, currency, t }: { data: DashboardData; currency: string; t: Translate }) {
  const items = buildCategoryRanking(data.monthly.summaries ?? []);
  return (
    <Card data-dashboard-section="category-ranking" className="px-4 py-4 sm:px-5">
      <SectionHeader title={t("dashboardOverview.categoryRanking")} description={t("dashboardOverview.categoryRankingDescription")} action={<Link href="/categories" className="label-md shrink-0 text-[var(--color-primary-800)]">{t("dashboardOverview.manage")}</Link>} />
      {items.length === 0 ? <Empty label={t("dashboardOverview.noCategoryData")} /> : (
        <ol className="mt-4 space-y-4">
          {items.map((item, index) => (
            <li key={item.id}>
              <div className="flex items-center justify-between gap-3"><span className="title-sm min-w-0 truncate text-[var(--color-text-strong)]">{index + 1}. {item.name}</span><span className="label-md shrink-0 text-[var(--color-text-strong)]">{amount(item.amount, currency)}</span></div>
              <div className="mt-2 flex items-center gap-3"><div className="h-2 flex-1 overflow-hidden rounded-full bg-[var(--color-surface-muted)]"><div className="h-full rounded-full bg-[var(--color-primary-600)]" style={{ width: `${Math.max(2, item.share * 100)}%` }} /></div><span className="supporting-text w-10 text-right text-[var(--color-text-muted)]">{Math.round(item.share * 100)}%</span></div>
            </li>
          ))}
        </ol>
      )}
    </Card>
  );
}

const statusTone: Record<DashboardBudgetStatus, string> = {
  over: "bg-[var(--color-error-50)] text-[var(--color-error-700)]",
  warning: "bg-[var(--color-accent-50)] text-[var(--color-accent-900)]",
  healthy: "bg-[var(--color-success-50)] text-[var(--color-success-700)]",
};

function BudgetOverview({ budgets, currency, t }: { budgets: BudgetResponse[]; currency: string; t: Translate }) {
  const items = buildBudgetRisks(budgets);
  return (
    <Card data-testid="budget-overview" data-dashboard-section="budget-overview" className="px-4 py-4 sm:px-5">
      <SectionHeader title={t("dashboardOverview.budgetOverview")} description={t("dashboardOverview.budgetOverviewDescription")} action={<Link href="/budgets" className="label-md shrink-0 text-[var(--color-primary-800)]">{t("dashboardOverview.viewAll")}</Link>} />
      {items.length === 0 ? <Empty label={t("dashboardOverview.noBudgets")} /> : (
        <div className="mt-4 divide-y divide-[var(--color-border-subtle)]">
          {items.map((budget) => (
            <div key={budget.id} className="py-3 first:pt-0 last:pb-0">
              <div className="flex items-center justify-between gap-3"><p className="title-sm truncate text-[var(--color-text-strong)]">{budget.categoryName}</p><span className={`supporting-text rounded-full px-2 py-1 font-bold ${statusTone[budget.status]}`}>{t(`dashboardOverview.status.${budget.status}`)}</span></div>
              <div className="mt-2 h-2 overflow-hidden rounded-full bg-[var(--color-surface-muted)]"><div className={`h-full rounded-full ${budget.status === "over" ? "bg-[var(--color-error-600)]" : budget.status === "warning" ? "bg-[var(--color-accent-600)]" : "bg-[var(--color-success-600)]"}`} style={{ width: `${Math.min(100, Math.max(0, finite(budget.percentage)))}%` }} /></div>
              <p className="supporting-text mt-1 text-[var(--color-text-muted)]">{amount(finite(budget.spent), currency)} / {amount(finite(budget.amount), currency)} · {Math.round(finite(budget.percentage))}%</p>
            </div>
          ))}
        </div>
      )}
    </Card>
  );
}

function RecentTransactions({ data, locale, t }: { data: DashboardData; locale: string; t: Translate }) {
  const categoryName = (id?: string | null) => id ? data.categories.find((category) => category.id === id)?.name ?? t("dashboardOverview.uncategorized") : t("dashboardOverview.uncategorized");
  return (
    <Card data-dashboard-section="recent-transactions" className="overflow-hidden">
      <div className="px-4 py-4 sm:px-5"><SectionHeader title={t("dashboardOverview.recentTransactions")} description={t("dashboardOverview.recentTransactionsDescription")} action={<Link href="/transactions" className="label-md inline-flex shrink-0 items-center gap-1 text-[var(--color-primary-800)]">{t("dashboardOverview.viewAll")} <ArrowRight className="h-4 w-4" /></Link>} /></div>
      {data.transactions.length === 0 ? <div className="px-4 pb-4"><Empty label={t("dashboardOverview.noTransactions")} /></div> : (
        <div className="divide-y divide-[var(--color-border-subtle)]">
          {data.transactions.slice(0, 6).map((transaction) => {
            const Icon = getTransactionTypeIcon(transaction.type);
            const positive = transaction.type === "income";
            const label = transaction.type === "transfer" ? t("dashboardOverview.transfer") : categoryName(transaction.categoryId);
            return <Link key={transaction.transactionId} href="/transactions" className="flex items-center gap-3 px-4 py-3 transition hover:bg-[var(--color-surface-muted)] sm:px-5"><span className={`inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-[11px] ${positive ? "bg-[var(--color-success-50)] text-[var(--color-success-700)]" : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]"}`}><Icon className="h-4 w-4" /></span><div className="min-w-0 flex-1"><p className="title-sm truncate text-[var(--color-text-strong)]">{label}</p><p className="supporting-text truncate text-[var(--color-text-muted)]">{friendlyDate(transaction.txnDate, locale)}{transaction.note ? ` · ${transaction.note}` : ""}</p></div><p className={`title-sm shrink-0 ${positive ? "text-[var(--color-success-700)]" : "text-[var(--color-text-strong)]"}`}>{positive ? "+" : transaction.type === "expense" ? "-" : ""}{amount(Math.abs(finite(transaction.amount)), transaction.currency)}</p></Link>;
          })}
        </div>
      )}
    </Card>
  );
}

function Empty({ label }: { label: string }) {
  return <div className="body-sm mt-4 rounded-[14px] border border-dashed border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-4 py-6 text-center text-[var(--color-text-muted)]">{label}</div>;
}

function DashboardSkeleton() {
  return <div className="space-y-4"><Skeleton className="h-28 w-full rounded-[18px]" /><Skeleton className="h-56 w-full rounded-[18px]" /><Skeleton className="h-36 w-full rounded-[18px]" /><div className="grid gap-4 lg:grid-cols-2"><Skeleton className="h-96 w-full rounded-[18px]" /><Skeleton className="h-96 w-full rounded-[18px]" /></div></div>;
}

export function DashboardClient() {
  const { lang, t } = useI18n();
  const locale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";
  const now = useMemo(() => new Date(), []);
  const maxMonth = useMemo(() => toMonthKey(now), [now]);
  const [month, setMonth] = useState(maxMonth);
  const [data, setData] = useState<DashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const range = useMemo(() => getMonthRange(month, now), [month, now]);

  useEffect(() => {
    let cancelled = false;
    async function load() {
      setLoading(true);
      setError(null);
      try {
        const [profile, netWorth, monthly, cashflow, budgets, txns, categories] = await Promise.all([
          request<UserProfile>("/users/me", t),
          request<NetWorthResponse>("/reports/net-worth", t),
          request<MonthlySummaryResponse>(`/reports/monthly-summary?month=${month}`, t),
          request<CashflowRangeResponse>(`/reports/cashflow-range?from=${range.from}&to=${range.to}`, t),
          request<ApiListResponse<BudgetResponse> | BudgetResponse[]>(`/budgets?month=${month}-01`, t),
          request<PageResponse<TransactionResponse>>("/transactions?page=0&size=6", t),
          request<ApiListResponse<CategoryResponse> | CategoryResponse[]>("/categories", t),
        ]);
        if (!cancelled) setData({ profile, netWorth, monthly, cashflow, budgets: Array.isArray(budgets) ? budgets : budgets.items ?? [], transactions: txns.items ?? [], categories: Array.isArray(categories) ? categories : categories.items ?? [] });
      } catch (cause) {
        if (!cancelled) setError(cause instanceof Error ? cause.message : t("dashboardOverview.loadErrorDescription"));
      } finally {
        if (!cancelled) setLoading(false);
      }
    }
    load();
    return () => { cancelled = true; };
  }, [month, range, t]);

  if (loading) return <DashboardSkeleton />;
  if (error || !data) return <Card className="px-5 py-5"><div className="flex items-start gap-3"><CircleAlert className="mt-1 h-5 w-5 text-[var(--color-error-700)]" /><div><h1 className="headline-sm text-[var(--color-text-strong)]">{t("dashboardOverview.loadError")}</h1><p className="body-md mt-2 text-[var(--color-text-muted)]">{error ?? t("dashboardOverview.loadErrorDescription")}</p></div></div></Card>;

  const currency = data.netWorth.baseCurrency || data.monthly.baseCurrency || data.profile.baseCurrency || "VND";
  return (
    <div className="space-y-4">
      <DashboardHeader name={data.profile.name} month={month} maxMonth={maxMonth} onMonthChange={setMonth} t={t} />
      <FinancialStatus data={data} currency={currency} t={t} />
      <Attention data={data} t={t} />
      <div className="grid gap-4 xl:grid-cols-[minmax(0,1.25fr)_minmax(320px,0.75fr)]">
        <SpendingPace data={data} month={month} currency={currency} locale={locale} now={now} t={t} />
        <CategoryRanking data={data} currency={currency} t={t} />
      </div>
      <div className="grid gap-4 xl:grid-cols-[minmax(320px,0.8fr)_minmax(0,1.2fr)]">
        <BudgetOverview budgets={data.budgets} currency={currency} t={t} />
        <RecentTransactions data={data} locale={locale} t={t} />
      </div>
    </div>
  );
}
