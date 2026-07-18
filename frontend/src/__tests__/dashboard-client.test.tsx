import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { DashboardClient } from "../features/analytics/components/DashboardClient";

vi.mock("next/link", () => ({
  default: ({ href, children, ...props }: React.AnchorHTMLAttributes<HTMLAnchorElement> & { href: string }) => (
    <a href={href} {...props}>{children}</a>
  ),
}));

vi.mock("recharts", () => ({
  Area: () => null,
  AreaChart: ({ children }: { children?: React.ReactNode }) => <div>{children}</div>,
  CartesianGrid: () => null,
  ResponsiveContainer: ({ children, width, height, minWidth }: any) => (
    <div data-testid="responsive-chart" data-chart-width={width} data-chart-height={height} data-chart-min-width={minWidth}>
      {children}
    </div>
  ),
  Tooltip: () => null,
  XAxis: () => null,
  YAxis: () => null,
}));

const responses: Record<string, unknown> = {
  "/api/bff/users/me": { name: "Test User", baseCurrency: "VND" },
  "/api/bff/reports/net-worth": { baseCurrency: "VND", total: 9000, accounts: [] },
  "/api/bff/reports/monthly-summary": {
    baseCurrency: "VND", totalIncomeInBase: 10000, totalExpenseInBase: 3000,
    summaries: [{ currency: "VND", incomeTotal: 10000, expenseTotal: 3000, balance: 7000, byCategory: [
      { categoryId: "food", name: "Food", type: "expense", total: 2000 },
      { categoryId: "travel", name: "Travel", type: "expense", total: 1000 },
    ] }],
  },
  "/api/bff/reports/cashflow-range": { baseCurrency: "VND", days: [
    { date: "2026-07-01", income: 10000, expense: 1000, net: 9000 },
    { date: "2026-07-02", income: 0, expense: 2000, net: -2000 },
  ] },
  "/api/bff/budgets": { items: [
    { id: "rent", categoryId: "rent", categoryName: "Rent", amount: 100, spent: 130, remaining: -30, percentage: 130 },
    { id: "food", categoryId: "food", categoryName: "Food", amount: 100, spent: 110, remaining: -10, percentage: 110 },
    { id: "travel", categoryId: "travel", categoryName: "Travel", amount: 100, spent: 90, remaining: 10, percentage: 90 },
    { id: "fun", categoryId: "fun", categoryName: "Fun", amount: 100, spent: 85, remaining: 15, percentage: 85 },
  ] },
  "/api/bff/transactions": { items: [
    { transactionId: "tx1", type: "expense", amount: 100, currency: "VND", txnDate: "2026-07-02", accountId: "a", categoryId: null },
  ], page: 0, size: 6, total: 1 },
  "/api/bff/categories": { items: [] },
};

function installFetch() {
  const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input);
    const key = Object.keys(responses).find((candidate) => url.startsWith(candidate));
    return new Response(JSON.stringify(key ? responses[key] : {}), { status: key ? 200 : 404 });
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

describe("DashboardClient Phase 2", () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it("renders the actionable hierarchy without legacy dashboard panels", async () => {
    installFetch();
    const { container } = render(<I18nProvider><DashboardClient /></I18nProvider>);

    await screen.findByRole("heading", { name: "Financial status" });
    const sectionNames = Array.from(container.querySelectorAll("[data-dashboard-section]"))
      .map((element) => element.getAttribute("data-dashboard-section"));
    expect(sectionNames).toEqual(["header", "financial-status", "attention", "spending-pace", "category-ranking", "budget-overview", "recent-transactions"]);
    expect(screen.getByText("Net this month")).toBeInTheDocument();
    expect(screen.getAllByTestId("attention-item")).toHaveLength(3);
    expect(screen.getByRole("heading", { name: "Top spending categories" })).toBeInTheDocument();
    expect(screen.queryByText(/account balances|upcoming|scan receipt/i)).not.toBeInTheDocument();
    expect(screen.getAllByTestId("responsive-chart")).toHaveLength(1);
    expect(screen.getByTestId("responsive-chart")).toHaveAttribute("data-chart-height", "300");
    expect(container.querySelector('[data-ui="page-header"]')).toBeInTheDocument();
    expect(container.querySelector('[data-ui="transaction-row"]')).toBeInTheDocument();
    expect(container.querySelectorAll('[data-ui="budget-progress"]')).toHaveLength(4);
  });

  it("shows budget status and compact recent activity", async () => {
    installFetch();
    render(<I18nProvider><DashboardClient /></I18nProvider>);
    const budgets = await screen.findByTestId("budget-overview");
    expect(within(budgets).getAllByText("Over").length).toBeGreaterThan(0);
    expect(within(budgets).getAllByText("Warning").length).toBeGreaterThan(0);
    expect(screen.getByText("Uncategorized")).toBeInTheDocument();
  });

  it("reloads the same seven requests with exact selected-month bounds", async () => {
    const fetchMock = installFetch();
    render(<I18nProvider><DashboardClient /></I18nProvider>);
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(7));
    const month = screen.getByLabelText("Dashboard month");
    const today = new Date();
    const maxMonth = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}`;
    const previous = new Date(today.getFullYear(), today.getMonth() - 1, 1);
    const selectedMonth = `${previous.getFullYear()}-${String(previous.getMonth() + 1).padStart(2, "0")}`;
    const lastDay = new Date(previous.getFullYear(), previous.getMonth() + 1, 0).getDate();
    expect(month).toHaveAttribute("max", maxMonth);

    fireEvent.change(month, { target: { value: `${today.getFullYear() + 1}-01` } });
    expect(fetchMock).toHaveBeenCalledTimes(7);

    fireEvent.change(month, { target: { value: selectedMonth } });
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(14));
    const secondLoad = fetchMock.mock.calls.slice(7).map(([url]) => String(url));
    expect(secondLoad).toContain(`/api/bff/reports/monthly-summary?month=${selectedMonth}`);
    expect(secondLoad).toContain(`/api/bff/budgets?month=${selectedMonth}-01`);
    expect(secondLoad).toContain(`/api/bff/reports/cashflow-range?from=${selectedMonth}-01&to=${selectedMonth}-${lastDay}`);
  });
});
