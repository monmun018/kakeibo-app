import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";
import { AppShell } from "../components/app-shell";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import { AccountsScreen } from "../features/accounts/AccountsScreen";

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

let mockSearchParams = new URLSearchParams();

vi.mock("next/navigation", () => ({
  usePathname: () => "/accounts",
  useSearchParams: () => mockSearchParams,
  useRouter: () => ({
    replace: vi.fn(),
    refresh: vi.fn(),
  }),
}));

const mockAccounts = [
  {
    id: "acc-1",
    name: "Ví tiền mặt",
    type: "cash",
    currency: "VND",
    startingBalance: 1000000,
    currentBalance: 1500000,
    icon: "wallet",
    color: "#10b981",
  },
  {
    id: "acc-2",
    name: "Tài khoản VCB",
    type: "bank",
    currency: "VND",
    startingBalance: 5000000,
    currentBalance: 8200000,
    icon: "landmark",
    color: "#3b82f6",
  },
  {
    id: "acc-3",
    name: "Thẻ Visa Techcombank",
    type: "card",
    currency: "VND",
    startingBalance: 0,
    currentBalance: -500000,
    icon: "credit-card",
    color: "#ef4444",
  },
];

function renderAccountsScreen() {
  return render(
    <QueryProvider>
      <I18nProvider>
        <NotificationProvider>
          <AppShell>
            <AccountsScreen />
          </AppShell>
        </NotificationProvider>
      </I18nProvider>
    </QueryProvider>,
  );
}

describe("AccountsScreen with React Query & Top Header Slot", () => {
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
  });

  it("renders the accounts list and populates the persistent top header slot", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify(mockAccounts), { status: 200 });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderAccountsScreen();

    // Top Header slot populated via usePageHeader in AppShell
    expect(screen.getByTestId("app-shell-top-header")).toBeInTheDocument();
    expect(within(screen.getByTestId("app-shell-top-header")).getByText(/accounts/i)).toBeInTheDocument();
    expect(
      within(screen.getByTestId("app-shell-top-header")).getByRole("button", { name: /new account/i }),
    ).toBeInTheDocument();

    // Account cards rendered
    await screen.findByText("Ví tiền mặt");
    expect(screen.getByText("Tài khoản VCB")).toBeInTheDocument();
    expect(screen.getByText("Thẻ Visa Techcombank")).toBeInTheDocument();
  });

  it("filters accounts by type using segmented tabs", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify(mockAccounts), { status: 200 });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderAccountsScreen();

    await screen.findByText("Ví tiền mặt");
    expect(screen.getByText("Tài khoản VCB")).toBeInTheDocument();
    expect(screen.getByText("Thẻ Visa Techcombank")).toBeInTheDocument();

    // Click bank filter tab
    const bankTab = screen.getByRole("tab", { name: /bank/i });
    fireEvent.click(bankTab);

    expect(screen.queryByText("Ví tiền mặt")).not.toBeInTheDocument();
    expect(screen.getByText("Tài khoản VCB")).toBeInTheDocument();
    expect(screen.queryByText("Thẻ Visa Techcombank")).not.toBeInTheDocument();

    // Click card filter tab
    const cardTab = screen.getByRole("tab", { name: /card/i });
    fireEvent.click(cardTab);

    expect(screen.queryByText("Ví tiền mặt")).not.toBeInTheDocument();
    expect(screen.queryByText("Tài khoản VCB")).not.toBeInTheDocument();
    expect(screen.getByText("Thẻ Visa Techcombank")).toBeInTheDocument();
  });

  it("opens modal and creates a new account via mutation", async () => {
    let accountsState = [...mockAccounts];
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/accounts") && method === "POST") {
        const parsed = JSON.parse(String(init?.body || "{}"));
        const created = {
          id: "acc-new-1",
          name: parsed.name,
          type: parsed.type,
          currency: parsed.currency,
          startingBalance: parsed.startingBalance,
          currentBalance: parsed.startingBalance,
          icon: parsed.icon,
          color: parsed.color,
        };
        accountsState = [...accountsState, created];
        return new Response(JSON.stringify(created), { status: 200 });
      }

      if (url.includes("/api/bff/accounts") && method === "GET") {
        return new Response(JSON.stringify(accountsState), { status: 200 });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderAccountsScreen();

    await screen.findByText("Ví tiền mặt");

    // Click "New account" in header
    const addBtn = within(screen.getByTestId("app-shell-top-header")).getByRole("button", {
      name: /new account/i,
    });
    fireEvent.click(addBtn);

    // Modal opens
    await screen.findByRole("heading", { name: /new account/i });

    // Fill form
    const nameInput = screen.getByLabelText(/^name$/i);
    fireEvent.change(nameInput, { target: { value: "Ví điện tử MoMo" } });

    const submitBtn = screen.getByRole("button", { name: /create account/i });
    fireEvent.click(submitBtn);

    // After mutation succeeds, new account appears in list
    await waitFor(() => {
      expect(screen.getByText("Ví điện tử MoMo")).toBeInTheDocument();
    });
  });

  it("opens edit modal and updates an account via mutation", async () => {
    let accountsState = [...mockAccounts];
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/accounts/acc-1") && method === "PATCH") {
        const parsed = JSON.parse(String(init?.body || "{}"));
        accountsState = accountsState.map((a) => (a.id === "acc-1" ? { ...a, ...parsed } : a));
        return new Response(JSON.stringify(accountsState[0]), { status: 200 });
      }

      if (url.includes("/api/bff/accounts") && method === "GET") {
        return new Response(JSON.stringify(accountsState), { status: 200 });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderAccountsScreen();

    await screen.findByText("Ví tiền mặt");

    // Open action menu on the first account card
    const actionButtons = screen.getAllByRole("button", { name: "Actions" });
    fireEvent.click(actionButtons[0]);

    // Click Edit button
    const editBtn = await screen.findByRole("menuitem", { name: /edit/i });
    fireEvent.click(editBtn);

    // Modal opens in edit mode
    await screen.findByRole("heading", { name: /edit account/i });

    const nameInput = screen.getByLabelText(/^name$/i);
    fireEvent.change(nameInput, { target: { value: "Ví tiền mặt cá nhân" } });

    const submitBtn = screen.getByRole("button", { name: /save changes/i });
    fireEvent.click(submitBtn);

    // After mutation, updated account name appears
    await waitFor(() => {
      expect(screen.getByText("Ví tiền mặt cá nhân")).toBeInTheDocument();
    });
  });

  it("deletes an account with safe deletion wizard and updates list", async () => {
    let accountsState = [...mockAccounts];

    const previewMock = {
      accountId: "acc-3",
      accountName: "Thẻ Visa Techcombank",
      currency: "VND",
      currentBalance: -500000,
      activeTransactionsCount: 0,
      softDeletedTransactionsCount: 0,
      directTransactionsCount: 0,
      transfersCount: 0,
      bankImportRulesCount: 0,
      csvImportSessionsCount: 0,
      affectedWallets: [],
      previewRevision: "rev-3",
      eligiblePolicies: ["NONE"],
      blockers: [],
    };

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/accounts/acc-3/deletion-preview")) {
        return new Response(JSON.stringify(previewMock), { status: 200 });
      }

      if (url.includes("/api/bff/accounts/acc-3/delete") && method === "POST") {
        accountsState = accountsState.filter((a) => a.id !== "acc-3");
        return new Response(null, { status: 204 });
      }

      if (url.includes("/api/bff/accounts") && method === "GET") {
        return new Response(JSON.stringify(accountsState), { status: 200 });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderAccountsScreen();

    await screen.findByText("Thẻ Visa Techcombank");

    // Open action menu on the third account card
    const actionButtons = screen.getAllByRole("button", { name: "Actions" });
    fireEvent.click(actionButtons[2]);

    // Click Safe delete button
    const deleteBtn = await screen.findByRole("menuitem", { name: /delete/i });
    fireEvent.click(deleteBtn);

    // Modal opens
    await screen.findByRole("heading", { name: /Delete Account/i });

    // Skip backup checkbox
    const skipCheckbox = await screen.findByLabelText(/Continue without backup/i);
    fireEvent.click(skipCheckbox);

    // Type account name
    fireEvent.change(screen.getByPlaceholderText(/Enter exact account name/i), {
      target: { value: "Thẻ Visa Techcombank" },
    });

    // Confirm deletion
    const confirmDeleteBtn = screen.getByRole("button", { name: /Permanently Delete Account/i });
    fireEvent.click(confirmDeleteBtn);

    // After mutation, third account is removed
    await waitFor(() => {
      expect(screen.queryByText("Thẻ Visa Techcombank")).not.toBeInTheDocument();
    });
  });

  it("renders empty state when no accounts exist", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify([]), { status: 200 });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderAccountsScreen();

    // Empty state rendered
    await screen.findByText(/no transactions yet/i);
    expect(screen.getByText(/Create, update, or remove accounts/i)).toBeInTheDocument();
  });

  it("renders error state when accounts query fails", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), {
          status: 503,
        }),
      ),
    );

    renderAccountsScreen();

    await waitFor(() => {
      expect(screen.getByText(/Unable to complete the request|Failed to load accounts/i)).toBeInTheDocument();
    });
  });

  it("supports prefilled account provisioning flow from query params and submits providerCode", async () => {
    mockSearchParams = new URLSearchParams(
      "create=1&providerCode=101&type=bank&currency=JPY&name=三菱UFJ銀行",
    );
    let createdPayload: any = null;

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/accounts") && method === "POST") {
        createdPayload = JSON.parse(String(init?.body || "{}"));
        const created = {
          id: "acc-mufg-1",
          ...createdPayload,
          startingBalance: createdPayload.startingBalance,
          currentBalance: createdPayload.startingBalance,
        };
        return new Response(JSON.stringify(created), { status: 200 });
      }

      if (url.includes("/api/bff/accounts") && method === "GET") {
        return new Response(JSON.stringify([]), { status: 200 });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderAccountsScreen();

    // Modal should automatically open with prefilled fields
    await screen.findByRole("heading", { name: /new account/i });

    const nameInput = screen.getByLabelText(/^name$/i) as HTMLInputElement;
    expect(nameInput.value).toBe("三菱UFJ銀行");

    const providerSelect = screen.getByLabelText(/linked provider/i) as HTMLSelectElement;
    expect(providerSelect.value).toBe("101");

    const submitBtn = screen.getByRole("button", { name: /create account/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(createdPayload).toEqual(
        expect.objectContaining({
          name: "三菱UFJ銀行",
          type: "bank",
          currency: "JPY",
          providerCode: 101,
        }),
      );
    });

    mockSearchParams = new URLSearchParams();
  });
});
