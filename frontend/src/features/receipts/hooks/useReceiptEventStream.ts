"use client";

import { useRef, useCallback, useState, useSyncExternalStore } from "react";
import { useQueryClient } from "@tanstack/react-query";
import type { ReceiptStreamEvent } from "../model";
import { parseReceiptStreamEvent } from "../model";

export type ReceiptEventListener = (event: ReceiptStreamEvent) => void;

export type UseReceiptEventStreamOptions = {
  enabled?: boolean;
  onNotify?: (message: string, variant?: "success" | "info" | "error") => void;
};

function useSafeQueryClient() {
  try {
    return useQueryClient();
  } catch {
    return null;
  }
}

const MAX_SEEN_EVENTS = 200;

/**
 * Synchronizes real-time receipt events pushed from the SSE stream into TanStack Query caches
 * and alerts users upon readiness without full-page reloads.
 */
export function useReceiptEventStream(options: UseReceiptEventStreamOptions = {}) {
  const { enabled = true, onNotify } = options;
  const queryClient = useSafeQueryClient();
  const eventSourceRef = useRef<EventSource | null>(null);
  const [isConnected, setIsConnected] = useState(false);
  const listenersRef = useRef<Set<ReceiptEventListener>>(new Set());
  const seenEventsRef = useRef<Set<string>>(new Set());
  const seenOrderRef = useRef<string[]>([]);

  const lastEventIdRef = useRef<string | null>(null);

  const onNotifyRef = useRef(onNotify);
  onNotifyRef.current = onNotify;

  const subscribe = useCallback((listener: ReceiptEventListener) => {
    listenersRef.current.add(listener);
    return () => {
      listenersRef.current.delete(listener);
    };
  }, []);

  const handleIncomingEvent = useCallback(
    (event: ReceiptStreamEvent) => {
      const { type, receiptId, eventId } = event;

      // Track cursor position for seamless reconnection replay
      if (eventId) {
        lastEventIdRef.current = eventId;
      }

      // Event deduplication check using bounded memory set
      if (type !== "stream.reset") {
        const eventKey =
          event.eventId || `${event.type}:${event.receiptId || ""}:${event.aggregateVersion ?? ""}`;
        if (seenEventsRef.current.has(eventKey)) {
          return;
        }
        seenEventsRef.current.add(eventKey);
        seenOrderRef.current.push(eventKey);
        if (seenOrderRef.current.length > MAX_SEEN_EVENTS) {
          const oldest = seenOrderRef.current.shift();
          if (oldest) {
            seenEventsRef.current.delete(oldest);
          }
        }
      }

      if (type === "stream.reset") {
        lastEventIdRef.current = null;
        queryClient?.invalidateQueries({ queryKey: ["receipts"] });
      } else if (type === "receipt.review-ready") {
        queryClient?.setQueryData(["receipts", "list"], (old: any) => {
          if (!Array.isArray(old)) return old;
          return old.map((item: any) =>
            item.id === receiptId || item.receiptId === receiptId
              ? { ...item, status: "REVIEW_READY", receiptStatus: "REVIEW_READY" }
              : item,
          );
        });

        queryClient?.setQueriesData({ queryKey: ["receipts"] }, (old: any) => {
          if (!Array.isArray(old)) return old;
          return old.map((item: any) =>
            item.id === receiptId || item.receiptId === receiptId
              ? { ...item, status: "REVIEW_READY", receiptStatus: "REVIEW_READY" }
              : item,
          );
        });

        if (receiptId) {
          queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
          queryClient?.invalidateQueries({ queryKey: ["receipts", receiptId] });
        }

        onNotifyRef.current?.("Hóa đơn đã sẵn sàng để kiểm tra", "success");
      } else if (type === "receipt.posted") {
        queryClient?.setQueryData(["receipts", "list"], (old: any) => {
          if (!Array.isArray(old)) return old;
          return old.map((item: any) =>
            item.id === receiptId || item.receiptId === receiptId
              ? { ...item, status: "POSTED", receiptStatus: "POSTED" }
              : item,
          );
        });

        queryClient?.setQueriesData({ queryKey: ["receipts"] }, (old: any) => {
          if (!Array.isArray(old)) return old;
          return old.map((item: any) =>
            item.id === receiptId || item.receiptId === receiptId
              ? { ...item, status: "POSTED", receiptStatus: "POSTED" }
              : item,
          );
        });

        if (receiptId) {
          queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
        }

        onNotifyRef.current?.("Hóa đơn đã được ghi sổ thành công", "info");
      } else if (type === "receipt.failed") {
        queryClient?.setQueryData(["receipts", "list"], (old: any) => {
          if (!Array.isArray(old)) return old;
          return old.map((item: any) =>
            item.id === receiptId || item.receiptId === receiptId
              ? { ...item, status: "FAILED", receiptStatus: "FAILED" }
              : item,
          );
        });
        if (receiptId) {
          queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
        }

        const reason =
          (event.payload as any)?.reason || (event.payload as any)?.errorMessage;
        const msg = reason ? `Xử lý hóa đơn thất bại: ${reason}` : "Xử lý hóa đơn thất bại";
        onNotifyRef.current?.(msg, "error");
      } else if (type === "receipt.cancelled") {
        queryClient?.setQueryData(["receipts", "list"], (old: any) => {
          if (!Array.isArray(old)) return old;
          return old.map((item: any) =>
            item.id === receiptId || item.receiptId === receiptId
              ? { ...item, status: "CANCELLED", receiptStatus: "CANCELLED" }
              : item,
          );
        });
        if (receiptId) {
          queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
        }

        onNotifyRef.current?.("Hóa đơn đã bị hủy", "info");
      } else if (type === "draft.updated") {
        if (receiptId) {
          queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
          queryClient?.invalidateQueries({ queryKey: ["receipts", receiptId] });
        }
      }

      listenersRef.current.forEach((listener) => {
        try {
          listener(event);
        } catch (err) {
          console.error("Error in receipt stream subscriber:", err);
        }
      });
    },
    [queryClient],
  );

  const [reconnectTrigger, setReconnectTrigger] = useState(0);
  const [isExhausted, setIsExhausted] = useState(false);
  const retryCountRef = useRef(0);
  const reconnectTimeoutRef = useRef<NodeJS.Timeout | null>(null);

  const reconnect = useCallback(() => {
    retryCountRef.current = 0;
    setIsExhausted(false);
    if (reconnectTimeoutRef.current) {
      clearTimeout(reconnectTimeoutRef.current);
      reconnectTimeoutRef.current = null;
    }
    if (eventSourceRef.current) {
      eventSourceRef.current.close();
      eventSourceRef.current = null;
    }
    setReconnectTrigger((prev) => prev + 1);
  }, []);

  const subscribeEventStream = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (!enabled || typeof window === "undefined" || typeof EventSource === "undefined") {
        return () => {};
      }

      const streamUrl = lastEventIdRef.current
        ? `/api/bff/receipt-events?lastEventId=${encodeURIComponent(lastEventIdRef.current)}`
        : "/api/bff/receipt-events";
      const es = new EventSource(streamUrl);
      eventSourceRef.current = es;

      const onMessage = (event: MessageEvent) => {
        if (event.lastEventId) {
          lastEventIdRef.current = event.lastEventId;
        }
        try {
          const parsed = parseReceiptStreamEvent(event.data);
          if (parsed.eventId) {
            lastEventIdRef.current = parsed.eventId;
          }
          handleIncomingEvent(parsed);
        } catch {
          // Heartbeat comment or non-JSON stream ping
        }
      };

      es.onopen = () => {
        setIsConnected(true);
        setIsExhausted(false);
        retryCountRef.current = 0;
      };

      es.onerror = () => {
        setIsConnected(false);
        es.close();
        eventSourceRef.current = null;
        if (retryCountRef.current < 5) {
          const delay = Math.min(1000 * Math.pow(2, retryCountRef.current), 30000);
          retryCountRef.current += 1;
          reconnectTimeoutRef.current = setTimeout(() => {
            setReconnectTrigger((prev) => prev + 1);
          }, delay);
        } else {
          setIsExhausted(true);
        }
      };

      es.onmessage = onMessage;
      es.addEventListener("receipt.review-ready", onMessage);
      es.addEventListener("receipt.posted", onMessage);
      es.addEventListener("receipt.failed", onMessage);
      es.addEventListener("receipt.cancelled", onMessage);
      es.addEventListener("draft.updated", onMessage);
      es.addEventListener("stream.reset", () => {
        lastEventIdRef.current = null;
        handleIncomingEvent({
          eventId: "reset-" + Date.now(),
          receiptId: null,
          aggregateVersion: 0,
          type: "stream.reset",
          occurredAt: new Date().toISOString(),
          payload: {},
        });
      });

      const handleVisibilityChange = () => {
        if (document.visibilityState === "visible") {
          // Reconcile query cache to pick up any events that occurred while backgrounded
          queryClient?.invalidateQueries({ queryKey: ["receipts"] });
          if (!eventSourceRef.current && enabled) {
            retryCountRef.current = 0;
            setIsExhausted(false);
            if (reconnectTimeoutRef.current) {
              clearTimeout(reconnectTimeoutRef.current);
              reconnectTimeoutRef.current = null;
            }
            setReconnectTrigger((prev) => prev + 1);
          }
        }
      };
      document.addEventListener("visibilitychange", handleVisibilityChange);

      return () => {
        document.removeEventListener("visibilitychange", handleVisibilityChange);
        if (reconnectTimeoutRef.current) {
          clearTimeout(reconnectTimeoutRef.current);
          reconnectTimeoutRef.current = null;
        }
        es.close();
        eventSourceRef.current = null;
        setIsConnected(false);
      };
    },
    [enabled, handleIncomingEvent, queryClient, reconnectTrigger],
  );
  useSyncExternalStore(subscribeEventStream, () => null, () => null);

  return { handleIncomingEvent, isConnected, isExhausted, reconnect, subscribe };
}
