import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";
import { AppShell } from "../components/app-shell";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import { formatCompactMoney, formatMoney } from "../lib/money-format";
import { DashboardClient } from "../features/analytics/components/DashboardClient";

vi.mock("next/link", () => ({
  default: ({
    href,
    children,
    ...props
  }: React.AnchorHTMLAttributes<HTMLAnchorElement> & { href: string }) => (
    <a href={href} {...props}>
      {children}
    </a>
  ),
}));

vi.mock("next/navigation", () => ({
  usePathname: () => "/dashboard",
  useRouter: () => ({
    replace: vi.fn(),
    refresh: vi.fn(),
  }),
}));

vi.mock("recharts", () => ({
  Area: () => null,
  AreaChart: ({ children }: { children?: React.ReactNode }) => <div>{children}</div>,
  CartesianGrid: () => null,
  ResponsiveContainer: ({ children, width, height, minWidth }: any) => (
    <div
      data-testid="responsive-chart"
      data-chart-width={width}
      data-chart-height={height}
      data-chart-min-width={minWidth}
    >
      {children}
    </div>
  ),
  Tooltip: () => null,
  XAxis: () => null,
  YAxis: ({ tickFormatter }: { tickFormatter?: (value: any) => any }) => (
    <div data-testid="dashboard-chart-yaxis" data-formatted-sample={tickFormatter ? tickFormatter(5000000) : undefined} />
  ),
}));

const responses: Record<string, unknown> = {
  "/api/bff/users/me": { name: "Test User", baseCurrency: "VND" },
  "/api/bff/reports/net-worth": { baseCurrency: "VND", total: 9000, accounts: [] },
  "/api/bff/reports/monthly-summary": {
    baseCurrency: "VND",
    totalIncomeInBase: 10000,
    totalExpenseInBase: 3000,
    categoryRankingInBase: [
      {
        categoryId: "food",
        categoryName: "Food",
        color: "#10b981",
        totalInBase: 2000,
        share: 0.6667,
      },
      {
        categoryId: "travel",
        categoryName: "Travel",
        color: "#3b82f6",
        totalInBase: 1000,
        share: 0.3333,
      },
    ],
    summaries: [
      {
        currency: "VND",
        incomeTotal: 10000,
        expenseTotal: 3000,
        balance: 7000,
        byCategory: [
          { categoryId: "food", name: "Food", type: "expense", total: 2000 },
          { categoryId: "travel", name: "Travel", type: "expense", total: 1000 },
        ],
      },
    ],
  },
  "/api/bff/reports/cashflow-range": {
    baseCurrency: "VND",
    days: [
      { date: "2026-07-01", income: 10000, expense: 1000, net: 9000 },
      { date: "2026-07-02", income: 0, expense: 2000, net: -2000 },
    ],
  },
  "/api/bff/budgets": [
    {
      id: "rent",
      categoryId: "rent",
      categoryName: "Rent",
      amount: 100,
      spent: 130,
      remaining: -30,
      percentage: 130,
    },
    {
      id: "food",
      categoryId: "food",
      categoryName: "Food",
      amount: 100,
      spent: 110,
      remaining: -10,
      percentage: 110,
    },
    {
      id: "travel",
      categoryId: "travel",
      categoryName: "Travel",
      amount: 100,
      spent: 90,
      remaining: 10,
      percentage: 90,
    },
    {
      id: "fun",
      categoryId: "fun",
      categoryName: "Fun",
      amount: 100,
      spent: 85,
      remaining: 15,
      percentage: 85,
    },
  ],
  "/api/bff/transactions": {
    items: [
      {
        transactionId: "tx1",
        type: "expense",
        amount: 100,
        currency: "VND",
        txnDate: "2026-07-02",
        accountId: "a",
        categoryId: null,
      },
    ],
    page: 0,
    size: 6,
    total: 1,
  },
  "/api/bff/categories": [
    { id: "food", name: "Food", type: "expense", color: "#10b981", icon: "utensils" },
    { id: "travel", name: "Travel", type: "expense", color: "#3b82f6", icon: "train" },
    { id: "rent", name: "Rent", type: "expense", color: "#f59e0b", icon: "home" },
    { id: "fun", name: "Fun", type: "expense", color: "#8b5cf6", icon: "gamepad" },
  ],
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

function renderDashboard() {
  return render(
    <QueryProvider>
      <I18nProvider>
        <NotificationProvider>
          <AppShell>
            <DashboardClient />
          </AppShell>
        </NotificationProvider>
      </I18nProvider>
    </QueryProvider>,
  );
}

describe("DashboardClient with React Query & Top Header Slot", () => {
  beforeEach(() => {
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false } });
    localStorage.clear();
  });

  it("renders the skeleton during loading and then displays the full dashboard hierarchy with persistent header", async () => {
    installFetch();
    const { container } = renderDashboard();

    // Skeleton rendered while loading
    expect(screen.getByTestId("dashboard-cards-skeleton")).toBeInTheDocument();

    // Top Header slot populated via usePageHeader in AppShell
    await screen.findByRole("heading", { name: "Financial status" });
    expect(screen.getByTestId("app-shell-top-header")).toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Overview");
    const addTransactionLink = screen.getByRole("link", { name: /thêm giao dịch|add transaction/i });
    expect(addTransactionLink).toBeInTheDocument();
    expect(addTransactionLink).toHaveAttribute("data-ui", "add-transaction-button");
    expect(addTransactionLink).toHaveClass("border-[var(--color-primary-200)]", "text-[var(--color-primary-800)]");
    expect(screen.getByLabelText("Dashboard month")).toBeInTheDocument();

    // Cards hierarchy below header
    const sectionNames = Array.from(container.querySelectorAll("[data-dashboard-section]")).map((element) =>
      element.getAttribute("data-dashboard-section"),
    );
    expect(sectionNames).toEqual([
      "financial-status",
      "attention",
      "spending-pace",
      "category-ranking",
      "budget-overview",
      "recent-transactions",
    ]);

    expect(screen.getByText("Net this month")).toBeInTheDocument();
    expect(screen.getAllByTestId("attention-item")).toHaveLength(3);
    expect(screen.getByRole("heading", { name: "Top spending categories" })).toBeInTheDocument();
    expect(screen.queryByText(/account balances|upcoming|scan receipt/i)).not.toBeInTheDocument();
    expect(screen.getAllByTestId("responsive-chart")).toHaveLength(1);
    expect(screen.getByTestId("responsive-chart")).toHaveAttribute("data-chart-height", "300");
    expect(screen.getByTestId("dashboard-chart-yaxis")).toHaveAttribute(
      "data-formatted-sample",
      formatCompactMoney(5000000, "VND", { locale: "en-US" }),
    );
    expect(container.querySelector('[data-ui="transaction-row"]')).toBeInTheDocument();
    expect(container.querySelectorAll('[data-ui="budget-progress"]')).toHaveLength(4);
  });

  it("shows budget status and compact recent activity", async () => {
    installFetch();
    renderDashboard();

    const budgets = await screen.findByTestId("budget-overview");
    expect(within(budgets).getAllByText("Over").length).toBeGreaterThan(0);
    expect(within(budgets).getAllByText("Warning").length).toBeGreaterThan(0);
    expect(screen.getByText("Uncategorized")).toBeInTheDocument();
  });

  it("opens and edits a recent transaction in the shared review surface", async () => {
    let transaction = {
      transactionId: "tx1",
      type: "expense" as const,
      amount: 100,
      currency: "VND",
      txnDate: "2026-07-02",
      accountId: "a",
      categoryId: "food",
      note: "Lunch",
    };
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";
      if (url.includes("/api/bff/transactions/tx1") && method === "PATCH") {
        const parsed = JSON.parse(String(init?.body || "{}"));
        transaction = { ...transaction, ...parsed };
        return new Response(
          JSON.stringify({ transactionId: "tx1", commandKey: "cmd-1", acceptedAt: "2026-07-02T00:00:00Z" }),
          { status: 200 },
        );
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(JSON.stringify({ items: [transaction], page: 0, size: 6, total: 1 }), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify([{ id: "food", name: "Food", type: "expense" }]), { status: 200 });
      }
      if (url.includes("/api/bff/reports/net-worth")) {
        return new Response(
          JSON.stringify({
            baseCurrency: "VND",
            total: 1000,
            accounts: [{ accountId: "a", name: "Cash", currency: "VND" }],
          }),
          { status: 200 },
        );
      }
      const key = Object.keys(responses).find((candidate) => url.startsWith(candidate));
      return new Response(JSON.stringify(key ? responses[key] : {}), { status: key ? 200 : 404 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderDashboard();

    const recentRow = await screen.findByRole("button", { name: /open transaction.*food|mở giao dịch.*food/i });
    await user.click(recentRow);

    const reviewSurface = await screen.findByRole("dialog");
    expect(within(reviewSurface).getByRole("heading", { name: /transaction details|chi tiết giao dịch/i })).toBeInTheDocument();
    await user.click(within(reviewSurface).getByRole("button", { name: /edit|sửa/i }));

    const editor = within(reviewSurface).getByTestId("transaction-editor-form");
    fireEvent.change(within(editor).getByLabelText(/^note$/i), { target: { value: "Lunch updated" } });
    await user.click(within(editor).getByRole("button", { name: /save changes|lưu/i }));

    await waitFor(() => {
      expect(screen.getAllByRole("dialog")).toHaveLength(1);
      expect(screen.queryByTestId("transaction-editor-form")).not.toBeInTheDocument();
      expect(within(screen.getByRole("dialog")).getByText("Lunch updated")).toBeInTheDocument();
    });
  });

  it("reloads data with exact selected-month bounds when switching month", async () => {
    const fetchMock = installFetch();
    renderDashboard();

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
    expect(secondLoad).toContain(
      `/api/bff/reports/cashflow-range?from=${selectedMonth}-01&to=${selectedMonth}-${lastDay}`,
    );
  });

  it("renders error state when BFF request fails", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockResolvedValue(
          new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), { status: 503 }),
        ),
    );

    renderDashboard();

    await waitFor(() => expect(screen.getByText("Unable to load dashboard")).toBeInTheDocument());
    expect(screen.queryByTestId("dashboard-cards-skeleton")).not.toBeInTheDocument();
  });

  it("renders empty state fallbacks when data is empty", async () => {
    const emptyResponses: Record<string, unknown> = {
      "/api/bff/users/me": { name: "Test User", baseCurrency: "VND" },
      "/api/bff/reports/net-worth": { baseCurrency: "VND", total: 0, accounts: [] },
      "/api/bff/reports/monthly-summary": {
        baseCurrency: "VND",
        totalIncomeInBase: 0,
        totalExpenseInBase: 0,
        categoryRankingInBase: [],
        summaries: [],
      },
      "/api/bff/reports/cashflow-range": { baseCurrency: "VND", days: [] },
      "/api/bff/budgets": [],
      "/api/bff/transactions": { items: [], page: 0, size: 6, total: 0 },
      "/api/bff/categories": [],
    };

    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = String(input);
        const key = Object.keys(emptyResponses).find((candidate) => url.startsWith(candidate));
        return new Response(JSON.stringify(key ? emptyResponses[key] : {}), { status: 200 });
      }),
    );

    renderDashboard();

    await screen.findByRole("heading", { name: "Financial status" });
    expect(screen.queryByTestId("attention-item")).not.toBeInTheDocument();
    expect(screen.getByText("No spending activity for this month.")).toBeInTheDocument();
    expect(screen.getByText("No categorized expenses for this month.")).toBeInTheDocument();
    expect(screen.getByText("No budgets set for this month.")).toBeInTheDocument();
    expect(screen.getByText("No recent transactions.")).toBeInTheDocument();
  });

  it("renders category ranking items in base currency and maintains source currency for transaction rows", async () => {
    installFetch();
    renderDashboard();

    await screen.findByRole("heading", { name: "Top spending categories" });
    expect(screen.getByText("1. Food")).toBeInTheDocument();
    expect(screen.getByText("2. Travel")).toBeInTheDocument();
    expect(screen.getByText(formatMoney(2000, "VND"))).toBeInTheDocument();
    expect(screen.getByText(formatMoney(1000, "VND"))).toBeInTheDocument();

    // Verify transaction row retains its source currency amount
    expect(screen.getByText(`-${formatMoney(100, "VND")}`)).toBeInTheDocument();
  });

  it("opens category transaction review with the visible month, category, and expense scope", async () => {
    const user = userEvent.setup();
    const fetchMock = installFetch();
    renderDashboard();

    const today = new Date();
    const monthStart = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-01`;
    const monthEnd = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, "0")}-${String(
      today.getDate(),
    ).padStart(2, "0")}`;

    const foodCategory = await screen.findByRole("button", { name: /1\. Food/i });
    await user.click(foodCategory);

    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByRole("heading", { name: "Food" })).toBeInTheDocument();
    expect(within(dialog).getByText(/1 transaction|giao dịch/i)).toBeInTheDocument();
    expect(
      fetchMock.mock.calls.some(([url]) => {
        const value = String(url);
        return (
          value.includes("/api/bff/transactions?page=0&size=100") &&
          value.includes(`from=${monthStart}`) &&
          value.includes(`to=${monthEnd}`) &&
          value.includes("categoryId=food") &&
          value.includes("type=expense")
        );
      }),
    ).toBe(true);

    const viewAll = within(dialog).getByRole("link", { name: /view all transactions|xem tất cả giao dịch/i });
    expect(viewAll).toHaveAttribute(
      "href",
      `/transactions?from=${monthStart}&to=${monthEnd}&categoryId=food&type=expense`,
    );
  });

  it("resolves drill-down transaction account names from netWorth.accounts or falls back to accountId", async () => {
    const user = userEvent.setup();
    const customResponses: Record<string, unknown> = {
      ...responses,
      "/api/bff/reports/net-worth": {
        baseCurrency: "VND",
        total: 9000,
        accounts: [
          { accountId: "acc-known", name: "Main Bank Account" },
        ],
      },
      "/api/bff/transactions": {
        items: [
          {
            transactionId: "tx1",
            type: "expense",
            amount: 50,
            currency: "VND",
            txnDate: "2026-07-02",
            accountId: "acc-known",
            categoryId: "food",
            note: "Known account transaction",
          },
          {
            transactionId: "tx2",
            type: "expense",
            amount: 75,
            currency: "VND",
            txnDate: "2026-07-02",
            accountId: "acc-unknown",
            categoryId: "food",
            note: "Unknown account transaction",
          },
        ],
        page: 0,
        size: 100,
        total: 2,
      },
    };

    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = String(input);
        const key = Object.keys(customResponses).find((candidate) => url.startsWith(candidate));
        return new Response(JSON.stringify(key ? customResponses[key] : {}), { status: key ? 200 : 404 });
      }),
    );

    renderDashboard();

    const foodCategory = await screen.findByRole("button", { name: /1\. Food/i });
    await user.click(foodCategory);

    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByRole("heading", { name: "Food" })).toBeInTheDocument();

    // Known account uses human-readable name from netWorth.accounts in collection item row
    expect(within(dialog).getByText(/Main Bank Account/)).toBeInTheDocument();

    // Unknown account falls back to account ID in collection item row
    expect(within(dialog).getByText(/acc-unknown/)).toBeInTheDocument();

    // Click into detail view of known account transaction
    const knownTxnRow = within(dialog).getByRole("button", { name: /\bKnown account transaction/i });
    await user.click(knownTxnRow);
    expect(within(dialog).getByText("Main Bank Account")).toBeInTheDocument();

    // Go back to collection
    const backBtn = within(dialog).getByRole("button", { name: /back|quay lại/i });
    await user.click(backBtn);

    // Click into detail view of unknown account transaction
    const unknownTxnRow = within(dialog).getByRole("button", { name: /\bUnknown account transaction/i });
    await user.click(unknownTxnRow);
    expect(within(dialog).getByText("acc-unknown")).toBeInTheDocument();
  });

  it("renders category icons in category ranking, budget overview, and review surface", async () => {
    const user = userEvent.setup();
    installFetch();
    renderDashboard();

    await screen.findByRole("heading", { name: "Top spending categories" });
    const rankingIcons = screen.getAllByTestId("category-ranking-icon");
    expect(rankingIcons).toHaveLength(2);

    const budgetIcons = screen.getAllByTestId("budget-category-icon");
    expect(budgetIcons.length).toBeGreaterThanOrEqual(1);
    expect(screen.getByRole("progressbar", { name: "Food" })).toBeInTheDocument();

    const foodCategory = await screen.findByRole("button", { name: /1\. Food/i });
    await user.click(foodCategory);

    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByTestId("scoped-category-icon")).toBeInTheDocument();
  });
});
