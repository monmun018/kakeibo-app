"use client";

import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import {
  ArrowDownLeft,
  ArrowRight,
  ArrowUpRight,
  ChevronRight,
  CircleAlert,
  Plus,
  ReceiptText,
  Wallet,
  type LucideIcon,
} from "lucide-react";
import {
  Area,
  AreaChart,
  CartesianGrid,
  Cell,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { ProtectedShell } from "../../../components/protected-shell";
import { Skeleton } from "../../../components/skeleton";
import { useI18n } from "../../../components/i18n-provider";
import { getAccessToken } from "../../../lib/auth-client";
import { formatCompactAmount, formatCurrencyAmount, formatNumberAmount } from "../../../lib/money-format";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import { extractErrorMessage, localizedFetch, type Translate } from "../../../lib/api-error";

const API_BASE_URL = (process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api").trim().replace(/\/+$/, "");
const CATEGORY_COLORS = [
  "var(--color-primary-600)",
  "var(--color-error-500)",
  "var(--color-accent-500)",
  "var(--color-info-500)",
  "var(--color-success-500)",
];

type ApiListResponse<T> = { items?: T[] };
type PageResponse<T> = { items: T[]; page: number; size: number; total: number };
type UserProfile = { name?: string | null; baseCurrency?: string | null };
type NetWorthAccount = {
  accountId: string;
  name: string;
  type: string;
  currency: string;
  icon?: string | null;
  color?: string | null;
  balance: number;
  balanceInBase: number;
};
type NetWorthResponse = { baseCurrency: string; total: number; accounts: NetWorthAccount[] };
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

function toDateKey(date: Date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}

function addDays(date: Date, delta: number) {
  const next = new Date(date);
  next.setDate(date.getDate() + delta);
  return next;
}

function normalizeNumber(value: number | string | null | undefined) {
  const parsed = Number(value ?? 0);
  return Number.isFinite(parsed) ? parsed : 0;
}

function friendlyDate(raw: string, locale: string) {
  const date = new Date(raw);
  if (Number.isNaN(date.getTime())) return raw;
  return date.toLocaleDateString(locale, { month: "short", day: "numeric" });
}

function todayLabel(locale: string) {
  return new Date().toLocaleDateString(locale, { weekday: "long", day: "numeric", month: "long" });
}

function amountWithCurrency(value: number, currency: string) {
  try {
    return formatCurrencyAmount(value, currency);
  } catch {
    return `${formatNumberAmount(value)} ${currency}`;
  }
}

function requestHeaders() {
  const headers = new Headers({ "Content-Type": "application/json" });
  if (typeof window !== "undefined") {
    const token = getAccessToken();
    if (token) headers.set("Authorization", `Bearer ${token}`);
  }
  return headers;
}

async function request<T>(path: string, t: Translate): Promise<T> {
  const res = await localizedFetch(t, `${API_BASE_URL}${path}`, { headers: requestHeaders() });
  const text = await res.text();
  const payload = text ? JSON.parse(text) : null;
  if (!res.ok) {
    throw new Error(extractErrorMessage(payload, t));
  }
  return payload as T;
}

function Card({ children, className = "" }: { children: React.ReactNode; className?: string }) {
  return (
    <section
      className={`rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)] ${className}`}
    >
      {children}
    </section>
  );
}

function HeaderIntro({ data, locale }: { data: DashboardData; locale: string }) {
  const name = data.profile.name?.trim();
  return (
    <div className="flex flex-wrap items-start justify-between gap-4 border-b border-[var(--color-border-subtle)] pb-5">
      <div>
        <p className="body-md text-[var(--color-text-muted)]">Dashboard · {todayLabel(locale)}</p>
        <h1 className="headline-lg mt-2 text-[var(--color-text-strong)]">
          {name ? `Xin chào, ${name}` : "Tổng quan tài chính"}
        </h1>
        <p className="body-md mt-2 max-w-2xl text-[var(--color-text-muted)]">
          Theo dõi thu chi, ngân sách và các giao dịch cần rà soát trong tháng hiện tại.
        </p>
      </div>
      <div className="flex flex-wrap gap-2">
        <Link
          href="/tools/receipt-ocr"
          className="label-lg inline-flex h-10 items-center gap-2 rounded-[12px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] px-4 text-[var(--color-text-strong)] transition hover:bg-[var(--color-surface-muted)]"
        >
          <ReceiptText className="h-4 w-4" />
          Quét hóa đơn
        </Link>
        <Link
          href="/transactions/new"
          className="label-lg inline-flex h-10 items-center gap-2 rounded-[12px] bg-[var(--color-primary-700)] px-4 text-white transition hover:bg-[var(--color-primary-800)]"
        >
          <Plus className="h-4 w-4" />
          Thêm giao dịch
        </Link>
      </div>
    </div>
  );
}

function KpiGrid({ data, currency }: { data: DashboardData; currency: string }) {
  const income = normalizeNumber(data.monthly.totalIncomeInBase);
  const expense = normalizeNumber(data.monthly.totalExpenseInBase);
  const savings = income - expense;
  const budgetAlerts = data.budgets.filter(
    (budget) => normalizeNumber(budget.remaining) < 0 || normalizeNumber(budget.percentage) >= 90,
  ).length;
  const reviewCount = data.transactions.filter(
    (transaction) => transaction.type === "expense" && !transaction.categoryId,
  ).length;

  return (
    <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
      <KpiCard
        icon={Wallet}
        label="Tổng tài sản ròng"
        value={amountWithCurrency(normalizeNumber(data.netWorth.total), currency)}
        detail={`${data.netWorth.accounts?.length || 0} tài khoản`}
      />
      <KpiCard
        icon={ArrowDownLeft}
        tone="success"
        label="Thu tháng này"
        value={`+${amountWithCurrency(income, currency)}`}
        detail={savings >= 0 ? "Dòng tiền đang dương" : "Chưa bù được chi tiêu"}
      />
      <KpiCard
        icon={ArrowUpRight}
        tone="danger"
        label="Chi tháng này"
        value={`-${amountWithCurrency(expense, currency)}`}
        detail={`${reviewCount} giao dịch cần phân loại`}
      />
      <KpiCard
        icon={CircleAlert}
        tone={budgetAlerts > 0 ? "warning" : "success"}
        label="Cảnh báo ngân sách"
        value={budgetAlerts === 0 ? "Ổn định" : `${budgetAlerts} mục`}
        detail={budgetAlerts === 0 ? "Không có hạn mức sát trần" : "Ưu tiên kiểm tra hôm nay"}
      />
    </div>
  );
}

function KpiCard({
  icon: Icon,
  label,
  value,
  detail,
  tone = "neutral",
}: {
  icon: LucideIcon;
  label: string;
  value: string;
  detail: string;
  tone?: "neutral" | "success" | "danger" | "warning";
}) {
  const toneClass = {
    neutral: "bg-[var(--color-primary-50)] text-[var(--color-primary-800)]",
    success: "bg-[var(--color-success-50)] text-[var(--color-success-800)]",
    danger: "bg-[var(--color-error-50)] text-[var(--color-error-800)]",
    warning: "bg-[var(--color-accent-50)] text-[var(--color-accent-900)]",
  }[tone];

  return (
    <Card className="px-4 py-4">
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="label-md text-[var(--color-text-muted)]">{label}</p>
          <p className="mt-3 break-words text-[24px] font-extrabold leading-tight text-[var(--color-text-strong)] xl:text-[26px]">
            {value}
          </p>
          <p className="supporting-text mt-2 text-[var(--color-text-muted)]">{detail}</p>
        </div>
        <span className={`inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-[12px] ${toneClass}`}>
          <Icon className="h-4 w-4" />
        </span>
      </div>
    </Card>
  );
}

function AccountStrip({ accounts, currency }: { accounts: NetWorthAccount[]; currency: string }) {
  return (
    <Card className="overflow-hidden px-4 py-4">
      <div className="mb-3 flex items-center justify-between gap-3">
        <div>
          <h2 className="title-lg text-[var(--color-text-strong)]">Tài khoản</h2>
          <p className="body-sm mt-1 text-[var(--color-text-muted)]">Số dư đã quy đổi về {currency}.</p>
        </div>
        <Link href="/accounts" className="label-md inline-flex items-center gap-1 text-[var(--color-primary-800)]">
          Quản lý <ChevronRight className="h-4 w-4" />
        </Link>
      </div>
      <div className="flex gap-3 overflow-x-auto pb-1">
        {accounts.length === 0 ? (
          <EmptyInline label="Chưa có tài khoản." />
        ) : (
          accounts.map((account) => (
            <div
              key={account.accountId}
              className="min-w-[220px] rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] px-4 py-3"
            >
              <div className="flex items-center gap-2">
                <span
                  className="inline-flex h-9 w-9 items-center justify-center rounded-[11px] text-white"
                  style={{ backgroundColor: account.color || "var(--color-primary-700)" }}
                >
                  {account.icon || <Wallet className="h-4 w-4" />}
                </span>
                <div className="min-w-0">
                  <p className="title-sm truncate text-[var(--color-text-strong)]">{account.name}</p>
                  <p className="supporting-text text-[var(--color-text-muted)]">{account.currency}</p>
                </div>
              </div>
              <p className="title-lg mt-3 text-[var(--color-text-strong)]">
                {amountWithCurrency(normalizeNumber(account.balanceInBase), currency)}
              </p>
              <p className="supporting-text mt-1 text-[var(--color-text-muted)]">
                {amountWithCurrency(normalizeNumber(account.balance), account.currency)}
              </p>
            </div>
          ))
        )}
      </div>
    </Card>
  );
}

function CashflowChart({ days, currency, locale }: { days: CashflowRangeResponse["days"]; currency: string; locale: string }) {
  const chartData = days.map((day) => ({
    date: day.date,
    income: normalizeNumber(day.income),
    expense: normalizeNumber(day.expense),
    net: normalizeNumber(day.net),
  }));
  return (
    <Card className="px-4 py-4">
      <div className="mb-4 flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="title-lg text-[var(--color-text-strong)]">Dòng tiền 14 ngày</h2>
          <p className="body-sm mt-1 text-[var(--color-text-muted)]">Thu, chi và phần ròng theo từng ngày.</p>
        </div>
        <div className="label-md flex gap-3 text-[var(--color-text-muted)]">
          <span className="inline-flex items-center gap-1">
            <span className="h-2 w-2 rounded-full bg-[var(--color-success-500)]" /> Thu
          </span>
          <span className="inline-flex items-center gap-1">
            <span className="h-2 w-2 rounded-full bg-[var(--color-error-500)]" /> Chi
          </span>
        </div>
      </div>
      <div className="h-[320px] min-w-0">
        <ResponsiveContainer width="100%" height="100%">
          <AreaChart data={chartData} margin={{ left: 4, right: 16, top: 8, bottom: 8 }}>
            <defs>
              <linearGradient id="incomeFill" x1="0" x2="0" y1="0" y2="1">
                <stop offset="5%" stopColor="var(--color-success-500)" stopOpacity={0.28} />
                <stop offset="95%" stopColor="var(--color-success-500)" stopOpacity={0.02} />
              </linearGradient>
              <linearGradient id="expenseFill" x1="0" x2="0" y1="0" y2="1">
                <stop offset="5%" stopColor="var(--color-error-500)" stopOpacity={0.24} />
                <stop offset="95%" stopColor="var(--color-error-500)" stopOpacity={0.02} />
              </linearGradient>
            </defs>
            <CartesianGrid stroke="var(--color-border-subtle)" strokeDasharray="3 3" />
            <XAxis
              dataKey="date"
              tickLine={false}
              axisLine={false}
              minTickGap={18}
              tickFormatter={(value) => friendlyDate(String(value), locale)}
              tick={{ fill: "var(--color-text-muted)", fontSize: 12 }}
            />
            <YAxis
              tickLine={false}
              axisLine={false}
              tick={{ fill: "var(--color-text-muted)", fontSize: 12 }}
              tickFormatter={(value) => formatCompactAmount(Number(value || 0))}
            />
            <Tooltip
              formatter={(value: number | string | undefined, name: string | undefined) => [
                amountWithCurrency(Number(value || 0), currency),
                name ?? "",
              ]}
              labelFormatter={(value) => friendlyDate(String(value), locale)}
              contentStyle={{
                borderRadius: 14,
                borderColor: "var(--color-border-default)",
                boxShadow: "var(--shadow-raised)",
              }}
            />
            <Area
              type="monotone"
              dataKey="income"
              name="Thu"
              stroke="var(--color-success-600)"
              fill="url(#incomeFill)"
              strokeWidth={2}
            />
            <Area
              type="monotone"
              dataKey="expense"
              name="Chi"
              stroke="var(--color-error-600)"
              fill="url(#expenseFill)"
              strokeWidth={2}
            />
          </AreaChart>
        </ResponsiveContainer>
      </div>
    </Card>
  );
}

function CategoryPieCard({
  monthly,
  currency,
}: {
  monthly: MonthlySummaryResponse;
  currency: string;
}) {
  const categories = monthly.summaries
    .flatMap((summary) => summary.byCategory || [])
    .filter((category) => category.type === "expense")
    .map((category, index) => ({
      id: category.categoryId,
      name: category.name,
      value: Math.abs(normalizeNumber(category.total)),
      color: CATEGORY_COLORS[index % CATEGORY_COLORS.length],
    }))
    .sort((a, b) => b.value - a.value)
    .slice(0, 5);

  return (
    <Card className="px-4 py-4">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="title-lg text-[var(--color-text-strong)]">Chi tiêu theo danh mục</h2>
          <p className="body-sm mt-1 text-[var(--color-text-muted)]">Top danh mục trong tháng hiện tại.</p>
        </div>
        <Link href="/categories" className="label-md shrink-0 text-[var(--color-primary-800)]">
          Danh mục
        </Link>
      </div>
      {categories.length === 0 ? (
        <EmptyInline label="Chưa có dữ liệu danh mục." />
      ) : (
        <div className="mt-4 grid gap-4 sm:grid-cols-[180px_minmax(0,1fr)]">
          <div className="h-[180px]">
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie data={categories} dataKey="value" nameKey="name" innerRadius={52} outerRadius={78} paddingAngle={2}>
                  {categories.map((entry) => (
                    <Cell key={entry.id} fill={entry.color} />
                  ))}
                </Pie>
                <Tooltip
                  formatter={(value: number | string | undefined) =>
                    amountWithCurrency(Number(value || 0), currency)
                  }
                />
              </PieChart>
            </ResponsiveContainer>
          </div>
          <div className="divide-y divide-[var(--color-border-subtle)]">
            {categories.map((category, index) => (
              <div key={category.id} className="flex items-center justify-between gap-3 py-2">
                <span className="label-md flex min-w-0 items-center gap-2 text-[var(--color-text-base)]">
                  <span className="h-2.5 w-2.5 rounded-full" style={{ backgroundColor: category.color }} />
                  <span className="w-5 shrink-0 text-[var(--color-text-muted)]">#{index + 1}</span>
                  <span className="truncate">{category.name}</span>
                </span>
                <span className="title-sm shrink-0 text-[var(--color-text-strong)]">
                  {amountWithCurrency(category.value, currency)}
                </span>
              </div>
            ))}
          </div>
        </div>
      )}
    </Card>
  );
}

function BudgetHighlightsCard({ budgets, currency }: { budgets: BudgetResponse[]; currency: string }) {
  const items = budgets
    .slice()
    .sort((a, b) => normalizeNumber(b.percentage) - normalizeNumber(a.percentage))
    .slice(0, 4);
  return (
    <Card className="px-4 py-4">
      <div className="flex items-center justify-between gap-3">
        <div>
          <h2 className="title-lg text-[var(--color-text-strong)]">Ngân sách tháng</h2>
          <p className="body-sm mt-1 text-[var(--color-text-muted)]">Các hạn mức cần theo dõi trước.</p>
        </div>
        <Link href="/budgets" className="label-md text-[var(--color-primary-800)]">
          Xem thêm
        </Link>
      </div>
      {items.length === 0 ? (
        <EmptyInline label="Chưa đặt ngân sách tháng." />
      ) : (
        <div className="mt-4 space-y-4">
          {items.map((budget) => {
            const pct = Math.max(0, Math.min(100, normalizeNumber(budget.percentage)));
            const over = normalizeNumber(budget.remaining) < 0;
            return (
              <div key={budget.id}>
                <div className="flex items-center justify-between gap-3">
                  <p className="title-sm truncate text-[var(--color-text-strong)]">{budget.categoryName}</p>
                  <p className={over ? "label-md text-[var(--color-error-700)]" : "label-md text-[var(--color-text-muted)]"}>
                    {Math.round(normalizeNumber(budget.percentage))}%
                  </p>
                </div>
                <div className="mt-2 h-2 overflow-hidden rounded-full bg-[var(--color-surface-muted)]">
                  <div
                    className={`h-full rounded-full ${over ? "bg-[var(--color-error-600)]" : "bg-[var(--color-primary-600)]"}`}
                    style={{ width: `${pct}%` }}
                  />
                </div>
                <p className="supporting-text mt-1 text-[var(--color-text-muted)]">
                  {amountWithCurrency(normalizeNumber(budget.spent), currency)} /{" "}
                  {amountWithCurrency(normalizeNumber(budget.amount), currency)}
                </p>
              </div>
            );
          })}
        </div>
      )}
    </Card>
  );
}

function RecentTransactionsCard({
  transactions,
  categories,
  locale,
}: {
  transactions: TransactionResponse[];
  categories: CategoryResponse[];
  locale: string;
}) {
  const categoryName = (id?: string | null) =>
    id ? categories.find((category) => category.id === id)?.name || "Chưa phân loại" : "Chưa phân loại";
  return (
    <Card className="overflow-hidden">
      <div className="flex items-center justify-between gap-3 px-4 py-4">
        <div>
          <h2 className="title-lg text-[var(--color-text-strong)]">Giao dịch gần đây</h2>
          <p className="body-sm mt-1 text-[var(--color-text-muted)]">6 dòng mới nhất cần rà soát.</p>
        </div>
        <Link href="/transactions" className="label-md inline-flex items-center gap-1 text-[var(--color-primary-800)]">
          Xem tất cả <ArrowRight className="h-4 w-4" />
        </Link>
      </div>
      {transactions.length === 0 ? (
        <div className="px-4 pb-4">
          <EmptyInline label="Chưa có giao dịch gần đây." />
        </div>
      ) : (
        <div className="divide-y divide-[var(--color-border-subtle)]">
          {transactions.map((transaction) => {
            const TypeIcon = getTransactionTypeIcon(transaction.type);
            const positive = transaction.type === "income";
            return (
              <Link
                key={transaction.transactionId}
                href="/transactions"
                className="flex items-center gap-3 px-4 py-3 transition hover:bg-[var(--color-surface-muted)]"
              >
                <span
                  className={`inline-flex h-10 w-10 items-center justify-center rounded-[12px] ${
                    positive
                      ? "bg-[var(--color-success-50)] text-[var(--color-success-700)]"
                      : transaction.type === "transfer"
                        ? "bg-[var(--color-info-50)] text-[var(--color-info-700)]"
                        : "bg-[var(--color-error-50)] text-[var(--color-error-700)]"
                  }`}
                >
                  <TypeIcon className="h-4 w-4" />
                </span>
                <div className="min-w-0 flex-1">
                  <p className="title-sm truncate text-[var(--color-text-strong)]">
                    {transaction.type === "transfer" ? "Chuyển khoản" : categoryName(transaction.categoryId)}
                  </p>
                  <p className="supporting-text truncate text-[var(--color-text-muted)]">
                    {friendlyDate(transaction.txnDate, locale)}
                    {transaction.note ? ` · ${transaction.note}` : ""}
                  </p>
                </div>
                <p
                  className={`title-sm shrink-0 ${
                    positive
                      ? "text-[var(--color-success-700)]"
                      : transaction.type === "transfer"
                        ? "text-[var(--color-info-700)]"
                        : "text-[var(--color-text-strong)]"
                  }`}
                >
                  {positive ? "+" : transaction.type === "expense" ? "-" : ""}
                  {amountWithCurrency(Math.abs(normalizeNumber(transaction.amount)), transaction.currency)}
                </p>
              </Link>
            );
          })}
        </div>
      )}
    </Card>
  );
}

function EmptyInline({ label }: { label: string }) {
  return (
    <div className="body-md rounded-[14px] border border-dashed border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-4 py-6 text-center text-[var(--color-text-muted)]">
      {label}
    </div>
  );
}

function DashboardSkeleton() {
  return (
    <ProtectedShell title="Dashboard" hideContentHeader>
      <div className="space-y-4">
        <Skeleton className="h-40 w-full rounded-[18px]" />
        <Skeleton className="h-32 w-full rounded-[18px]" />
        <div className="grid gap-4 lg:grid-cols-2">
          <Skeleton className="h-80 w-full rounded-[18px]" />
          <Skeleton className="h-80 w-full rounded-[18px]" />
        </div>
      </div>
    </ProtectedShell>
  );
}

export function DashboardClient() {
  const { lang, t } = useI18n();
  const locale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";
  const [data, setData] = useState<DashboardData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const range = useMemo(() => {
    const today = new Date();
    const from = addDays(today, -13);
    return { from: toDateKey(from), to: toDateKey(today), month: toMonthKey(today) };
  }, []);

  useEffect(() => {
    let cancelled = false;
    async function load() {
      setLoading(true);
      setError(null);
      try {
        const [profile, netWorth, monthly, cashflow, budgets, txns, categories] = await Promise.all([
          request<UserProfile>("/users/me", t),
          request<NetWorthResponse>("/reports/net-worth", t),
          request<MonthlySummaryResponse>(`/reports/monthly-summary?month=${range.month}`, t),
          request<CashflowRangeResponse>(`/reports/cashflow-range?from=${range.from}&to=${range.to}`, t),
          request<ApiListResponse<BudgetResponse> | BudgetResponse[]>(`/budgets?month=${range.month}-01`, t),
          request<PageResponse<TransactionResponse>>("/transactions?page=0&size=6", t),
          request<ApiListResponse<CategoryResponse> | CategoryResponse[]>("/categories", t),
        ]);
        if (cancelled) return;
        setData({
          profile,
          netWorth,
          monthly,
          cashflow,
          budgets: Array.isArray(budgets) ? budgets : budgets.items || [],
          transactions: txns.items || [],
          categories: Array.isArray(categories) ? categories : categories.items || [],
        });
      } catch (err: any) {
        if (!cancelled) setError(err?.message || "Không tải được dashboard.");
      } finally {
        if (!cancelled) setLoading(false);
      }
    }
    load();
    return () => {
      cancelled = true;
    };
  }, [range, t]);

  if (loading) return <DashboardSkeleton />;

  if (error || !data) {
    return (
      <ProtectedShell title="Dashboard" hideContentHeader>
        <Card className="px-5 py-5">
          <div className="flex items-start gap-3">
            <CircleAlert className="mt-1 h-5 w-5 text-[var(--color-error-700)]" />
            <div>
              <h1 className="headline-sm text-[var(--color-text-strong)]">Không tải được dashboard</h1>
              <p className="body-md mt-2 text-[var(--color-text-muted)]">{error}</p>
            </div>
          </div>
        </Card>
      </ProtectedShell>
    );
  }

  const currency = data.netWorth.baseCurrency || data.monthly.baseCurrency || data.profile.baseCurrency || "VND";

  return (
    <ProtectedShell title="Dashboard" hideContentHeader>
      <div className="space-y-4">
        <HeaderIntro data={data} locale={locale} />
        <KpiGrid data={data} currency={currency} />
        <div className="grid gap-4 lg:grid-cols-2">
          <CashflowChart days={data.cashflow.days || []} currency={currency} locale={locale} />
          <CategoryPieCard monthly={data.monthly} currency={currency} />
        </div>
        <div className="grid gap-4 xl:grid-cols-[minmax(0,0.9fr)_minmax(0,1.1fr)]">
          <BudgetHighlightsCard budgets={data.budgets} currency={currency} />
          <AccountStrip accounts={data.netWorth.accounts || []} currency={currency} />
        </div>
        <RecentTransactionsCard transactions={data.transactions} categories={data.categories} locale={locale} />
      </div>
    </ProtectedShell>
  );
}
