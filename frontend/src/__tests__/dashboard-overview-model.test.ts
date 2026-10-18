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

  it("maps server base-currency ranking and preserves category color", () => {
    const ranking = [
      {
        categoryId: "food",
        categoryName: "Food",
        color: "#10b981",
        totalInBase: 5000,
        share: 0.625,
      },
    ];

    expect(buildCategoryRanking(ranking)).toEqual([
      { id: "food", name: "Food", color: "#10b981", amount: 5000, share: 0.625 },
    ]);
  });

  it("enriches category ranking with icon from category options or ranking item", () => {
    const ranking = [
      {
        categoryId: "food",
        categoryName: "Food",
        color: "#10b981",
        totalInBase: 5000,
        share: 0.625,
      },
      {
        categoryId: "transit",
        categoryName: "Transit",
        icon: "train",
        color: "#3b82f6",
        totalInBase: 3000,
        share: 0.375,
      },
    ];
    const categories = [
      { id: "food", name: "Food", icon: "utensils", color: "#10b981", type: "expense" as const },
    ];

    expect(buildCategoryRanking(ranking, categories)).toEqual([
      { id: "food", name: "Food", color: "#10b981", icon: "utensils", amount: 5000, share: 0.625 },
      { id: "transit", name: "Transit", color: "#3b82f6", icon: "train", amount: 3000, share: 0.375 },
    ]);
  });

  it("preserves server ranking order and base totals without adding raw multi-currency summaries", () => {
    const serverRanking = [
      {
        categoryId: "cat-1",
        categoryName: "Dining",
        color: "#10b981",
        totalInBase: 15000,
        share: 0.5,
      },
      {
        categoryId: "cat-2",
        categoryName: "Transit",
        color: "#3b82f6",
        totalInBase: 9000,
        share: 0.3,
      },
      {
        categoryId: "cat-3",
        categoryName: "Shopping",
        color: "#f59e0b",
        totalInBase: 3000,
        share: 0.1,
      },
      {
        categoryId: "cat-4",
        categoryName: "Bills",
        color: "#8b5cf6",
        totalInBase: 2000,
        share: 0.067,
      },
      {
        categoryId: "cat-5",
        categoryName: "Medical",
        color: "#ef4444",
        totalInBase: 1000,
        share: 0.033,
      },
      {
        categoryId: "cat-6",
        categoryName: "Extra",
        color: "#64748b",
        totalInBase: 500,
        share: 0.017,
      },
    ];

    const result = buildCategoryRanking(serverRanking);
    expect(result).toEqual([
      { id: "cat-1", name: "Dining", color: "#10b981", amount: 15000, share: 0.5 },
      { id: "cat-2", name: "Transit", color: "#3b82f6", amount: 9000, share: 0.3 },
      { id: "cat-3", name: "Shopping", color: "#f59e0b", amount: 3000, share: 0.1 },
      { id: "cat-4", name: "Bills", color: "#8b5cf6", amount: 2000, share: 0.067 },
      { id: "cat-5", name: "Medical", color: "#ef4444", amount: 1000, share: 0.033 },
    ]);
  });

  it("handles null, undefined, or empty ranking input gracefully", () => {
    expect(buildCategoryRanking(null)).toEqual([]);
    expect(buildCategoryRanking(undefined)).toEqual([]);
    expect(buildCategoryRanking([])).toEqual([]);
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
