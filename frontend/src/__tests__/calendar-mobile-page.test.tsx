import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import CalendarPage from "../app/(protected)/calendar/page";

import { QueryProvider } from "../components/query-provider";
import { AppShell } from "../components/app-shell";
import { getQueryClient } from "../lib/query-client";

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
  usePathname: () => "/calendar",
  useRouter: () => ({
    replace: vi.fn(),
    refresh: vi.fn(),
  }),
}));

vi.mock("../components/protected-shell", () => ({
  ProtectedShell: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));

vi.mock("../components/i18n-provider", () => ({
  useI18n: (() => {
    const translations: Record<string, string> = {
      "calendar.title": "Calendar",
      "nav.addTransaction": "Add transaction",
      "calendar.actions.prev": "Previous month",
      "calendar.actions.next": "Next month",
      "calendar.actions.today": "Today",
      "calendar.actions.add": "Add transaction",
      "calendar.actions.edit": "Edit",
      "calendar.actions.delete": "Delete",
      "calendar.actions.dismiss": "Dismiss",
      "calendar.actions.dragToAnotherDay": "Drag to another day",
      "calendar.filters.allTypes": "All types",
      "calendar.filters.allAccounts": "All accounts",
      "calendar.filters.allCategories": "All categories",
      "calendar.filters.clear": "Clear",
      "calendar.type.expense": "Expense",
      "calendar.type.income": "Income",
      "calendar.type.transfer": "Transfer",
      "calendar.labels.txns": "transactions",
      "calendar.labels.income": "Income",
      "calendar.labels.expense": "Expense",
      "calendar.labels.transfer": "Transfer",
      "calendar.labels.net": "Net",
      "calendar.labels.uncategorized": "Uncategorized",
      "calendar.labels.noTransactions": "No transactions",
      "calendar.loading.day": "Loading day",
      "calendar.loading.month": "Loading calendar",
      "calendar.hint.doubleClick": "Double click a day",
      "calendar.view.month": "Month",
      "calendar.view.week": "Week",
      "calendar.view.day": "Day",
    };
    const t = (key: string) => translations[key] || key;
    return () => ({ lang: "en", t });
  })(),
}));

vi.mock("../components/notification-provider", () => ({
  useNotification: () => ({ success: vi.fn(), error: vi.fn(), info: vi.fn() }),
}));

function dateKey(date: Date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

describe("Calendar mobile month flow", () => {
  beforeEach(() => {
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false } });
    localStorage.clear();
    Object.defineProperty(window, "matchMedia", {
      configurable: true,
      value: vi.fn().mockImplementation((query: string) => ({
        matches: false,
        media: query,
        onchange: null,
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
        addListener: vi.fn(),
        removeListener: vi.fn(),
        dispatchEvent: vi.fn(),
      })),
    });

    const now = new Date();
    const target = new Date(now.getFullYear(), now.getMonth(), 12);
    const targetKey = dateKey(target);

    vi.stubGlobal(
      "fetch",
      vi.fn(async (input: string | URL | Request) => {
        const url = String(input);
        let payload: unknown;
        if (url.includes("/api/bff/accounts")) {
          payload = [{ id: "account-1", name: "Wallet", currency: "JPY" }];
        } else if (url.includes("/api/bff/categories")) {
          payload = [];
        } else if (url.includes("/api/bff/reports/calendar-month")) {
          payload = {
            month: targetKey.slice(0, 7),
            days: [
              {
                date: targetKey,
                incomeTotal: 1_500,
                expenseTotal: 4_800,
                net: -3_300,
                incomeCount: 2,
                expenseCount: 3,
                transferCount: 0,
                transactionCount: 5,
                topCategories: [],
              },
            ],
          };
        } else if (url.includes("/api/bff/reports/calendar-day")) {
          payload = {
            date: targetKey,
            incomeTotal: 0,
            expenseTotal: 0,
            net: 0,
            transferCount: 0,
            items: [],
          };
        } else {
          throw new Error(`Unexpected request: ${url}`);
        }
        return new Response(JSON.stringify(payload), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        });
      }),
    );
  });

  function renderCalendar() {
    return render(
      <QueryProvider>
        <AppShell>
          <CalendarPage />
        </AppShell>
      </QueryProvider>,
    );
  }

  it("passes exact mobile activity into an accessible day cell and opens full day detail", async () => {
    const user = userEvent.setup();
    const now = new Date();
    const target = new Date(now.getFullYear(), now.getMonth(), 12);
    const monthName = target.toLocaleDateString("en-US", { month: "long" });
    renderCalendar();

    const day = await screen.findByRole("button", {
      name: new RegExp(`${monthName} 12.*3 Expense.*2 Income`),
    });
    expect(day).toHaveTextContent(/↓3 ¥4\.8[Kk]/);
    expect(day).toHaveTextContent(/↑2 ¥1\.5[Kk]/);

    await user.click(day);

    const dialog = await screen.findByRole("dialog");
    expect(within(dialog).getByText("No transactions")).toBeInTheDocument();
  });

  it("keeps the seven-column month grid shrinkable without horizontal scrolling", async () => {
    renderCalendar();

    const grid = await waitFor(() => {
      const element = document.querySelector('[data-ui="calendar-month-grid"]');
      expect(element).toBeInTheDocument();
      return element as HTMLElement;
    });
    expect(grid).toHaveClass("min-w-0", "grid-cols-7");
    expect(grid).not.toHaveClass("overflow-x-auto");
  });
});
