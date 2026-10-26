"use client";

import Link from "next/link";
import { useMemo, useState } from "react";
import {
  AlertTriangle,
  ArrowRight,
  Tags,
  TrendingUp,
  TrendingDown,
  Wallet,
  ShieldAlert,
} from "lucide-react";
import { useQuery } from "@tanstack/react-query";
import { Area, AreaChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { AddTransactionButton } from "../../../components/add-transaction-button";
import { Skeleton } from "../../../components/skeleton";
import { useI18n } from "../../../components/i18n-provider";
import { useNotification } from "../../../components/notification-provider";
import { formatCompactMoney, formatMoney } from "../../../lib/money-format";
import { getCategoryIcon } from "../../../lib/category-icons";
import { getTransactionTypeIcon } from "../../../lib/transaction-type-icon";
import { extractErrorMessage, type Translate } from "../../../lib/api-error";
import { createTransactionFormSchema } from "../../../lib/form-schemas";
import { MonthNavigator } from "../../../components/ui/month-navigator";
import { TransactionRow } from "../../../components/ui/transaction-row";
import { BudgetProgress } from "../../../components/ui/budget-progress";
import { EmptyState, ErrorState } from "../../../components/ui/empty-state";
import { usePageHeader } from "../../../hooks/use-page-header";
import {
  buildAttentionItems,
  buildBudgetRisks,
  buildCumulativeExpense,
  getMonthRange,
  type CategoryRankingItem,
} from "../dashboard-overview-model";
import { useDashboardData } from "../queries";
import { CategoryRanking } from "./CategoryRanking";
import {
  listTransactions,
  TransactionEditorForm,
  TransactionScopedReviewSurface,
  useUpdateTransactionMutation,
} from "../../transactions";
import type { TransactionFormErrors, TransactionFormModel } from "../../transactions";
import type { BudgetResponse, CategoryResponse, DashboardData, TransactionResponse } from "../model";
import type { Transaction } from "../../transactions";
import type { AccountOption } from "../../accounts";
import type { CategoryOption } from "../../categories";
import { updateTransactionWithSourceUnlock } from "../../transactions";

function toMonthKey(date: Date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}`;
}

function finite(value: number | string | null | undefined) {
  const parsed = Number(value ?? 0);
  return Number.isFinite(parsed) ? parsed : 0;
}

function friendlyDate(raw: string, locale: string) {
  const date = new Date(`${raw}T00:00:00`);
  return Number.isNaN(date.getTime())
    ? raw
    : date.toLocaleDateString(locale, { month: "short", day: "numeric" });
}

function amount(value: number, currency: string) {
  return formatMoney(value, currency);
}

function mapDashboardTransaction(transaction: TransactionResponse): Transaction {
  return {
    transactionId: transaction.transactionId,
    type: transaction.type,
    amount: transaction.amount,
    currency: transaction.currency,
    txnDate: transaction.txnDate,
    accountId: transaction.accountId,
    toAccountId: transaction.toAccountId ?? undefined,
    categoryId: transaction.categoryId ?? undefined,
    note: transaction.note ?? undefined,
  };
}

function toTransactionEditorForm(transaction: Transaction): TransactionFormModel {
  return {
    type: transaction.type,
    accountId: transaction.accountId,
    toAccountId: transaction.toAccountId ?? "",
    categoryId: transaction.categoryId ?? "",
    amount: String(Math.abs(transaction.amount)),
    txnDate: transaction.txnDate,
    note: transaction.note ?? "",
  };
}

function generateCommandKey(prefix: string) {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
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

function SectionHeader({
  title,
  description,
  action,
}: {
  title: string;
  description?: string;
  action?: React.ReactNode;
}) {
  return (
    <div className="flex items-start justify-between gap-3">
      <div>
        <h2 className="title-lg text-[var(--color-text-strong)]">{title}</h2>
        {description ? <p className="body-sm mt-0.5 text-[var(--color-text-muted)]">{description}</p> : null}
      </div>
      {action}
    </div>
  );
}

function FinancialSummaryStrip({
  data,
  currency,
  t,
}: {
  data: DashboardData;
  currency: string;
  t: Translate;
}) {
  const income = finite(data.monthly.totalIncomeInBase);
  const expense = finite(data.monthly.totalExpenseInBase);
  const net = income - expense;
  const risky = data.budgets.filter((b) => {
    const amount = finite(b.amount);
    const spent = finite(b.spent);
    return amount > 0 && spent / amount >= 0.8;
  }).length;

  return (
    <Card data-dashboard-section="financial-status" className="px-4 py-4 sm:px-5">
      <h2 className="sr-only">{t("dashboardOverview.financialStatus") || "Financial status"}</h2>
      <div className="grid grid-cols-2 gap-x-4 gap-y-3 sm:grid-cols-4 sm:gap-4 sm:divide-x sm:divide-[var(--color-border-subtle)]">
        <div className="min-w-0">
          <span className="supporting-text font-medium text-[var(--color-text-muted)]">
            {t("dashboardOverview.netThisMonth")}
          </span>
          <p
            className={`mt-1 truncate text-lg font-bold sm:text-2xl lg:text-3xl ${net >= 0 ? "text-[var(--color-success-700)]" : "text-[var(--color-error-700)]"}`}
          >
            {net > 0 ? "+" : ""}
            {amount(net, currency)}
          </p>
          <span className="body-xs mt-0.5 block truncate text-[var(--color-text-muted)]">
            {net >= 0 ? t("dashboardOverview.positiveNet") : t("dashboardOverview.negativeNet")}
          </span>
        </div>

        <div className="min-w-0 sm:pl-4">
          <div className="flex items-center gap-1.5">
            <TrendingUp className="h-3.5 w-3.5 shrink-0 text-[var(--color-success-700)]" />
            <span className="supporting-text truncate font-medium text-[var(--color-text-muted)]">
              {t("dashboardOverview.income")}
            </span>
          </div>
          <p className="mt-1 truncate text-base font-semibold text-[var(--color-success-700)] sm:text-xl lg:text-2xl">
            +{amount(income, currency)}
          </p>
          <span className="body-xs mt-0.5 block truncate text-[var(--color-text-muted)]">
            {t("dashboardOverview.monthlyInflow")}
          </span>
        </div>

        <div className="min-w-0 border-t border-[var(--color-border-subtle)] pt-3 sm:border-t-0 sm:pl-4 sm:pt-0">
          <div className="flex items-center gap-1.5">
            <TrendingDown className="h-3.5 w-3.5 shrink-0 text-[var(--color-error-700)]" />
            <span className="supporting-text truncate font-medium text-[var(--color-text-muted)]">
              {t("dashboardOverview.expense")}
            </span>
          </div>
          <p className="mt-1 truncate text-base font-semibold text-[var(--color-error-700)] sm:text-xl lg:text-2xl">
            -{amount(expense, currency)}
          </p>
          <span className="body-xs mt-0.5 block truncate text-[var(--color-text-muted)]">
            {t("dashboardOverview.monthlyOutflow")}
          </span>
        </div>

        <div className="min-w-0 border-t border-[var(--color-border-subtle)] pt-3 sm:border-t-0 sm:pl-4 sm:pt-0">
          <div className="flex items-center gap-1.5">
            {risky ? (
              <ShieldAlert className="h-3.5 w-3.5 shrink-0 text-[var(--color-accent-900)]" />
            ) : (
              <Wallet className="h-3.5 w-3.5 shrink-0 text-[var(--color-primary-700)]" />
            )}
            <span className="supporting-text truncate font-medium text-[var(--color-text-muted)]">
              {t("dashboardOverview.netWorth")}
            </span>
          </div>
          <p className="mt-1 truncate text-base font-semibold text-[var(--color-text-strong)] sm:text-xl lg:text-2xl">
            {amount(finite(data.netWorth.total), currency)}
          </p>
          <span className="body-xs mt-0.5 block truncate text-[var(--color-text-muted)]">
            {risky
              ? t("dashboardOverview.budgetNeedsAttention", { count: risky })
              : t("dashboardOverview.budgetHealthy")}
          </span>
        </div>
      </div>
    </Card>
  );
}

function Attention({ data, t }: { data: DashboardData; t: Translate }) {
  const items = buildAttentionItems(data.budgets, data.transactions);
  if (items.length === 0) return null;

  return (
    <Card data-dashboard-section="attention" className="px-4 py-4 sm:px-5">
      <SectionHeader
        title={t("dashboardOverview.attention")}
        description={t("dashboardOverview.attentionDescription")}
      />
      <div className="mt-3 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {items.map((item) => (
          <Link
            key={item.kind === "budget" ? item.budgetId : "uncategorized"}
            data-testid="attention-item"
            href={item.kind === "budget" ? "/budgets" : "/transactions"}
            className="flex items-start gap-3 rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] p-3 transition hover:border-[var(--color-border-default)]"
          >
            {item.kind === "budget" ? (
              <AlertTriangle
                className={`mt-0.5 h-5 w-5 shrink-0 ${
                  item.status === "over" ? "text-[var(--color-error-700)]" : "text-[var(--color-accent-900)]"
                }`}
              />
            ) : (
              <Tags className="mt-0.5 h-5 w-5 shrink-0 text-[var(--color-primary-700)]" />
            )}
            <div className="min-w-0">
              <p className="title-sm text-[var(--color-text-strong)]">
                {item.kind === "budget"
                  ? item.categoryName
                  : t("dashboardOverview.uncategorizedAttentionTitle")}
              </p>
              <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                {item.kind === "budget"
                  ? t(
                      item.status === "over"
                        ? "dashboardOverview.overBudgetAttention"
                        : "dashboardOverview.warningBudgetAttention",
                      {
                        percentage: Math.round(item.percentage),
                      },
                    )
                  : t("dashboardOverview.uncategorizedAttention", { count: item.count })}
              </p>
            </div>
          </Link>
        ))}
      </div>
    </Card>
  );
}

function SpendingPace({
  data,
  month,
  currency,
  locale,
  now,
  t,
}: {
  data: DashboardData;
  month: string;
  currency: string;
  locale: string;
  now: Date;
  t: Translate;
}) {
  const points = buildCumulativeExpense(data.cashflow.days ?? []);
  const budgetTotal = data.budgets.reduce((sum, budget) => sum + Math.max(0, finite(budget.amount)), 0);
  const spent = finite(data.monthly.totalExpenseInBase);
  const budgetUsed = budgetTotal > 0 ? Math.round((spent / budgetTotal) * 100) : null;
  const [year, monthNumber] = month.split("-").map(Number);
  const totalDays = new Date(year, monthNumber, 0).getDate();
  const elapsed = month === toMonthKey(now) ? Math.round((now.getDate() / totalDays) * 100) : 100;

  return (
    <Card data-dashboard-section="spending-pace" className="min-w-0 px-4 py-4 sm:px-5">
      <SectionHeader
        title={t("dashboardOverview.spendingPace")}
        description={t("dashboardOverview.spendingPaceDescription")}
      />
      <div className="mt-3 flex flex-wrap gap-2">
        <span className="label-md rounded-full bg-[var(--color-primary-50)] px-3 py-1 text-[var(--color-primary-800)]">
          {t("dashboardOverview.monthElapsed", { percentage: elapsed })}
        </span>
        <span className="label-md rounded-full bg-[var(--color-surface-muted)] px-3 py-1 text-[var(--color-text-muted)]">
          {budgetUsed === null
            ? t("dashboardOverview.noBudgetRatio")
            : t("dashboardOverview.budgetUsed", { percentage: budgetUsed })}
        </span>
      </div>
      {points.length === 0 ? (
        <Empty label={t("dashboardOverview.noSpendingData")} />
      ) : (
        <div className="mt-4 h-[280px] min-w-0">
          <ResponsiveContainer width="100%" height={300} minWidth={0}>
            <AreaChart data={points} margin={{ left: 4, right: 16, top: 8, bottom: 8 }}>
              <defs>
                <linearGradient id="expenseCumulativeFill" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="5%" stopColor="var(--color-primary-600)" stopOpacity={0.26} />
                  <stop offset="95%" stopColor="var(--color-primary-600)" stopOpacity={0.02} />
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
                tickFormatter={(value) => formatCompactMoney(Number(value || 0), currency, { locale })}
              />
              <Tooltip
                formatter={(value) => [
                  amount(Number(Array.isArray(value) ? value[0] : value || 0), currency),
                  t("dashboardOverview.cumulativeExpense"),
                ]}
                labelFormatter={(value) => friendlyDate(String(value), locale)}
              />
              <Area
                type="monotone"
                dataKey="expense"
                name={t("dashboardOverview.cumulativeExpense")}
                stroke="var(--color-primary-700)"
                fill="url(#expenseCumulativeFill)"
                strokeWidth={2.5}
              />
            </AreaChart>
          </ResponsiveContainer>
        </div>
      )}
    </Card>
  );
}

function BudgetOverview({
  budgets,
  categories,
  currency,
  t,
}: {
  budgets: BudgetResponse[];
  categories: CategoryResponse[];
  currency: string;
  t: Translate;
}) {
  const items = buildBudgetRisks(budgets);
  return (
    <Card
      data-testid="budget-overview"
      data-dashboard-section="budget-overview"
      className="px-4 py-4 sm:px-5"
    >
      <SectionHeader
        title={t("dashboardOverview.budgetOverview")}
        description={t("dashboardOverview.budgetOverviewDescription")}
        action={
          <Link href="/budgets" className="label-md shrink-0 text-[var(--color-primary-800)] hover:underline">
            {t("dashboardOverview.viewAll")}
          </Link>
        }
      />
      {items.length === 0 ? (
        <Empty label={t("dashboardOverview.noBudgets")} />
      ) : (
        <div className="mt-4 divide-y divide-[var(--color-border-subtle)]">
          {items.map((budget) => {
            const category = categories.find((c) => c.id === budget.categoryId);
            const CategoryIcon = getCategoryIcon(category?.icon);
            const categoryColor = category?.color;

            return (
              <div key={budget.id} className="py-2.5 first:pt-0 last:pb-0">
                <BudgetProgress
                  percentage={finite(budget.percentage)}
                  status={budget.status}
                  accessibleLabel={budget.categoryName}
                  label={
                    <span className="flex min-w-0 items-center gap-2">
                      <span
                        data-testid="budget-category-icon"
                        className="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-[6px] border border-[var(--color-border-subtle)]"
                        style={{
                          backgroundColor: categoryColor ? `${categoryColor}18` : "var(--color-surface-muted)",
                        }}
                      >
                        <CategoryIcon
                          className="h-3.5 w-3.5"
                          style={{ color: categoryColor || "var(--color-primary-600)" }}
                        />
                      </span>
                      <span className="truncate">{budget.categoryName}</span>
                    </span>
                  }
                  statusLabel={t(`dashboardOverview.status.${budget.status}`)}
                  meta={`${amount(finite(budget.spent), currency)} / ${amount(finite(budget.amount), currency)} · ${Math.round(finite(budget.percentage))}%`}
                />
              </div>
            );
          })}
        </div>
      )}
    </Card>
  );
}

function RecentTransactions({
  data,
  locale,
  t,
  onSelectTransaction,
}: {
  data: DashboardData;
  locale: string;
  t: Translate;
  onSelectTransaction: (transaction: Transaction) => void;
}) {
  const categoryName = (id?: string | null) =>
    id
      ? (data.categories.find((category) => category.id === id)?.name ?? t("dashboardOverview.uncategorized"))
      : t("dashboardOverview.uncategorized");

  return (
    <Card data-dashboard-section="recent-transactions" className="overflow-hidden">
      <div className="px-4 py-4 sm:px-5">
        <SectionHeader
          title={t("dashboardOverview.recentTransactions")}
          description={t("dashboardOverview.recentTransactionsDescription")}
          action={
            <Link
              href="/transactions"
              className="label-md inline-flex shrink-0 items-center gap-1 text-[var(--color-primary-800)] hover:underline"
            >
              {t("dashboardOverview.viewAll")} <ArrowRight className="h-4 w-4" />
            </Link>
          }
        />
      </div>
      {data.transactions.length === 0 ? (
        <div className="px-4 pb-4">
          <Empty label={t("dashboardOverview.noTransactions")} />
        </div>
      ) : (
        <div className="divide-y divide-[var(--color-border-subtle)]">
          {data.transactions.slice(0, 5).map((transaction) => {
            const Icon = getTransactionTypeIcon(transaction.type);
            const label =
              transaction.type === "transfer"
                ? t("dashboardOverview.transfer")
                : categoryName(transaction.categoryId);
            const signedAmount = `${transaction.type === "income" ? "+" : transaction.type === "expense" ? "-" : ""}${amount(Math.abs(finite(transaction.amount)), transaction.currency)}`;
            return (
              <TransactionRow
                key={transaction.transactionId}
                tone={transaction.type}
                density="compact"
                leading={<Icon className="h-4 w-4" />}
                title={label}
                subtitle={
                  <>
                    {friendlyDate(transaction.txnDate, locale)}
                    {transaction.note ? ` · ${transaction.note}` : ""}
                  </>
                }
                amount={signedAmount}
                ariaLabel={t("transactions.review.openItem", {
                  title: label,
                  amount: signedAmount,
                })}
                onActivate={() => onSelectTransaction(mapDashboardTransaction(transaction))}
              />
            );
          })}
        </div>
      )}
    </Card>
  );
}

function Empty({ label }: { label: string }) {
  return (
    <EmptyState
      variant="compact"
      className="mt-3 rounded-[14px] border border-dashed border-[var(--color-border-default)] bg-[var(--color-surface-muted)]"
      title={label}
    />
  );
}

function DashboardCardsSkeleton() {
  return (
    <div className="mx-auto w-full max-w-7xl space-y-4" data-testid="dashboard-cards-skeleton">
      <Skeleton className="h-24 w-full rounded-[18px]" />
      <div className="grid gap-4 xl:grid-cols-[1.3fr_1fr]">
        <Skeleton className="h-80 w-full rounded-[18px]" />
        <Skeleton className="h-80 w-full rounded-[18px]" />
      </div>
      <div className="grid gap-4 xl:grid-cols-[1fr_1.3fr]">
        <Skeleton className="h-80 w-full rounded-[18px]" />
        <Skeleton className="h-80 w-full rounded-[18px]" />
      </div>
    </div>
  );
}

export function DashboardClient() {
  const { lang, t } = useI18n();
  const notification = useNotification();
  const locale = lang === "ja" ? "ja-JP" : lang === "vi" ? "vi-VN" : "en-US";
  const now = useMemo(() => new Date(), []);
  const maxMonth = useMemo(() => toMonthKey(now), [now]);
  const [month, setMonth] = useState(maxMonth);
  const range = useMemo(() => getMonthRange(month, now), [month, now]);

  const { data, isLoading, isError, error } = useDashboardData(month, range);

  const [selectedCategory, setSelectedCategory] = useState<CategoryRankingItem | null>(null);
  const [recentReviewTxn, setRecentReviewTxn] = useState<Transaction | null>(null);
  const [selectedReviewTxn, setSelectedReviewTxn] = useState<Transaction | null>(null);
  const [editingTxn, setEditingTxn] = useState<Transaction | null>(null);
  const [editForm, setEditForm] = useState<TransactionFormModel>({
    type: "expense",
    accountId: "",
    toAccountId: "",
    categoryId: "",
    amount: "",
    txnDate: "",
    note: "",
  });
  const [editErrors, setEditErrors] = useState<TransactionFormErrors>({});
  const [editError, setEditError] = useState<string | null>(null);
  const updateMutation = useUpdateTransactionMutation();

  const transactionFormSchema = useMemo(
    () =>
      createTransactionFormSchema({
        accountRequired: t("transactions.errors.accountRequired"),
        amountInvalid: t("transactions.errors.amountInvalid"),
        categoryRequired: t("transactions.errors.categoryRequired"),
        toAccountRequired: t("transactions.errors.toAccountRequired"),
      }),
    [t],
  );

  const categoryTxnsQuery = useQuery({
    queryKey: [
      "transactions",
      "list",
      {
        from: range.from,
        to: range.to,
        categoryId: selectedCategory?.id,
        type: "expense",
        page: 0,
        size: 100,
      },
    ],
    queryFn: () =>
      listTransactions({
        from: range.from,
        to: range.to,
        categoryId: selectedCategory!.id,
        type: "expense",
        page: 0,
        size: 100,
      }),
    enabled: Boolean(selectedCategory?.id),
  });

  const categoryViewAllHref = useMemo(() => {
    if (!selectedCategory) return "/transactions";
    const params = new URLSearchParams();
    params.set("from", range.from);
    params.set("to", range.to);
    params.set("categoryId", selectedCategory.id);
    params.set("type", "expense");
    return `/transactions?${params.toString()}`;
  }, [selectedCategory, range.from, range.to]);

  const dashboardAccounts = useMemo<AccountOption[]>(
    () =>
      (data?.netWorth.accounts ?? [])
        .filter((account) => !["liability", "receivable"].includes(account.type ?? ""))
        .map((account) => {
          const id = account.accountId ?? account.id;
          if (!id || !account.name) return null;
          return { id, name: account.name, currency: account.currency ?? "" };
        })
        .filter((account): account is AccountOption => account !== null),
    [data?.netWorth.accounts],
  );

  const dashboardCategories = useMemo<CategoryOption[]>(
    () =>
      (data?.categories ?? []).map((category) => ({
        ...category,
        icon: category.icon ?? undefined,
        color: category.color ?? undefined,
      })),
    [data?.categories],
  );

  const recentReviewCollection = useMemo(() => {
    if (!recentReviewTxn || !data) return [];
    const refreshed = data.transactions.find(
      (transaction) => transaction.transactionId === recentReviewTxn.transactionId,
    );
    return [refreshed ? mapDashboardTransaction(refreshed) : recentReviewTxn];
  }, [data, recentReviewTxn]);

  const reviewTransactions = selectedCategory
    ? categoryTxnsQuery.data?.items ?? []
    : recentReviewCollection;

  const clearEditState = () => {
    setEditingTxn(null);
    setEditErrors({});
    setEditError(null);
  };

  const openCategoryReview = (category: CategoryRankingItem) => {
    setRecentReviewTxn(null);
    setSelectedReviewTxn(null);
    setSelectedCategory(category);
  };

  const openRecentReview = (transaction: Transaction) => {
    setSelectedCategory(null);
    setRecentReviewTxn(transaction);
    setSelectedReviewTxn(transaction);
  };

  const closeReview = () => {
    clearEditState();
    setSelectedCategory(null);
    setRecentReviewTxn(null);
    setSelectedReviewTxn(null);
  };

  const openTransactionEdit = (transaction: Transaction) => {
    setEditingTxn(transaction);
    setEditForm(toTransactionEditorForm(transaction));
    setEditErrors({});
    setEditError(null);
  };

  const saveTransactionEdit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!editingTxn || updateMutation.isPending) return;

    // Step 1: Validate the shared editor model and keep field errors beside their inputs.
    setEditErrors({});
    setEditError(null);

    const validation = transactionFormSchema.safeParse(editForm);
    if (!validation.success) {
      const nextErrors: TransactionFormErrors = {};
      for (const issue of validation.error.issues) {
        const field = issue.path[0];
        if (field === "amount" || field === "accountId" || field === "toAccountId" || field === "categoryId") {
          nextErrors[field] = issue.message;
        }
      }
      setEditErrors(nextErrors);
      setEditError(t("transactions.errors.saveFailed"));
      return;
    }

    try {
      // Step 2: Resolve the account currency from the same dashboard snapshot used by the review surface.
      const account = dashboardAccounts.find((item) => item.id === editForm.accountId);
      if (!account) throw new Error(t("transactions.errors.accountCurrencyMissing"));

      // Step 3: Submit through the shared mutation so dashboard, list, calendar, and budget caches refresh.
      await updateTransactionWithSourceUnlock(
        (data) => updateMutation.mutateAsync({ transactionId: editingTxn.transactionId, data }),
        {
          commandKey: generateCommandKey("update"),
          type: editForm.type,
          accountId: editForm.accountId,
          toAccountId: editForm.type === "transfer" ? editForm.toAccountId : null,
          categoryId: editForm.type === "transfer" ? null : editForm.categoryId || null,
          currency: account.currency.trim().toUpperCase(),
          amount: Number(editForm.amount),
          txnDate: editForm.txnDate,
          note: editForm.note || null,
        },
        (message) => window.confirm(message),
      );

      // Step 4: Keep the review scope open, but return from edit mode to its collection.
      clearEditState();
      setSelectedReviewTxn(null);
      notification.success(t("transactions.updated"));
    } catch (err: unknown) {
      setEditError(extractErrorMessage(err, t) || t("transactions.errors.saveFailed"));
    }
  };

  usePageHeader(
    {
      title: (
        <>
          {t("nav.dashboard")}
          {data?.profile.name ? <span className="sr-only">{data.profile.name}</span> : null}
        </>
      ),
      controls: <MonthNavigator value={month} max={maxMonth} onChange={setMonth} />,
      actions: <AddTransactionButton />,
    },
    [month, maxMonth, data?.profile.name, t],
  );

  if (isLoading) return <DashboardCardsSkeleton />;
  if (isError || !data) {
    return (
      <div className="mx-auto w-full max-w-7xl">
        <ErrorState
          title={t("dashboardOverview.loadError")}
          description={
            error
              ? extractErrorMessage(error, t) ||
                (error instanceof Error ? error.message : t("dashboardOverview.loadErrorDescription"))
              : t("dashboardOverview.loadErrorDescription")
          }
        />
      </div>
    );
  }

  const currency =
    data.netWorth.baseCurrency || data.monthly.baseCurrency || data.profile.baseCurrency || "VND";

  return (
    <div className="mx-auto w-full max-w-7xl space-y-4">
      <FinancialSummaryStrip data={data} currency={currency} t={t} />

      <Attention data={data} t={t} />

      <div className="grid gap-4 xl:grid-cols-[1.3fr_1fr]">
        <SpendingPace data={data} month={month} currency={currency} locale={locale} now={now} t={t} />
        <CategoryRanking
          data={data}
          currency={currency}
          t={t}
          onSelectCategory={openCategoryReview}
          selectedCategoryId={selectedCategory?.id}
        />
      </div>

      <div className="grid gap-4 xl:grid-cols-[1fr_1.3fr]">
        <BudgetOverview budgets={data.budgets} categories={data.categories} currency={currency} t={t} />
        <RecentTransactions data={data} locale={locale} t={t} onSelectTransaction={openRecentReview} />
      </div>

      <TransactionScopedReviewSurface
        isOpen={Boolean(selectedCategory || recentReviewTxn)}
        onClose={closeReview}
        title={
          selectedCategory ? (
            <span className="flex items-center gap-2">
              {(() => {
                const CategoryIcon = getCategoryIcon(selectedCategory.icon);
                return (
                  <span
                    data-testid="scoped-category-icon"
                    className="inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-[8px] border border-[var(--color-border-subtle)]"
                    style={{
                      backgroundColor: selectedCategory.color ? `${selectedCategory.color}18` : "var(--color-surface-muted)",
                    }}
                  >
                    <CategoryIcon
                      className="h-3.5 w-3.5"
                      style={{ color: selectedCategory.color || "var(--color-primary-600)" }}
                    />
                  </span>
                );
              })()}
              <span>{selectedCategory.name}</span>
            </span>
          ) : (
            t("dashboardOverview.recentTransactions")
          )
        }
        description={
          selectedCategory
            ? `${month} · ${amount(selectedCategory.amount, currency)} (${Math.round(selectedCategory.share * 100)}%)`
            : recentReviewTxn
              ? t("transactions.review.title")
              : undefined
        }
        transactions={reviewTransactions}
        selectedTransaction={selectedReviewTxn}
        onSelectTransaction={setSelectedReviewTxn}
        editingTransaction={editingTxn}
        editContent={
          editingTxn ? (
            <TransactionEditorForm
              form={editForm}
              setForm={setEditForm}
              accounts={dashboardAccounts}
              categories={dashboardCategories}
              preserveCategoryId={editingTxn.categoryId}
              errors={editErrors}
              errorMessage={editError}
              submitting={updateMutation.isPending}
              onSubmit={saveTransactionEdit}
              onCancel={clearEditState}
              submitLabel={t("transactions.buttons.save")}
              submittingLabel={t("common.saving")}
            />
          ) : null
        }
        isLoading={Boolean(selectedCategory) && categoryTxnsQuery.isLoading}
        isError={Boolean(selectedCategory) && categoryTxnsQuery.isError}
        errorMessage={
          selectedCategory && categoryTxnsQuery.error
            ? extractErrorMessage(categoryTxnsQuery.error, t)
            : null
        }
        onRetry={() => categoryTxnsQuery.refetch()}
        totalCount={selectedCategory ? categoryTxnsQuery.data?.total : recentReviewCollection.length}
        isPartialResult={Boolean(
          selectedCategory &&
            categoryTxnsQuery.data &&
            categoryTxnsQuery.data.total > (categoryTxnsQuery.data.items?.length ?? 0),
        )}
        currency={currency}
        locale={locale}
        categoryName={(id) =>
          selectedCategory && id === selectedCategory.id
            ? selectedCategory.name
            : data.categories.find((c) => c.id === id)?.name || "—"
        }
        accountName={(id) => {
          if (!id) return "—";
          const match = data.netWorth?.accounts?.find(
            (acc) => acc.accountId === id || acc.id === id,
          );
          return match?.name || id;
        }}
        viewAllHref={categoryViewAllHref}
        onEdit={openTransactionEdit}
      />
    </div>
  );
}
