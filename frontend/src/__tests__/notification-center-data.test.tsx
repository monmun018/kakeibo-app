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

const sampleNotification3: Notification = {
  id: "01918a2e-4b45-7281-9b12-333333333333",
  type: "EXPORT_COMPLETED",
  category: "EXPORT",
  priority: "LOW",
  contentParams: { exportJobId: "job-1" },
  actionType: "VIEW_EXPORT_JOB",
  actionParams: { exportJobId: "job-1" },
  createdAt: "2026-08-30T00:10:00Z",
  read: true,
};

const sampleNotification4: Notification = {
  id: "01918a2e-4b45-7281-9b12-444444444444",
  type: "MAIL_IMPORT_READY_FOR_REVIEW",
  category: "MAIL_IMPORT",
  priority: "MEDIUM",
  contentParams: { importCandidateId: "cand-1" },
  actionType: "REVIEW_MAIL_IMPORT",
  actionParams: { importCandidateId: "cand-1" },
  createdAt: "2026-08-30T00:15:00Z",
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

  describe("Query client resolution", () => {
    it("throws when rendered outside QueryClientProvider without custom client", () => {
      expect(() => renderHook(() => useUnreadNotificationCount())).toThrow(
        /No QueryClient set, use QueryClientProvider to set one/,
      );
    });

    it("unconditionally resolves passed custom client", () => {
      const { result } = renderHook(() => useUnreadNotificationCount(queryClient));
      expect(result.current).toBeDefined();
    });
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

  describe("Optimistic mutations and rollback across multiple filters and pages", () => {
    beforeEach(() => {
      // Seed multi-filter, multi-page query caches
      queryClient.setQueryData<UnreadCount>(notificationKeys.unreadCount(), { count: 3 });

      // ALL cache: 2 pages (total: 4)
      queryClient.setQueryData(notificationKeys.list("ALL"), {
        pages: [
          {
            items: [{ ...sampleNotification }, { ...sampleNotification2 }],
            page: 0,
            size: 2,
            total: 4,
          },
          {
            items: [{ ...sampleNotification3 }, { ...sampleNotification4 }],
            page: 1,
            size: 2,
            total: 4,
          },
        ],
        pageParams: [0, 1],
      });

      // UNREAD cache: 2 pages (total: 3)
      queryClient.setQueryData(notificationKeys.list("UNREAD"), {
        pages: [
          {
            items: [{ ...sampleNotification }, { ...sampleNotification2 }],
            page: 0,
            size: 2,
            total: 3,
          },
          {
            items: [{ ...sampleNotification4 }],
            page: 1,
            size: 2,
            total: 3,
          },
        ],
        pageParams: [0, 1],
      });

      // ALERTS cache: 1 page (total: 1)
      queryClient.setQueryData(notificationKeys.list("ALERTS"), {
        pages: [
          {
            items: [{ ...sampleNotification2 }],
            page: 0,
            size: 2,
            total: 1,
          },
        ],
        pageParams: [0],
      });
    });

    it("marking an unread alert notification as read removes it from UNREAD list and updates ALL/ALERTS rows with rollback", async () => {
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

      // Mutate sampleNotification2 (unread alert item)
      await act(async () => {
        result.current.mutate(sampleNotification2.id);
      });

      // Optimistic assertions:
      // 1. Unread count decremented to 2
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(2);

      // 2. ALL cache: item updated to read: true, totals remain 4 across all pages
      const allData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(allData?.pages[0].items.find((i) => i.id === sampleNotification2.id)?.read).toBe(true);
      expect(allData?.pages[0].total).toBe(4);
      expect(allData?.pages[1].total).toBe(4);

      // 3. UNREAD cache: item removed from page 0 items, total decremented to 2 across ALL pages
      const unreadData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("UNREAD"),
      );
      expect(unreadData?.pages[0].items.find((i) => i.id === sampleNotification2.id)).toBeUndefined();
      expect(unreadData?.pages[0].items).toHaveLength(1);
      expect(unreadData?.pages[0].total).toBe(2);
      expect(unreadData?.pages[1].total).toBe(2);

      // 4. ALERTS cache: item updated to read: true, total remains 1
      const alertsData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALERTS"),
      );
      expect(alertsData?.pages[0].items.find((i) => i.id === sampleNotification2.id)?.read).toBe(true);
      expect(alertsData?.pages[0].total).toBe(1);

      // Simulate failure -> Rollback
      await act(async () => {
        rejectMutation(new Error("Mark read failed"));
      });

      // Assert rollback restores unread count and all multi-filter, multi-page caches exactly
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(3);

      const rolledBackAll = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(rolledBackAll?.pages[0].items.find((i) => i.id === sampleNotification2.id)?.read).toBe(false);
      expect(rolledBackAll?.pages[0].total).toBe(4);
      expect(rolledBackAll?.pages[1].total).toBe(4);

      const rolledBackUnread = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("UNREAD"),
      );
      expect(rolledBackUnread?.pages[0].items.find((i) => i.id === sampleNotification2.id)).toBeDefined();
      expect(rolledBackUnread?.pages[0].items).toHaveLength(2);
      expect(rolledBackUnread?.pages[0].total).toBe(3);
      expect(rolledBackUnread?.pages[1].total).toBe(3);

      const rolledBackAlerts = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALERTS"),
      );
      expect(rolledBackAlerts?.pages[0].items.find((i) => i.id === sampleNotification2.id)?.read).toBe(false);
      expect(rolledBackAlerts?.pages[0].total).toBe(1);
    });

    it("marking all notifications as read empties UNREAD caches, marks ALL/ALERTS items read, and rolls back on error", async () => {
      let rejectMutation!: (err: Error) => void;
      markAllReadSpy.mockImplementationOnce(
        () =>
          new Promise((_, reject) => {
            rejectMutation = reject;
          }),
      );

      const { result } = renderHook(() => useMarkAllNotificationsAsReadMutation(), {
        wrapper: ({ children }) => (
          <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
        ),
      });

      await act(async () => {
        result.current.mutate();
      });

      // Optimistic assertions:
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(0);

      const allData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(allData?.pages[0].items.every((i) => i.read)).toBe(true);
      expect(allData?.pages[1].items.every((i) => i.read)).toBe(true);
      expect(allData?.pages[0].total).toBe(4);
      expect(allData?.pages[1].total).toBe(4);

      const unreadData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("UNREAD"),
      );
      expect(unreadData?.pages[0].items).toHaveLength(0);
      expect(unreadData?.pages[1].items).toHaveLength(0);
      expect(unreadData?.pages[0].total).toBe(0);
      expect(unreadData?.pages[1].total).toBe(0);

      const alertsData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALERTS"),
      );
      expect(alertsData?.pages[0].items.every((i) => i.read)).toBe(true);
      expect(alertsData?.pages[0].total).toBe(1);

      // Simulate failure -> Rollback
      await act(async () => {
        rejectMutation(new Error("Mark all read failed"));
      });

      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(3);

      const rolledBackUnread = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("UNREAD"),
      );
      expect(rolledBackUnread?.pages[0].items).toHaveLength(2);
      expect(rolledBackUnread?.pages[1].items).toHaveLength(1);
      expect(rolledBackUnread?.pages[0].total).toBe(3);
      expect(rolledBackUnread?.pages[1].total).toBe(3);
    });

    it("dismissing a notification decrements shared total consistently across all cached pages in the list and rolls back on error", async () => {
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

      // Dismiss sampleNotification (on page 0 of ALL and UNREAD, not in ALERTS)
      await act(async () => {
        result.current.mutate(sampleNotification.id);
      });

      // Optimistic assertions:
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(2);

      // ALL cache: item removed from page 0, both page 0 and page 1 have total = 3
      const allData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(allData?.pages[0].items.find((i) => i.id === sampleNotification.id)).toBeUndefined();
      expect(allData?.pages[0].items).toHaveLength(1);
      expect(allData?.pages[0].total).toBe(3);
      expect(allData?.pages[1].total).toBe(3);

      // UNREAD cache: item removed from page 0, both page 0 and page 1 have total = 2
      const unreadData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("UNREAD"),
      );
      expect(unreadData?.pages[0].items.find((i) => i.id === sampleNotification.id)).toBeUndefined();
      expect(unreadData?.pages[0].items).toHaveLength(1);
      expect(unreadData?.pages[0].total).toBe(2);
      expect(unreadData?.pages[1].total).toBe(2);

      // ALERTS cache: item was not in ALERTS, total remains 1
      const alertsData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALERTS"),
      );
      expect(alertsData?.pages[0].total).toBe(1);

      // Simulate failure -> Rollback
      await act(async () => {
        rejectMutation(new Error("Dismiss failed"));
      });

      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(3);

      const rolledBackAll = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(rolledBackAll?.pages[0].items.find((i) => i.id === sampleNotification.id)).toBeDefined();
      expect(rolledBackAll?.pages[0].items).toHaveLength(2);
      expect(rolledBackAll?.pages[0].total).toBe(4);
      expect(rolledBackAll?.pages[1].total).toBe(4);

      const rolledBackUnread = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("UNREAD"),
      );
      expect(rolledBackUnread?.pages[0].items.find((i) => i.id === sampleNotification.id)).toBeDefined();
      expect(rolledBackUnread?.pages[0].items).toHaveLength(2);
      expect(rolledBackUnread?.pages[0].total).toBe(3);
      expect(rolledBackUnread?.pages[1].total).toBe(3);
    });

    it("dismissing all notifications clears all pages and totals across all filter caches and rolls back on error", async () => {
      let rejectMutation!: (err: Error) => void;
      dismissAllSpy.mockImplementationOnce(
        () =>
          new Promise((_, reject) => {
            rejectMutation = reject;
          }),
      );

      const { result } = renderHook(() => useDismissAllNotificationsMutation(), {
        wrapper: ({ children }) => (
          <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
        ),
      });

      await act(async () => {
        result.current.mutate();
      });

      // Optimistic assertions:
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(0);

      const allData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(allData?.pages[0].items).toHaveLength(0);
      expect(allData?.pages[1].items).toHaveLength(0);
      expect(allData?.pages[0].total).toBe(0);
      expect(allData?.pages[1].total).toBe(0);

      const unreadData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("UNREAD"),
      );
      expect(unreadData?.pages[0].items).toHaveLength(0);
      expect(unreadData?.pages[1].items).toHaveLength(0);
      expect(unreadData?.pages[0].total).toBe(0);
      expect(unreadData?.pages[1].total).toBe(0);

      const alertsData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALERTS"),
      );
      expect(alertsData?.pages[0].items).toHaveLength(0);
      expect(alertsData?.pages[0].total).toBe(0);

      // Simulate failure -> Rollback
      await act(async () => {
        rejectMutation(new Error("Dismiss all failed"));
      });

      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(3);

      const rolledBackAll = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(rolledBackAll?.pages[0].items).toHaveLength(2);
      expect(rolledBackAll?.pages[1].items).toHaveLength(2);
      expect(rolledBackAll?.pages[0].total).toBe(4);
      expect(rolledBackAll?.pages[1].total).toBe(4);
    });

    it("dismissing a budget or high-priority alert absent from loaded ALERTS items decrements ALERTS total across all pages and rolls back on error", async () => {
      let rejectMutation!: (err: Error) => void;
      dismissSpy.mockImplementationOnce(
        () =>
          new Promise((_, reject) => {
            rejectMutation = reject;
          }),
      );

      const otherAlert: Notification = {
        id: "01918a2e-4b45-7281-9b12-555555555555",
        type: "BUDGET_THRESHOLD_REACHED",
        category: "BUDGET",
        priority: "HIGH",
        contentParams: {},
        actionType: "VIEW_BUDGET",
        actionParams: {},
        createdAt: "2026-08-30T00:20:00Z",
        read: false,
      };

      queryClient.setQueryData(notificationKeys.list("ALERTS"), {
        pages: [
          {
            items: [otherAlert],
            page: 0,
            size: 2,
            total: 5,
          },
          {
            items: [],
            page: 1,
            size: 2,
            total: 5,
          },
        ],
        pageParams: [0, 1],
      });

      const { result } = renderHook(() => useDismissNotificationMutation(), {
        wrapper: ({ children }) => (
          <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
        ),
      });

      // Dismiss sampleNotification2 (BUDGET / HIGH alert present in ALL and UNREAD, absent from ALERTS items)
      await act(async () => {
        result.current.mutate(sampleNotification2.id);
      });

      // 1. Unread count decremented
      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(2);

      // 2. ALL cache: item removed, total decremented across all pages
      const allData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(allData?.pages[0].items.find((i) => i.id === sampleNotification2.id)).toBeUndefined();
      expect(allData?.pages[0].total).toBe(3);
      expect(allData?.pages[1].total).toBe(3);

      // 3. UNREAD cache: item removed, total decremented across all pages
      const unreadData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("UNREAD"),
      );
      expect(unreadData?.pages[0].items.find((i) => i.id === sampleNotification2.id)).toBeUndefined();
      expect(unreadData?.pages[0].total).toBe(2);
      expect(unreadData?.pages[1].total).toBe(2);

      // 4. ALERTS cache: sampleNotification2 was absent from loaded items, but since it is an alert in ALL, ALERTS total MUST be decremented to 4 across every page
      const alertsData = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALERTS"),
      );
      expect(alertsData?.pages[0].items).toHaveLength(1);
      expect(alertsData?.pages[0].items[0].id).toBe(otherAlert.id);
      expect(alertsData?.pages[0].total).toBe(4);
      expect(alertsData?.pages[1].total).toBe(4);

      // 5. Rollback on error restores all caches and counts exactly
      await act(async () => {
        rejectMutation(new Error("Dismiss failed"));
      });

      expect(queryClient.getQueryData<UnreadCount>(notificationKeys.unreadCount())?.count).toBe(3);

      const rolledBackAlerts = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALERTS"),
      );
      expect(rolledBackAlerts?.pages[0].total).toBe(5);
      expect(rolledBackAlerts?.pages[1].total).toBe(5);

      const rolledBackAll = queryClient.getQueryData<{ pages: NotificationPage[] }>(
        notificationKeys.list("ALL"),
      );
      expect(rolledBackAll?.pages[0].items.find((i) => i.id === sampleNotification2.id)).toBeDefined();
      expect(rolledBackAll?.pages[0].total).toBe(4);
      expect(rolledBackAll?.pages[1].total).toBe(4);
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

    it("invalidates and refetches ALL list every time the drawer is opened even when data is fresh in cache", async () => {
      function TestConsumer() {
        const { isOpen, setIsOpen } = useNotificationCenter();
        return (
          <div>
            <span data-testid="is-open">{isOpen ? "open" : "closed"}</span>
            <button type="button" onClick={() => setIsOpen(true)}>
              Open
            </button>
            <button type="button" onClick={() => setIsOpen(false)}>
              Close
            </button>
          </div>
        );
      }

      // Set staleTime to 60s so cache data is treated as fresh
      queryClient.setDefaultOptions({
        queries: {
          staleTime: 60_000,
        },
      });

      // Pre-seed fresh cache data for ALL list
      queryClient.setQueryData(notificationKeys.list("ALL"), {
        pages: [
          {
            items: [sampleNotification],
            page: 0,
            size: 20,
            total: 1,
          },
        ],
        pageParams: [0],
      });

      render(<TestConsumer />, { wrapper: createWrapper(queryClient) });

      expect(listNotificationsSpy).toHaveBeenCalledTimes(0);

      const user = userEvent.setup();
      // First open: must fetch from server
      await user.click(screen.getByRole("button", { name: "Open" }));
      expect(screen.getByTestId("is-open").textContent).toBe("open");

      await waitFor(() => {
        expect(listNotificationsSpy).toHaveBeenCalledTimes(1);
      });

      // Close drawer
      await user.click(screen.getByRole("button", { name: "Close" }));
      expect(screen.getByTestId("is-open").textContent).toBe("closed");

      // Reopen drawer: must explicitly refetch from server even though data is fresh in cache
      await user.click(screen.getByRole("button", { name: "Open" }));
      expect(screen.getByTestId("is-open").textContent).toBe("open");

      await waitFor(() => {
        expect(listNotificationsSpy).toHaveBeenCalledTimes(2);
      });
    });

    it("performs one logical refresh per closed-to-open transition without duplicate Strict Mode side effects", async () => {
      const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");

      function StrictTestConsumer() {
        const { isOpen, setIsOpen } = useNotificationCenter();
        return (
          <div>
            <span data-testid="is-open">{isOpen ? "open" : "closed"}</span>
            <button type="button" onClick={() => setIsOpen((prev) => !prev)}>
              Toggle
            </button>
            <button type="button" onClick={() => setIsOpen(true)}>
              Open
            </button>
            <button type="button" onClick={() => setIsOpen(false)}>
              Close
            </button>
          </div>
        );
      }

      render(
        <React.StrictMode>
          <QueryClientProvider client={queryClient}>
            <I18nProvider>
              <NotificationCenterProvider>
                <StrictTestConsumer />
              </NotificationCenterProvider>
            </I18nProvider>
          </QueryClientProvider>
        </React.StrictMode>,
      );

      expect(invalidateSpy).not.toHaveBeenCalled();

      const user = userEvent.setup();

      // Open drawer (closed -> open)
      await user.click(screen.getByRole("button", { name: "Open" }));
      expect(screen.getByTestId("is-open").textContent).toBe("open");

      // In Strict Mode, updater functions run twice, but effect-driven invalidation must only run ONCE per transition
      expect(invalidateSpy).toHaveBeenCalledTimes(1);
      expect(invalidateSpy).toHaveBeenCalledWith({
        queryKey: notificationKeys.list("ALL"),
      });

      // Clicking Open again while already open should NOT trigger another invalidation
      await user.click(screen.getByRole("button", { name: "Open" }));
      expect(invalidateSpy).toHaveBeenCalledTimes(1);

      // Close drawer (open -> closed)
      await user.click(screen.getByRole("button", { name: "Close" }));
      expect(screen.getByTestId("is-open").textContent).toBe("closed");
      expect(invalidateSpy).toHaveBeenCalledTimes(1);

      // Reopen drawer (closed -> open transition)
      await user.click(screen.getByRole("button", { name: "Toggle" }));
      expect(screen.getByTestId("is-open").textContent).toBe("open");
      expect(invalidateSpy).toHaveBeenCalledTimes(2);
    });
  });
});
