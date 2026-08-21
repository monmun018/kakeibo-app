export type DashboardBudgetInput = {
  id: string;
  categoryName: string;
  amount: number;
  spent: number;
  remaining: number;
  percentage: number;
};

export type DashboardBudgetStatus = "over" | "warning" | "healthy";

export type DashboardBudgetRisk = DashboardBudgetInput & { status: DashboardBudgetStatus };

type CategorySummaryInput = {
  byCategory?: Array<{
    categoryId: string;
    name: string;
    type: "income" | "expense";
    total: number;
  }>;
};

type CashflowDayInput = { date: string; expense?: number | string | null };
type RecentTransactionInput = {
  transactionId: string;
  type: "income" | "expense" | "transfer";
  categoryId?: string | null;
};

export type AttentionItem =
  | {
      kind: "budget";
      status: Exclude<DashboardBudgetStatus, "healthy">;
      budgetId: string;
      categoryName: string;
      percentage: number;
    }
  | { kind: "uncategorized"; count: number };

function finite(value: number | string | null | undefined) {
  const parsed = Number(value ?? 0);
  return Number.isFinite(parsed) ? parsed : 0;
}

function dateKey(year: number, monthIndex: number, day: number) {
  return `${year}-${String(monthIndex + 1).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
}

export type MonthRange = { from: string; to: string };

export function getMonthRange(month: string, now = new Date()): MonthRange {
  const [year, monthNumber] = month.split("-").map(Number);
  const monthIndex = monthNumber - 1;
  const lastDay = new Date(year, monthIndex + 1, 0).getDate();
  const isCurrent = year === now.getFullYear() && monthIndex === now.getMonth();
  return {
    from: dateKey(year, monthIndex, 1),
    to: dateKey(year, monthIndex, isCurrent ? now.getDate() : lastDay),
  };
}

export function buildCumulativeExpense(days: CashflowDayInput[]) {
  let expense = 0;
  return days.map((day) => {
    expense += Math.abs(finite(day.expense));
    return { date: day.date, expense };
  });
}

export function buildCategoryRanking(summaries: CategorySummaryInput[]) {
  const aggregate = new Map<string, { id: string; name: string; amount: number }>();
  for (const category of summaries.flatMap((summary) => summary.byCategory ?? [])) {
    if (category.type !== "expense") continue;
    const current = aggregate.get(category.categoryId);
    const amount = Math.abs(finite(category.total));
    aggregate.set(category.categoryId, {
      id: category.categoryId,
      name: category.name,
      amount: (current?.amount ?? 0) + amount,
    });
  }
  const all = Array.from(aggregate.values()).sort(
    (a, b) => b.amount - a.amount || a.name.localeCompare(b.name),
  );
  const total = all.reduce((sum, item) => sum + item.amount, 0);
  return all.slice(0, 5).map((item) => ({ ...item, share: total > 0 ? item.amount / total : 0 }));
}

function budgetStatus(budget: DashboardBudgetInput): DashboardBudgetStatus {
  const percentage = finite(budget.percentage);
  if (finite(budget.remaining) < 0 || percentage > 100) return "over";
  if (percentage >= 80) return "warning";
  return "healthy";
}

export function buildBudgetRisks(budgets: DashboardBudgetInput[]): DashboardBudgetRisk[] {
  const rank: Record<DashboardBudgetStatus, number> = { over: 0, warning: 1, healthy: 2 };
  return budgets
    .map((budget) => ({ ...budget, status: budgetStatus(budget) }))
    .sort((a, b) => rank[a.status] - rank[b.status] || finite(b.percentage) - finite(a.percentage))
    .slice(0, 5);
}

export function buildAttentionItems(
  budgets: DashboardBudgetInput[],
  transactions: RecentTransactionInput[],
): AttentionItem[] {
  const items: AttentionItem[] = buildBudgetRisks(budgets)
    .filter(
      (budget): budget is DashboardBudgetRisk & { status: "over" | "warning" } => budget.status !== "healthy",
    )
    .map((budget) => ({
      kind: "budget",
      status: budget.status,
      budgetId: budget.id,
      categoryName: budget.categoryName,
      percentage: finite(budget.percentage),
    }));
  const uncategorized = transactions.filter(
    (transaction) => transaction.type === "expense" && !transaction.categoryId,
  ).length;
  if (uncategorized > 0) items.push({ kind: "uncategorized", count: uncategorized });
  return items.slice(0, 3);
}
