import { describe, expect, it } from "vitest";
import {
  buildAttentionItems,
  buildBudgetRisks,
  buildCategoryRanking,
  buildCumulativeExpense,
  getMonthRange,
} from "../features/analytics/dashboard-overview-model";

describe("dashboard overview model", () => {
  it("caps the current month at today and includes the full past month", () => {
    const now = new Date(2026, 6, 18, 12);
    expect(getMonthRange("2026-07", now)).toEqual({ from: "2026-07-01", to: "2026-07-18" });
    expect(getMonthRange("2026-06", now)).toEqual({ from: "2026-06-01", to: "2026-06-30" });
  });

  it("turns daily expenses into a cumulative series", () => {
    expect(
      buildCumulativeExpense([
        { date: "2026-07-01", expense: 100 },
        { date: "2026-07-02", expense: 25.5 },
        { date: "2026-07-03", expense: null },
      ]),
    ).toEqual([
      { date: "2026-07-01", expense: 100 },
      { date: "2026-07-02", expense: 125.5 },
      { date: "2026-07-03", expense: 125.5 },
    ]);
  });

  it("aggregates duplicate categories and ranks only the top five", () => {
    const summaries = [
      {
        byCategory: [
          { categoryId: "food", name: "Food", type: "expense" as const, total: 40 },
          { categoryId: "rent", name: "Rent", type: "expense" as const, total: 100 },
          { categoryId: "food", name: "Food", type: "expense" as const, total: 20 },
          { categoryId: "salary", name: "Salary", type: "income" as const, total: 500 },
          { categoryId: "c", name: "C", type: "expense" as const, total: 50 },
          { categoryId: "d", name: "D", type: "expense" as const, total: 30 },
          { categoryId: "e", name: "E", type: "expense" as const, total: 20 },
          { categoryId: "f", name: "F", type: "expense" as const, total: 10 },
        ],
      },
    ];
    expect(buildCategoryRanking(summaries)).toEqual([
      { id: "rent", name: "Rent", amount: 100, share: 100 / 270 },
      { id: "food", name: "Food", amount: 60, share: 60 / 270 },
      { id: "c", name: "C", amount: 50, share: 50 / 270 },
      { id: "d", name: "D", amount: 30, share: 30 / 270 },
      { id: "e", name: "E", amount: 20, share: 20 / 270 },
    ]);
  });

  it("orders budgets by risk then usage and limits the overview to five", () => {
    const budgets = [
      { id: "healthy", categoryName: "Healthy", amount: 100, spent: 50, remaining: 50, percentage: 50 },
      {
        id: "warning-low",
        categoryName: "Warning low",
        amount: 100,
        spent: 82,
        remaining: 18,
        percentage: 82,
      },
      { id: "over-low", categoryName: "Over low", amount: 100, spent: 101, remaining: -1, percentage: 101 },
      {
        id: "over-high",
        categoryName: "Over high",
        amount: 100,
        spent: 140,
        remaining: -40,
        percentage: 140,
      },
      {
        id: "warning-high",
        categoryName: "Warning high",
        amount: 100,
        spent: 95,
        remaining: 5,
        percentage: 95,
      },
      {
        id: "healthy-high",
        categoryName: "Healthy high",
        amount: 100,
        spent: 70,
        remaining: 30,
        percentage: 70,
      },
    ];
    expect(buildBudgetRisks(budgets).map(({ id, status }) => [id, status])).toEqual([
      ["over-high", "over"],
      ["over-low", "over"],
      ["warning-high", "warning"],
      ["warning-low", "warning"],
      ["healthy-high", "healthy"],
    ]);
  });

  it("keeps attention evidence-based and capped at three", () => {
    const budgets = [
      { id: "over-1", categoryName: "Rent", amount: 100, spent: 130, remaining: -30, percentage: 130 },
      { id: "over-2", categoryName: "Food", amount: 100, spent: 110, remaining: -10, percentage: 110 },
      { id: "warning", categoryName: "Travel", amount: 100, spent: 90, remaining: 10, percentage: 90 },
    ];
    const transactions = [
      { transactionId: "1", type: "expense" as const, categoryId: null },
      { transactionId: "2", type: "expense" as const },
    ];
    expect(buildAttentionItems(budgets, transactions)).toEqual([
      { kind: "budget", status: "over", budgetId: "over-1", categoryName: "Rent", percentage: 130 },
      { kind: "budget", status: "over", budgetId: "over-2", categoryName: "Food", percentage: 110 },
      { kind: "budget", status: "warning", budgetId: "warning", categoryName: "Travel", percentage: 90 },
    ]);
    expect(buildAttentionItems([], transactions)).toEqual([{ kind: "uncategorized", count: 2 }]);
  });
});
