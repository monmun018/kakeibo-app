"use client";

import React, { useCallback, useMemo, useRef, useState, useSyncExternalStore } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { useLayoutEffect } from "react";
import { useOptionalI18n } from "../components/i18n-provider";
import { useNotification } from "../components/notification-provider";
import { notificationsRealtimeAdapter } from "../features/notifications";
import { receiptsRealtimeAdapter } from "../features/receipts";
import {
  RealtimeAdapterRegistry,
  RealtimeContext,
  RealtimeQueryInvalidator,
  parseRealtimeSignal,
  resolveRealtimeRuntimeConfig,
  type RealtimeAdapterContext,
  type RealtimeConnectionStatus,
  type RealtimeFeatureAdapter,
  type RealtimeSignalEnvelope,
  type RealtimeSignalListener,
  type RealtimeToastVariant,
} from "../features/realtime";

const MAX_SEEN_EVENTS = 200;
const MAX_RETRY_ATTEMPTS = 5;
const BASE_RETRY_DELAY_MS = 1000;
const MAX_RETRY_DELAY_MS = 30_000;

const DEFAULT_ADAPTERS: readonly RealtimeFeatureAdapter[] = [
  notificationsRealtimeAdapter,
  receiptsRealtimeAdapter,
];

function useSafeQueryClient() {
  try {
    return useQueryClient();
  } catch {
    return null;
  }
}

function useSafeNotification() {
  try {
    return useNotification();
  } catch {
    return null;
  }
}

export type RealtimeProviderProps = {
  /** Authenticated user identifier; changing users cleanly resets stream, cursors, and dedup state. */
  userId?: string;
  /** Optional custom adapter list for extension testing; defaults to notifications + receipts. */
  adapters?: readonly RealtimeFeatureAdapter[];
  /** Allows disabling live EventSource creation in focused unit tests. */
  enabled?: boolean;
  children: React.ReactNode;
};

/**
 * Shared application-wide SSE connection manager mounted per authenticated user session in
 * protected routes. Owns a single {@link EventSource} connection to {@code /api/bff/events},
 * cursor resume semantics, bounded deduplication, coalesced single-flight invalidation, recovery
 * triggers, and isolated adapter dispatch.
 */
export function RealtimeProvider({
  userId,
  adapters = DEFAULT_ADAPTERS,
  enabled = true,
  children,
}: RealtimeProviderProps) {
  void userId;
  const queryClient = useSafeQueryClient();
  const notification = useSafeNotification();
  const { t } = useOptionalI18n();
  const translateRef = useRef(t);
  useLayoutEffect(() => {
    translateRef.current = t;
  }, [t]);
  const runtimeConfig = useMemo(() => resolveRealtimeRuntimeConfig(), []);

  const registry = useMemo(() => new RealtimeAdapterRegistry(adapters), [adapters]);
  const invalidatorRef = useRef<RealtimeQueryInvalidator | null>(null);
  const ensureInvalidator = useCallback(() => {
    if (!invalidatorRef.current) {
      invalidatorRef.current = new RealtimeQueryInvalidator(
        queryClient,
        () => resolveRealtimeRuntimeConfig().coalesceWindowMs,
      );
    }
    return invalidatorRef.current;
  }, [queryClient]);

  const [status, setStatus] = useState<RealtimeConnectionStatus>(enabled ? "connecting" : "idle");
  const [reconnectTrigger, setReconnectTrigger] = useState(0);

  const eventSourceRef = useRef<EventSource | null>(null);
  const listenersRef = useRef<Set<RealtimeSignalListener>>(new Set());
  const seenEventsRef = useRef<Set<string>>(new Set());
  const seenOrderRef = useRef<string[]>([]);
  const lastEventIdRef = useRef<string | null>(null);
  const retryCountRef = useRef(0);
  const hasConnectedOnceRef = useRef(false);
  const reconnectTimeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const showToast = useCallback(
    (message: string, variant: RealtimeToastVariant = "info") => {
      if (!notification) return;
      if (variant === "success") {
        notification.success(message);
      } else if (variant === "error") {
        notification.error(message);
      } else {
        notification.info(message);
      }
    },
    [notification],
  );

  const buildAdapterContext = useCallback(
    (): RealtimeAdapterContext => ({
      queryClient,
      notify: showToast,
      translate: (key) => translateRef.current(key),
      invalidateQuery: (queryKey) => ensureInvalidator().schedule(queryKey),
    }),
    [ensureInvalidator, queryClient, showToast],
  );

  const subscribe = useCallback((listener: RealtimeSignalListener) => {
    listenersRef.current.add(listener);
    return () => {
      listenersRef.current.delete(listener);
    };
  }, []);

  const trackAndCheckDuplicate = useCallback((signal: RealtimeSignalEnvelope): boolean => {
    if (signal.type === "stream.reset" || signal.type === "stream.init") {
      return false;
    }

    let eventKey: string | null = null;
    if (signal.eventId) {
      eventKey = `${signal.type}:${signal.eventId}`;
    } else if (signal.receiptId) {
      eventKey = `${signal.type}:${signal.receiptId}:${signal.aggregateVersion ?? ""}`;
    }

    if (!eventKey) {
      return false;
    }

    if (seenEventsRef.current.has(eventKey)) {
      return true;
    }

    seenEventsRef.current.add(eventKey);
    seenOrderRef.current.push(eventKey);
    if (seenOrderRef.current.length > MAX_SEEN_EVENTS) {
      const oldest = seenOrderRef.current.shift();
      if (oldest) {
        seenEventsRef.current.delete(oldest);
      }
    }
    return false;
  }, []);

  const handleIncomingEvent = useCallback(
    (rawOrSignal: string | RealtimeSignalEnvelope) => {
      const signal = typeof rawOrSignal === "string" ? parseRealtimeSignal(rawOrSignal) : rawOrSignal;
      if (!signal) {
        return;
      }

      if (signal.type === "stream.reset") {
        lastEventIdRef.current = null;
        const ctx = buildAdapterContext();
        registry.dispatchSignal(signal, ctx);
        registry.dispatchRecovery("stream.reset", ctx);
      } else if (signal.type !== "stream.init") {
        if (trackAndCheckDuplicate(signal)) {
          return;
        }
        registry.dispatchSignal(signal, buildAdapterContext());
      }

      listenersRef.current.forEach((listener) => {
        try {
          listener(signal);
        } catch (err) {
          console.error("Error in realtime subscriber listener:", err);
        }
      });
    },
    [buildAdapterContext, registry, trackAndCheckDuplicate],
  );

  const reconnect = useCallback(() => {
    retryCountRef.current = 0;
    if (reconnectTimeoutRef.current) {
      clearTimeout(reconnectTimeoutRef.current);
      reconnectTimeoutRef.current = null;
    }
    if (eventSourceRef.current) {
      eventSourceRef.current.close();
      eventSourceRef.current = null;
    }
    setStatus("connecting");
    setReconnectTrigger((prev) => prev + 1);
  }, []);

  const subscribeEventStream = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      if (!enabled || typeof window === "undefined" || typeof EventSource === "undefined") {
        return () => {
          invalidatorRef.current?.dispose();
          invalidatorRef.current = null;
        };
      }

      ensureInvalidator();
      const streamUrl = lastEventIdRef.current
        ? `/api/bff/events?lastEventId=${encodeURIComponent(lastEventIdRef.current)}`
        : "/api/bff/events";
      const es = new EventSource(streamUrl);
      eventSourceRef.current = es;

      const onSseMessage = (event: MessageEvent) => {
        // Only update cursor when SSE frame explicitly included a non-empty id: header
        if (event.lastEventId) {
          lastEventIdRef.current = event.lastEventId;
        }
        handleIncomingEvent(event.data);
      };

      es.onopen = () => {
        const isReconnect = hasConnectedOnceRef.current;
        hasConnectedOnceRef.current = true;
        retryCountRef.current = 0;
        setStatus("connected");
        // Reconcile active queries once subscriber is attached to close initial-GET/reconnect gaps
        registry.dispatchRecovery(isReconnect ? "reconnect" : "connect", buildAdapterContext());
      };

      es.onerror = () => {
        es.close();
        eventSourceRef.current = null;
        if (retryCountRef.current < MAX_RETRY_ATTEMPTS) {
          setStatus("reconnecting");
          const delay = Math.min(
            BASE_RETRY_DELAY_MS * Math.pow(2, retryCountRef.current),
            MAX_RETRY_DELAY_MS,
          );
          retryCountRef.current += 1;
          reconnectTimeoutRef.current = setTimeout(() => {
            setReconnectTrigger((prev) => prev + 1);
          }, delay);
        } else {
          setStatus("exhausted");
        }
      };

      es.onmessage = onSseMessage;
      const eventTypesToListen = new Set<string>([
        "stream.init",
        "stream.reset",
        ...registry.getRegisteredEventTypes(),
      ]);
      for (const eventType of eventTypesToListen) {
        if (eventType === "stream.reset") {
          es.addEventListener("stream.reset", (event) => {
            const msg = event as MessageEvent;
            const parsed = typeof msg.data === "string" ? parseRealtimeSignal(msg.data) : null;
            handleIncomingEvent(
              parsed ?? {
                type: "stream.reset",
                schemaVersion: 1,
                occurredAt: new Date().toISOString(),
                eventId: `reset-${Date.now()}`,
                receiptId: null,
                aggregateVersion: 0,
                payload: {},
              },
            );
          });
        } else {
          es.addEventListener(eventType, onSseMessage);
        }
      }

      const recoverAndReconnectNow = () => {
        registry.dispatchRecovery("visibility", buildAdapterContext());
        if (!eventSourceRef.current && enabled) {
          retryCountRef.current = 0;
          if (reconnectTimeoutRef.current) {
            clearTimeout(reconnectTimeoutRef.current);
            reconnectTimeoutRef.current = null;
          }
          setStatus("connecting");
          setReconnectTrigger((prev) => prev + 1);
        }
      };

      const handleVisibilityChange = () => {
        if (document.visibilityState === "visible") {
          recoverAndReconnectNow();
        }
      };

      document.addEventListener("visibilitychange", handleVisibilityChange);
      window.addEventListener("online", recoverAndReconnectNow);

      return () => {
        document.removeEventListener("visibilitychange", handleVisibilityChange);
        window.removeEventListener("online", recoverAndReconnectNow);
        if (reconnectTimeoutRef.current) {
          clearTimeout(reconnectTimeoutRef.current);
          reconnectTimeoutRef.current = null;
        }
        es.close();
        eventSourceRef.current = null;
        setStatus("idle");
        invalidatorRef.current?.dispose();
        invalidatorRef.current = null;
      };
    },
    [enabled, ensureInvalidator, handleIncomingEvent, buildAdapterContext, registry, reconnectTrigger],
  );

  useSyncExternalStore(
    subscribeEventStream,
    () => null,
    () => null,
  );

  const contextValue = useMemo(
    () => ({
      status,
      isConnected: status === "connected",
      isExhausted: status === "exhausted",
      config: runtimeConfig,
      reconnect,
      subscribe,
      handleIncomingEvent,
    }),
    [status, runtimeConfig, reconnect, subscribe, handleIncomingEvent],
  );

  return <RealtimeContext.Provider value={contextValue}>{children}</RealtimeContext.Provider>;
}
