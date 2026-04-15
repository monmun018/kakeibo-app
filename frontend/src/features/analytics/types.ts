export type KPI = {
  key: string;
  label: string;
  value: number;
  deltaPct: number;
  improvesWhen: "up" | "down";
};

export type DailyCashflowPoint = {
  date: string;
  income: number;
  expense: number;
  cumulative: number;
};

export type CategoryBreakdown = {
  id: string;
  name: string;
  amount: number;
};

export type BudgetProgressItem = {
  categoryId: string;
  name: string;
  budget: number;
  spent: number;
  remaining: number;
  percentage: number;
  status: "healthy" | "warning" | "over";
};

export type AccountBalance = {
  id: string;
  name: string;
  balance: number;
  currency: string;
};

export type RecentActivityItem = {
  transactionId: string;
  type: "income" | "expense" | "transfer";
  amount: number;
  currency: string;
  txnDate: string;
  accountName: string;
  categoryName: string | null;
  note: string | null;
  reviewLabel: string | null;
  reviewTone: "warning" | "neutral";
  primaryActionTarget: string;
};

export type DashboardInsight = {
  label: string;
  tone: "positive" | "negative" | "neutral";
};

export type DashboardSummaryStatus = {
  label: string;
  tone: "positive" | "negative" | "neutral";
};

export type MonthPreset = "this_month" | "last_month" | "ytd";
export type CurrencyCode = "JPY" | "USD" | "VND";

export type DashboardMoneyState = {
  monthLabel: string;
  currency: CurrencyCode;
  kpis: KPI[];
  summaryStatus: DashboardSummaryStatus;
  primaryActionTarget: string;
  error: string | null;
  hasAnyActivity: boolean;
};

export type DashboardBudgetProgressBlock = {
  items: BudgetProgressItem[];
  primaryActionTarget: string;
  error: string | null;
};

export type DashboardCategorySpendBlock = {
  items: CategoryBreakdown[];
  primaryActionTarget: string;
  error: string | null;
};

export type DashboardSpendingTrendBlock = {
  points: DailyCashflowPoint[];
  insight: DashboardInsight | null;
  comparisonLabel: string | null;
  primaryActionTarget: string;
  error: string | null;
};

export type DashboardUpcomingBlock = {
  state: "placeholder" | "empty" | "ready";
  items: never[];
  primaryActionTarget: string;
  secondaryActionTarget?: string;
  note: string | null;
};

export type DashboardReviewQueueBlock = {
  items: RecentActivityItem[];
  primaryActionTarget: string;
  error: string | null;
};

export type DashboardOptionalWidgetsBlock = {
  accounts: AccountBalance[];
  primaryActionTarget: string;
  error: string | null;
};

export type DashboardOverviewViewModel = {
  moneyState: DashboardMoneyState;
  budgetProgress: DashboardBudgetProgressBlock;
  categorySpend: DashboardCategorySpendBlock;
  spendingTrend: DashboardSpendingTrendBlock;
  upcoming: DashboardUpcomingBlock;
  reviewQueue: DashboardReviewQueueBlock;
  optionalWidgets: DashboardOptionalWidgetsBlock;
};
