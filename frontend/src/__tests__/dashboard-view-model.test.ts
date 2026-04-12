import { describe, expect, it } from "vitest";
import {
  buildDashboardOverviewViewModel,
  createEmptyDashboardOverviewViewModel,
} from "../features/analytics/dashboard-view-model";

const t = (key: string) => {
  const lookup: Record<string, string> = {
    "calendar.type.income": "Income",
    "calendar.type.expense": "Expense",
    "dashboard.cards.remaining": "Remaining",
    "dashboard.cards.balance": "Balance",
    "dashboard.cards.deltaVsPrev": "%s vs prev",
    "dashboard.recent.unknownAccount": "Unknown account",
    "dashboard.recent.reviewNeedsCategory": "Needs category",
    "dashboard.recent.reviewAddNote": "Add note",
    "dashboard.recent.reviewLargeAmount": "Large amount",
    "dashboard.summaryStrip.good": "On track",
    "dashboard.summaryStrip.bad": "Needs attention",
    "dashboard.empty.noActivityEyebrow": "No activity yet",
    "dashboard.trend.insightStable": "Stable",
    "dashboard.trend.insightFaster": "Faster by %s",
    "dashboard.trend.insightSlower": "Slower by %s",
    "dashboard.trend.insightFirstMonth": "First month",
    "dashboard.upcoming.placeholderDescription": "Placeholder",
  };
  return lookup[key] ?? key;
};

describe("dashboard view model", () => {
  it("creates a neutral empty dashboard state", () => {
    const model = createEmptyDashboardOverviewViewModel("JPY", "April 2026", t);

    expect(model.moneyState.summaryStatus.label).toBe("No activity yet");
    expect(model.moneyState.hasAnyActivity).toBe(false);
    expect(model.upcoming.state).toBe("placeholder");
  });

  it("prioritizes budget risk and review-needed transactions", () => {
    const model = buildDashboardOverviewViewModel({
      currency: "JPY",
      monthLabel: "April 2026",
      t,
      currentSummaryResponses: [
        {
          summaries: [
            {
              currency: "JPY",
              incomeTotal: 100000,
              expenseTotal: 70000,
              balance: 0,
              byCategory: [],
            },
          ],
        },
      ],
      previousSummaryResponses: [
        {
          summaries: [
            {
              currency: "JPY",
              incomeTotal: 100000,
              expenseTotal: 50000,
              balance: 0,
              byCategory: [],
            },
          ],
        },
      ],
      calendarResponses: [
        {
          month: "2026-04",
          days: [
            { date: "2026-04-01", incomeTotal: 0, expenseTotal: 1000, net: -1000, transferCount: 0, transactionCount: 1 },
          ],
        },
      ],
      accounts: [{ id: "a1", name: "Main", currency: "JPY", currentBalance: 200000 }],
      categories: [{ id: "c1", name: "Groceries", type: "expense" }],
      budgets: [
        { id: "b1", categoryId: "c1", categoryName: "Groceries", amount: 10000, spent: 12000, remaining: -2000, percentage: 120 },
        { id: "b2", categoryId: "c2", categoryName: "Dining", amount: 10000, spent: 8100, remaining: 1900, percentage: 81 },
      ],
      transactions: [
        {
          transactionId: "t1",
          type: "expense",
          amount: 45000,
          currency: "JPY",
          txnDate: "2026-04-12",
          accountId: "a1",
          note: "",
        },
        {
          transactionId: "t2",
          type: "expense",
          amount: 1200,
          currency: "JPY",
          txnDate: "2026-04-10",
          accountId: "a1",
          categoryId: "c1",
          note: "ok",
        },
      ],
    });

    expect(model.budgetProgress.items[0].status).toBe("over");
    expect(model.reviewQueue.items[0].reviewLabel).toBeTruthy();
    expect(model.moneyState.summaryStatus.label).toBe("Needs attention");
  });
});
