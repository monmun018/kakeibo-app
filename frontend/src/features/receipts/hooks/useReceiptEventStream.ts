"use client";

import { useEffect, useRef, useCallback, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import type { ReceiptStreamEvent } from "../model";
import { parseReceiptStreamEvent } from "../model";

export type UseReceiptEventStreamOptions = {
  enabled?: boolean;
  onNotify?: (message: string) => void;
};

function useSafeQueryClient() {
  try {
    return useQueryClient();
  } catch {
    return null;
  }
}

/**
 * Synchronizes real-time receipt events pushed from the SSE stream into TanStack Query caches
 * and alerts users upon readiness without full-page reloads.
 */
export function useReceiptEventStream(options: UseReceiptEventStreamOptions = {}) {
  const { enabled = true, onNotify } = options;
  const queryClient = useSafeQueryClient();
  const eventSourceRef = useRef<EventSource | null>(null);
  const [isConnected, setIsConnected] = useState(false);

  const handleIncomingEvent = useCallback(
    (event: ReceiptStreamEvent) => {
      const { type, receiptId } = event;

      if (type === "stream.reset") {
        queryClient?.invalidateQueries({ queryKey: ["receipts"] });
        return;
      }

      if (type === "receipt.review-ready") {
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

        if (onNotify) {
          onNotify("Hóa đơn đã sẵn sàng để kiểm tra");
        }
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
      } else if (type === "receipt.failed") {
        queryClient?.setQueryData(["receipts", "list"], (old: any) => {
          if (!Array.isArray(old)) return old;
          return old.map((item: any) =>
            item.id === receiptId || item.receiptId === receiptId
              ? { ...item, status: "FAILED", receiptStatus: "FAILED" }
              : item,
          );
        });
      } else if (type === "receipt.cancelled") {
        queryClient?.setQueryData(["receipts", "list"], (old: any) => {
          if (!Array.isArray(old)) return old;
          return old.map((item: any) =>
            item.id === receiptId || item.receiptId === receiptId
              ? { ...item, status: "CANCELLED", receiptStatus: "CANCELLED" }
              : item,
          );
        });
      } else if (type === "draft.updated") {
        if (receiptId) {
          queryClient?.invalidateQueries({ queryKey: ["receipt", receiptId] });
          queryClient?.invalidateQueries({ queryKey: ["receipts", receiptId] });
        }
      }
    },
    [queryClient, onNotify],
  );

  useEffect(() => {
    if (!enabled || typeof window === "undefined" || typeof EventSource === "undefined") {
      return;
    }

    const es = new EventSource("/api/bff/receipt-events");
    eventSourceRef.current = es;

    const onMessage = (event: MessageEvent) => {
      try {
        const parsed = parseReceiptStreamEvent(event.data);
        handleIncomingEvent(parsed);
      } catch {
        // Heartbeat comment or non-JSON stream ping
      }
    };

    es.onopen = () => setIsConnected(true);
    es.onerror = () => setIsConnected(false);
    es.onmessage = onMessage;
    es.addEventListener("receipt.review-ready", onMessage);
    es.addEventListener("receipt.posted", onMessage);
    es.addEventListener("receipt.failed", onMessage);
    es.addEventListener("receipt.cancelled", onMessage);
    es.addEventListener("draft.updated", onMessage);
    es.addEventListener("stream.reset", () => {
      handleIncomingEvent({
        eventId: "reset-" + Date.now(),
        receiptId: null,
        aggregateVersion: 0,
        type: "stream.reset",
        occurredAt: new Date().toISOString(),
        payload: {},
      });
    });

    return () => {
      es.close();
      eventSourceRef.current = null;
      setIsConnected(false);
    };
  }, [enabled, handleIncomingEvent]);

  return { handleIncomingEvent, isConnected };
}
