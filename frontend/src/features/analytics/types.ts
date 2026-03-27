export type KPI = {
  key: string;
  label: string;
  value: number;
  deltaPct: number;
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

export type AccountBalance = {
  id: string;
  name: string;
  balance: number;
  currency: string;
};

export type TimeRange = "month" | "3m" | "6m";
export type MonthPreset = "this_month" | "last_month" | "ytd";
export type CurrencyCode = "JPY" | "USD" | "VND";

export type DashboardAnalyticsData = {
  kpis: KPI[];
  cashflow: DailyCashflowPoint[];
  categories: CategoryBreakdown[];
  accounts: AccountBalance[];
};
