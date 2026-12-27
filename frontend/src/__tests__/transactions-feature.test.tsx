import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";
import { AppShell } from "../components/app-shell";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import { navigationState } from "../lib/navigation-state";
import { TransactionsScreen } from "../features/transactions/TransactionsScreen";
import { NewTransactionScreen } from "../features/transactions/NewTransactionScreen";
import { transactionsKeys } from "../features/transactions/queries";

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

const { mockRouterReplace } = vi.hoisted(() => ({
  mockRouterReplace: vi.fn(),
}));

vi.mock("next/navigation", () => ({
  usePathname: () => "/transactions",
  useRouter: () => ({
    replace: mockRouterReplace,
    push: vi.fn(),
    refresh: vi.fn(),
  }),
  useSearchParams: () => new URLSearchParams(typeof window !== "undefined" ? window.location.search : ""),
}));

const mockAccounts = [
  { id: "acc-1", name: "Ví tiền mặt", type: "cash", currency: "VND" },
  { id: "acc-2", name: "Tài khoản VCB", type: "bank", currency: "VND" },
];

const mockCategories = [
  { id: "cat-1", name: "Ăn uống", type: "expense" },
  { id: "cat-2", name: "Lương", type: "income" },
];

const mockTransactions = [
  {
    transactionId: "txn-1",
    type: "expense" as const,
    amount: 50000,
    currency: "VND",
    txnDate: "2026-08-15",
    accountId: "acc-1",
    categoryId: "cat-1",
    note: "Cà phê sáng",
    source: {
      providerCode: 101,
      providerKey: "mufg",
      mode: "STRICT" as const,
      resetAvailable: false,
    },
  },
  {
    transactionId: "txn-2",
    type: "income" as const,
    amount: 10000000,
    currency: "VND",
    txnDate: "2026-08-14",
    accountId: "acc-2",
    categoryId: "cat-2",
    note: "Tiền lương tháng 8",
  },
  {
    transactionId: "txn-3",
    type: "transfer" as const,
    amount: 500000,
    currency: "VND",
    txnDate: "2026-08-13",
    accountId: "acc-2",
    toAccountId: "acc-1",
    note: "Rút tiền ATM",
  },
];

function renderTransactionsScreen() {
  return render(
    <QueryProvider>
      <I18nProvider>
        <NotificationProvider>
          <AppShell>
            <TransactionsScreen />
          </AppShell>
        </NotificationProvider>
      </I18nProvider>
    </QueryProvider>,
  );
}

function renderNewTransactionScreen() {
  return render(
    <QueryProvider>
      <I18nProvider>
        <NotificationProvider>
          <AppShell>
            <NewTransactionScreen />
          </AppShell>
        </NotificationProvider>
      </I18nProvider>
    </QueryProvider>,
  );
}

describe("TransactionsScreen with React Query & Top Header Slot", () => {
  beforeEach(() => {
    global.ResizeObserver = class {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false } });
    localStorage.clear();
    mockRouterReplace.mockClear();
    window.history.replaceState({}, "", "/transactions");
  });

  it("renders the transactions list and populates the persistent top header slot", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify(mockAccounts), { status: 200 });
        }
        if (url.includes("/api/bff/categories")) {
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        }
        if (url.includes("/api/bff/transactions")) {
          return new Response(
            JSON.stringify({
              items: mockTransactions,
              page: 0,
              size: 10,
              total: mockTransactions.length,
            }),
            { status: 200 },
          );
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderTransactionsScreen();

    // Top header populated via usePageHeader
    expect(screen.getByTestId("app-shell-top-header")).toBeInTheDocument();
    expect(within(screen.getByTestId("app-shell-top-header")).getByText(/transactions/i)).toBeInTheDocument();
    expect(
      within(screen.getByTestId("app-shell-top-header")).getByRole("link", { name: /add/i }),
    ).toHaveAttribute("href", "/transactions/new");

    // Items rendered
    await screen.findByText("Cà phê sáng");
    expect(screen.getByText("MUFG · 原本")).toBeInTheDocument();
    expect(screen.getByText("Tiền lương tháng 8")).toBeInTheDocument();
    expect(screen.getByText("Rút tiền ATM")).toBeInTheDocument();
  });

  it("filters transactions by type using header controls", async () => {
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/transactions")) {
        if (url.includes("type=expense")) {
          return new Response(
            JSON.stringify({
              items: [mockTransactions[0]],
              page: 0,
              size: 10,
              total: 1,
            }),
            { status: 200 },
          );
        }
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");

    // Click Expense button in header controls
    const header = screen.getByTestId("app-shell-top-header");
    const expenseBtn = within(header).getByRole("button", { name: /expense/i });
    fireEvent.click(expenseBtn);

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(expect.stringContaining("type=expense"), expect.anything());
    });
  });

  it("clears an incompatible category when the quick type filter changes from expense to income", async () => {
    window.history.replaceState({}, "", "/transactions?categoryId=cat-1&type=expense");
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();
    await screen.findByText("Cà phê sáng");

    const header = screen.getByTestId("app-shell-top-header");
    fireEvent.click(within(header).getByRole("button", { name: /income/i }));

    await waitFor(() => {
      const incomeCalls = fetchMock.mock.calls
        .map(([input]) => String(input))
        .filter((url) => url.includes("type=income"));
      expect(incomeCalls.length).toBeGreaterThan(0);
      expect(incomeCalls.at(-1)).not.toContain("categoryId=cat-1");
      expect(mockRouterReplace).toHaveBeenCalledWith(expect.not.stringContaining("categoryId=cat-1"), {
        scroll: false,
      });
    });
  });

  it("clears an incompatible category when the quick type filter changes from income to expense", async () => {
    window.history.replaceState({}, "", "/transactions?categoryId=cat-2&type=income");
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();
    await screen.findByText("Tiền lương tháng 8");

    const header = screen.getByTestId("app-shell-top-header");
    fireEvent.click(within(header).getByRole("button", { name: /expense/i }));

    await waitFor(() => {
      const expenseCalls = fetchMock.mock.calls
        .map(([input]) => String(input))
        .filter((url) => url.includes("type=expense"));
      expect(expenseCalls.length).toBeGreaterThan(0);
      expect(expenseCalls.at(-1)).not.toContain("categoryId=cat-2");
      expect(mockRouterReplace).toHaveBeenCalledWith(expect.not.stringContaining("categoryId=cat-2"), {
        scroll: false,
      });
    });
  });

  it("does not forward category in typed request when categories metadata is not yet loaded", async () => {
    window.history.replaceState({}, "", "/transactions?categoryId=cat-1&type=expense");
    let resolveCategories: ((response: Response) => void) | null = null;
    const categoriesPromise = new Promise<Response>((resolve) => {
      resolveCategories = resolve;
    });

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return categoriesPromise;
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();

    await waitFor(() => {
      const initialCalls = fetchMock.mock.calls
        .map(([input]) => String(input))
        .filter((url) => url.includes("/api/bff/transactions"));
      expect(initialCalls.length).toBeGreaterThan(0);
      expect(initialCalls[0]).toContain("type=expense");
      expect(initialCalls[0]).not.toContain("categoryId=cat-1");
    });

    resolveCategories!(new Response(JSON.stringify(mockCategories), { status: 200 }));

    await waitFor(() => {
      const subsequentCalls = fetchMock.mock.calls
        .map(([input]) => String(input))
        .filter((url) => url.includes("/api/bff/transactions") && url.includes("categoryId=cat-1"));
      expect(subsequentCalls.length).toBeGreaterThan(0);
    });
  });

  it("preserves category in untyped request even when categories metadata is not yet loaded", async () => {
    window.history.replaceState({}, "", "/transactions?categoryId=cat-1");
    let resolveCategories: ((response: Response) => void) | null = null;
    const categoriesPromise = new Promise<Response>((resolve) => {
      resolveCategories = resolve;
    });

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return categoriesPromise;
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();

    await waitFor(() => {
      const initialCalls = fetchMock.mock.calls
        .map(([input]) => String(input))
        .filter((url) => url.includes("/api/bff/transactions"));
      expect(initialCalls.length).toBeGreaterThan(0);
      expect(initialCalls[0]).toContain("categoryId=cat-1");
      expect(initialCalls[0]).not.toContain("type=");
    });

    resolveCategories!(new Response(JSON.stringify(mockCategories), { status: 200 }));
  });

  it("preserves a valid category when switching the quick type filter to all", async () => {
    window.history.replaceState({}, "", "/transactions?categoryId=cat-1&type=expense");
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();
    await screen.findByText("Cà phê sáng");

    const header = screen.getByTestId("app-shell-top-header");
    fireEvent.click(within(header).getByRole("button", { name: /all|tất cả/i }));

    await waitFor(() => {
      expect(mockRouterReplace).toHaveBeenCalledWith(expect.stringContaining("categoryId=cat-1"), {
        scroll: false,
      });
      expect(mockRouterReplace).toHaveBeenCalledWith(expect.not.stringContaining("type="), { scroll: false });
    });
  });

  it("clamps an oversized URL page size to the backend maximum", async () => {
    window.history.replaceState({}, "", "/transactions?size=1000");
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 100,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();
    await screen.findByText("Cà phê sáng");

    const transactionCalls = fetchMock.mock.calls
      .map(([input]) => String(input))
      .filter((url) => url.includes("/api/bff/transactions"));
    expect(transactionCalls).toHaveLength(1);
    expect(transactionCalls[0]).toContain("size=100");
    expect(transactionCalls[0]).not.toContain("size=1000");
  });

  it("filters transactions using server-backed search input, resets page, and updates URL", async () => {
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        if (url.includes("query=l%C6%B0%C6%A1ng") || url.includes("query=lương")) {
          return new Response(
            JSON.stringify({
              items: [mockTransactions[1]],
              page: 0,
              size: 10,
              total: 1,
            }),
            { status: 200 },
          );
        }
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");
    expect(screen.getByText("Tiền lương tháng 8")).toBeInTheDocument();

    const searchInput = screen.getByPlaceholderText(/search/i);
    fireEvent.change(searchInput, { target: { value: "lương" } });
    fireEvent.keyDown(searchInput, { key: "Enter" });

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringMatching(/query=(l%C6%B0%C6%A1ng|lương)/),
        expect.anything(),
      );
      expect(mockRouterReplace).toHaveBeenCalledWith(expect.stringMatching(/query=(l%C6%B0%C6%A1ng|lương)/), {
        scroll: false,
      });
      expect(screen.getByText("Tiền lương tháng 8")).toBeInTheDocument();
      expect(screen.queryByText("Cà phê sáng")).not.toBeInTheDocument();
    });
  });

  it("applies category and account filters from filter modal, resets page, and updates URL", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        if (url.includes("accountId=acc-2") && url.includes("categoryId=cat-1")) {
          return new Response(
            JSON.stringify({
              items: [mockTransactions[0]],
              page: 0,
              size: 10,
              total: 1,
            }),
            { status: 200 },
          );
        }
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();
    await screen.findByText("Cà phê sáng");

    // Open filter modal
    const filterBtn = screen.getByRole("button", { name: /filter/i });
    await user.click(filterBtn);

    const dialog = await screen.findByRole("dialog");
    expect(dialog).toBeInTheDocument();

    // Select account and category
    const selects = within(dialog).getAllByRole("combobox");
    // Account select
    fireEvent.change(selects[0], { target: { value: "acc-2" } });
    // Category select
    fireEvent.change(selects[1], { target: { value: "cat-1" } });

    // Apply
    const applyBtn = within(dialog).getByRole("button", { name: /apply/i });
    await user.click(applyBtn);

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringMatching(/accountId=acc-2.*categoryId=cat-1|categoryId=cat-1.*accountId=acc-2/),
        expect.anything(),
      );
      expect(mockRouterReplace).toHaveBeenCalledWith(
        expect.stringMatching(/accountId=acc-2.*categoryId=cat-1|categoryId=cat-1.*accountId=acc-2/),
        { scroll: false },
      );
    });
  });

  it("clears and disables category when transfer type is selected in filter modal", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();
    await screen.findByText("Cà phê sáng");

    // Open filter modal
    const filterBtn = screen.getByRole("button", { name: /filter/i });
    await user.click(filterBtn);

    const dialog = await screen.findByRole("dialog");

    // Select category first
    const categorySelect = within(dialog).getAllByRole("combobox")[1];
    fireEvent.change(categorySelect, { target: { value: "cat-1" } });
    expect(categorySelect).toHaveValue("cat-1");

    // Select transfer type
    const transferTypeBtn = within(dialog).getByRole("button", { name: /transfer|chuyển khoản/i });
    await user.click(transferTypeBtn);

    // Category should be disabled and cleared
    expect(categorySelect).toBeDisabled();
    expect(categorySelect).toHaveValue("");

    // Apply
    const applyBtn = within(dialog).getByRole("button", { name: /apply/i });
    await user.click(applyBtn);

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(expect.stringContaining("type=transfer"), expect.anything());
      const calls = fetchMock.mock.calls.map(([callUrl]) => String(callUrl));
      const transferCall = calls.find((c) => c.includes("type=transfer"));
      expect(transferCall).not.toContain("categoryId");
      expect(mockRouterReplace).toHaveBeenCalledWith(expect.not.stringContaining("categoryId"), {
        scroll: false,
      });
    });
  });

  it("clears an incompatible category when the filter modal changes from expense to income", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();
    await screen.findByText("Cà phê sáng");

    await user.click(screen.getByRole("button", { name: /filter/i }));
    const dialog = await screen.findByRole("dialog");
    await user.click(within(dialog).getByRole("button", { name: /expense/i }));
    const categorySelect = within(dialog).getAllByRole("combobox")[1];
    fireEvent.change(categorySelect, { target: { value: "cat-1" } });
    await user.click(within(dialog).getByRole("button", { name: /income/i }));
    await user.click(within(dialog).getByRole("button", { name: /apply/i }));

    await waitFor(() => {
      const incomeCalls = fetchMock.mock.calls
        .map(([input]) => String(input))
        .filter((url) => url.includes("type=income"));
      expect(incomeCalls.length).toBeGreaterThan(0);
      expect(incomeCalls.at(-1)).not.toContain("categoryId=cat-1");
      expect(mockRouterReplace).toHaveBeenCalledWith(expect.not.stringContaining("categoryId=cat-1"), {
        scroll: false,
      });
    });
  });

  it("clears an incompatible category when the filter modal changes from income to expense", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();
    await screen.findByText("Cà phê sáng");

    await user.click(screen.getByRole("button", { name: /filter/i }));
    const dialog = await screen.findByRole("dialog");
    await user.click(within(dialog).getByRole("button", { name: /income/i }));
    const categorySelect = within(dialog).getAllByRole("combobox")[1];
    fireEvent.change(categorySelect, { target: { value: "cat-2" } });
    await user.click(within(dialog).getByRole("button", { name: /expense/i }));
    await user.click(within(dialog).getByRole("button", { name: /apply/i }));

    await waitFor(() => {
      const expenseCalls = fetchMock.mock.calls
        .map(([input]) => String(input))
        .filter((url) => url.includes("type=expense"));
      expect(expenseCalls.length).toBeGreaterThan(0);
      expect(expenseCalls.at(-1)).not.toContain("categoryId=cat-2");
      expect(mockRouterReplace).toHaveBeenCalledWith(expect.not.stringContaining("categoryId=cat-2"), {
        scroll: false,
      });
    });
  });

  it("preserves a valid category in filter modal when toggling type filter off to all", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();
    await screen.findByText("Cà phê sáng");

    await user.click(screen.getByRole("button", { name: /filter/i }));
    const dialog = await screen.findByRole("dialog");
    await user.click(within(dialog).getByRole("button", { name: /expense/i }));
    const categorySelect = within(dialog).getAllByRole("combobox")[1];
    fireEvent.change(categorySelect, { target: { value: "cat-1" } });
    await user.click(within(dialog).getByRole("button", { name: /expense/i }));
    await user.click(within(dialog).getByRole("button", { name: /apply/i }));

    await waitFor(() => {
      expect(mockRouterReplace).toHaveBeenCalledWith(expect.stringContaining("categoryId=cat-1"), {
        scroll: false,
      });
      expect(mockRouterReplace).toHaveBeenCalledWith(expect.not.stringContaining("type="), { scroll: false });
    });
  });

  it("filters account and category choices with local search inputs in filter modal", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();
    await screen.findByText("Cà phê sáng");

    // Open filter modal
    const filterBtn = screen.getByRole("button", { name: /filter/i });
    await user.click(filterBtn);

    const dialog = await screen.findByRole("dialog");

    // Account search filtering
    const accountSearchInput = within(dialog).getByRole("textbox", { name: /account|tài khoản/i });
    fireEvent.change(accountSearchInput, { target: { value: "VCB" } });

    const accountSelect = within(dialog).getAllByRole("combobox")[0];
    expect(within(accountSelect).queryByRole("option", { name: "Ví tiền mặt" })).not.toBeInTheDocument();
    expect(within(accountSelect).getByRole("option", { name: "Tài khoản VCB" })).toBeInTheDocument();

    // Category search filtering
    const categorySearchInput = within(dialog).getByRole("textbox", { name: /category|danh mục/i });
    fireEvent.change(categorySearchInput, { target: { value: "Ăn" } });

    const categorySelect = within(dialog).getAllByRole("combobox")[1];
    expect(within(categorySelect).queryByRole("option", { name: "Lương" })).not.toBeInTheDocument();
    expect(within(categorySelect).getByRole("option", { name: "Ăn uống" })).toBeInTheDocument();
  });

  it("renders server total count for result count", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts"))
          return new Response(JSON.stringify(mockAccounts), { status: 200 });
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        if (url.includes("/api/bff/transactions")) {
          return new Response(
            JSON.stringify({
              items: [mockTransactions[0]],
              page: 0,
              size: 10,
              total: 42,
            }),
            { status: 200 },
          );
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");
    expect(screen.getByText(/42\s*transactions/i)).toBeInTheDocument();
  });

  it("opens read-only review surface on row click without immediately exposing edit form", async () => {
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({ items: mockTransactions, page: 0, size: 10, total: mockTransactions.length }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");

    // Click row to open review surface
    const rowBtn = screen.getByRole("button", {
      name: /open transaction.*cà phê sáng|mở giao dịch.*cà phê sáng/i,
    });
    await user.click(rowBtn);

    // Review surface title / header
    const dialog = await screen.findByRole("dialog");
    expect(
      within(dialog).getByRole("heading", { name: /transaction details|chi tiết giao dịch/i }),
    ).toBeInTheDocument();

    // Read-only details shown, edit form inputs are NOT rendered
    expect(within(dialog).getAllByText("Cà phê sáng").length).toBeGreaterThan(0);
    expect(within(dialog).getByRole("button", { name: /edit|sửa/i })).toBeInTheDocument();
    expect(within(dialog).getByRole("button", { name: /delete|xóa/i })).toBeInTheDocument();
    expect(within(dialog).queryByRole("textbox", { name: /^note$/i })).not.toBeInTheDocument();
  });

  it("edits a transaction in the same review surface and returns to its collection", async () => {
    let txns = [...mockTransactions];
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });

      if (url.includes("/api/bff/transactions/txn-1") && method === "PATCH") {
        const parsed = JSON.parse(String(init?.body || "{}"));
        txns = txns.map((t) => (t.transactionId === "txn-1" ? { ...t, ...parsed } : t));
        return new Response(
          JSON.stringify({
            transactionId: "txn-1",
            commandKey: "cmd-1",
            acceptedAt: new Date().toISOString(),
          }),
          { status: 200 },
        );
      }

      if (url.includes("/api/bff/transactions") && method === "GET") {
        return new Response(JSON.stringify({ items: txns, page: 0, size: 10, total: txns.length }), {
          status: 200,
        });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");

    // Click row to open review surface
    const rowBtn = screen.getByRole("button", {
      name: /open transaction.*cà phê sáng|mở giao dịch.*cà phê sáng/i,
    });
    await user.click(rowBtn);

    // In review surface, click Edit button
    const reviewDialog = await screen.findByRole("dialog");
    const editActionBtn = within(reviewDialog).getByRole("button", { name: /edit|sửa/i });
    await user.click(editActionBtn);

    // Edit form replaces the detail view in the same review surface.
    expect(screen.getAllByRole("dialog")).toHaveLength(1);
    const editor = await screen.findByTestId("transaction-editor-form");

    // Change note
    const noteInput = within(editor).getByLabelText(/^note$/i);
    fireEvent.change(noteInput, { target: { value: "Cà phê sáng Highland" } });

    // Submit edit
    const saveBtn = within(editor).getByRole("button", { name: /save changes/i });
    await user.click(saveBtn);

    await waitFor(() => {
      const reviewSurface = screen.getByRole("dialog");
      expect(within(reviewSurface).queryByTestId("transaction-editor-form")).not.toBeInTheDocument();
      expect(within(reviewSurface).getByText("Cà phê sáng Highland")).toBeInTheDocument();
    });
  });

  it("opens delete confirmation modal from review surface and deletes a transaction", async () => {
    let txns = [...mockTransactions];
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });

      if (url.includes("/api/bff/transactions/txn-1/delete") && method === "POST") {
        txns = txns.filter((t) => t.transactionId !== "txn-1");
        return new Response(null, { status: 204 });
      }

      if (url.includes("/api/bff/transactions") && method === "GET") {
        return new Response(JSON.stringify({ items: txns, page: 0, size: 10, total: txns.length }), {
          status: 200,
        });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");

    // Click row to open review surface
    const rowBtn = screen.getByRole("button", {
      name: /open transaction.*cà phê sáng|mở giao dịch.*cà phê sáng/i,
    });
    await user.click(rowBtn);

    // In review surface, click Delete action button
    const reviewDialog = await screen.findByRole("dialog");
    const deleteActionBtn = within(reviewDialog).getByRole("button", { name: /delete|xóa/i });
    await user.click(deleteActionBtn);

    // Confirm dialog appears
    const dialog = await screen.findByRole("dialog");
    await within(dialog).findByRole("heading", { name: /delete transaction/i });

    // Click delete confirmation action
    const confirmDeleteBtn = within(dialog).getByRole("button", { name: /delete/i });
    await user.click(confirmDeleteBtn);

    await waitFor(() => {
      expect(screen.queryByText("Cà phê sáng")).not.toBeInTheDocument();
    });
  });

  it("preserves a legacy category when opening the shared editor", async () => {
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(
          JSON.stringify([
            { id: "cat-1", name: "Ăn uống đã đổi loại", type: "income" },
            { id: "cat-2", name: "Lương", type: "income" },
          ]),
          { status: 200 },
        );
      }
      if (url.includes("/api/bff/transactions/txn-1") && method === "PATCH") {
        return new Response(
          JSON.stringify({
            transactionId: "txn-1",
            commandKey: "cmd-legacy-category",
            acceptedAt: new Date().toISOString(),
          }),
          { status: 200 },
        );
      }
      if (url.includes("/api/bff/transactions") && method === "GET") {
        return new Response(JSON.stringify({ items: [mockTransactions[0]], page: 0, size: 10, total: 1 }), {
          status: 200,
        });
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderTransactionsScreen();

    await user.click(
      await screen.findByRole("button", { name: /open transaction.*cà phê sáng|mở giao dịch.*cà phê sáng/i }),
    );
    const reviewDialog = await screen.findByRole("dialog");
    await user.click(within(reviewDialog).getByRole("button", { name: /edit|sửa/i }));

    const editor = within(reviewDialog).getByTestId("transaction-editor-form");
    expect(within(editor).getByRole("option", { name: "Ăn uống đã đổi loại" })).toBeInTheDocument();
    await user.click(within(editor).getByRole("button", { name: /save changes|lưu/i }));

    await waitFor(() => {
      const patchCall = fetchMock.mock.calls.find(([url, request]) => {
        return (
          String(url).includes("/api/bff/transactions/txn-1") && (request as RequestInit)?.method === "PATCH"
        );
      });
      expect(patchCall).toBeDefined();
      expect(JSON.parse(String((patchCall?.[1] as RequestInit).body))).toMatchObject({
        categoryId: "cat-1",
      });
    });
  });

  it("activates row review via keyboard Enter and closes review with close button", async () => {
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({ items: mockTransactions, page: 0, size: 10, total: mockTransactions.length }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");

    // Keyboard activation on transaction row
    const rowBtn = screen.getByRole("button", {
      name: /open transaction.*cà phê sáng|mở giao dịch.*cà phê sáng/i,
    });
    rowBtn.focus();
    await user.keyboard("{Enter}");

    // Review surface opens
    const dialog = await screen.findByRole("dialog");
    expect(
      within(dialog).getByRole("heading", { name: /transaction details|chi tiết giao dịch/i }),
    ).toBeInTheDocument();

    // Close review surface
    const closeBtn = within(dialog).getByRole("button", { name: /close|đóng/i });
    await user.click(closeBtn);

    await waitFor(() => {
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });
  });

  it("opens delete modal directly and deletes a transaction via row delete action button", async () => {
    let txns = [...mockTransactions];
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });

      if (url.includes("/api/bff/transactions/txn-3/delete") && method === "POST") {
        txns = txns.filter((t) => t.transactionId !== "txn-3");
        return new Response(null, { status: 204 });
      }

      if (url.includes("/api/bff/transactions") && method === "GET") {
        return new Response(JSON.stringify({ items: txns, page: 0, size: 10, total: txns.length }), {
          status: 200,
        });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderTransactionsScreen();

    await screen.findByText("Rút tiền ATM");

    // Click delete icon on third transaction row
    const deleteButtons = screen.getAllByRole("button", { name: /delete/i });
    await user.click(deleteButtons[2]);

    // Confirm dialog appears
    const dialog = await screen.findByRole("dialog");
    await within(dialog).findByRole("heading", { name: /delete transaction/i });

    // Click delete confirmation action
    const confirmDeleteBtn = within(dialog).getByRole("button", { name: /delete/i });
    await user.click(confirmDeleteBtn);

    await waitFor(() => {
      expect(screen.queryByText("Rút tiền ATM")).not.toBeInTheDocument();
    });
  });

  it("navigates pagination when clicking next and prev buttons", async () => {
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        if (url.includes("page=1")) {
          return new Response(
            JSON.stringify({
              items: [
                {
                  transactionId: "txn-page-2",
                  type: "expense" as const,
                  amount: 150000,
                  currency: "VND",
                  txnDate: "2026-08-01",
                  accountId: "acc-1",
                  categoryId: "cat-1",
                  note: "Giao dịch trang 2",
                },
              ],
              page: 1,
              size: 10,
              total: 20,
            }),
            { status: 200 },
          );
        }
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 10,
            total: 20,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");
    expect(screen.getByText("1 / 2")).toBeInTheDocument();

    // Click Next button
    const nextBtn = screen.getByRole("button", { name: /next/i });
    fireEvent.click(nextBtn);

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(expect.stringContaining("page=1"), expect.anything());
      expect(screen.getByText("Giao dịch trang 2")).toBeInTheDocument();
      expect(screen.getByText("2 / 2")).toBeInTheDocument();
    });
  });

  it("renders empty state when no transactions exist", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts"))
          return new Response(JSON.stringify(mockAccounts), { status: 200 });
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        if (url.includes("/api/bff/transactions")) {
          return new Response(JSON.stringify({ items: [], page: 0, size: 10, total: 0 }), { status: 200 });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderTransactionsScreen();

    await screen.findByText(/No transactions yet/i);
  });

  it("renders error state when transactions query fails", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts"))
          return new Response(JSON.stringify(mockAccounts), { status: 200 });
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        if (url.includes("/api/bff/transactions")) {
          return new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), { status: 503 });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderTransactionsScreen();

    await waitFor(() => {
      expect(
        screen.getByText(/Unable to complete the request|Failed to load transactions/i),
      ).toBeInTheDocument();
    });
  });

  it("renders error state when accounts or categories reference query fails", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), { status: 503 });
        }
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        if (url.includes("/api/bff/transactions")) {
          return new Response(
            JSON.stringify({ items: mockTransactions, page: 0, size: 10, total: mockTransactions.length }),
            { status: 200 },
          );
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderTransactionsScreen();

    await waitFor(() => {
      expect(
        screen.getByText(/Unable to complete the request|Failed to load reference data/i),
      ).toBeInTheDocument();
    });
  });

  it("invalidates the cached transaction list after rapid-entry save", async () => {
    const queryClient = getQueryClient();
    const listQueryKey = transactionsKeys.list({ page: 0, size: 10 });
    queryClient.setQueryData(listQueryKey, {
      items: mockTransactions,
      page: 0,
      size: 10,
      total: mockTransactions.length,
    });

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions") && init?.method === "POST") {
        return new Response(
          JSON.stringify({
            transactionId: "txn-new",
            commandKey: "record-command",
            acceptedAt: "2026-08-20T00:00:00Z",
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderNewTransactionScreen();

    const amountInput = await screen.findByPlaceholderText("0");
    await user.type(amountInput, "50000");
    await user.click(screen.getByRole("button", { name: /save & next/i }));

    await waitFor(() => {
      expect(queryClient.getQueryState(listQueryKey)?.isInvalidated).toBe(true);
    });
    expect(fetchMock).toHaveBeenCalledWith(
      "/api/bff/transactions",
      expect.objectContaining({ method: "POST" }),
    );
  });

  it("renders reference-data errors on the rapid-entry screen", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), { status: 503 });
        }
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderNewTransactionScreen();

    await waitFor(() => {
      expect(
        screen.getByText(/Unable to complete the request|Failed to load reference data/i),
      ).toBeInTheDocument();
    });
  });

  it("renders transaction row with category, account, posting status, currency formatting and accessible label", async () => {
    const customAccounts = [{ id: "acc-jpy", name: "SMBC Account", type: "bank", currency: "JPY" }];
    const customCategories = [{ id: "cat-dining", name: "Dining Out", type: "expense" }];
    const customTransactions = [
      {
        transactionId: "txn-pending-jpy",
        type: "expense" as const,
        amount: 2400,
        currency: "JPY",
        txnDate: "2026-08-25",
        accountId: "acc-jpy",
        categoryId: "cat-dining",
        note: "Sushi Bar",
        postingStatus: "PENDING",
      },
    ];

    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify(customAccounts), { status: 200 });
        }
        if (url.includes("/api/bff/categories")) {
          return new Response(JSON.stringify(customCategories), { status: 200 });
        }
        if (url.includes("/api/bff/transactions")) {
          return new Response(
            JSON.stringify({
              items: customTransactions,
              page: 0,
              size: 10,
              total: 1,
            }),
            { status: 200 },
          );
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderTransactionsScreen();

    await screen.findByText("Sushi Bar");

    // Subtitle contains category, account, and pending status
    expect(screen.getByText(/Dining Out · SMBC Account · Pending/i)).toBeInTheDocument();

    // Row accessible name uses translation
    const rowButton = screen.getByRole("button", { name: /open transaction.*sushi bar/i });
    expect(rowButton).toBeInTheDocument();

    // JPY amount has -¥2,400 or -¥ 2,400 and NO .00
    expect(within(rowButton).getByText(/-¥\s*2,400$/)).toBeInTheDocument();
    expect(within(rowButton).queryByText(/\.00/)).not.toBeInTheDocument();
  });

  it("renders applied filter chips with query included in active count, supports single-chip removal and clear all", async () => {
    window.history.replaceState(
      {},
      "",
      "/transactions?query=coffee&type=expense&accountId=acc-1&categoryId=cat-1",
    );

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: [mockTransactions[0]],
            page: 0,
            size: 10,
            total: 1,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");

    // Active filter badge count is 4 (query, type, account, category)
    const filterBtn = screen.getByRole("button", { name: /^filter\b|bộ lọc/i });
    expect(within(filterBtn).getByText("4")).toBeInTheDocument();

    // Applied filter chips are visible
    expect(screen.getByTestId("active-filter-chips")).toBeInTheDocument();
    const chipsContainer = screen.getByTestId("active-filter-chips");
    expect(within(chipsContainer).getByText(/coffee/i)).toBeInTheDocument();
    expect(within(chipsContainer).getByText(/expense/i)).toBeInTheDocument();
    expect(within(chipsContainer).getByText("Ví tiền mặt")).toBeInTheDocument();
    expect(within(chipsContainer).getByText("Ăn uống")).toBeInTheDocument();

    await user.click(within(chipsContainer).getByText(/coffee/i));
    expect(screen.getByDisplayValue("coffee")).toHaveFocus();

    // Remove category chip
    const removeCategoryBtn = within(chipsContainer).getByRole("button", {
      name: /remove.*ăn uống|xóa.*ăn uống/i,
    });
    await user.click(removeCategoryBtn);

    // Verify latest router.replace removed categoryId while preserving query, type, accountId
    const afterCategoryCall = mockRouterReplace.mock.calls.at(-1);
    expect(afterCategoryCall?.[0]).toContain("query=coffee");
    expect(afterCategoryCall?.[0]).toContain("type=expense");
    expect(afterCategoryCall?.[0]).toContain("accountId=acc-1");
    expect(afterCategoryCall?.[0]).not.toContain("categoryId=");
    expect(afterCategoryCall?.[1]).toEqual(expect.objectContaining({ scroll: false }));

    // Remove query chip
    const removeQueryBtn = within(chipsContainer).getByRole("button", {
      name: /remove.*coffee|xóa.*coffee/i,
    });
    await user.click(removeQueryBtn);

    const afterQueryCall = mockRouterReplace.mock.calls.at(-1);
    expect(afterQueryCall?.[0]).not.toContain("query=");
    expect(afterQueryCall?.[1]).toEqual(expect.objectContaining({ scroll: false }));

    // Clear all filters resets all parameters
    const clearAllBtn = within(chipsContainer).getByRole("button", { name: /clear all|xóa tất cả/i });
    await user.click(clearAllBtn);

    expect(mockRouterReplace).toHaveBeenLastCalledWith("/transactions", { scroll: false });
  });

  it("renders multi-currency visible summary with transparent scope notice and does not mix currencies", async () => {
    const multiCurrencyTxns = [
      {
        transactionId: "txn-vnd",
        type: "expense" as const,
        accountId: "acc-1",
        categoryId: "cat-1",
        amount: 50000,
        currency: "VND",
        txnDate: "2026-08-25",
        note: "Coffee VND",
      },
      {
        transactionId: "txn-jpy-inc",
        type: "income" as const,
        accountId: "acc-2",
        categoryId: "cat-2",
        amount: 200000,
        currency: "JPY",
        txnDate: "2026-08-25",
        note: "Salary JPY",
      },
      {
        transactionId: "txn-jpy-exp",
        type: "expense" as const,
        accountId: "acc-2",
        categoryId: "cat-1",
        amount: 1500,
        currency: "JPY",
        txnDate: "2026-08-25",
        note: "Lunch JPY",
      },
    ];

    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts"))
          return new Response(JSON.stringify(mockAccounts), { status: 200 });
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        if (url.includes("/api/bff/transactions")) {
          return new Response(
            JSON.stringify({
              items: multiCurrencyTxns,
              page: 0,
              size: 10,
              total: 3,
            }),
            { status: 200 },
          );
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderTransactionsScreen();

    await screen.findByText("Coffee VND");

    const resultSummary = screen.getByTestId("transaction-result-summary");
    expect(resultSummary.textContent).toContain("₫50,000");
    expect(resultSummary.textContent).toContain("¥200,000");
    expect(resultSummary.textContent).toContain("¥1,500");
    expect(resultSummary.textContent).toMatch(/totals on this page|tổng trên trang này/i);
  });

  it("renders no-match empty state when search or filters return empty results", async () => {
    window.history.replaceState({}, "", "/transactions?query=nonexistent");

    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts"))
          return new Response(JSON.stringify(mockAccounts), { status: 200 });
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        if (url.includes("/api/bff/transactions")) {
          return new Response(JSON.stringify({ items: [], page: 0, size: 10, total: 0 }), { status: 200 });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderTransactionsScreen();

    await screen.findByText(/no matching transactions|không có giao dịch phù hợp/i);
    expect(screen.getByText(/try a different keyword|thử tìm bằng từ khóa khác/i)).toBeInTheDocument();
  });

  it("clears a query-only filter from the result summary reset action", async () => {
    window.history.replaceState({}, "", "/transactions?query=coffee");

    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify(mockAccounts), { status: 200 });
        }
        if (url.includes("/api/bff/categories")) {
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        }
        if (url.includes("/api/bff/transactions")) {
          return new Response(JSON.stringify({ items: [mockTransactions[0]], page: 0, size: 10, total: 1 }), {
            status: 200,
          });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    const user = userEvent.setup();
    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");

    const resultSummary = screen.getByTestId("transaction-result-summary");
    await user.click(within(resultSummary).getByRole("button", { name: /clear filters|xóa bộ lọc/i }));

    expect(mockRouterReplace).toHaveBeenLastCalledWith("/transactions", { scroll: false });
    expect(screen.queryByTestId("active-filter-chips")).not.toBeInTheDocument();
  });

  it("prioritizes URL search parameters over stale navigationState filters on initial mount", async () => {
    navigationState.setFilters("/transactions", {
      activeFilterChoice: "all",
      historyQuery: "stale-saved-query",
      activeType: "income",
      page: 2,
      pageSize: 10,
    });

    window.history.replaceState({}, "", "/transactions?query=fresh-query&type=expense");

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        return new Response(JSON.stringify({ items: [], page: 0, size: 10, total: 0 }), { status: 200 });
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();

    await screen.findByText(/no matching transactions|không có giao dịch phù hợp/i);

    const transactionCall = fetchMock.mock.calls.find(([url]) =>
      String(url).includes("/api/bff/transactions"),
    );
    expect(transactionCall?.[0]).toContain("query=fresh-query");
    expect(transactionCall?.[0]).toContain("type=expense");
    expect(transactionCall?.[0]).not.toContain("query=stale-saved-query");
  });

  it("canonicalizes transfer URL by stripping categoryId from initial request and chips", async () => {
    window.history.replaceState({}, "", "/transactions?type=transfer&categoryId=cat-1");

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        return new Response(JSON.stringify({ items: [], page: 0, size: 10, total: 0 }), { status: 200 });
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();

    await screen.findByText(/no matching transactions|không có giao dịch phù hợp/i);

    const transactionCall = fetchMock.mock.calls.find(([url]) =>
      String(url).includes("/api/bff/transactions"),
    );
    expect(transactionCall?.[0]).toContain("type=transfer");
    expect(transactionCall?.[0]).not.toContain("categoryId=");

    expect(mockRouterReplace).toHaveBeenCalledWith("/transactions?type=transfer", { scroll: false });

    // Category chip should not be rendered for transfer
    expect(screen.queryByText("Ăn uống")).not.toBeInTheDocument();
  });

  it("clears search input when clear X button is clicked and resets URL", async () => {
    window.history.replaceState({}, "", "/transactions?query=coffee");

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        return new Response(JSON.stringify({ items: [mockTransactions[0]], page: 0, size: 10, total: 1 }), {
          status: 200,
        });
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");

    // Search input should have initial value "coffee"
    const searchInput = screen.getByPlaceholderText(/search transactions|tìm kiếm giao dịch/i);
    expect(searchInput).toHaveValue("coffee");

    // Clear X button should be visible
    const clearBtn = screen.getByRole("button", { name: /^clear$|^xóa$/i });
    expect(clearBtn).toBeInTheDocument();

    // Click clear button
    await user.click(clearBtn);

    // Input should be empty and router updated without query
    expect(searchInput).toHaveValue("");
    const lastReplace = mockRouterReplace.mock.calls.at(-1);
    expect(lastReplace?.[0]).not.toContain("query=");
  });

  it("renders delete confirmation modal with close button, transaction preview card, and closes upon clicking X", async () => {
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        return new Response(JSON.stringify({ items: [mockTransactions[0]], page: 0, size: 10, total: 1 }), {
          status: 200,
        });
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");

    // Click row delete action button to open delete modal
    const deleteBtn = screen.getAllByRole("button", { name: /delete/i })[0];
    await user.click(deleteBtn);

    // Modal appears
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByRole("heading", { name: /delete transaction/i })).toBeInTheDocument();

    // Transaction preview card shows note, amount, and account
    expect(within(dialog).getByText("Cà phê sáng")).toBeInTheDocument();
    expect(within(dialog).getByText("Ví tiền mặt")).toBeInTheDocument();
    expect(within(dialog).getByText("Ăn uống")).toBeInTheDocument();

    // Close button (X) is present and closes the dialog
    const closeBtn = within(dialog).getByRole("button", { name: /close/i });
    await user.click(closeBtn);

    await waitFor(() => {
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });
  });

  it("opens filter modal from account chip, provides close button, and preserves applied filters when closed via X", async () => {
    window.history.replaceState({}, "", "/transactions?accountId=acc-1");

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts"))
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      if (url.includes("/api/bff/transactions")) {
        return new Response(JSON.stringify({ items: [mockTransactions[0]], page: 0, size: 10, total: 1 }), {
          status: 200,
        });
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    const user = userEvent.setup();
    renderTransactionsScreen();

    await screen.findByText("Cà phê sáng");

    // Account chip label is present and can be clicked to open the filter modal
    const accountChipBtn = screen.getByRole("button", { name: "Ví tiền mặt" });
    expect(accountChipBtn).toBeInTheDocument();

    await user.click(accountChipBtn);

    // Filter modal dialog opens
    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByRole("heading", { name: /filter|lọc|絞り込む/i })).toBeInTheDocument();

    // Close button (X) is present and has accessible name Close / Đóng / 閉じる
    const closeBtn = within(dialog).getByRole("button", { name: /^close$|^đóng$|^閉じる$/i });
    expect(closeBtn).toBeInTheDocument();

    // Clicking close button dismisses dialog without mutating applied filters
    await user.click(closeBtn);

    await waitFor(() => {
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });

    // Verify account filter chip is still present
    expect(screen.getByRole("button", { name: "Ví tiền mặt" })).toBeInTheDocument();
  });

  it("opens review drawer when highlight param is present in URL", async () => {
    window.history.pushState({}, "", "/transactions?highlight=txn-1");

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify(mockAccounts), { status: 200 });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/transactions")) {
        return new Response(
          JSON.stringify({
            items: mockTransactions,
            page: 0,
            size: 20,
            total: mockTransactions.length,
          }),
          { status: 200 },
        );
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderTransactionsScreen();

    // The review drawer opens automatically for txn-1, showing transaction details
    await waitFor(() => {
      expect(screen.getByRole("dialog")).toBeInTheDocument();
    });

    window.history.pushState({}, "", "/transactions");
  });

  it("links the Add transaction button to /transactions/new", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) return new Response(JSON.stringify([]), { status: 200 });
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        if (url.includes("/api/bff/transactions")) {
          return new Response(JSON.stringify({ items: [], page: 0, size: 10, total: 0 }), { status: 200 });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderTransactionsScreen();

    const addLink = await screen.findByRole("link", { name: /add transaction|thêm giao dịch/i });
    expect(addLink).toHaveAttribute("href", "/transactions/new");
  });

  it("keeps no-accounts guidance hidden and Save disabled while accounts are loading on rapid-entry", async () => {
    let resolveAccounts: (res: Response) => void = () => {};
    const pendingAccounts = new Promise<Response>((resolve) => {
      resolveAccounts = resolve;
    });

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) return pendingAccounts;
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderNewTransactionScreen();

    const saveBtn = screen.getByRole("button", { name: /save & next/i });
    expect(saveBtn).toBeDisabled();
    expect(screen.queryByRole("link", { name: /create account/i })).not.toBeInTheDocument();
    expect(screen.queryByText(/no active accounts|don't have any active accounts/i)).not.toBeInTheDocument();

    const amountInput = screen.getByPlaceholderText("0");
    fireEvent.keyDown(amountInput, { key: "Enter" });
    expect(fetchMock).not.toHaveBeenCalledWith("/api/bff/transactions", expect.anything());
    expect(screen.queryByText(/account is required/i)).not.toBeInTheDocument();

    resolveAccounts(new Response(JSON.stringify(mockAccounts), { status: 200 }));
    await waitFor(() => {
      expect(saveBtn).toBeEnabled();
    });
  });

  it("shows load error inside the form and disables Save when accounts fail to load on rapid-entry", async () => {
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/accounts")) {
        return new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), { status: 503 });
      }
      if (url.includes("/api/bff/categories"))
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderNewTransactionScreen();

    await waitFor(() => {
      expect(screen.getAllByText(/Unable to complete the request|Failed to load/i).length).toBeGreaterThan(0);
    });
    expect(screen.getByRole("button", { name: /save & next/i })).toBeDisabled();
    expect(screen.queryByRole("link", { name: /create account/i })).not.toBeInTheDocument();
  });

  it.each([
    { label: "empty account list", payload: [] },
    {
      label: "only archived accounts",
      payload: [
        {
          id: "acc-arch",
          name: "Archived Wallet",
          type: "cash",
          currency: "VND",
          archivedAt: "2026-01-01T00:00:00Z",
        },
      ],
    },
  ])(
    "shows inline create-account guidance and disables Save on rapid-entry when $label",
    async ({ payload }) => {
      const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) return new Response(JSON.stringify(payload), { status: 200 });
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        return new Response(JSON.stringify({}), { status: 200 });
      });
      vi.stubGlobal("fetch", fetchMock);

      renderNewTransactionScreen();

      const createAccountLink = await screen.findByRole("link", { name: /create account|tạo tài khoản/i });
      expect(screen.getByRole("combobox", { name: /^account$/i })).toHaveAccessibleDescription(
        /create account/i,
      );
      expect(createAccountLink).toHaveAttribute("href", "/accounts?create=1");
      expect(screen.getByRole("button", { name: /save & next/i })).toBeDisabled();
      expect(screen.queryByText(/account is required/i)).not.toBeInTheDocument();

      const amountInput = screen.getByPlaceholderText("0");
      fireEvent.change(amountInput, { target: { value: "50000" } });
      fireEvent.keyDown(amountInput, { key: "Enter" });

      expect(fetchMock).not.toHaveBeenCalledWith("/api/bff/transactions", expect.anything());
      expect(screen.queryByText(/account is required/i)).not.toBeInTheDocument();
      expect(screen.queryByText(/please fix the highlighted fields/i)).not.toBeInTheDocument();
    },
  );
});
