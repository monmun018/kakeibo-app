"use client";

import { createContext, useContext } from "react";
import type {
  RealtimeConnectionStatus,
  RealtimeRuntimeConfig,
  RealtimeSignalEnvelope,
} from "./model";

export type RealtimeSignalListener = (signal: RealtimeSignalEnvelope) => void;

export type RealtimeContextValue = {
  status: RealtimeConnectionStatus;
  isConnected: boolean;
  isExhausted: boolean;
  config: RealtimeRuntimeConfig;
  reconnect: () => void;
  subscribe: (listener: RealtimeSignalListener) => () => void;
  handleIncomingEvent: (rawOrSignal: string | RealtimeSignalEnvelope) => void;
};

export const RealtimeContext = createContext<RealtimeContextValue | null>(null);

/**
 * Returns the active shared {@link RealtimeContextValue}, or {@code null} when rendered outside
 * authenticated layouts or isolated unit tests.
 */
export function useRealtimeOptional(): RealtimeContextValue | null {
  return useContext(RealtimeContext);
}

/**
 * Accesses the active shared {@link RealtimeContextValue}. Throws if used outside
 * {@code RealtimeProvider}.
 */
export function useRealtime(): RealtimeContextValue {
  const ctx = useContext(RealtimeContext);
  if (!ctx) {
    throw new Error("useRealtime must be used inside RealtimeProvider");
  }
  return ctx;
}
