import React from "react";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { act, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { DeviceProvider } from "../components/device-provider";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";
import { ProtectedShell } from "../components/protected-shell";
import { AppShell } from "../components/app-shell";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import { DashboardClient } from "../features/analytics/components/DashboardClient";

let mockPathname = "/dashboard";
const replaceMock = vi.fn();
const { navigateToLoginMock } = vi.hoisted(() => ({ navigateToLoginMock: vi.fn() }));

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
  usePathname: () => mockPathname,
  useRouter: () => ({
    replace: replaceMock,
    refresh: vi.fn(),
  }),
}));

vi.mock("../lib/bff-navigation", () => ({ navigateToLogin: navigateToLoginMock }));

vi.mock("recharts", () => ({
  Area: () => null,
  AreaChart: ({ children }: { children?: React.ReactNode }) => <div>{children}</div>,
  CartesianGrid: () => null,
  Cell: () => null,
  Pie: () => null,
  PieChart: ({ children }: { children?: React.ReactNode }) => <div>{children}</div>,
  ResponsiveContainer: ({
    children,
    width,
    height,
    minWidth,
  }: {
    children?: React.ReactNode;
    width?: string | number;
    height?: string | number;
    minWidth?: string | number;
  }) => (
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
  YAxis: () => null,
}));

describe("ProtectedShell", () => {
  beforeEach(() => {
    vi.stubGlobal(
      "ResizeObserver",
      class {
        observe() {}
        unobserve() {}
        disconnect() {}
      },
    );
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false } });
    mockPathname = "/dashboard";
    replaceMock.mockReset();
    navigateToLoginMock.mockReset();
    localStorage.clear();
    document.cookie = "sidebar-collapsed=; Path=/; Max-Age=0";
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ name: "Test User", email: "test@example.com" }),
      }),
    );
  });

  it("renders task navigation without a redundant global route header", () => {
    render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="Dashboard" hideContentHeader>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    expect(screen.queryByText("Workspace")).not.toBeInTheDocument();
    expect(screen.queryByRole("heading", { level: 1, name: "Dashboard" })).not.toBeInTheDocument();
    expect(screen.getByRole("navigation", { name: /primary navigation/i })).toBeInTheDocument();
    expect(screen.getByRole("navigation", { name: /secondary navigation/i })).toBeInTheDocument();
    expect(screen.queryByRole("navigation", { name: /mobile navigation/i })).not.toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: /^transactions$/i }).length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: /^account$/i })).toBeInTheDocument();
  });

  it("keeps transactions active for nested transaction routes", async () => {
    mockPathname = "/transactions/new";

    render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="New Transaction" hideContentHeader>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    await waitFor(() => expect(screen.getByText("Body")).toBeInTheDocument());
    for (const link of screen.getAllByRole("link", { name: /^transactions$/i })) {
      expect(link).toHaveAttribute("aria-current", "page");
    }
    expect(screen.queryByText("Workspace")).not.toBeInTheDocument();
  });

  it("resolves import history under the intake section", async () => {
    mockPathname = "/tools/import-pdf/history";

    render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="Inbox" hideContentHeader>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    await waitFor(() => expect(screen.getByText("Body")).toBeInTheDocument());
    expect(screen.getByRole("link", { name: /inbox|nhập liệu/i })).toHaveAttribute("aria-current", "page");
  });

  it("marks transactions active for CSV import and export routes", async () => {
    mockPathname = "/tools/csv";
    const rendered = render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="CSV Import" hideContentHeader>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );
    await waitFor(() => expect(screen.getByText("Body")).toBeInTheDocument());
    expect(screen.getByRole("link", { name: /^transactions$/i })).toHaveAttribute("aria-current", "page");

    mockPathname = "/tools/export";
    rendered.rerender(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="Export data" hideContentHeader>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );
    expect(screen.getByRole("link", { name: /^transactions$/i })).toHaveAttribute("aria-current", "page");
  });

  it("moves through account actions with the keyboard and dismisses on Escape or Tab", async () => {
    const user = userEvent.setup();
    render(
      <I18nProvider>
        <AppShell>
          <input aria-label="Next control" />
        </AppShell>
      </I18nProvider>,
    );
    const trigger = screen.getByRole("button", { name: "Account" });
    act(() => trigger.focus());
    await user.keyboard("{ArrowDown}");
    const menu = await screen.findByRole("menu");
    const [profile, settings] = within(menu).getAllByRole("menuitem");
    expect(profile).toHaveAttribute("href", "/settings?section=account");
    await waitFor(() => expect(menu).toHaveAttribute("aria-activedescendant", profile.id));
    await user.keyboard("{ArrowDown}");
    expect(menu).toHaveAttribute("aria-activedescendant", settings.id);
    await user.keyboard("{Escape}");
    await waitFor(() => expect(trigger).toHaveFocus());
    expect(screen.queryByRole("menu")).not.toBeInTheDocument();
    await user.keyboard("{Enter}");
    await screen.findByRole("menu");
    await user.tab();
    await waitFor(() => expect(screen.queryByRole("menu")).not.toBeInTheDocument());
    expect(screen.getByRole("textbox")).toHaveFocus();
  });

  it("omits the redundant desktop Settings link and marks Account active on settings routes", async () => {
    const user = userEvent.setup();
    mockPathname = "/settings";

    render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="Settings" hideContentHeader>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    const sidebar = screen.getByTestId("app-shell-sidebar");
    expect(within(sidebar).queryByRole("link", { name: /^settings$/i })).not.toBeInTheDocument();
    expect(within(sidebar).queryByRole("navigation", { name: /system/i })).not.toBeInTheDocument();

    const trigger = within(sidebar).getByRole("button", { name: /^account$/i });
    expect(trigger).toHaveClass("app-sidebar-link-active");
    expect(trigger).toHaveAttribute("data-active", "true");

    await user.click(trigger);
    const menu = await screen.findByRole("menu");
    expect(within(menu).getByRole("menuitem", { name: /^profile$/i })).toHaveAttribute(
      "href",
      "/settings?section=account",
    );
    expect(within(menu).getByRole("menuitem", { name: /^settings$/i })).toHaveAttribute("href", "/settings");
  });

  it("logs out through the BFF without reading browser tokens", async () => {
    const user = userEvent.setup();

    render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="Dashboard" hideContentHeader>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    await user.click(screen.getByRole("button", { name: /^account$/i }));
    await user.click(await screen.findByRole("menuitem", { name: /logout/i }));
    expect(fetch).toHaveBeenCalledWith("/api/auth/logout", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: "{}",
    });
    expect(navigateToLoginMock).toHaveBeenCalledTimes(1);
  });

  it.each([
    [415, "unsupported media type"],
    [503, "service unavailable"],
  ])("keeps the shell active when logout returns %s", async (status, statusText) => {
    const user = userEvent.setup();
    vi.mocked(fetch).mockResolvedValueOnce({ ok: false, status, statusText } as Response);
    render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="Dashboard">
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    const accountTrigger = screen.getByRole("button", { name: /^account$/i });
    await user.click(accountTrigger);
    const logoutItem = await screen.findByRole("menuitem", { name: /logout/i });
    await user.click(logoutItem);
    expect(replaceMock).not.toHaveBeenCalled();
    expect(accountTrigger).toBeEnabled();
    expect(screen.getByText("Body")).toBeInTheDocument();
  });

  it("keeps the shell active when logout fetch rejects", async () => {
    const user = userEvent.setup();
    vi.mocked(fetch).mockRejectedValueOnce(new TypeError("network down"));
    render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="Dashboard">
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    const accountTrigger = screen.getByRole("button", { name: /^account$/i });
    await user.click(accountTrigger);
    const logoutItem = await screen.findByRole("menuitem", { name: /logout/i });
    await user.click(logoutItem);
    expect(replaceMock).not.toHaveBeenCalled();
    expect(accountTrigger).toBeEnabled();
  });

  it("clears stale page metadata synchronously when navigation enters loading content", () => {
    mockPathname = "/dashboard";
    const rendered = render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="Dashboard" actions={<button>Old action</button>}>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );
    expect(screen.getByRole("button", { name: "Old action" })).toBeInTheDocument();

    mockPathname = "/transactions";
    rendered.rerender(
      <I18nProvider>
        <AppShell>
          <div>Loading transactions</div>
        </AppShell>
      </I18nProvider>,
    );
    expect(screen.queryByRole("heading", { level: 1, name: "Dashboard" })).not.toBeInTheDocument();
    expect(screen.getByRole("heading", { level: 1, name: "Transactions" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Old action" })).not.toBeInTheDocument();
  });

  it("removes page actions when an error replaces content on the same route", () => {
    const rendered = render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="Dashboard" actions={<button>Save dashboard</button>}>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );
    expect(screen.getByRole("button", { name: "Save dashboard" })).toBeInTheDocument();

    rendered.rerender(
      <I18nProvider>
        <AppShell>
          <div role="alert">Dashboard failed</div>
        </AppShell>
      </I18nProvider>,
    );
    expect(screen.queryByRole("button", { name: "Save dashboard" })).not.toBeInTheDocument();
  });

  it("collapses the desktop sidebar without breaking the shell", async () => {
    const user = userEvent.setup();

    render(
      <I18nProvider>
        <AppShell>
          <ProtectedShell title="Dashboard" hideContentHeader>
            <div>Body</div>
          </ProtectedShell>
        </AppShell>
      </I18nProvider>,
    );

    const collapseButton = await screen.findByRole("button", { name: /collapse sidebar/i });
    const collapseTooltip = screen.getByRole("tooltip", { name: /collapse sidebar/i });
    expect(collapseTooltip).toHaveClass(
      "invisible",
      "opacity-0",
      "group-hover:visible",
      "group-focus-visible:visible",
    );
    await user.click(collapseButton);

    expect(localStorage.getItem("sidebar-collapsed")).toBe("1");
    expect(document.cookie).toContain("sidebar-collapsed=1");
    const expandButton = screen.getByRole("button", { name: /expand sidebar/i });
    expect(within(expandButton).getByTestId("sidebar-brand-mark")).toBeInTheDocument();
    expect(within(expandButton).getByTestId("sidebar-expand-icon")).toBeInTheDocument();
    expect(expandButton.className).not.toContain("-right-");
    const expandTooltip = screen.getByRole("tooltip", { name: /expand sidebar/i });
    expect(expandTooltip).toHaveClass(
      "invisible",
      "opacity-0",
      "group-hover:visible",
      "group-focus-visible:visible",
    );
    expect(within(expandButton).getByTestId("sidebar-expand-icon")).toHaveClass(
      "opacity-0",
      "group-hover:opacity-100",
      "group-focus-visible:opacity-100",
    );
    expect(screen.getByRole("link", { name: /overview/i })).toHaveClass("app-sidebar-link-collapsed");
  });

  it("still toggles when browser preference storage is blocked", async () => {
    const user = userEvent.setup();
    const setItemSpy = vi.spyOn(Storage.prototype, "setItem").mockImplementationOnce(() => {
      throw new Error("storage blocked");
    });

    try {
      render(
        <I18nProvider>
          <AppShell>
            <ProtectedShell title="Dashboard" hideContentHeader>
              <div>Body</div>
            </ProtectedShell>
          </AppShell>
        </I18nProvider>,
      );

      await user.click(screen.getByRole("button", { name: /collapse sidebar/i }));
      expect(screen.getByRole("button", { name: /expand sidebar/i })).toBeInTheDocument();
    } finally {
      setItemSpy.mockRestore();
    }
  });

  it("integrates Add and More sheets without a mobile drawer trigger", async () => {
    const user = userEvent.setup();
    mockPathname = "/tools/import-pdf";

    render(
      <DeviceProvider device="mobile" locked>
        <I18nProvider>
          <AppShell>
            <ProtectedShell title="Import PDF" hideContentHeader>
              <div>Body</div>
            </ProtectedShell>
          </AppShell>
        </I18nProvider>
      </DeviceProvider>,
    );

    expect(screen.getByRole("navigation", { name: /mobile navigation/i })).toBeInTheDocument();
    expect(screen.queryByRole("navigation", { name: /primary navigation/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /toggle navigation/i })).not.toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /^add$/i }));
    const addDialog = screen.getByRole("dialog", { name: /add data/i });
    expect(within(addDialog).getByRole("link", { name: /import ic pdf/i })).toHaveAttribute(
      "href",
      "/tools/import-pdf/start",
    );
    await user.keyboard("{Escape}");
    await waitFor(() => expect(screen.queryByRole("dialog", { name: /add data/i })).not.toBeInTheDocument());

    await user.click(screen.getByRole("button", { name: /^more$/i }));
    expect(screen.getByRole("dialog", { name: /^more$/i })).toBeInTheDocument();
  });

  it("keeps one shared app shell while Dashboard loads BFF content without bearer headers", async () => {
    const responses: Record<string, unknown> = {
      "/api/bff/users/me": { name: "Test User", baseCurrency: "VND" },
      "/api/bff/reports/net-worth": { baseCurrency: "VND", total: 0, accounts: [] },
      "/api/bff/reports/monthly-summary": {
        baseCurrency: "VND",
        totalIncomeInBase: 0,
        totalExpenseInBase: 0,
        summaries: [],
      },
      "/api/bff/reports/cashflow-range": {
        baseCurrency: "VND",
        days: [{ date: "2026-07-01", income: 0, expense: 100, net: -100 }],
      },
      "/api/bff/budgets": [],
      "/api/bff/transactions": { items: [], page: 0, size: 6, total: 0 },
      "/api/bff/categories": [],
    };
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const key = Object.keys(responses).find((candidate) => url.startsWith(candidate));
      if (!key) return new Response(JSON.stringify({ error: { code: "NOT_FOUND" } }), { status: 404 });
      const headers = new Headers(init?.headers);
      expect(headers.has("Authorization")).toBe(false);
      return new Response(JSON.stringify(responses[key]), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    render(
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

    expect(screen.getByRole("navigation", { name: /primary navigation/i })).toBeInTheDocument();
    expect(screen.queryByRole("navigation", { name: /mobile navigation/i })).not.toBeInTheDocument();
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(7));
    expect(fetchMock.mock.calls.map(([url]) => String(url))).toEqual(
      expect.arrayContaining([
        expect.stringMatching(/^\/api\/bff\/users\/me$/),
        expect.stringMatching(/^\/api\/bff\/reports\/net-worth$/),
        expect.stringMatching(/^\/api\/bff\/budgets\?/),
        expect.stringMatching(/^\/api\/bff\/transactions\?/),
        expect.stringMatching(/^\/api\/bff\/categories$/),
      ]),
    );
    await waitFor(() =>
      expect(screen.getByRole("heading", { level: 1 })).toHaveTextContent(/dashboard|overview/i),
    );
    expect(screen.getByRole("heading", { level: 1 }).textContent).not.toContain("Test User");
    expect(screen.getByRole("navigation", { name: /primary navigation/i })).toBeInTheDocument();
  });

  it("gives Dashboard charts valid initial dimensions", async () => {
    const responses: Record<string, unknown> = {
      "/api/bff/users/me": { name: "Test User", baseCurrency: "VND" },
      "/api/bff/reports/net-worth": { baseCurrency: "VND", total: 0, accounts: [] },
      "/api/bff/reports/monthly-summary": {
        baseCurrency: "VND",
        totalIncomeInBase: 0,
        totalExpenseInBase: 100,
        summaries: [
          {
            currency: "VND",
            incomeTotal: 0,
            expenseTotal: 100,
            balance: -100,
            byCategory: [{ categoryId: "food", name: "Food", type: "expense", total: 100 }],
          },
        ],
      },
      "/api/bff/reports/cashflow-range": {
        baseCurrency: "VND",
        days: [{ date: "2026-07-01", income: 0, expense: 100, net: -100 }],
      },
      "/api/bff/budgets": [],
      "/api/bff/transactions": { items: [], page: 0, size: 6, total: 0 },
      "/api/bff/categories": [],
    };
    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: RequestInfo | URL) => {
        const url = String(input);
        const key = Object.keys(responses).find((candidate) => url.startsWith(candidate));
        return new Response(JSON.stringify(key ? responses[key] : {}), { status: key ? 200 : 404 });
      }),
    );

    render(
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

    await waitFor(() => expect(screen.getAllByTestId("responsive-chart")).toHaveLength(1));
    const [cashflowChart] = screen.getAllByTestId("responsive-chart");
    expect(cashflowChart).toHaveAttribute("data-chart-width", "100%");
    expect(cashflowChart).toHaveAttribute("data-chart-height", "300");
    expect(cashflowChart).toHaveAttribute("data-chart-min-width", "0");
  });

  it("keeps a recoverable Dashboard error inside the shared app shell", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        new Response(
          JSON.stringify({
            error: { code: "SERVICE_UNAVAILABLE" },
          }),
          { status: 503 },
        ),
      ),
    );

    render(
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

    expect(screen.getByRole("navigation", { name: /primary navigation/i })).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText("Unable to load dashboard")).toBeInTheDocument());
    expect(replaceMock).not.toHaveBeenCalled();
  });

  it.each([
    ["malformed success", 200, "{broken"],
    ["empty success", 200, ""],
    ["malformed error", 503, "{broken"],
    ["empty error", 503, ""],
  ])("sanitizes %s Dashboard response bodies", async (_label, status, body) => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(body, { status })));

    render(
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

    await waitFor(() => expect(screen.getByText("Unable to load dashboard")).toBeInTheDocument());
    expect(screen.queryByText(/Unexpected|JSON|SyntaxError/i)).not.toBeInTheDocument();
    expect(screen.getByRole("navigation", { name: /primary navigation/i })).toBeInTheDocument();
  });

  it("starts content at the viewport top and reserves mobile navigation space", () => {
    const desktopShell = readFileSync(
      join(process.cwd(), "src/components/shell/desktop/AppShell.tsx"),
      "utf8",
    );
    const mobileShell = readFileSync(join(process.cwd(), "src/components/shell/mobile/AppShell.tsx"), "utf8");
    const mobileCss = readFileSync(join(process.cwd(), "src/app/mobile.css"), "utf8");
    expect(desktopShell).toContain("pt-4");
    expect(mobileShell).toContain("pt-4");
    expect(mobileCss).toContain("6rem");
    expect(desktopShell).not.toContain("top-[72px]");
    expect(mobileShell).not.toContain("top-[72px]");
  });

  it("does not apply an outer frame border over border-0 content columns on desktop", () => {
    const desktopShell = readFileSync(
      join(process.cwd(), "src/components/shell/desktop/AppShell.tsx"),
      "utf8",
    );
    const desktopCss = readFileSync(join(process.cwd(), "src/app/desktop.css"), "utf8");
    expect(desktopShell).toContain("app-shell-frame");
    expect(desktopShell).toContain("border-0");
    expect(desktopCss).toContain(".app-shell-frame:not(.border-0)");
  });
});
