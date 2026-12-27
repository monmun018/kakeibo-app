import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";
import { AppShell } from "../components/app-shell";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import { CalendarScreen } from "../features/calendar/CalendarScreen";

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
    push: vi.fn(),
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
    name: "Ví JPY",
    type: "cash",
    currency: "JPY",
    startingBalance: 100000,
    currentBalance: 100000,
    icon: "wallet",
    color: "#8b5cf6",
  },
];

const mockCategories = [
  {
    id: "cat-1",
    name: "Ăn uống",
    type: "expense",
    icon: "utensils",
    color: "#f59e0b",
  },
  {
    id: "cat-2",
    name: "Lương",
    type: "income",
    icon: "briefcase",
    color: "#10b981",
  },
];

function dateKey(date: Date) {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, "0");
  const d = String(date.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

function renderCalendarScreen() {
  return render(
    <QueryProvider>
      <I18nProvider>
        <NotificationProvider>
          <AppShell>
            <CalendarScreen />
          </AppShell>
        </NotificationProvider>
      </I18nProvider>
    </QueryProvider>,
  );
}

describe("CalendarScreen with React Query & Top Header Slot", () => {
  const now = new Date();
  const targetDate = new Date(now.getFullYear(), now.getMonth(), 15);
  const targetDateKey = dateKey(targetDate);
  const monthStr = targetDateKey.slice(0, 7);

  beforeEach(() => {
    global.ResizeObserver = class {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
    Object.defineProperty(window, "matchMedia", {
      configurable: true,
      value: vi.fn().mockImplementation((query: string) => ({
        matches: true, // desktop mode by default
        media: query,
        onchange: null,
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
        addListener: vi.fn(),
        removeListener: vi.fn(),
        dispatchEvent: vi.fn(),
      })),
    });
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false } });
    localStorage.clear();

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
        if (url.includes("/api/bff/reports/calendar-month")) {
          return new Response(
            JSON.stringify({
              month: monthStr,
              days: [
                {
                  date: targetDateKey,
                  incomeTotal: 2000000,
                  expenseTotal: 500000,
                  net: 1500000,
                  incomeCount: 1,
                  expenseCount: 2,
                  transferCount: 0,
                  transactionCount: 3,
                  topCategories: [],
                },
              ],
            }),
            { status: 200 },
          );
        }
        if (url.includes("/api/bff/reports/calendar-day")) {
          return new Response(
            JSON.stringify({
              date: targetDateKey,
              incomeTotal: 2000000,
              expenseTotal: 500000,
              net: 1500000,
              transferCount: 0,
              items: [
                {
                  id: "txn-1",
                  type: "expense",
                  accountId: "acc-1",
                  accountName: "Ví tiền mặt",
                  categoryId: "cat-1",
                  categoryName: "Ăn uống",
                  amount: -200000,
                  currency: "VND",
                  txnDate: targetDateKey,
                  note: "Ăn trưa",
                },
                {
                  id: "txn-2",
                  type: "expense",
                  accountId: "acc-1",
                  accountName: "Ví tiền mặt",
                  categoryId: "cat-1",
                  categoryName: "Ăn uống",
                  amount: -300000,
                  currency: "VND",
                  txnDate: targetDateKey,
                  note: "Cà phê",
                },
                {
                  id: "txn-3",
                  type: "income",
                  accountId: "acc-2",
                  accountName: "Tài khoản VCB",
                  categoryId: "cat-2",
                  categoryName: "Lương",
                  amount: 2000000,
                  currency: "VND",
                  txnDate: targetDateKey,
                  note: "Thưởng dự án",
                },
              ],
            }),
            { status: 200 },
          );
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );
  });

  it("populates the persistent top header slot with title, MonthNavigator, and Add Transaction button", async () => {
    renderCalendarScreen();

    // Top Header slot populated via usePageHeader in AppShell
    const topHeader = screen.getByTestId("app-shell-top-header");
    expect(topHeader).toBeInTheDocument();
    expect(within(topHeader).getByText(/calendar/i)).toBeInTheDocument();

    // Action button links to /transactions/new
    const addBtn = within(topHeader).getByRole("link", { name: /add transaction/i });
    expect(addBtn).toBeInTheDocument();
    expect(addBtn).toHaveAttribute("href", "/transactions/new");
    expect(addBtn).toHaveAttribute("data-ui", "add-transaction-button");
    expect(addBtn).toHaveClass("border-[var(--color-primary-200)]", "text-[var(--color-primary-800)]");
  });

  it("renders calendar month grid with day cell activity and aggregates", async () => {
    renderCalendarScreen();

    // Month grid renders
    await waitFor(() => {
      const grid = document.querySelector('[data-ui="calendar-month-grid"]');
      expect(grid).toBeInTheDocument();
    });

    // Day cell displays activity counts and amounts
    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    const cell = await screen.findByRole("button", {
      name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
    });
    expect(cell).toBeInTheDocument();
  });

  it("keeps the selected-day panel beside the calendar at the desktop navigation breakpoint", async () => {
    renderCalendarScreen();

    const monthGrid = await waitFor(() => {
      const element = document.querySelector('[data-ui="calendar-month-grid"]');
      expect(element).toBeInTheDocument();
      return element as HTMLElement;
    });
    const calendarLayout = monthGrid.closest('[data-ui="calendar-desktop-layout"]');
    const selectedDayPanel = document.querySelector('[data-ui="calendar-desktop-selected-day"]');

    expect(calendarLayout).toHaveClass("grid-cols-[minmax(0,1fr)_minmax(320px,420px)]");
    expect(selectedDayPanel).toBeInTheDocument();
    expect(selectedDayPanel).not.toHaveClass("hidden");
  });

  it("allows switching between month, week, and day view modes", async () => {
    renderCalendarScreen();

    await waitFor(() => {
      expect(document.querySelector('[data-ui="calendar-month-grid"]')).toBeInTheDocument();
    });

    // Switch to week view
    const weekBtn = screen.getByRole("tab", { name: /^week$/i });
    fireEvent.click(weekBtn);

    // Week header should be rendered
    await waitFor(() => {
      expect(screen.getByText(/avg\/day/i)).toBeInTheDocument();
    });

    // Switch to day view
    const dayBtn = screen.getByRole("tab", { name: /^day$/i });
    fireEvent.click(dayBtn);

    // Switch back to month view
    const monthBtn = screen.getByRole("tab", { name: /^month$/i });
    fireEvent.click(monthBtn);

    await waitFor(() => {
      expect(document.querySelector('[data-ui="calendar-month-grid"]')).toBeInTheDocument();
    });
  });

  it("allows filtering by account, type, and category", async () => {
    renderCalendarScreen();

    await screen.findByText(/all accounts/i);

    // Filter by type
    const typeSelect = screen.getByDisplayValue(/all types/i);
    fireEvent.change(typeSelect, { target: { value: "expense" } });

    // Clear filters button appears
    const clearBtn = await screen.findByRole("button", { name: /clear/i });
    expect(clearBtn).toBeInTheDocument();

    // Clear filters
    fireEvent.click(clearBtn);
    expect(screen.queryByRole("button", { name: /clear/i })).not.toBeInTheDocument();
  });

  it("renders error state when calendar query fails", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify([]), { status: 200 });
        }
        if (url.includes("/api/bff/categories")) {
          return new Response(JSON.stringify([]), { status: 200 });
        }
        if (url.includes("/api/bff/reports/calendar-month")) {
          return new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), {
            status: 503,
          });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderCalendarScreen();

    await waitFor(() => {
      expect(screen.getByText(/Unable to complete the request|Failed to load calendar/i)).toBeInTheDocument();
    });
  });

  it("renders error state when account reference query fails", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), { status: 503 });
        }
        if (url.includes("/api/bff/categories")) {
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        }
        if (url.includes("/api/bff/reports/calendar-month")) {
          return new Response(JSON.stringify({ month: monthStr, days: [] }), { status: 200 });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderCalendarScreen();

    await waitFor(() => {
      expect(
        screen.getByText(/Unable to complete the request|Failed to load reference data/i),
      ).toBeInTheDocument();
    });
  });

  it("displays transaction items in day detail panel when day is selected", async () => {
    renderCalendarScreen();

    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    const cell = await screen.findByRole("button", {
      name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
    });
    fireEvent.click(cell);

    // Day detail items should appear
    await screen.findByText(/Ăn trưa/);
    expect(screen.getByText(/Cà phê/)).toBeInTheDocument();
    expect(screen.getByText(/Thưởng dự án/)).toBeInTheDocument();
  });

  it("opens read-only transaction review surface when a transaction row is clicked in DayDetailPanel", async () => {
    const user = userEvent.setup();
    renderCalendarScreen();

    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    const cell = await screen.findByRole("button", {
      name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
    });
    await user.click(cell);

    const lunchRow = await screen.findByRole("button", { name: /Ăn trưa/i });
    await user.click(lunchRow);

    // Review surface dialog opens
    const dialog = await screen.findByRole("dialog");
    expect(
      within(dialog).getByRole("heading", { name: /Chi tiết giao dịch|Transaction details/i }),
    ).toBeInTheDocument();
    expect(within(dialog).getAllByText(/Ăn trưa/).length).toBeGreaterThan(0);
    expect(within(dialog).getByRole("button", { name: /sửa|edit/i })).toBeInTheDocument();
    expect(within(dialog).getByRole("button", { name: /xóa|delete/i })).toBeInTheDocument();

    // Clicking Edit opens the edit dialog
    const editBtn = within(dialog).getByRole("button", { name: /sửa|edit/i });
    await user.click(editBtn);

    // Edit form appears
    expect(await screen.findByRole("heading", { name: /sửa|edit/i })).toBeInTheDocument();
    expect(screen.getByTestId("transaction-editor-form")).toBeInTheDocument();
    expect(
      within(screen.getByTestId("transaction-editor-form")).getByRole("button", { name: /expense/i }),
    ).toBeInTheDocument();
  });

  it("returns to the selected day collection after saving the shared edit form", async () => {
    const user = userEvent.setup();
    renderCalendarScreen();

    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    const cell = await screen.findByRole("button", {
      name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
    });
    await user.click(cell);
    await user.click(await screen.findByRole("button", { name: /Ăn trưa/i }));
    await user.click(screen.getByRole("button", { name: /sửa|edit/i }));

    const editor = await screen.findByTestId("transaction-editor-form");
    await user.clear(within(editor).getByRole("spinbutton"));
    await user.type(within(editor).getByRole("spinbutton"), "250000");
    await user.click(within(editor).getByRole("button", { name: /lưu|save/i }));

    await waitFor(() => {
      expect(screen.queryByTestId("transaction-editor-form")).not.toBeInTheDocument();
      expect(screen.getAllByText("Ăn trưa").length).toBeGreaterThan(0);
    });
  });

  it("clears mobile edit state when crossing to the desktop layout", async () => {
    const user = userEvent.setup();
    let isDesktop = false;
    let desktopChangeListener: ((event: MediaQueryListEvent) => void) | undefined;
    Object.defineProperty(window, "matchMedia", {
      configurable: true,
      value: vi.fn().mockImplementation((query: string) => ({
        matches: query.includes("min-width: 1024px") ? isDesktop : true,
        media: query,
        onchange: null,
        addEventListener: (_event: string, listener: (event: MediaQueryListEvent) => void) => {
          if (query.includes("min-width: 1024px")) desktopChangeListener = listener;
        },
        removeEventListener: vi.fn(),
        addListener: vi.fn(),
        removeListener: vi.fn(),
        dispatchEvent: vi.fn(),
      })),
    });
    renderCalendarScreen();

    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    await user.click(
      await screen.findByRole("button", {
        name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
      }),
    );
    const mobileDialog = await screen.findByRole("dialog");
    await user.click(within(mobileDialog).getByRole("button", { name: /Ăn trưa/i }));
    await user.click(within(mobileDialog).getByRole("button", { name: /sửa|edit/i }));
    expect(screen.getByTestId("transaction-editor-form")).toBeInTheDocument();

    isDesktop = true;
    desktopChangeListener?.({ matches: true } as MediaQueryListEvent);

    await waitFor(() => {
      expect(screen.queryByTestId("transaction-editor-form")).not.toBeInTheDocument();
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });

    await user.click(await screen.findByRole("button", { name: /Ăn trưa/i }));
    expect(
      screen.getByRole("heading", { name: /chi tiết giao dịch|transaction details/i }),
    ).toBeInTheDocument();
    expect(screen.queryByTestId("transaction-editor-form")).not.toBeInTheDocument();
  });

  it("sends the selected account currency when editing a transfer", async () => {
    const user = userEvent.setup();
    renderCalendarScreen();

    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    await user.click(
      await screen.findByRole("button", {
        name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
      }),
    );
    await user.click(await screen.findByRole("button", { name: /Ăn trưa/i }));
    await user.click(screen.getByRole("button", { name: /sửa|edit/i }));

    const editor = await screen.findByTestId("transaction-editor-form");
    await user.click(within(editor).getByRole("button", { name: /transfer/i }));
    await user.selectOptions(within(editor).getByLabelText(/^account$/i), "acc-3");
    await user.selectOptions(within(editor).getByLabelText(/^to account$/i), "acc-1");
    await user.click(within(editor).getByRole("button", { name: /lưu|save/i }));

    await waitFor(() => {
      const patchCall = vi
        .mocked(fetch)
        .mock.calls.find(
          ([input, init]) =>
            String(input).includes("/api/bff/transactions/txn-1") && init?.method === "PATCH",
        );
      expect(patchCall).toBeDefined();
      expect(JSON.parse(String(patchCall?.[1]?.body))).toMatchObject({
        type: "transfer",
        accountId: "acc-3",
        toAccountId: "acc-1",
        currency: "JPY",
      });
    });
  });

  it("keeps mobile transaction review in one fullscreen surface with in-place back navigation", async () => {
    const user = userEvent.setup();
    Object.defineProperty(window, "matchMedia", {
      configurable: true,
      value: vi.fn().mockImplementation((query: string) => ({
        matches: !query.includes("min-width: 1024px"),
        media: query,
        onchange: null,
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
        addListener: vi.fn(),
        removeListener: vi.fn(),
        dispatchEvent: vi.fn(),
      })),
    });
    renderCalendarScreen();

    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    const cell = await screen.findByRole("button", {
      name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
    });
    await user.click(cell);

    const collectionDialog = await screen.findByRole("dialog");
    const mobileSurface = collectionDialog.querySelector('[data-ui="calendar-mobile-review-surface"]');
    expect(mobileSurface).toBeInTheDocument();
    expect(mobileSurface).toHaveClass("h-dvh", "overflow-hidden");

    await user.click(within(collectionDialog).getByRole("button", { name: /Ăn trưa/i }));
    expect(screen.getAllByRole("dialog")).toHaveLength(1);
    expect(screen.getByRole("button", { name: /quay lại|back/i })).toBeInTheDocument();
    expect(screen.getByText(/Chi tiết giao dịch|Transaction details/i)).toBeInTheDocument();

    await user.click(screen.getByRole("button", { name: /quay lại|back/i }));
    expect(screen.getAllByRole("dialog")).toHaveLength(1);
    expect(within(screen.getByRole("dialog")).getByText("Cà phê")).toBeInTheDocument();
  });

  it("protects fullscreen mobile review content from iOS safe areas", async () => {
    Object.defineProperty(window, "matchMedia", {
      configurable: true,
      value: vi.fn().mockImplementation((query: string) => ({
        matches: !query.includes("min-width: 1024px"),
        media: query,
        onchange: null,
        addEventListener: vi.fn(),
        removeEventListener: vi.fn(),
        addListener: vi.fn(),
        removeListener: vi.fn(),
        dispatchEvent: vi.fn(),
      })),
    });
    renderCalendarScreen();

    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    await userEvent.setup().click(
      await screen.findByRole("button", {
        name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
      }),
    );

    const surface = (await screen.findByRole("dialog")).querySelector(
      '[data-ui="calendar-mobile-review-surface"]',
    );
    expect(surface).toBeInTheDocument();
    expect(surface?.querySelector('[data-ui="calendar-mobile-review-header"]')).toHaveClass(
      "calendar-mobile-review-header",
    );
    expect(surface?.querySelector('[data-ui="calendar-mobile-review-content"]')).toHaveClass(
      "calendar-mobile-review-content",
    );
  });

  it("provides view all transactions link with exact date filter and preserves compatible filters", async () => {
    const user = userEvent.setup();
    renderCalendarScreen();

    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    const cell = await screen.findByRole("button", {
      name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
    });
    await user.click(cell);

    // Filter by type expense
    const typeSelect = screen.getByDisplayValue(/all types/i);
    fireEvent.change(typeSelect, { target: { value: "expense" } });

    // Open review surface by clicking a transaction
    const lunchRow = await screen.findByRole("button", { name: /Ăn trưa/i });
    await user.click(lunchRow);

    // Back to collection in review surface
    const backBtn = screen.getByRole("button", { name: /quay lại|back/i });
    await user.click(backBtn);

    // View all transactions link
    const viewAllLink = screen.getByRole("link", { name: /xem tất cả|view all/i });
    expect(viewAllLink).toBeInTheDocument();
    expect(viewAllLink.getAttribute("href")).toContain(`from=${targetDateKey}`);
    expect(viewAllLink.getAttribute("href")).toContain(`to=${targetDateKey}`);
    expect(viewAllLink.getAttribute("href")).toContain("type=expense");
  });

  it("disables keyboard navigation shortcuts while transaction review surface is open", async () => {
    const user = userEvent.setup();
    renderCalendarScreen();

    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    const cell = await screen.findByRole("button", {
      name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
    });
    await user.click(cell);

    const lunchRow = await screen.findByRole("button", { name: /Ăn trưa/i });
    await user.click(lunchRow);

    // Review surface dialog is now open
    const dialog = await screen.findByRole("dialog");
    expect(
      within(dialog).getByRole("heading", { name: /Chi tiết giao dịch|Transaction details/i }),
    ).toBeInTheDocument();

    // Trigger keyboard event 'n' for new transaction
    fireEvent.keyDown(window, { key: "n" });

    // Create dialog should NOT have opened while review surface is open
    expect(
      screen.queryByRole("heading", { name: /add transaction|thêm giao dịch/i }),
    ).not.toBeInTheDocument();

    // Close review surface
    const closeBtn = within(dialog).getByRole("button", { name: /đóng|close/i });
    await user.click(closeBtn);

    // After closing review surface, keyboard shortcut 'n' works again
    fireEvent.keyDown(window, { key: "n" });
    expect(
      await screen.findByRole("heading", { name: /add transaction|thêm giao dịch/i }),
    ).toBeInTheDocument();
  });

  it("opens delete confirmation with canonical delete confirmation translations when delete is clicked", async () => {
    const user = userEvent.setup();
    renderCalendarScreen();

    const monthName = targetDate.toLocaleDateString("en-US", { month: "long" });
    const cell = await screen.findByRole("button", {
      name: new RegExp(`${monthName} 15.*2 Expense.*1 Income`),
    });
    await user.click(cell);

    const lunchRow = await screen.findByRole("button", { name: /Ăn trưa/i });
    await user.click(lunchRow);

    const dialog = await screen.findByRole("dialog");
    const deleteBtn = within(dialog).getByRole("button", { name: /xóa|delete/i });
    await user.click(deleteBtn);

    // Delete confirmation dialog should use canonical confirmation texts
    const deleteConfirmDialog = await screen.findByRole("dialog");
    expect(
      within(deleteConfirmDialog).getByText(/Delete transaction|Xóa giao dịch|取引を削除/i),
    ).toBeInTheDocument();
    expect(
      within(deleteConfirmDialog).getByText(
        /This action cannot be undone|Thao tác này không thể hoàn tác|この操作は元に戻せません/i,
      ),
    ).toBeInTheDocument();
  });

  it("blocks Save and hides create-account guidance while accounts are loading in Calendar create dialog", async () => {
    let resolveAccounts: (res: Response) => void = () => {};
    const pendingAccounts = new Promise<Response>((resolve) => {
      resolveAccounts = resolve;
    });

    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) return pendingAccounts;
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        if (url.includes("/api/bff/reports/calendar-month")) {
          return new Response(JSON.stringify({ month: monthStr, days: [] }), { status: 200 });
        }
        return new Response(JSON.stringify({ items: [] }), { status: 200 });
      }),
    );

    renderCalendarScreen();
    await screen.findByRole("button", {
      name: new RegExp(`${targetDate.toLocaleDateString("en-US", { month: "long" })} 15`),
    });

    fireEvent.keyDown(window, { key: "n" });
    const dialog = await screen.findByRole("dialog");

    expect(within(dialog).getByRole("button", { name: /^save$/i })).toBeDisabled();
    expect(within(dialog).queryByRole("link", { name: /create account/i })).not.toBeInTheDocument();

    resolveAccounts(new Response(JSON.stringify(mockAccounts), { status: 200 }));
    await waitFor(() => {
      expect(within(dialog).getByRole("button", { name: /^save$/i })).toBeEnabled();
    });
  });

  it("shows account load error inside Calendar create dialog and disables Save when accounts fail to load", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) {
          return new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), { status: 503 });
        }
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        if (url.includes("/api/bff/reports/calendar-month")) {
          return new Response(JSON.stringify({ month: monthStr, days: [] }), { status: 200 });
        }
        return new Response(JSON.stringify({ items: [] }), { status: 200 });
      }),
    );

    renderCalendarScreen();
    await screen.findByRole("button", {
      name: new RegExp(`${targetDate.toLocaleDateString("en-US", { month: "long" })} 15`),
    });

    fireEvent.keyDown(window, { key: "n" });
    const dialog = await screen.findByRole("dialog");

    await waitFor(() => {
      expect(within(dialog).getByText(/Unable to complete the request|Failed to load/i)).toBeInTheDocument();
    });
    expect(within(dialog).getByRole("button", { name: /^save$/i })).toBeDisabled();
    expect(within(dialog).queryByRole("link", { name: /create account/i })).not.toBeInTheDocument();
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
          startingBalance: 0,
          currentBalance: 0,
          icon: "wallet",
          color: "#10b981",
          archivedAt: "2026-01-01T00:00:00Z",
        },
      ],
    },
  ])(
    "shows inline create-account guidance and disables Save in Calendar create dialog when $label",
    async ({ payload }) => {
      const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/accounts")) return new Response(JSON.stringify(payload), { status: 200 });
        if (url.includes("/api/bff/categories"))
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        if (url.includes("/api/bff/reports/calendar-month")) {
          return new Response(JSON.stringify({ month: monthStr, days: [] }), { status: 200 });
        }
        return new Response(JSON.stringify({ items: [] }), { status: 200 });
      });
      vi.stubGlobal("fetch", fetchMock);

      renderCalendarScreen();
      await screen.findByRole("button", {
        name: new RegExp(`${targetDate.toLocaleDateString("en-US", { month: "long" })} 15`),
      });

      fireEvent.keyDown(window, { key: "n" });
      const dialog = await screen.findByRole("dialog");

      const createLink = await within(dialog).findByRole("link", { name: /create account|tạo tài khoản/i });
      expect(createLink).toHaveAttribute("href", "/accounts?create=1");
      expect(within(dialog).getByRole("button", { name: /^save$/i })).toBeDisabled();
      expect(within(dialog).queryByText("Archived Wallet")).not.toBeInTheDocument();

      const amountInput = within(dialog).getByPlaceholderText("0");
      fireEvent.change(amountInput, { target: { value: "50000" } });
      fireEvent.keyDown(amountInput, { key: "Enter" });

      expect(fetchMock).not.toHaveBeenCalledWith("/api/bff/transactions", expect.anything());
      expect(within(dialog).queryByText(/account is required/i)).not.toBeInTheDocument();
    },
  );
});
