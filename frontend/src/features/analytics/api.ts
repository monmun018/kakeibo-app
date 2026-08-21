import { bffRequest } from "../../lib/bff-request";
import type {
  BudgetResponse,
  CashflowRangeResponse,
  CategoryResponse,
  DashboardData,
  MonthlySummaryResponse,
  NetWorthResponse,
  PageResponse,
  TransactionResponse,
  UserProfile,
} from "./model";

export async function fetchDashboardData(
  month: string,
  range: { from: string; to: string },
): Promise<DashboardData> {
  const [profile, netWorth, monthly, cashflow, budgets, txns, categories] = await Promise.all([
    bffRequest<UserProfile>("/users/me"),
    bffRequest<NetWorthResponse>("/reports/net-worth"),
    bffRequest<MonthlySummaryResponse>(`/reports/monthly-summary?month=${month}`),
    bffRequest<CashflowRangeResponse>(`/reports/cashflow-range?from=${range.from}&to=${range.to}`),
    bffRequest<BudgetResponse[]>(`/budgets?month=${month}-01`),
    bffRequest<PageResponse<TransactionResponse>>("/transactions?page=0&size=6"),
    bffRequest<CategoryResponse[]>("/categories"),
  ]);

  return {
    profile,
    netWorth,
    monthly,
    cashflow,
    budgets,
    transactions: txns.items,
    categories,
  };
}
