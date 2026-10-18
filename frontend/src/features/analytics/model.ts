export type PageResponse<T> = { items: T[]; page: number; size: number; total: number };

export type UserProfile = {
  name?: string | null;
  baseCurrency?: string | null;
};

export type NetWorthAccountSummary = {
  accountId?: string;
  id?: string;
  name?: string;
  type?: string;
  currency?: string;
  icon?: string | null;
  color?: string | null;
  balance?: number;
  balanceInBase?: number;
};

export type NetWorthResponse = {
  baseCurrency: string;
  total: number;
  accounts: NetWorthAccountSummary[];
};

export type BaseCategorySummary = {
  categoryId: string;
  categoryName: string;
  color?: string | null;
  totalInBase: number;
  share: number;
};

export type MonthlySummaryResponse = {
  baseCurrency: string;
  totalIncomeInBase: number;
  totalExpenseInBase: number;
  categoryRankingInBase?: BaseCategorySummary[];
  summaries: Array<{
    currency: string;
    incomeTotal: number;
    expenseTotal: number;
    balance: number;
    byCategory: Array<{ categoryId: string; name: string; type: "income" | "expense"; total: number }>;
  }>;
};

export type CashflowRangeResponse = {
  baseCurrency: string;
  days: Array<{ date: string; income: number; expense: number; net: number }>;
};

export type BudgetResponse = {
  id: string;
  categoryId: string;
  categoryName: string;
  amount: number;
  spent: number;
  remaining: number;
  percentage: number;
};

export type CategoryResponse = {
  id: string;
  name: string;
  type: "income" | "expense";
  color?: string | null;
  icon?: string | null;
};

export type TransactionResponse = {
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

export type DashboardData = {
  profile: UserProfile;
  netWorth: NetWorthResponse;
  monthly: MonthlySummaryResponse;
  cashflow: CashflowRangeResponse;
  budgets: BudgetResponse[];
  transactions: TransactionResponse[];
  categories: CategoryResponse[];
};
