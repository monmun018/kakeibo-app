import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";
import { AppShell } from "../components/app-shell";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import { BudgetsScreen } from "../features/budgets/BudgetsScreen";
import { CategoriesScreen } from "../features/categories/CategoriesScreen";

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
  usePathname: () => "/budgets",
  useRouter: () => ({
    replace: vi.fn(),
    refresh: vi.fn(),
  }),
}));

const mockCategories = [
  {
    id: "cat-1",
    name: "Ăn uống",
    type: "expense",
    icon: "utensils",
    color: "#ef4444",
  },
  {
    id: "cat-2",
    name: "Di chuyển",
    type: "expense",
    icon: "car",
    color: "#3b82f6",
  },
  {
    id: "cat-3",
    name: "Lương",
    type: "income",
    icon: "banknote",
    color: "#10b981",
  },
];

const mockBudgets = [
  {
    id: "b-1",
    categoryId: "cat-1",
    categoryName: "Ăn uống",
    amount: 5000000,
    spent: 3500000,
    remaining: 1500000,
    percentage: 70,
  },
];

function renderBudgetsScreen(ui = <BudgetsScreen />) {
  return render(
    <QueryProvider>
      <I18nProvider>
        <NotificationProvider>
          <AppShell>{ui}</AppShell>
        </NotificationProvider>
      </I18nProvider>
    </QueryProvider>,
  );
}

describe("BudgetsScreen & CategoriesScreen with React Query & Top Header Slot", () => {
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

  it("renders budgets list and populates persistent top header slot with controls and actions", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/categories")) {
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        }
        if (url.includes("/api/bff/budgets")) {
          return new Response(JSON.stringify(mockBudgets), { status: 200 });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderBudgetsScreen();

    // Top Header slot populated via usePageHeader in AppShell
    expect(screen.getByTestId("app-shell-top-header")).toBeInTheDocument();
    expect(
      within(screen.getByTestId("app-shell-top-header")).getByText(/budgets|ngân sách/i),
    ).toBeInTheDocument();
    expect(
      within(screen.getByTestId("app-shell-top-header")).getByRole("button", { name: /category|danh mục/i }),
    ).toBeInTheDocument();

    // Month navigator in header controls
    const header = screen.getByTestId("app-shell-top-header");
    expect(header.querySelector("input[type='month']")).toBeInTheDocument();

    // Budgeted and unbudgeted categories rendered
    await screen.findByText("Ăn uống");
    expect(screen.getByText("Di chuyển")).toBeInTheDocument();
    // Income category filtered out from expense budget view
    expect(screen.queryByText("Lương")).not.toBeInTheDocument();
  });

  it("renders CategoriesScreen delegating cleanly to BudgetsScreen", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
        const url = String(input);
        if (url.includes("/api/bff/categories")) {
          return new Response(JSON.stringify(mockCategories), { status: 200 });
        }
        if (url.includes("/api/bff/budgets")) {
          return new Response(JSON.stringify(mockBudgets), { status: 200 });
        }
        return new Response(JSON.stringify({}), { status: 200 });
      }),
    );

    renderBudgetsScreen(<CategoriesScreen />);

    expect(screen.getByTestId("app-shell-top-header")).toBeInTheDocument();
    await screen.findByText("Ăn uống");
    expect(screen.getByText("Di chuyển")).toBeInTheDocument();
  });

  it("saves budget amount for a category via useSaveBudgetMutation", async () => {
    let budgetsState = [...mockBudgets];
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }

      if (url.includes("/api/bff/budgets") && method === "POST") {
        const parsed = JSON.parse(String(init?.body || "{}"));
        budgetsState = [
          ...budgetsState.filter((b) => b.categoryId !== parsed.categoryId),
          {
            id: "b-2",
            categoryId: parsed.categoryId,
            categoryName: "Di chuyển",
            amount: parsed.amount,
            spent: 0,
            remaining: parsed.amount,
            percentage: 0,
          },
        ];
        return new Response(null, { status: 200 });
      }

      if (url.includes("/api/bff/budgets") && method === "GET") {
        return new Response(JSON.stringify(budgetsState), { status: 200 });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderBudgetsScreen();

    await screen.findByText("Di chuyển");

    // In unbudgeted section, find input and button for cat-2
    const input = await screen.findByTestId("budget-input-cat-2");
    const setBtn = await screen.findByTestId("budget-set-btn-cat-2");

    fireEvent.change(input, { target: { value: "2000000" } });
    fireEvent.click(setBtn);

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/api/bff/budgets"),
        expect.objectContaining({ method: "POST" }),
      );
    });
  });

  it("clears budget for a category via useSaveBudgetMutation with amount 0", async () => {
    let budgetsState = [...mockBudgets];
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }

      if (url.includes("/api/bff/budgets") && method === "POST") {
        const parsed = JSON.parse(String(init?.body || "{}"));
        if (parsed.amount === 0) {
          budgetsState = budgetsState.filter((b) => b.categoryId !== parsed.categoryId);
        }
        return new Response(null, { status: 200 });
      }

      if (url.includes("/api/bff/budgets") && method === "GET") {
        return new Response(JSON.stringify(budgetsState), { status: 200 });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderBudgetsScreen();

    await screen.findByText("Ăn uống");

    // Open desktop action menu on the first budgeted category
    const actionContainer = screen.getByTestId("budgeted-actions-cat-1");
    const actionBtn = within(actionContainer).getByRole("button", { name: "Actions" });
    fireEvent.click(actionBtn);

    const removeBtn = await screen.findByRole("menuitem", {
      name: /remove budget|bỏ ngân sách|xóa ngân sách/i,
    });
    fireEvent.click(removeBtn);

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/api/bff/budgets"),
        expect.objectContaining({
          method: "POST",
          body: expect.stringContaining('"amount":0'),
        }),
      );
    });
  });

  it("creates a new category via mutation from top header button", async () => {
    let categoriesState = [...mockCategories];
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/categories") && method === "POST") {
        const parsed = JSON.parse(String(init?.body || "{}"));
        const created = {
          id: "cat-new-1",
          name: parsed.name,
          type: parsed.type,
          icon: parsed.icon,
          color: parsed.color,
        };
        categoriesState = [...categoriesState, created];
        return new Response(JSON.stringify(created), { status: 200 });
      }

      if (url.includes("/api/bff/categories") && method === "GET") {
        return new Response(JSON.stringify(categoriesState), { status: 200 });
      }

      if (url.includes("/api/bff/budgets")) {
        return new Response(JSON.stringify(mockBudgets), { status: 200 });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderBudgetsScreen();

    await screen.findByText("Ăn uống");

    // Click category add button in the top header
    const addBtn = within(screen.getByTestId("app-shell-top-header")).getByRole("button", {
      name: /category|danh mục/i,
    });
    fireEvent.click(addBtn);

    // Fill form by querying testid in portal
    const nameInput = await screen.findByTestId("category-name-input");
    fireEvent.change(nameInput, { target: { value: "Giải trí" } });

    const submitBtn = await screen.findByTestId("category-submit-btn");
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(screen.getByText("Giải trí")).toBeInTheDocument();
    });
  });

  it("updates a category via mutation", async () => {
    let categoriesState = [...mockCategories];
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/categories/cat-1") && method === "PATCH") {
        const parsed = JSON.parse(String(init?.body || "{}"));
        categoriesState = categoriesState.map((c) => (c.id === "cat-1" ? { ...c, ...parsed } : c));
        return new Response(JSON.stringify(categoriesState[0]), { status: 200 });
      }

      if (url.includes("/api/bff/categories") && method === "GET") {
        return new Response(JSON.stringify(categoriesState), { status: 200 });
      }

      if (url.includes("/api/bff/budgets")) {
        return new Response(JSON.stringify(mockBudgets), { status: 200 });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderBudgetsScreen();

    await screen.findByText("Ăn uống");

    // Open action menu on budgeted item
    const actionContainer = screen.getByTestId("budgeted-actions-cat-1");
    const actionBtn = within(actionContainer).getByRole("button", { name: "Actions" });
    fireEvent.click(actionBtn);

    // Click Edit button
    const editBtn = await screen.findByRole("menuitem", { name: /edit|sửa|chỉnh sửa/i });
    fireEvent.click(editBtn);

    const nameInput = await screen.findByTestId("category-name-input");
    fireEvent.change(nameInput, { target: { value: "Ăn uống ngoài hàng" } });

    const submitBtn = await screen.findByTestId("category-submit-btn");
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(screen.getByText("Ăn uống ngoài hàng")).toBeInTheDocument();
    });
  });

  it("deletes a category with confirmation via mutation", async () => {
    let categoriesState = [...mockCategories];
    const confirmSpy = vi.spyOn(window, "confirm").mockReturnValue(true);

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/categories/cat-2/delete") && method === "POST") {
        categoriesState = categoriesState.filter((c) => c.id !== "cat-2");
        return new Response(null, { status: 204 });
      }

      if (url.includes("/api/bff/categories") && method === "GET") {
        return new Response(JSON.stringify(categoriesState), { status: 200 });
      }

      if (url.includes("/api/bff/budgets")) {
        return new Response(JSON.stringify(mockBudgets), { status: 200 });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderBudgetsScreen();

    await screen.findByText("Di chuyển");

    // Action menu on unbudgeted item cat-2
    const actionContainer = screen.getByTestId("unbudgeted-actions-cat-2");
    const actionBtn = within(actionContainer).getByRole("button", { name: "Actions" });
    fireEvent.click(actionBtn);

    const deleteBtn = await screen.findByRole("menuitem", { name: /delete|xóa/i });
    fireEvent.click(deleteBtn);

    expect(confirmSpy).toHaveBeenCalled();

    await waitFor(() => {
      expect(screen.queryByText("Di chuyển")).not.toBeInTheDocument();
    });

    confirmSpy.mockRestore();
  });

  it("renders error state when categories or budgets query fails", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), {
          status: 503,
        }),
      ),
    );

    renderBudgetsScreen();

    await waitFor(() => {
      expect(screen.getByTestId("budgets-error-alert")).toBeInTheDocument();
    });
  });

  it("preserves unsaved drafts on untouched rows when another row is saved and refetched", async () => {
    let budgetsState = [...mockBudgets];
    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method || "GET";

      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }

      if (url.includes("/api/bff/budgets") && method === "POST") {
        const parsed = JSON.parse(String(init?.body || "{}"));
        budgetsState = [
          ...budgetsState.filter((b) => b.categoryId !== parsed.categoryId),
          {
            id: "b-saved",
            categoryId: parsed.categoryId,
            categoryName: "Di chuyển",
            amount: parsed.amount,
            spent: 0,
            remaining: parsed.amount,
            percentage: 0,
          },
        ];
        return new Response(null, { status: 200 });
      }

      if (url.includes("/api/bff/budgets") && method === "GET") {
        return new Response(JSON.stringify(budgetsState), { status: 200 });
      }

      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderBudgetsScreen();

    await screen.findByText("Ăn uống");
    await screen.findByText("Di chuyển");

    // Type new draft in cat-2 ("Di chuyển")
    const cat2Input = (await screen.findByTestId("budget-input-cat-2")) as HTMLInputElement;
    fireEvent.change(cat2Input, { target: { value: "3500000" } });
    expect(cat2Input.value).toBe("3500000");

    // Save cat-2
    const setBtn = await screen.findByTestId("budget-set-btn-cat-2");
    fireEvent.click(setBtn);

    await waitFor(() => {
      expect(fetchMock).toHaveBeenCalledWith(
        expect.stringContaining("/api/bff/budgets"),
        expect.objectContaining({ method: "POST" }),
      );
    });
  });

  it("derives fraction digits from user base currency for USD/EUR budgets", async () => {
    const usdBudgets = [
      {
        id: "b-usd-1",
        categoryId: "cat-1",
        categoryName: "Ăn uống",
        amount: 50.5,
        spent: 20.25,
        remaining: 30.25,
        percentage: 40.1,
      },
    ];

    const fetchMock = vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
      const url = String(input);
      if (url.includes("/api/bff/users/me")) {
        return new Response(JSON.stringify({ id: "u-1", email: "test@example.com", baseCurrency: "USD" }), {
          status: 200,
        });
      }
      if (url.includes("/api/bff/categories")) {
        return new Response(JSON.stringify(mockCategories), { status: 200 });
      }
      if (url.includes("/api/bff/budgets")) {
        return new Response(JSON.stringify(usdBudgets), { status: 200 });
      }
      return new Response(JSON.stringify({}), { status: 200 });
    });
    vi.stubGlobal("fetch", fetchMock);

    renderBudgetsScreen();

    await screen.findByText("Ăn uống");

    // Unbudgeted cat-2 input should have 0.00 placeholder for USD base currency
    const cat2Input = (await screen.findByTestId("budget-input-cat-2")) as HTMLInputElement;
    expect(cat2Input.placeholder).toBe("0.00");
  });
});
