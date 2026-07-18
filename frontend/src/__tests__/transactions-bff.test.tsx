import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";

const { navigateToSessionExpired, translate, notification } = vi.hoisted(() => ({
  navigateToSessionExpired: vi.fn(),
  translate: (key: string) => key,
  notification: { success: vi.fn(), info: vi.fn(), error: vi.fn() },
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

import TransactionsPage from "../app/(protected)/transactions/page";
import NewTransactionPage from "../app/(protected)/transactions/new/page";

const accounts = [{ id: "acct-1", name: "Cash", currency: "jpy" }];
const categories = [{ id: "cat-1", name: "Food", type: "expense" }];
const transaction = {
  transactionId: "txn-1", type: "expense", accountId: "acct-1", categoryId: "cat-1",
  amount: 1200, currency: "JPY", txnDate: "2026-07-12", note: "Lunch",
};

function json(value: unknown, status = 200) {
  return new Response(JSON.stringify(value), { status, headers: { "Content-Type": "application/json" } });
}

function requestHeaders(call: unknown[]) {
  return new Headers((call[1] as RequestInit | undefined)?.headers);
}

describe("transaction BFF request contracts", () => {
  beforeEach(() => {
    vi.clearAllMocks();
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
      if (url === "/api/bff/transactions?page=0&size=10") return json({ items: [transaction], page: 0, size: 10, total: 1 });
      return json({}, 404);
    });
    vi.stubGlobal("fetch", fetchMock);

    const { container } = render(<TransactionsPage />);

    await screen.findByText("Lunch");
    expect(container.querySelector('[data-ui="page-header"]')).toBeInTheDocument();
    expect(container.querySelector('[data-ui="transaction-row"]')).toBeInTheDocument();
    expect(fetchMock.mock.calls.map(([url]) => String(url))).toEqual([
      "/api/bff/accounts", "/api/bff/categories", "/api/bff/transactions?page=0&size=10",
    ]);
    for (const call of fetchMock.mock.calls) expect(requestHeaders(call).has("Authorization")).toBe(false);
  });

  it("preserves non-default filter and pagination query contracts", async () => {
    localStorage.setItem("nav:filters:/transactions", JSON.stringify({
      activeFilterChoice: "custom", activeFrom: "2026-06-01", activeTo: "2026-06-30", activeType: "income", page: 2, pageSize: 25,
    }));
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      return json({ items: [transaction], page: 2, size: 25, total: 75 });
    });
    vi.stubGlobal("fetch", fetchMock);

    render(<TransactionsPage />);

    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith(
      "/api/bff/transactions?page=2&size=25&from=2026-06-01&to=2026-06-30&type=income",
      expect.anything(),
    ));
    expect(await screen.findByText("Lunch")).toBeInTheDocument();
  });

  it("preserves PATCH and delete request methods and JSON bodies without bearer headers", async () => {
    const user = userEvent.setup();
    const fetchMock = vi.fn(async (input: RequestInfo | URL, _init?: RequestInit) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      if (url.startsWith("/api/bff/transactions?")) return json({ items: [transaction], page: 0, size: 10, total: 1 });
      return json({});
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<TransactionsPage />);
    await user.click(await screen.findByRole("button", { name: "Mở giao dịch Lunch" }));
    await user.click(screen.getByRole("button", { name: "transactions.buttons.save" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith("/api/bff/transactions/txn-1", expect.objectContaining({ method: "PATCH" })));
    const patchCall = fetchMock.mock.calls.find(([url]) => String(url) === "/api/bff/transactions/txn-1")!;
    expect(JSON.parse(String((patchCall[1] as RequestInit).body))).toMatchObject({ type: "expense", accountId: "acct-1", categoryId: "cat-1", amount: 1200, currency: "JPY" });
    expect(requestHeaders(patchCall).has("Authorization")).toBe(false);

    await user.click(screen.getByRole("button", { name: "transactions.buttons.delete" }));
    await user.click(screen.getByRole("button", { name: "transactions.confirm.deleteAction" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith("/api/bff/transactions/txn-1/delete", expect.objectContaining({ method: "POST" })));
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
    render(<NewTransactionPage />);
    await screen.findByRole("option", { name: "Cash (JPY)" });
    fireEvent.change(screen.getByRole("spinbutton"), { target: { value: "500" } });
    await user.click(screen.getByRole("button", { name: "transactions.rapid.saveNext" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith("/api/bff/transactions", expect.objectContaining({ method: "POST" })));
    const createCall = fetchMock.mock.calls.find(([url]) => String(url) === "/api/bff/transactions")!;
    expect(JSON.parse(String((createCall[1] as RequestInit).body))).toMatchObject({ type: "expense", accountId: "acct-1", categoryId: "cat-1", amount: 500, currency: "JPY" });
    expect(requestHeaders(createCall).has("Authorization")).toBe(false);
  });

  it("preserves PDF preview upload and selected-row commit contracts", async () => {
    const user = userEvent.setup();
    window.history.replaceState({}, "", "/transactions?import=1");
    const fetchMock = vi.fn(async (input: RequestInfo | URL, _init?: RequestInit) => {
      const url = String(input);
      if (url === "/api/bff/accounts") return json(accounts);
      if (url === "/api/bff/categories") return json(categories);
      if (url.startsWith("/api/bff/transactions?")) return json({ items: [], page: 0, size: 10, total: 0 });
      if (url.endsWith("/preview")) return json({ previewId: "preview-1", parserVersion: "1", items: [{ id: "row-0", description: "Train", amountSigned: -180, currency: "JPY", type: "EXPENSE" }], warnings: [] });
      if (url.endsWith("/commit")) return json({ created: 1, skipped: 0, warnings: 0, skippedReasons: [] });
      return json({}, 404);
    });
    vi.stubGlobal("fetch", fetchMock);
    render(<TransactionsPage />);
    const file = new File(["pdf"], "history.pdf", { type: "application/pdf" });
    await user.upload(await screen.findByLabelText(/Chọn file/), file);
    await user.click(screen.getByRole("button", { name: "Tạo preview" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith("/api/bff/transactions/import/pdf/preview", expect.objectContaining({ method: "POST" })));
    const uploadCall = fetchMock.mock.calls.find(([url]) => String(url).includes("/import/pdf/preview"))!;
    const init = uploadCall[1] as RequestInit;
    expect(init.body).toBeInstanceOf(FormData);
    expect((init.body as FormData).get("file")).toBe(file);
    expect(requestHeaders(uploadCall).has("Content-Type")).toBe(false);
    expect(requestHeaders(uploadCall).has("Authorization")).toBe(false);

    await user.click(screen.getByRole("button", { name: "Nhập các dòng chọn" }));
    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith("/api/bff/transactions/import/pdf/commit", expect.objectContaining({ method: "POST" })));
    const commitCall = fetchMock.mock.calls.find(([url]) => String(url).endsWith("/import/pdf/commit"))!;
    expect(JSON.parse(String((commitCall[1] as RequestInit).body))).toEqual({
      previewId: "preview-1", accountId: "acct-1", categoryId: null, noteTemplate: "{description}", dedupeStrategy: "SKIP", selectedRowIds: ["row-0"],
    });
    expect(requestHeaders(commitCall).has("Authorization")).toBe(false);
  });

  it("shares one login redirect across concurrent transaction 401s while 503 remains in-page", async () => {
    vi.stubGlobal("fetch", vi.fn().mockImplementation(() => Promise.resolve(json({ error: { code: "SERVICE_UNAVAILABLE" } }, 401))));
    const first = render(<TransactionsPage />);
    await waitFor(() => expect(navigateToSessionExpired).toHaveBeenCalledTimes(1));
    first.unmount();

    vi.stubGlobal("fetch", vi.fn().mockImplementation(() => Promise.resolve(json({ error: { code: "SERVICE_UNAVAILABLE" } }, 503))));
    const { container } = render(<TransactionsPage />);
    await screen.findByText(/apiErrors\.fallback\.title/);
    expect(container.querySelector('[data-ui="error-state"]')).toBeInTheDocument();
    expect(navigateToSessionExpired).toHaveBeenCalledTimes(1);
  });
});

describe("transaction source transport audit", () => {
  it.each(["transactions/page.tsx", "transactions/new/page.tsx"])("keeps %s exclusively on localized BFF transport", (relative) => {
    const source = readFileSync(resolve(process.cwd(), `src/app/(protected)/${relative}`), "utf8");
    expect(source).toMatch(/localizedBffFetch/);
    expect(source).toContain("/api/bff");
    expect(source).not.toMatch(/getAccessToken|Authorization|API_BASE_URL|NEXT_PUBLIC_API_BASE_URL/);
    expect(source).not.toMatch(/\bfetch\s*\(|\bbffFetch\s*\(|\blocalizedFetch\s*\(|\bauthFetch\s*\(/);
    expect(source).not.toMatch(/https?:\/\/|localhost:\d+|127\.0\.0\.1/);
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
