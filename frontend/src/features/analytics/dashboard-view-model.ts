import {
  AccountBalance,
  BudgetProgressItem,
  CurrencyCode,
  DashboardInsight,
  DashboardOverviewViewModel,
  DashboardReviewQueueBlock,
  DashboardSummaryStatus,
  DailyCashflowPoint,
  KPI,
  MonthPreset,
  RecentActivityItem,
} from "./types";

export type AccountResponse = { id: string; name: string; currency: string; currentBalance: number };
export type CategoryResponse = { id: string; name: string; type: "income" | "expense" };
export type BudgetResponse = {
  id: string;
  categoryId: string;
  categoryName: string;
  amount: number;
  spent: number;
  remaining: number;
  percentage: number;
};
export type TransactionResponse = {
  transactionId: string;
  type: "income" | "expense" | "transfer";
  amount: number;
  currency: string;
  txnDate: string;
  accountId: string;
  toAccountId?: string;
  categoryId?: string;
  note?: string;
};
export type PageResponse<T> = { items: T[]; page: number; size: number; total: number };
export type MonthlySummaryResponse = {
  summaries: Array<{
    currency: string;
    incomeTotal: number;
    expenseTotal: number;
    balance: number;
    byCategory: Array<{ categoryId: string; name: string; type: string; total: number }>;
  }>;
};
export type CalendarMonthResponse = {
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

type Translate = (key: string) => string;

type BuildDashboardOverviewArgs = {
  currency: CurrencyCode;
  monthLabel: string;
  t: Translate;
  currentSummaryResponses?: MonthlySummaryResponse[];
  previousSummaryResponses?: MonthlySummaryResponse[];
  calendarResponses?: CalendarMonthResponse[];
  accounts?: AccountResponse[];
  categories?: CategoryResponse[];
  budgets?: BudgetResponse[];
  transactions?: TransactionResponse[];
  errors?: {
    moneyState?: string | null;
    categorySpend?: string | null;
    spendingTrend?: string | null;
    budgetProgress?: string | null;
    reviewQueue?: string | null;
    optionalWidgets?: string | null;
  };
};

export function normalizeNumber(value: number | string | null | undefined) {
  const parsed = Number(value ?? 0);
  return Number.isFinite(parsed) ? parsed : 0;
}

export function toMonthKey(date: Date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}`;
}

export function shiftMonth(month: string, delta: number) {
  const [year, numericMonth] = month.split("-").map(Number);
  const next = new Date(year, numericMonth - 1 + delta, 1);
  return toMonthKey(next);
}

export function resolveAnchorMonth(preset: MonthPreset) {
  const now = new Date();
  if (preset === "last_month") {
    return toMonthKey(new Date(now.getFullYear(), now.getMonth() - 1, 1));
  }
  return toMonthKey(new Date(now.getFullYear(), now.getMonth(), 1));
}

export function resolveCurrentMonths(preset: MonthPreset) {
  const anchor = resolveAnchorMonth(preset);
  if (preset === "ytd") {
    const [year, month] = anchor.split("-").map(Number);
    return Array.from({ length: month }, (_, index) => `${year}-${String(index + 1).padStart(2, "0")}`);
  }
  return [anchor];
}

export function resolvePreviousMonths(currentMonths: string[]) {
  return currentMonths.map((month) => shiftMonth(month, -currentMonths.length));
}

export function formatMonthLabel(month: string) {
  const [year, numericMonth] = month.split("-").map(Number);
  return new Intl.DateTimeFormat(undefined, { month: "long", year: "numeric" }).format(new Date(year, numericMonth - 1, 1));
}

function aggregateSummaries(
  responses: MonthlySummaryResponse[] | undefined,
  currency: CurrencyCode,
): MonthlySummaryResponse["summaries"][number] | undefined {
  const matching = (responses ?? [])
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

function buildKpis(
  current: MonthlySummaryResponse["summaries"][number] | undefined,
  previous: MonthlySummaryResponse["summaries"][number] | undefined,
  totalBalance: number,
  labels: { income: string; expense: string; net: string; balance: string },
): KPI[] {
  if (!current && totalBalance === 0) return [];

  const currentIncome = normalizeNumber(current?.incomeTotal);
  const currentExpense = normalizeNumber(current?.expenseTotal);
  const currentNet = currentIncome - currentExpense;
  const hasPrevious = Boolean(previous);

  const previousIncome = normalizeNumber(previous?.incomeTotal);
  const previousExpense = normalizeNumber(previous?.expenseTotal);
  const previousNet = previousIncome - previousExpense;

  const delta = (currentValue: number, previousValue: number) => {
    if (!hasPrevious) return 0;
    if (previousValue === 0) return currentValue === 0 ? 0 : 100;
    return ((currentValue - previousValue) / Math.abs(previousValue)) * 100;
  };

  return [
    { key: "balance", label: labels.balance, value: totalBalance, deltaPct: 0, improvesWhen: "up" },
    { key: "income", label: labels.income, value: currentIncome, deltaPct: delta(currentIncome, previousIncome), improvesWhen: "up" },
    { key: "expense", label: labels.expense, value: currentExpense, deltaPct: delta(currentExpense, previousExpense), improvesWhen: "down" },
    { key: "net", label: labels.net, value: currentNet, deltaPct: delta(currentNet, previousNet), improvesWhen: "up" },
  ];
}

function buildCashflow(responses: CalendarMonthResponse[] | undefined): DailyCashflowPoint[] {
  const rows = (responses ?? [])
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

function buildBudgetProgress(budgets: BudgetResponse[] | undefined): BudgetProgressItem[] {
  return (budgets ?? [])
    .filter((budget) => normalizeNumber(budget.amount) > 0)
    .map((budget) => {
      const percentage = normalizeNumber(budget.percentage);
      const status = percentage > 100 ? "over" : percentage >= 80 ? "warning" : "healthy";
      return {
        categoryId: budget.categoryId,
        name: budget.categoryName,
        budget: normalizeNumber(budget.amount),
        spent: normalizeNumber(budget.spent),
        remaining: normalizeNumber(budget.remaining),
        percentage,
        status,
      } as const;
    })
    .sort((a, b) => {
      const statusRank = { over: 0, warning: 1, healthy: 2 };
      return statusRank[a.status] - statusRank[b.status] || b.percentage - a.percentage || b.spent - a.spent;
    })
    .slice(0, 5);
}

function buildCategorySpend(
  current: MonthlySummaryResponse["summaries"][number] | undefined,
): Array<{ id: string; name: string; amount: number }> {
  return (current?.byCategory ?? [])
    .filter((category) => category.type === "expense" && normalizeNumber(category.total) > 0)
    .map((category) => ({
      id: category.categoryId,
      name: category.name,
      amount: normalizeNumber(category.total),
    }))
    .sort((a, b) => b.amount - a.amount)
    .slice(0, 5);
}

function buildTrendInsight(
  current: MonthlySummaryResponse["summaries"][number] | undefined,
  previous: MonthlySummaryResponse["summaries"][number] | undefined,
  t: Translate,
): DashboardInsight | null {
  const currentExpense = normalizeNumber(current?.expenseTotal);
  const previousExpense = normalizeNumber(previous?.expenseTotal);
  if (currentExpense === 0 && previousExpense === 0) {
    return null;
  }
  if (previousExpense === 0) {
    return {
      label: t("dashboard.trend.insightFirstMonth"),
      tone: "neutral",
    };
  }
  const deltaPct = ((currentExpense - previousExpense) / Math.abs(previousExpense)) * 100;
  const rounded = Math.abs(deltaPct).toFixed(0);
  if (Math.abs(deltaPct) < 5) {
    return { label: t("dashboard.trend.insightStable"), tone: "neutral" };
  }
  if (deltaPct > 0) {
    return {
      label: t("dashboard.trend.insightFaster").replace("%s", `${rounded}%`),
      tone: "negative",
    };
  }
  return {
    label: t("dashboard.trend.insightSlower").replace("%s", `${rounded}%`),
    tone: "positive",
  };
}

function buildRecentActivity(
  transactions: TransactionResponse[] | undefined,
  accounts: AccountResponse[] | undefined,
  categories: CategoryResponse[] | undefined,
  currency: CurrencyCode,
  t: Translate,
): RecentActivityItem[] {
  const accountMap = new Map((accounts ?? []).map((account) => [account.id, account.name]));
  const categoryMap = new Map((categories ?? []).map((category) => [category.id, category.name]));
  const matching = (transactions ?? []).filter((transaction) => transaction.currency === currency);
  const expenseTransactions = matching.filter((transaction) => transaction.type === "expense");
  const recentExpenseAverage =
    expenseTransactions.reduce((sum, item) => sum + normalizeNumber(item.amount), 0) / Math.max(1, expenseTransactions.length) || 0;
  const largeAmountThreshold = Math.max(20000, recentExpenseAverage * 1.8);

  return matching
    .map((transaction) => {
      const amount = normalizeNumber(transaction.amount);
      const needsCategory = transaction.type !== "transfer" && !transaction.categoryId;
      const largeAmount = amount >= largeAmountThreshold;
      const needsNote = !transaction.note?.trim() && largeAmount;

      let reviewLabel: string | null = null;
      if (needsCategory) {
        reviewLabel = t("dashboard.recent.reviewNeedsCategory");
      } else if (needsNote) {
        reviewLabel = t("dashboard.recent.reviewAddNote");
      } else if (largeAmount) {
        reviewLabel = t("dashboard.recent.reviewLargeAmount");
      }
      const reviewTone: RecentActivityItem["reviewTone"] = reviewLabel ? "warning" : "neutral";

      return {
        transactionId: transaction.transactionId,
        type: transaction.type,
        amount,
        currency: transaction.currency,
        txnDate: transaction.txnDate,
        accountName: accountMap.get(transaction.accountId) ?? t("dashboard.recent.unknownAccount"),
        categoryName: transaction.categoryId ? categoryMap.get(transaction.categoryId) ?? null : null,
        note: transaction.note ?? null,
        reviewLabel,
        reviewTone,
        primaryActionTarget: "/transactions",
      };
    })
    .sort((a, b) => {
      const aPriority = a.reviewLabel ? 0 : 1;
      const bPriority = b.reviewLabel ? 0 : 1;
      return aPriority - bPriority || b.txnDate.localeCompare(a.txnDate);
    })
    .slice(0, 5);
}

function buildSummaryStatus(
  kpis: KPI[],
  budgetProgress: BudgetProgressItem[],
  reviewQueue: DashboardReviewQueueBlock["items"],
  t: Translate,
): DashboardSummaryStatus {
  const netCard = kpis.find((item) => item.key === "net");
  const hasAnyActivity = kpis.some((item) => item.value !== 0) || budgetProgress.length > 0 || reviewQueue.length > 0;
  if (!hasAnyActivity) {
    return {
      label: t("dashboard.empty.noActivityEyebrow"),
      tone: "neutral",
    };
  }

  const hasOverBudget = budgetProgress.some((item) => item.status === "over");
  const reviewCount = reviewQueue.filter((item) => item.reviewLabel).length;
  const isNegativeNet = normalizeNumber(netCard?.value) < 0;
  if (hasOverBudget || reviewCount > 0 || isNegativeNet) {
    return {
      label: t("dashboard.summaryStrip.bad"),
      tone: "negative",
    };
  }

  return {
    label: t("dashboard.summaryStrip.good"),
    tone: "positive",
  };
}

export function createEmptyDashboardOverviewViewModel(
  currency: CurrencyCode,
  monthLabel: string,
  t: Translate,
): DashboardOverviewViewModel {
  return {
    moneyState: {
      monthLabel,
      currency,
      kpis: [],
      summaryStatus: {
        label: t("dashboard.empty.noActivityEyebrow"),
        tone: "neutral",
      },
      primaryActionTarget: "/transactions/new",
      error: null,
      hasAnyActivity: false,
    },
    budgetProgress: {
      items: [],
      primaryActionTarget: "/budgets",
      error: null,
    },
    categorySpend: {
      items: [],
      primaryActionTarget: "/transactions",
      error: null,
    },
    spendingTrend: {
      points: [],
      insight: null,
      comparisonLabel: null,
      primaryActionTarget: "/calendar",
      error: null,
    },
    upcoming: {
      state: "placeholder",
      items: [],
      primaryActionTarget: "/transactions/new",
      secondaryActionTarget: "/budgets",
      note: t("dashboard.upcoming.placeholderDescription"),
    },
    reviewQueue: {
      items: [],
      primaryActionTarget: "/transactions",
      error: null,
    },
    optionalWidgets: {
      accounts: [],
      primaryActionTarget: "/accounts",
      error: null,
    },
  };
}

export function buildDashboardOverviewViewModel({
  currency,
  monthLabel,
  t,
  currentSummaryResponses,
  previousSummaryResponses,
  calendarResponses,
  accounts,
  categories,
  budgets,
  transactions,
  errors,
}: BuildDashboardOverviewArgs): DashboardOverviewViewModel {
  const currentSummary = aggregateSummaries(currentSummaryResponses, currency);
  const previousSummary = aggregateSummaries(previousSummaryResponses, currency);
  const accountBalances: AccountBalance[] = (accounts ?? [])
    .filter((account) => account.currency === currency)
    .map((account) => ({
      id: account.id,
      name: account.name,
      balance: normalizeNumber(account.currentBalance),
      currency: account.currency,
    }));
  const totalBalance = accountBalances.reduce((sum, account) => sum + account.balance, 0);
  const kpis = buildKpis(currentSummary, previousSummary, totalBalance, {
    income: t("calendar.type.income"),
    expense: t("calendar.type.expense"),
    net: t("dashboard.cards.remaining"),
    balance: t("dashboard.cards.balance"),
  });
  const budgetProgress = buildBudgetProgress(budgets);
  const categorySpend = buildCategorySpend(currentSummary);
  const reviewQueueItems = buildRecentActivity(transactions, accounts, categories, currency, t);
  const hasAnyActivity =
    kpis.some((item) => item.value !== 0) ||
    buildCashflow(calendarResponses).length > 0 ||
    categorySpend.length > 0 ||
    budgetProgress.length > 0 ||
    reviewQueueItems.length > 0;

  const trendInsight = buildTrendInsight(currentSummary, previousSummary, t);
  let comparisonLabel: string | null = null;
  if (currentSummary && previousSummary) {
    const currentExpense = normalizeNumber(currentSummary?.expenseTotal);
    const previousExpense = normalizeNumber(previousSummary?.expenseTotal);
    const delta = previousExpense === 0 ? (currentExpense === 0 ? 0 : 100) : ((currentExpense - previousExpense) / Math.abs(previousExpense)) * 100;
    const sign = delta > 0 ? "+" : "";
    comparisonLabel = t("dashboard.cards.deltaVsPrev").replace("%s", `${sign}${delta.toFixed(1)}%`);
  }

  return {
    moneyState: {
      monthLabel,
      currency,
      kpis,
      summaryStatus: buildSummaryStatus(kpis, budgetProgress, reviewQueueItems, t),
      primaryActionTarget: "/transactions/new",
      error: errors?.moneyState ?? null,
      hasAnyActivity,
    },
    budgetProgress: {
      items: budgetProgress,
      primaryActionTarget: "/budgets",
      error: errors?.budgetProgress ?? null,
    },
    categorySpend: {
      items: categorySpend,
      primaryActionTarget: "/transactions",
      error: errors?.categorySpend ?? null,
    },
    spendingTrend: {
      points: buildCashflow(calendarResponses),
      insight: trendInsight,
      comparisonLabel,
      primaryActionTarget: "/calendar",
      error: errors?.spendingTrend ?? null,
    },
    upcoming: {
      state: "placeholder",
      items: [],
      primaryActionTarget: "/transactions/new",
      secondaryActionTarget: "/budgets",
      note: t("dashboard.upcoming.placeholderDescription"),
    },
    reviewQueue: {
      items: reviewQueueItems,
      primaryActionTarget: "/transactions",
      error: errors?.reviewQueue ?? null,
    },
    optionalWidgets: {
      accounts: accountBalances,
      primaryActionTarget: "/accounts",
      error: errors?.optionalWidgets ?? null,
    },
  };
}
