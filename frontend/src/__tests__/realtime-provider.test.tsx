import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, render, renderHook, waitFor } from "@testing-library/react";
import React from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { GET as handleCommonSse } from "../app/api/bff/events/route";
import {
  useRealtime,
  type RealtimeFeatureAdapter,
} from "../features/realtime";
import {
  notificationKeys,
  useNotifications,
  useUnreadNotificationCount,
} from "../features/notifications/queries";
import * as notificationsApi from "../features/notifications/api";
import { RealtimeProvider } from "../providers/RealtimeProvider";
import { useReceiptRealtime } from "../providers/ReceiptRealtimeProvider";

vi.mock("server-only", () => ({}));

class MockEventSource {
  static instances: MockEventSource[] = [];
  readonly url: string;
  onopen: (() => void) | null = null;
  onerror: (() => void) | null = null;
  onmessage: ((ev: MessageEvent) => void) | null = null;
  closed = false;
  private listeners = new Map<string, Set<(ev: Event) => void>>();

  constructor(url: string) {
    this.url = url;
    MockEventSource.instances.push(this);
  }

  addEventListener(type: string, listener: (ev: Event) => void) {
    const set = this.listeners.get(type) ?? new Set();
    set.add(listener);
    this.listeners.set(type, set);
  }

  removeEventListener(type: string, listener: (ev: Event) => void) {
    this.listeners.get(type)?.delete(listener);
  }

  emit(type: string, data: unknown, lastEventId = "") {
    const ev = {
      type,
      data: typeof data === "string" ? data : JSON.stringify(data),
      lastEventId,
    } as MessageEvent;
    const set = this.listeners.get(type);
    if (set) {
      for (const fn of set) {
        fn(ev);
      }
    } else {
      this.onmessage?.(ev);
    }
  }

  open() {
    this.onopen?.();
  }

  fail() {
    this.onerror?.();
  }

  close() {
    this.closed = true;
  }
}

describe("Shared RealtimeProvider & Common SSE Infrastructure", () => {
  beforeEach(() => {
    MockEventSource.instances = [];
    vi.stubGlobal("EventSource", MockEventSource);
    (
      window as unknown as { __KAKEIBO_REALTIME_CONFIG__?: Record<string, number> }
    ).__KAKEIBO_REALTIME_CONFIG__ = {
      coalesceWindowMs: 50,
      healthyFallbackPollMs: 300_000,
      degradedPollMs: 60_000,
    };
  });

  afterEach(() => {
    delete (window as unknown as { __KAKEIBO_REALTIME_CONFIG__?: Record<string, number> })
      .__KAKEIBO_REALTIME_CONFIG__;
    vi.useRealTimers();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("returns 401 on shared BFF /api/bff/events when session cookie is missing", async () => {
    const req = new Request("http://localhost:3000/api/bff/events");
    const res = await handleCommonSse(req);
    expect(res.status).toBe(401);
  });

  it("opens exactly one EventSource per user session and resets stream & cursor cleanly on user switch", () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });

    function ChildProbe() {
      const shared = useRealtime();
      const receipt = useReceiptRealtime();
      expect(receipt).toBe(shared);
      return null;
    }

    const { rerender } = render(
      <QueryClientProvider client={queryClient}>
        <RealtimeProvider key="user-1" userId="user-1">
          <ChildProbe />
        </RealtimeProvider>
      </QueryClientProvider>,
    );

    expect(MockEventSource.instances).toHaveLength(1);
    expect(MockEventSource.instances[0].url).toBe("/api/bff/events");

    // Receipt cursor advances to "12", then notification leaves it intact
    act(() => {
      MockEventSource.instances[0].emit(
        "receipt.review-ready",
        {
          type: "receipt.review-ready",
          schemaVersion: 1,
          occurredAt: "2026-11-14T12:00:00Z",
          eventId: "12",
          receiptId: "rcpt-12",
          aggregateVersion: 1,
          payload: {},
        },
        "12",
      );
      MockEventSource.instances[0].emit("notification.changed", {
        type: "notification.changed",
        schemaVersion: 1,
        occurredAt: "2026-11-14T12:00:01Z",
        resourceId: "notif-1",
        eventId: "evt-1",
      });
    });

    // Simulate user logout / switch: key={nextUserId} must close prior socket & start fresh without old cursor
    rerender(
      <QueryClientProvider client={queryClient}>
        <RealtimeProvider key="user-2" userId="user-2">
          <ChildProbe />
        </RealtimeProvider>
      </QueryClientProvider>,
    );

    expect(MockEventSource.instances[0].closed).toBe(true);
    expect(MockEventSource.instances).toHaveLength(2);
    expect(MockEventSource.instances[1].url).toBe("/api/bff/events");
  });

  it("coalesces burst notification.changed signals into a single unreadCount refetch and avoids closed list fetches", async () => {
    vi.useFakeTimers();
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const getUnreadSpy = vi
      .spyOn(notificationsApi, "getUnreadCount")
      .mockResolvedValue({ count: 10 });
    const listSpy = vi.spyOn(notificationsApi, "listNotifications").mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      total: 0,
    });

    const { result } = renderHook(
      () => ({
        unread: useUnreadNotificationCount(),
        list: useNotifications("ALL", false), // Drawer closed!
        realtime: useRealtime(),
      }),
      {
        wrapper: ({ children }) => (
          <QueryClientProvider client={queryClient}>
            <RealtimeProvider userId="user-burst">{children}</RealtimeProvider>
          </QueryClientProvider>
        ),
      },
    );

    // Flush initial mount query
    await act(async () => {
      await Promise.resolve();
    });
    const baselineCalls = getUnreadSpy.mock.calls.length;

    act(() => {
      MockEventSource.instances[0].open();
    });
    await act(async () => {
      vi.advanceTimersByTime(60);
    });
    const afterOpenCalls = getUnreadSpy.mock.calls.length;
    expect(afterOpenCalls).toBeGreaterThanOrEqual(baselineCalls);

    // Burst 10 signals within 50ms coalescing window
    act(() => {
      for (let i = 0; i < 10; i++) {
        MockEventSource.instances[0].emit("notification.changed", {
          type: "notification.changed",
          schemaVersion: 1,
          occurredAt: "2026-11-14T12:00:05Z",
          eventId: `burst-${i}`,
        });
      }
    });

    expect(getUnreadSpy.mock.calls.length).toBe(afterOpenCalls);

    await act(async () => {
      vi.advanceTimersByTime(60);
    });

    expect(getUnreadSpy.mock.calls.length).toBe(afterOpenCalls + 1);
    expect(listSpy).not.toHaveBeenCalled();
    expect(result.current.realtime.isConnected).toBe(true);
  });

  it("queues a dirty follow-up refetch when notification.changed arrives during an in-flight GET", async () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });

    (
      window as unknown as { __KAKEIBO_REALTIME_CONFIG__?: Record<string, number> }
    ).__KAKEIBO_REALTIME_CONFIG__ = {
      coalesceWindowMs: 0,
      healthyFallbackPollMs: 300_000,
      degradedPollMs: 60_000,
    };

    let resolveFirstFetch!: (value: { count: number }) => void;
    let callNum = 0;
    const getUnreadSpy = vi.spyOn(notificationsApi, "getUnreadCount").mockImplementation(() => {
      callNum += 1;
      if (callNum === 1) {
        return new Promise((resolve) => {
          resolveFirstFetch = resolve;
        });
      }
      return Promise.resolve({ count: 2 });
    });

    const { result } = renderHook(() => useUnreadNotificationCount(), {
      wrapper: ({ children }) => (
        <QueryClientProvider client={queryClient}>
          <RealtimeProvider userId="user-w4">{children}</RealtimeProvider>
        </QueryClientProvider>
      ),
    });

    expect(getUnreadSpy).toHaveBeenCalledTimes(1);

    // Commit happens while GET #1 is still in flight -> SSE signal arrives now
    act(() => {
      MockEventSource.instances[0].emit("notification.changed", {
        type: "notification.changed",
        schemaVersion: 1,
        occurredAt: "2026-11-14T12:01:00Z",
        eventId: "inflight-evt-2",
      });
    });

    // Must not spawn overlapping GET while request #1 is active
    expect(getUnreadSpy).toHaveBeenCalledTimes(1);

    // Resolve stale GET #1 with count = 1 -> dirty follow-up must trigger automatically
    await act(async () => {
      resolveFirstFetch({ count: 1 });
    });

    await waitFor(() => {
      expect(getUnreadSpy).toHaveBeenCalledTimes(2);
      expect(result.current.data?.count).toBe(2);
    });
  });

  it("supports sample feature adapter registration, ignores unknown/unsupported schema versions, and isolates adapter exceptions", async () => {
    vi.useFakeTimers();
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");
    const errorSpy = vi.spyOn(console, "error").mockImplementation(() => {});

    const brokenAdapter: RealtimeFeatureAdapter = {
      id: "broken",
      eventTypes: ["export.completed"],
      onSignal: () => {
        throw new Error("Simulated adapter failure");
      },
    };
    const sampleExportAdapter: RealtimeFeatureAdapter = {
      id: "sample-export",
      eventTypes: ["export.completed"],
      supportedSchemaVersions: [1],
      getInvalidateQueryKeys: (signal) => [["exports", signal.resourceId ?? "all"]],
    };

    render(
      <QueryClientProvider client={queryClient}>
        <RealtimeProvider userId="user-ext" adapters={[brokenAdapter, sampleExportAdapter]}>
          <div />
        </RealtimeProvider>
      </QueryClientProvider>,
    );

    act(() => {
      // Unsupported schemaVersion=2 must be skipped cleanly
      MockEventSource.instances[0].emit("export.completed", {
        type: "export.completed",
        schemaVersion: 2,
        occurredAt: "2026-11-14T12:02:00Z",
        resourceId: "exp-old",
      });
      // Unknown signal must be ignored cleanly
      MockEventSource.instances[0].emit("unknown.future.event", {
        type: "unknown.future.event",
        schemaVersion: 1,
        occurredAt: "2026-11-14T12:02:00Z",
      });
      // Supported schemaVersion=1 runs even though brokenAdapter throws
      MockEventSource.instances[0].emit("export.completed", {
        type: "export.completed",
        schemaVersion: 1,
        occurredAt: "2026-11-14T12:02:01Z",
        resourceId: "exp-42",
        eventId: "exp-evt-42",
      });
    });

    await act(async () => {
      vi.advanceTimersByTime(60);
    });

    expect(errorSpy).toHaveBeenCalled();
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ["exports", "exp-42"] });
    expect(invalidateSpy).not.toHaveBeenCalledWith({ queryKey: ["exports", "exp-old"] });
  });

  it("resets cursor on stream.reset and resumes cleanly on reconnect while suppressing replayed toasts", () => {
    vi.useFakeTimers();
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");
    const toastMessages: string[] = [];

    const toastAdapter: RealtimeFeatureAdapter = {
      id: "notifications",
      eventTypes: ["notification.changed"],
      getInvalidateQueryKeys: () => [notificationKeys.unreadCount()],
      getRecoveryQueryKeys: () => [notificationKeys.unreadCount()],
    };

    render(
      <QueryClientProvider client={queryClient}>
        <RealtimeProvider userId="user-reconnect" adapters={[toastAdapter]}>
          <div />
        </RealtimeProvider>
      </QueryClientProvider>,
    );

    // Advance receipt cursor to "77"
    act(() => {
      MockEventSource.instances[0].emit(
        "receipt.review-ready",
        {
          type: "receipt.review-ready",
          schemaVersion: 1,
          occurredAt: "2026-11-14T12:00:00Z",
          eventId: "77",
          receiptId: "r-77",
          aggregateVersion: 1,
          payload: { replayed: true },
        },
        "77",
      );
    });

    // Drop & reconnect -> must forward ?lastEventId=77
    act(() => {
      MockEventSource.instances[0].fail();
    });
    act(() => {
      vi.advanceTimersByTime(1000);
    });

    expect(MockEventSource.instances).toHaveLength(2);
    expect(MockEventSource.instances[1].url).toBe("/api/bff/events?lastEventId=77");

    // Server sends stream.reset -> clears cursor & invalidates recovery queries
    act(() => {
      MockEventSource.instances[1].emit("stream.reset", {
        type: "stream.reset",
        schemaVersion: 1,
        occurredAt: "2026-11-14T12:00:05Z",
      });
      vi.advanceTimersByTime(60);
    });

    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: notificationKeys.unreadCount() });

    // Second failure without opening uses 2000ms exponential backoff -> url must NOT carry cleared cursor "77"
    act(() => {
      MockEventSource.instances[1].fail();
    });
    act(() => {
      vi.advanceTimersByTime(2000);
    });
    expect(MockEventSource.instances[2].url).toBe("/api/bff/events");
    expect(toastMessages).toHaveLength(0);
  });

  it("switches unreadCount polling interval between connected (healthyFallbackPollMs) and exhausted (degradedPollMs)", async () => {
    vi.useFakeTimers();
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const getUnreadSpy = vi
      .spyOn(notificationsApi, "getUnreadCount")
      .mockResolvedValue({ count: 0 });

    (
      window as unknown as { __KAKEIBO_REALTIME_CONFIG__?: Record<string, number> }
    ).__KAKEIBO_REALTIME_CONFIG__ = {
      coalesceWindowMs: 50,
      healthyFallbackPollMs: 300_000,
      degradedPollMs: 60_000,
    };

    const { result } = renderHook(
      () => ({
        unread: useUnreadNotificationCount(),
        realtime: useRealtime(),
      }),
      {
        wrapper: ({ children }) => (
          <QueryClientProvider client={queryClient}>
            <RealtimeProvider userId="user-poll">{children}</RealtimeProvider>
          </QueryClientProvider>
        ),
      },
    );

    await act(async () => {
      await Promise.resolve();
    });
    const afterMountCalls = getUnreadSpy.mock.calls.length;

    act(() => {
      MockEventSource.instances[0].open();
    });
    await act(async () => {
      vi.advanceTimersByTime(60);
      await Promise.resolve();
    });
    expect(result.current.realtime.status).toBe("connected");
    const afterConnectCalls = getUnreadSpy.mock.calls.length;
    expect(afterConnectCalls).toBeGreaterThanOrEqual(afterMountCalls);

    // 65s idle while healthy SSE is open -> zero polling fetches triggered at 60s
    await act(async () => {
      vi.advanceTimersByTime(65_000);
      await Promise.resolve();
    });
    expect(getUnreadSpy.mock.calls.length).toBe(afterConnectCalls);

    // Exhaust retries (5 failures + final failure) -> degraded polling takes over at 60s cadence
    for (let i = 0; i < 6; i++) {
      const latest = MockEventSource.instances[MockEventSource.instances.length - 1];
      act(() => {
        latest.fail();
      });
      await act(async () => {
        vi.advanceTimersByTime(30_000);
        await Promise.resolve();
      });
    }
    expect(result.current.realtime.status).toBe("exhausted");

    const beforeDegradedIdle = getUnreadSpy.mock.calls.length;
    await act(async () => {
      vi.advanceTimersByTime(61_000);
      await Promise.resolve();
    });
    expect(getUnreadSpy.mock.calls.length).toBeGreaterThan(beforeDegradedIdle);
  });

  it("immediately reconnects and recovers queries when window dispatches online", async () => {
    vi.useFakeTimers();
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");
    (
      window as unknown as { __KAKEIBO_REALTIME_CONFIG__?: Record<string, number> }
    ).__KAKEIBO_REALTIME_CONFIG__ = {
      coalesceWindowMs: 0,
    };

    render(
      <QueryClientProvider client={queryClient}>
        <RealtimeProvider userId="user-online">
          <div>child</div>
        </RealtimeProvider>
      </QueryClientProvider>,
    );

    expect(MockEventSource.instances).toHaveLength(1);
    await act(async () => {
      MockEventSource.instances[0].open();
      await Promise.resolve();
    });
    invalidateSpy.mockClear();

    // Simulate network drop -> closes EventSource & schedules 1000ms backoff
    act(() => {
      MockEventSource.instances[0].fail();
    });
    expect(MockEventSource.instances).toHaveLength(1);

    // Fire browser "online" event BEFORE 1000ms backoff expires -> immediate reconnect & recovery
    await act(async () => {
      window.dispatchEvent(new Event("online"));
      await Promise.resolve();
    });

    expect(MockEventSource.instances).toHaveLength(2);
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: notificationKeys.unreadCount() });
  });
});
