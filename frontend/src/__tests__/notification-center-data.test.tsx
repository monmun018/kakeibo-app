import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, render, renderHook, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import React from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationBell } from "../components/notification-center/NotificationBell";
import {
  NotificationCenterProvider,
  useNotificationCenter,
} from "../components/notification-center/notification-center-provider";
import * as api from "../features/notifications/api";
import type { Notification, NotificationPage, UnreadCount } from "../features/notifications/model";
import {
  notificationKeys,
  useDismissAllNotificationsMutation,
  useDismissNotificationMutation,
  useMarkAllNotificationsAsReadMutation,
  useMarkNotificationAsReadMutation,
  useNotifications,
  useUnreadNotificationCount,
} from "../features/notifications/queries";

const sampleNotification: Notification = {
  id: "01918a2e-4b45-7281-9b12-111111111111",
  type: "RECEIPT_READY_FOR_REVIEW",
  category: "RECEIPT",
  priority: "MEDIUM",
  contentParams: { receiptId: "rec-123" },
  actionType: "REVIEW_RECEIPT",
  actionParams: { receiptId: "rec-123" },
  createdAt: "2026-08-30T00:00:00Z",
  read: false,
};

const sampleNotification2: Notification = {
  id: "01918a2e-4b45-7281-9b12-222222222222",
  type: "BUDGET_THRESHOLD_REACHED",
  category: "BUDGET",
  priority: "HIGH",
  contentParams: { budgetId: "b-1", month: "2026-08", threshold: 100 },
  actionType: "VIEW_BUDGET",
  actionParams: { budgetId: "b-1", month: "2026-08" },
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

function createWrapper(queryClient: QueryClient) {
  return function Wrapper({ children }: { children: React.ReactNode }) {
    return (
      <QueryClientProvider client={queryClient}>
        <I18nProvider>
          <NotificationCenterProvider>{children}</NotificationCenterProvider>
        </I18nProvider>
      </QueryClientProvider>
    );
  };
}

describe("Notification Server State & Queries", () => {
  let queryClient: QueryClient;
  let getUnreadCountSpy: ReturnType<typeof vi.spyOn>;
  let listNotificationsSpy: ReturnType<typeof vi.spyOn>;
  let markReadSpy: ReturnType<typeof vi.spyOn>;
  let markAllReadSpy: ReturnType<typeof vi.spyOn>;
  let dismissSpy: ReturnType<typeof vi.spyOn>;
  let dismissAllSpy: ReturnType<typeof vi.spyOn>;
  let storageGetSpy: ReturnType<typeof vi.spyOn>;
  let storageSetSpy: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    localStorage.clear();
    queryClient = createTestQueryClient();
    storageGetSpy = vi.spyOn(Storage.prototype, "getItem");
    storageSetSpy = vi.spyOn(Storage.prototype, "setItem");

    getUnreadCountSpy = vi.spyOn(api, "getUnreadCount").mockResolvedValue({ count: 3 });
    listNotificationsSpy = vi.spyOn(api, "listNotifications").mockResolvedValue({
      items: [sampleNotification, sampleNotification2],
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

  describe("Query timing, polling, and legacy storage absence", () => {
    it("polls unread count at 60s without polling list and never touches notification localStorage", async () => {
      vi.useFakeTimers();

      const { result } = renderHook(() => useUnreadNotificationCount(), {
        wrapper: ({ children }) => (
          <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
        ),
      });

      await act(async () => {
        await Promise.resolve();
      });

      expect(getUnreadCountSpy).toHaveBeenCalledTimes(1);
      expect(listNotificationsSpy).not.toHaveBeenCalled();
      expect(storageGetSpy).not.toHaveBeenCalledWith("kakeibo_in_app_notifications");
      expect(storageSetSpy).not.toHaveBeenCalledWith("kakeibo_in_app_notifications", expect.anything());

      // Advance by 60 seconds
      await act(async () => {
        vi.advanceTimersByTime(60_000);
      });

      expect(getUnreadCountSpy).toHaveBeenCalledTimes(2);
      expect(listNotificationsSpy).not.toHaveBeenCalled();

      vi.useRealTimers();
    });

    it("fetches notification list only when enabled (drawer opens)", async () => {
      const { result, rerender } = renderHook(
        ({ enabled }) => useNotifications("ALL", enabled),
        {
          initialProps: { enabled: false },
          wrapper: ({ children }) => (
            <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
          ),
        },
      );

      expect(listNotificationsSpy).not.toHaveBeenCalled();
      expect(result.current.data).toBeUndefined();

      // Enable query (open drawer)
      rerender({ enabled: true });

      await waitFor(() => {
        expect(result.current.isSuccess).toBe(true);
      });

      expect(listNotificationsSpy).toHaveBeenCalledWith({
        page: 0,
        size: 20,
        filter: "ALL",
      });
      expect(result.current.data?.pages[0].items).toHaveLength(2);
    });
  });

  describe("Optimistic mutations and rollback", () => {
    beforeEach(() => {
      // Seed query cache with initial count and list
      queryClient.setQueryData<UnreadCount>(notificationKeys.unreadCount(), { count: 2 });
      queryClient.setQueryData(notificationKeys.list("ALL"), {
        pages: [
          {
            items: [{ ...sampleNotification }, { ...sampleNotification2 }],
            page: 0,
            size: 20,
            total: 2,
          },
        ],
        pageParams: [0],
      });
    });

    it("optimistically marks a single notification as read and rolls back on error", async () => {
      let rejectMutation!: (err: Error) => void;
      markReadSpy.mockImplementationOnce(
        () =>
          new Promise((_, reject) => {
            rejectMutation = reject;
          }),
      );

      const { result } = renderHook(() => useMarkNotificationAsReadMutation(), {
        wrapper: ({ children }) => (
          <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
        ),
      });

      // Trigger mutation
      await act(async () => {
        result.current.mutate(sampleNotification.id);
      });

      // Optimistic update: count decremented to 1, item marked read
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(1);
      const listData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(listData?.pages[0].items.find((i) => i.id === sampleNotification.id)?.read).toBe(true);

      // Simulate failure
      await act(async () => {
        rejectMutation(new Error("Network failure"));
      });

      // Rollback: count back to 2, item read is false
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(2);
      const rolledBackList = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(
        rolledBackList?.pages[0].items.find((i) => i.id === sampleNotification.id)?.read,
      ).toBe(false);
    });

    it("optimistically marks all notifications as read and settles by invalidating unread count", async () => {
      const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");

      const { result } = renderHook(() => useMarkAllNotificationsAsReadMutation(), {
        wrapper: ({ children }) => (
          <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
        ),
      });

      await act(async () => {
        result.current.mutate();
      });

      // Optimistic update: count is 0, all items read: true
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(0);
      const listData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(listData?.pages[0].items.every((i) => i.read)).toBe(true);

      await waitFor(() => {
        expect(result.current.isSuccess).toBe(true);
      });

      expect(invalidateSpy).toHaveBeenCalledWith({
        queryKey: notificationKeys.unreadCount(),
      });
    });

    it("optimistically dismisses a notification and rolls back on error", async () => {
      let rejectMutation!: (err: Error) => void;
      dismissSpy.mockImplementationOnce(
        () =>
          new Promise((_, reject) => {
            rejectMutation = reject;
          }),
      );

      const { result } = renderHook(() => useDismissNotificationMutation(), {
        wrapper: ({ children }) => (
          <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
        ),
      });

      await act(async () => {
        result.current.mutate(sampleNotification.id);
      });

      // Optimistic update: count is 1, item removed from list
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(1);
      const listData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(listData?.pages[0].items.find((i) => i.id === sampleNotification.id)).toBeUndefined();
      expect(listData?.pages[0].items).toHaveLength(1);
      expect(listData?.pages[0].total).toBe(1);

      // Simulate failure
      await act(async () => {
        rejectMutation(new Error("Dismiss failed"));
      });

      // Rollback: count back to 2, item restored
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(2);
      const rolledBackList = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(rolledBackList?.pages[0].items).toHaveLength(2);
      expect(rolledBackList?.pages[0].total).toBe(2);
    });

    it("optimistically dismisses all notifications and settles by invalidating unread count", async () => {
      const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");

      const { result } = renderHook(() => useDismissAllNotificationsMutation(), {
        wrapper: ({ children }) => (
          <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
        ),
      });

      await act(async () => {
        result.current.mutate();
      });

      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(0);
      const listData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(listData?.pages[0].items).toHaveLength(0);
      expect(listData?.pages[0].total).toBe(0);

      await waitFor(() => {
        expect(result.current.isSuccess).toBe(true);
      });

      expect(invalidateSpy).toHaveBeenCalledWith({
        queryKey: notificationKeys.unreadCount(),
      });
    });
  });

  describe("NotificationCenterProvider integration", () => {
    it("provides unread count from server state and exposes drawer toggle without mock data", async () => {
      getUnreadCountSpy.mockResolvedValue({ count: 5 });

      function TestConsumer() {
        const { unreadCount, isOpen, toggleOpen } = useNotificationCenter();
        return (
          <div>
            <span data-testid="unread-count">{unreadCount}</span>
            <span data-testid="is-open">{isOpen ? "open" : "closed"}</span>
            <button type="button" onClick={toggleOpen}>
              Toggle
            </button>
          </div>
        );
      }

      render(<TestConsumer />, { wrapper: createWrapper(queryClient) });

      await waitFor(() => {
        expect(screen.getByTestId("unread-count").textContent).toBe("5");
      });
      expect(screen.getByTestId("is-open").textContent).toBe("closed");

      const user = userEvent.setup();
      await user.click(screen.getByRole("button", { name: "Toggle" }));
      expect(screen.getByTestId("is-open").textContent).toBe("open");
    });
  });
});
