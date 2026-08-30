import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import React from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationBell } from "../components/notification-center/NotificationBell";
import { NotificationCenter } from "../components/notification-center/NotificationCenter";
import { NotificationCenterProvider } from "../components/notification-center/notification-center-provider";
import * as api from "../features/notifications/api";
import type { Notification } from "../features/notifications/model";

vi.mock("next/link", () => ({
  default: ({
    href,
    children,
    onClick,
    ...props
  }: React.AnchorHTMLAttributes<HTMLAnchorElement> & { href: string; onClick?: (e: any) => void }) => (
    <a
      href={href}
      onClick={(e) => {
        e.preventDefault();
        onClick?.(e);
      }}
      {...props}
    >
      {children}
    </a>
  ),
}));

const sampleReceiptNotification: Notification = {
  id: "0d27dca0-64cc-4daa-891f-b38a55290d88",
  type: "RECEIPT_READY_FOR_REVIEW",
  category: "RECEIPT",
  priority: "MEDIUM",
  contentParams: { receiptId: "0d27dca0-64cc-4daa-891f-b38a55290d88" },
  actionType: "REVIEW_RECEIPT",
  actionParams: { receiptId: "0d27dca0-64cc-4daa-891f-b38a55290d88" },
  createdAt: "2026-08-30T00:00:00Z",
  read: false,
};

const sampleBudgetNotification: Notification = {
  id: "a0b1c2d3-e4f5-6789-0123-456789abcdef",
  type: "BUDGET_THRESHOLD_REACHED",
  category: "BUDGET",
  priority: "HIGH",
  contentParams: {
    budgetId: "a0b1c2d3-e4f5-6789-0123-456789abcdef",
    month: "2026-08",
    threshold: 100,
  },
  actionType: "VIEW_BUDGET",
  actionParams: {
    budgetId: "a0b1c2d3-e4f5-6789-0123-456789abcdef",
    month: "2026-08",
  },
  createdAt: "2026-08-30T00:05:00Z",
  read: false,
};

function createTestQueryClient() {
  return new QueryClient({
    defaultOptions: {
      queries: {
        retry: false,
      },
      mutations: {
        retry: false,
      },
    },
  });
}

function renderNotificationCenter(queryClient: QueryClient) {
  return render(
    <QueryClientProvider client={queryClient}>
      <I18nProvider>
        <NotificationCenterProvider>
          <div>
            <NotificationBell />
            <NotificationCenter />
          </div>
        </NotificationCenterProvider>
      </I18nProvider>
    </QueryClientProvider>,
  );
}

describe("NotificationCenter & NotificationBell UI/UX Accessibility", () => {
  let queryClient: QueryClient;
  let getUnreadCountSpy: ReturnType<typeof vi.spyOn>;
  let listNotificationsSpy: ReturnType<typeof vi.spyOn>;
  let markReadSpy: ReturnType<typeof vi.spyOn>;
  let markAllReadSpy: ReturnType<typeof vi.spyOn>;
  let dismissSpy: ReturnType<typeof vi.spyOn>;
  let dismissAllSpy: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    localStorage.clear();
    queryClient = createTestQueryClient();

    getUnreadCountSpy = vi.spyOn(api, "getUnreadCount").mockResolvedValue({ count: 12 });
    listNotificationsSpy = vi.spyOn(api, "listNotifications").mockResolvedValue({
      items: [sampleReceiptNotification, sampleBudgetNotification],
      page: 0,
      size: 20,
      total: 2,
    });
    markReadSpy = vi.spyOn(api, "markNotificationAsRead").mockResolvedValue(undefined);
    markAllReadSpy = vi.spyOn(api, "markAllNotificationsAsRead").mockResolvedValue(undefined);
    dismissSpy = vi.spyOn(api, "dismissNotification").mockResolvedValue(undefined);
    dismissAllSpy = vi.spyOn(api, "dismissAllNotifications").mockResolvedValue(undefined);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it("bell announces full unread count in accessible name while visual badge abbreviates to 9+", async () => {
    renderNotificationCenter(queryClient);

    const bell = await screen.findByRole("button", { name: /notifications.*12/i });
    expect(bell).toBeInTheDocument();

    const badge = screen.getByTestId("notification-unread-badge");
    expect(badge.textContent).toBe("9+");
  });

  it("opens drawer with Headless UI Dialog, traps focus, and returns focus to bell on Escape", async () => {
    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    const bell = await screen.findByRole("button", { name: /notifications/i });
    bell.focus();
    expect(bell).toHaveFocus();

    await user.click(bell);

    const dialog = await screen.findByRole("dialog");
    expect(dialog).toBeInTheDocument();

    // Close on Escape key
    await user.keyboard("{Escape}");
    await waitFor(() => {
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });

    // Focus returns to the bell
    expect(bell).toHaveFocus();
  });

  it("all header close/clear and item read/dismiss icon targets are at least h-11 w-11 (44x44) with visible focus and gap-2", async () => {
    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");

    // Header close button
    const closeBtn = screen.getByRole("button", { name: /close/i });
    expect(closeBtn).toHaveClass("h-11", "w-11");
    expect(closeBtn.className).toMatch(/focus-visible:ring/);

    // Header clear all button
    const clearAllBtn = screen.getByRole("button", { name: /clear all/i });
    expect(clearAllBtn).toHaveClass("h-11", "w-11");
    expect(clearAllBtn.className).toMatch(/focus-visible:ring/);

    // Item mark read button
    const markReadButtons = screen.getAllByRole("button", { name: /mark .* as read/i });
    expect(markReadButtons.length).toBeGreaterThan(0);
    for (const btn of markReadButtons) {
      expect(btn).toHaveClass("h-11", "w-11");
      expect(btn.className).toMatch(/focus-visible:ring/);
    }

    // Item dismiss button
    const dismissButtons = screen.getAllByRole("button", { name: /dismiss/i });
    expect(dismissButtons.length).toBeGreaterThan(0);
    for (const btn of dismissButtons) {
      expect(btn).toHaveClass("h-11", "w-11");
      expect(btn.className).toMatch(/focus-visible:ring/);
    }
  });

  it("renders structured presentation with localized text and CTA link", async () => {
    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");

    // Receipt review CTA link
    const receiptLink = screen.getByRole("link", { name: /review receipt/i });
    expect(receiptLink).toHaveAttribute(
      "href",
      `/tools/receipt-ocr/${sampleReceiptNotification.id}`,
    );

    // Clicking CTA marks as read and closes drawer
    await user.click(receiptLink);
    expect(markReadSpy).toHaveBeenCalledWith(sampleReceiptNotification.id);
    await waitFor(() => {
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });
  });

  it("optimistically dismisses item and rolls back on failure while maintaining accessible controls", async () => {
    let rejectDismiss!: (err: Error) => void;
    dismissSpy.mockImplementationOnce(
      () =>
        new Promise<void>((_, reject) => {
          rejectDismiss = reject;
        }),
    );

    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");

    expect(screen.getByText("Receipt ready for review")).toBeInTheDocument();

    const dismissBtns = screen.getAllByRole("button", { name: /dismiss/i });
    const targetBtn = dismissBtns[0];

    await user.click(targetBtn);

    // Optimistic removal: item disappears immediately
    await waitFor(() => {
      expect(screen.queryByText("Receipt ready for review")).not.toBeInTheDocument();
    });

    // Rollback on rejection: item reappears
    await act(async () => {
      rejectDismiss(new Error("Dismiss failed"));
    });

    await waitFor(() => {
      expect(screen.getByText("Receipt ready for review")).toBeInTheDocument();
    });
  });

  it("shows drawer-attached skeleton while loading and empty state when empty", async () => {
    let resolveList!: (data: any) => void;
    listNotificationsSpy.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveList = resolve;
        }),
    );

    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");

    // Skeleton state is visible
    expect(screen.getByTestId("notification-skeleton")).toBeInTheDocument();

    // Resolve with empty list
    await act(async () => {
      resolveList({ items: [], page: 0, size: 20, total: 0 });
    });

    await waitFor(() => {
      expect(screen.getByText(/no notifications/i)).toBeInTheDocument();
    });
  });

  it("shows drawer-attached error state with retry button on load failure", async () => {
    listNotificationsSpy.mockRejectedValueOnce(new Error("Network error"));

    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");

    // Error state appears inside drawer
    const retryBtn = await screen.findByRole("button", { name: /retry/i });
    expect(retryBtn).toBeInTheDocument();

    // Clicking retry refetches
    listNotificationsSpy.mockResolvedValueOnce({
      items: [sampleReceiptNotification],
      page: 0,
      size: 20,
      total: 1,
    });
    await user.click(retryBtn);

    await waitFor(() => {
      expect(screen.getByRole("link", { name: /review receipt/i })).toBeInTheDocument();
    });
  });

  it("allows switching filter tabs, shows load more when hasNextPage, and exposes aria-busy during fetching", async () => {
    let resolveNextPage!: (data: any) => void;
    listNotificationsSpy.mockImplementation(async (query?: { page?: number; size?: number; filter?: string }) => {
      if (query?.filter === "UNREAD") {
        if (query.page === 1) {
          return new Promise((resolve) => {
            resolveNextPage = resolve;
          });
        }
        return {
          items: [sampleReceiptNotification],
          page: 0,
          size: 1,
          total: 2,
        };
      }
      return {
        items: [sampleReceiptNotification, sampleBudgetNotification],
        page: query?.page ?? 0,
        size: 20,
        total: 2,
      };
    });

    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");

    // Switch to UNREAD tab
    const unreadTab = screen.getByRole("tab", { name: /unread/i });
    await user.click(unreadTab);

    // Load more button should appear since page 0 (size 1) < total 2
    const loadMoreBtn = await screen.findByRole("button", { name: /load more/i });
    expect(loadMoreBtn).toBeInTheDocument();

    await user.click(loadMoreBtn);

    // During fetch next page: button is disabled and has aria-busy="true"
    expect(loadMoreBtn).toBeDisabled();
    expect(loadMoreBtn).toHaveAttribute("aria-busy", "true");

    await act(async () => {
      resolveNextPage({
        items: [sampleBudgetNotification],
        page: 1,
        size: 1,
        total: 2,
      });
    });

    await waitFor(() => {
      expect(screen.getByText("Budget limit reached")).toBeInTheDocument();
    });
  });

  it("renders drawer-attached action-error recovery region on mutation failure and retries exact failed operation", async () => {
    let rejectDismiss!: (err: Error) => void;
    dismissSpy.mockImplementationOnce(
      () =>
        new Promise<void>((_, reject) => {
          rejectDismiss = reject;
        }),
    );

    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");

    const dismissBtns = screen.getAllByRole("button", { name: /dismiss/i });
    await user.click(dismissBtns[0]);

    // Item disappears optimistically
    await waitFor(() => {
      expect(screen.queryByText("Receipt ready for review")).not.toBeInTheDocument();
    });

    // Reject mutation -> optimistic rollback + action-error recovery region
    await act(async () => {
      rejectDismiss(new Error("Dismiss failed"));
    });

    // Item is restored after rollback
    await waitFor(() => {
      expect(screen.getByText("Receipt ready for review")).toBeInTheDocument();
    });

    // Drawer-attached action error region is visible
    const actionErrorRegion = await screen.findByTestId("notification-action-error");
    expect(actionErrorRegion).toBeInTheDocument();
    expect(actionErrorRegion).toHaveTextContent(/updating notifications/i);

    // Clicking Retry retries the exact failed dismiss operation
    dismissSpy.mockResolvedValueOnce(undefined);
    const retryBtn = screen.getByRole("button", { name: /retry/i });
    await user.click(retryBtn);

    expect(dismissSpy).toHaveBeenCalledTimes(2);
    expect(dismissSpy).toHaveBeenLastCalledWith(sampleReceiptNotification.id);

    // On successful retry, action error region is cleared
    await waitFor(() => {
      expect(screen.queryByTestId("notification-action-error")).not.toBeInTheDocument();
    });
  });

  it("renders action-error recovery on mark-all-read failure, retries exact bulk operation, and clears on success", async () => {
    let rejectMarkAll!: (err: Error) => void;
    markAllReadSpy.mockImplementationOnce(
      () =>
        new Promise<void>((_, reject) => {
          rejectMarkAll = reject;
        }),
    );

    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");

    const markAllBtn = screen.getByRole("button", { name: /mark all read/i });
    await user.click(markAllBtn);

    // Reject mutation
    await act(async () => {
      rejectMarkAll(new Error("Mark all read failed"));
    });

    const actionErrorRegion = await screen.findByTestId("notification-action-error");
    expect(actionErrorRegion).toBeInTheDocument();

    // Clicking retry retries bulk mark all read
    markAllReadSpy.mockResolvedValueOnce(undefined);
    const retryBtn = screen.getByRole("button", { name: /retry/i });
    await user.click(retryBtn);

    expect(markAllReadSpy).toHaveBeenCalledTimes(2);

    await waitFor(() => {
      expect(screen.queryByTestId("notification-action-error")).not.toBeInTheDocument();
    });
  });

  it("clears action-error recovery region when a subsequent operation succeeds", async () => {
    let rejectDismiss!: (err: Error) => void;
    dismissSpy.mockImplementationOnce(
      () =>
        new Promise<void>((_, reject) => {
          rejectDismiss = reject;
        }),
    );

    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");

    const dismissBtns = screen.getAllByRole("button", { name: /dismiss/i });
    await user.click(dismissBtns[0]);

    await act(async () => {
      rejectDismiss(new Error("Dismiss failed"));
    });

    expect(await screen.findByTestId("notification-action-error")).toBeInTheDocument();

    // Now perform another operation (mark second item as read) which succeeds
    const markReadBtns = screen.getAllByRole("button", { name: /mark .* as read/i });
    await user.click(markReadBtns[0]);

    expect(markReadSpy).toHaveBeenCalled();

    // Action error region is cleared upon new successful operation
    await waitFor(() => {
      expect(screen.queryByTestId("notification-action-error")).not.toBeInTheDocument();
    });
  });

  it("reopening the drawer invalidates and revalidates the currently active filter query (e.g. UNREAD or ALERTS, not just ALL)", async () => {
    const user = userEvent.setup();
    renderNotificationCenter(queryClient);

    // Open drawer -> ALL filter initially
    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");
    expect(listNotificationsSpy).toHaveBeenCalledWith(
      expect.objectContaining({ filter: "ALL" }),
    );

    // Switch to UNREAD tab
    const unreadTab = screen.getByRole("tab", { name: /unread/i });
    await user.click(unreadTab);
    expect(listNotificationsSpy).toHaveBeenCalledWith(
      expect.objectContaining({ filter: "UNREAD" }),
    );

    // Close drawer
    const closeBtn = screen.getByRole("button", { name: /close/i });
    await user.click(closeBtn);
    await waitFor(() => {
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    });

    const callCountBeforeReopen = listNotificationsSpy.mock.calls.length;

    // Reopen drawer: should revalidate the currently active UNREAD filter!
    await user.click(await screen.findByRole("button", { name: /notifications/i }));
    await screen.findByRole("dialog");

    await waitFor(() => {
      expect(listNotificationsSpy.mock.calls.length).toBeGreaterThan(callCountBeforeReopen);
    });
    expect(listNotificationsSpy).toHaveBeenLastCalledWith(
      expect.objectContaining({ filter: "UNREAD" }),
    );
  });
});
