"use client";

import { useRef, useCallback, useState, useSyncExternalStore } from "react";
import { useQueryClient } from "@tanstack/react-query";
import type { ReceiptStreamEvent } from "../model";
import { useRealtimeOptional, type RealtimeSignalEnvelope } from "../../realtime";
import { handleReceiptSignal } from "../realtime-adapter";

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

function toSignalEnvelope(event: ReceiptStreamEvent | RealtimeSignalEnvelope): RealtimeSignalEnvelope {
  return {
    type: event.type,
    schemaVersion: "schemaVersion" in event && typeof event.schemaVersion === "number" ? event.schemaVersion : 1,
    occurredAt: event.occurredAt,
    resourceId: event.receiptId ?? null,
    eventId: event.eventId,
    receiptId: event.receiptId ?? null,
    aggregateVersion: event.aggregateVersion ?? 0,
    payload: event.payload ?? {},
  };
}

function toReceiptStreamEvent(signal: RealtimeSignalEnvelope): ReceiptStreamEvent {
  return {
    eventId: signal.eventId ?? `${signal.type}-${signal.occurredAt}`,
    receiptId: signal.receiptId ?? signal.resourceId ?? null,
    aggregateVersion: signal.aggregateVersion ?? 0,
    type: signal.type as ReceiptStreamEvent["type"],
    occurredAt: signal.occurredAt,
    payload: signal.payload ?? {},
  };
}

/**
 * Receipt-scoped realtime hook. When rendered inside {@code RealtimeProvider}, subscribes to the
 * single shared SSE stream without opening any additional EventSource. Retains isolated handling
 * for unit tests rendered standalone.
 */
export function useReceiptEventStream(options: UseReceiptEventStreamOptions = {}) {
  const { enabled = true, onNotify } = options;
  const sharedRealtime = useRealtimeOptional();
  const queryClient = useSafeQueryClient();
  const eventSourceRef = useRef<EventSource | null>(null);
  const [isConnected, setIsConnected] = useState(false);
  const [isExhausted, setIsExhausted] = useState(false);
  const [reconnectTrigger, setReconnectTrigger] = useState(0);
  const listenersRef = useRef<Set<ReceiptEventListener>>(new Set());
  const seenEventsRef = useRef<Set<string>>(new Set());
  const seenOrderRef = useRef<string[]>([]);
  const lastEventIdRef = useRef<string | null>(null);
  const retryCountRef = useRef(0);
  const reconnectTimeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const onNotifyRef = useRef(onNotify);
  onNotifyRef.current = onNotify;

  const subscribe = useCallback(
    (listener: ReceiptEventListener) => {
      if (sharedRealtime) {
        return sharedRealtime.subscribe((signal) => {
          listener(toReceiptStreamEvent(signal));
        });
      }
      listenersRef.current.add(listener);
      return () => {
        listenersRef.current.delete(listener);
      };
    },
    [sharedRealtime],
  );

  const handleIncomingEvent = useCallback(
    (event: ReceiptStreamEvent) => {
      if (sharedRealtime) {
        sharedRealtime.handleIncomingEvent(toSignalEnvelope(event));
        return;
      }

      const { type, eventId } = event;
      if (eventId) {
        lastEventIdRef.current = eventId;
      }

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
      } else {
        lastEventIdRef.current = null;
      }

      handleReceiptSignal(toSignalEnvelope(event), {
        queryClient,
        notify: (message, variant) => onNotifyRef.current?.(message, variant),
        invalidateQuery: (queryKey) => {
          void queryClient?.invalidateQueries({ queryKey });
        },
      });

      listenersRef.current.forEach((listener) => {
        try {
          listener(event);
        } catch (err) {
          console.error("Error in receipt stream subscriber:", err);
        }
      });
    },
    [queryClient, sharedRealtime],
  );

  const reconnect = useCallback(() => {
    if (sharedRealtime) {
      sharedRealtime.reconnect();
      return;
    }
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
  }, [sharedRealtime]);

  const subscribeStandaloneStream = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (
        sharedRealtime ||
        !enabled ||
        typeof window === "undefined" ||
        typeof EventSource === "undefined"
      ) {
        return () => {};
      }

      const streamUrl = lastEventIdRef.current
        ? `/api/bff/events?lastEventId=${encodeURIComponent(lastEventIdRef.current)}`
        : "/api/bff/events";
      const es = new EventSource(streamUrl);
      eventSourceRef.current = es;

      const onMessage = (event: MessageEvent) => {
        if (event.lastEventId) {
          lastEventIdRef.current = event.lastEventId;
        }
        try {
          const parsed = JSON.parse(event.data) as ReceiptStreamEvent;
          if (parsed.eventId) {
            lastEventIdRef.current = parsed.eventId;
          }
          handleIncomingEvent(parsed);
        } catch {
          // Heartbeat or non-JSON frame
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
    [enabled, handleIncomingEvent, queryClient, reconnectTrigger, sharedRealtime],
  );

  useSyncExternalStore(
    subscribeStandaloneStream,
    () => null,
    () => null,
  );

  return {
    handleIncomingEvent,
    isConnected: sharedRealtime ? sharedRealtime.isConnected : isConnected,
    isExhausted: sharedRealtime ? sharedRealtime.isExhausted : isExhausted,
    reconnect,
    subscribe,
  };
}
