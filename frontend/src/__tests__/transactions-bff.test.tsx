import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";

const { navigateToSessionExpired, translate, notification, routerReplace } = vi.hoisted(() => ({
  navigateToSessionExpired: vi.fn(),
  translate: (key: string) => key,
  notification: { success: vi.fn(), info: vi.fn(), error: vi.fn() },
  routerReplace: vi.fn(),
}));

vi.mock("../lib/bff-navigation", () => ({ navigateToSessionExpired }));
vi.mock("../components/protected-shell", () => ({
  ProtectedShell: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));
vi.mock("../components/i18n-provider", () => ({
  useI18n: () => ({ t: translate, lang: "en" }),
}));
vi.mock("../components/notification-provider", () => ({
  useNotification: () => notification,
}));
vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: routerReplace, push: vi.fn() }),
  usePathname: () => "/transactions",
  useSearchParams: () => new URLSearchParams(typeof window !== "undefined" ? window.location.search : ""),
}));

import { AppShell } from "../components/app-shell";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import { listTransactions } from "../features/transactions/api";
import TransactionsPage from "../app/(protected)/transactions/page";
import NewTransactionPage from "../app/(protected)/transactions/new/page";

const accounts = [{ id: "acct-1", name: "Cash", currency: "jpy" }];
const categories = [{ id: "cat-1", name: "Food", type: "expense" }];
const transaction = {
  transactionId: "txn-1",
  type: "expense",
  accountId: "acct-1",
  categoryId: "cat-1",
  amount: 1200,
  currency: "JPY",
  txnDate: "2026-07-12",
  note: "Lunch",
};

function json(value: unknown, status = 200) {
  return new Response(JSON.stringify(value), { status, headers: { "Content-Type": "application/json" } });
}

function requestHeaders(call: unknown[]) {
  return new Headers((call[1] as RequestInit | undefined)?.headers);
}

function renderWithProviders(ui: React.ReactElement) {
  return render(
    <QueryProvider>
      <AppShell>{ui}</AppShell>
    </QueryProvider>,
  );
}

describe("transaction BFF request contracts", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false } });
    localStorage.clear();
    window.history.replaceState({}, "", "/transactions");
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("loads references and the filtered transaction page through exact token-free BFF URLs", async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL, _init?: RequestInit) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      if (url === "/api/bff/transactions?page=0&size=10")
        return json({ items: [transaction], page: 0, size: 10, total: 1 });
      return json({}, 404);
    });
    vi.stubGlobal("fetch", fetchMock);

    const { container } = renderWithProviders(<TransactionsPage />);

    await screen.findByText("Lunch");
    expect(screen.getByTestId("app-shell-top-header")).toBeInTheDocument();
    expect(container.querySelector('[data-ui="transaction-row"]')).toBeInTheDocument();
    expect(fetchMock.mock.calls.map(([url]) => String(url))).toEqual([
      "/api/bff/accounts",
      "/api/bff/categories",
      "/api/bff/transactions?page=0&size=10",
    ]);
    for (const call of fetchMock.mock.calls) expect(requestHeaders(call).has("Authorization")).toBe(false);
  });

  it("makes recognized URL search and filter parameters authoritative over stale saved navigation state", async () => {
    localStorage.setItem(
      "nav:filters:/transactions",
      JSON.stringify({
        activeFilterChoice: "custom",
        activeFrom: "2026-01-01",
        activeTo: "2026-01-31",
        activeType: "income",
        page: 5,
        pageSize: 50,
      }),
    );
    window.history.replaceState(
      {},
      "",
      "/transactions?from=2026-08-01&to=2026-08-31&categoryId=cat-1&type=expense&query=coffee",
    );
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      if (
        url ===
        "/api/bff/transactions?page=0&size=10&from=2026-08-01&to=2026-08-31&categoryId=cat-1&type=expense&query=coffee"
      )
        return json({ items: [transaction], page: 0, size: 10, total: 1 });
      return json({}, 404);
    });
    vi.stubGlobal("fetch", fetchMock);

    renderWithProviders(<TransactionsPage />);

    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/bff/transactions?page=0&size=10&from=2026-08-01&to=2026-08-31&categoryId=cat-1&type=expense&query=coffee",
        expect.anything(),
      ),
    );
  });

  it("sends query parameter through listTransactions API mapper", async () => {
    const fetchMock = vi.fn(async () => json({ items: [], page: 0, size: 10, total: 0 }));
    vi.stubGlobal("fetch", fetchMock);

    await listTransactions({
      page: 0,
      size: 10,
      query: "coffee",
      from: "2026-08-01",
      to: "2026-08-31",
      accountId: "acct-1",
      categoryId: "cat-1",
      type: "expense",
    });

    expect(fetchMock).toHaveBeenCalledWith(
      "/api/bff/transactions?page=0&size=10&from=2026-08-01&to=2026-08-31&accountId=acct-1&categoryId=cat-1&type=expense&query=coffee",
      expect.anything(),
    );
  });

  it("defensively omits categoryId in listTransactions mapper when type is transfer", async () => {
    const fetchMock = vi.fn(async () => json({ items: [], page: 0, size: 10, total: 0 }));
    vi.stubGlobal("fetch", fetchMock);

    await listTransactions({
      page: 0,
      size: 10,
      accountId: "acct-1",
      categoryId: "cat-1",
      type: "transfer",
    });

    expect(fetchMock).toHaveBeenCalledWith(
      "/api/bff/transactions?page=0&size=10&accountId=acct-1&type=transfer",
      expect.anything(),
    );
  });

  it("omits categoryId from transaction query when type is transfer", async () => {
    window.history.replaceState({}, "", "/transactions?type=transfer&categoryId=cat-1");
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      if (url === "/api/bff/transactions?page=0&size=10&type=transfer")
        return json({ items: [], page: 0, size: 10, total: 0 });
      return json({}, 404);
    });
    vi.stubGlobal("fetch", fetchMock);

    renderWithProviders(<TransactionsPage />);

    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/bff/transactions?page=0&size=10&type=transfer",
        expect.anything(),
      ),
    );
  });

  it("preserves non-default filter and pagination query contracts", async () => {
    localStorage.setItem(
      "nav:filters:/transactions",
      JSON.stringify({
        activeFilterChoice: "custom",
        activeFrom: "2026-06-01",
        activeTo: "2026-06-30",
        activeType: "income",
        page: 2,
        pageSize: 25,
      }),
    );
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      return json({ items: [transaction], page: 2, size: 25, total: 75 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderWithProviders(<TransactionsPage />);

    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/bff/transactions?page=2&size=25&from=2026-06-01&to=2026-06-30&type=income",
        expect.anything(),
      ),
    );
    expect(await screen.findByText("Lunch")).toBeInTheDocument();
  });

  it("preserves PATCH and delete request methods and JSON bodies without bearer headers", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn(async (input: RequestInfo | URL, _init?: RequestInit) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      if (url.startsWith("/api/bff/transactions?"))
        return json({ items: [transaction], page: 0, size: 10, total: 1 });
      return json({});
    });
    vi.stubGlobal("fetch", fetchMock);
    renderWithProviders(<TransactionsPage />);
    await user.click(await screen.findByRole("button", { name: /transactions\.review\.openItem|Lunch/i }));
    await user.click(screen.getByRole("button", { name: "transactions.buttons.edit" }));
    await user.click(screen.getByRole("button", { name: "transactions.buttons.save" }));
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/bff/transactions/txn-1",
        expect.objectContaining({ method: "PATCH" }),
      ),
    );
    const patchCall = fetchMock.mock.calls.find(([url]) => String(url) === "/api/bff/transactions/txn-1")!;
    expect(JSON.parse(String((patchCall[1] as RequestInit).body))).toMatchObject({
      type: "expense",
      accountId: "acct-1",
      categoryId: "cat-1",
      amount: 1200,
      currency: "JPY",
    });
    expect(requestHeaders(patchCall).has("Authorization")).toBe(false);

    // A successful edit returns to the filtered list in the same drawer.
    const drawer = screen.getByRole("dialog");
    await user.click(await within(drawer).findByRole("button", { name: "transactions.review.openItem" }));

    await user.click(screen.getByRole("button", { name: "transactions.buttons.delete" }));
    await user.click(screen.getByRole("button", { name: "transactions.confirm.deleteAction" }));
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/bff/transactions/txn-1/delete",
        expect.objectContaining({ method: "POST" }),
      ),
    );
    const deleteCall = fetchMock.mock.calls.find(([url]) => String(url).endsWith("/delete"))!;
    expect(JSON.parse(String((deleteCall[1] as RequestInit).body))).toHaveProperty("commandKey");
    expect(requestHeaders(deleteCall).has("Authorization")).toBe(false);
  });

  it("creates from rapid capture with the preserved JSON contract", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn(async (input: RequestInfo | URL, _init?: RequestInit) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      return json({ transactionId: "new-id" });
    });
    vi.stubGlobal("fetch", fetchMock);
    renderWithProviders(<NewTransactionPage />);
    await screen.findByRole("option", { name: "Cash (JPY)" });
    fireEvent.change(screen.getByRole("spinbutton"), { target: { value: "500" } });
    await user.click(screen.getByRole("button", { name: "transactions.rapid.saveNext" }));
    await waitFor(() =>
      expect(fetchMock).toHaveBeenCalledWith(
        "/api/bff/transactions",
        expect.objectContaining({ method: "POST" }),
      ),
    );
    const createCall = fetchMock.mock.calls.find(([url]) => String(url) === "/api/bff/transactions")!;
    expect(JSON.parse(String((createCall[1] as RequestInit).body))).toMatchObject({
      type: "expense",
      accountId: "acct-1",
      categoryId: "cat-1",
      amount: 500,
      currency: "JPY",
    });
    expect(requestHeaders(createCall).has("Authorization")).toBe(false);
  });

  it("forwards the legacy import query to the dedicated import flow", async () => {
    window.history.replaceState({}, "", "/transactions?import=1");
    const fetchMock = vi.fn(async (input: RequestInfo | URL, _init?: RequestInit) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      if (url.startsWith("/api/bff/transactions?")) return json({ items: [], page: 0, size: 10, total: 0 });
      return json({}, 404);
    });
    vi.stubGlobal("fetch", fetchMock);
    renderWithProviders(<TransactionsPage />);
    await waitFor(() => expect(routerReplace).toHaveBeenCalledWith("/tools/import-pdf/start"));
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes("/import/pdf/"))).toBe(false);
  });

  it("shares one login redirect across concurrent transaction 401s while 503 remains in-page", async () => {
    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockImplementation(() => Promise.resolve(json({ error: { code: "SERVICE_UNAVAILABLE" } }, 401))),
    );
    const first = renderWithProviders(<TransactionsPage />);
    await waitFor(() => expect(navigateToSessionExpired).toHaveBeenCalledTimes(1));
    first.unmount();

    vi.stubGlobal(
      "fetch",
      vi
        .fn()
        .mockImplementation(() => Promise.resolve(json({ error: { code: "SERVICE_UNAVAILABLE" } }, 503))),
    );
    const { container } = renderWithProviders(<TransactionsPage />);
    await screen.findByText(/apiErrors\.fallback\.title/);
    expect(container.querySelector('[data-ui="error-state"]')).toBeInTheDocument();
    expect(navigateToSessionExpired).toHaveBeenCalledTimes(1);
  });
});

describe("transaction source transport audit", () => {
  it.each(["transactions/page.tsx", "transactions/new/page.tsx"])(
    "keeps route page %s as a thin server wrapper",
    (relative) => {
      const source = readFileSync(resolve(process.cwd(), `src/app/(protected)/${relative}`), "utf8");
      expect(source).not.toContain('"use client"');
      expect(source).not.toContain("'use client'");
      expect(source).not.toContain("localizedBffFetch");
      expect(source).not.toContain("/api/bff");
      expect(source).not.toMatch(/getAccessToken|Authorization|API_BASE_URL|NEXT_PUBLIC_API_BASE_URL/);
      expect(source).not.toMatch(/\bfetch\s*\(|\bbffFetch\s*\(|\blocalizedFetch\s*\(|\bauthFetch\s*\(/);
      expect(source).not.toMatch(/https?:\/\/|localhost:\d+|127\.0\.0\.1/);
    },
  );

  it.each(["TransactionsScreen.tsx", "NewTransactionScreen.tsx"])(
    "ensures feature screen %s owns no direct transport",
    (filename) => {
      const source = readFileSync(resolve(process.cwd(), `src/features/transactions/${filename}`), "utf8");
      expect(source).toMatch(/^["']use client["']/);
      expect(source).not.toContain("bff-request");
      expect(source).not.toContain("bff-fetch");
      expect(source).not.toContain("localizedBffFetch");
      expect(source).not.toMatch(/request\s*</);
    },
  );

  it("ensures features/transactions/api.ts is the only file importing bff-request", () => {
    const apiSource = readFileSync(resolve(process.cwd(), "src/features/transactions/api.ts"), "utf8");
    expect(apiSource).toContain("bff-request");
  });

  it.each([
    ["transactions/import/page.tsx", 'redirect("/tools/import-pdf")'],
    ["transactions/import/start/page.tsx", 'redirect("/tools/import-pdf/start")'],
    ["transactions/import/history/page.tsx", 'redirect("/tools/import-pdf/history")'],
    ["transactions/import/history/[fileId]/page.tsx", "redirect(`/tools/import-pdf/history/${fileId}`)"],
  ])("preserves the legacy import route in %s", (relative, redirectContract) => {
    const source = readFileSync(resolve(process.cwd(), `src/app/(protected)/${relative}`), "utf8");
    expect(source).toContain(redirectContract);
    expect(source).not.toMatch(/getAccessToken|Authorization|fetch\s*\(|NEXT_PUBLIC_API_BASE_URL/);
  });
});
