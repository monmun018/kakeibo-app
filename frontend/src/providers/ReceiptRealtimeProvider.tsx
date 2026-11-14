"use client";

import React from "react";
import { useReceiptEventStream } from "../features/receipts";
import { useRealtimeOptional } from "../features/realtime";

/**
 * Legacy compatibility export delegating to the shared {@code RealtimeProvider} without opening a
 * second SSE connection. Retained so screens importing {@code useReceiptRealtime} continue working
 * smoothly during transition.
 */
export function ReceiptRealtimeProvider({ children }: { children: React.ReactNode }) {
  return <>{children}</>;
}

/**
 * Accesses the shared realtime event stream controller scoped to receipt consumers.
 */
export function useReceiptRealtime() {
  const shared = useRealtimeOptional();
  if (shared) {
    return shared;
  }
  return null;
}

export type ReceiptRealtimeBridgeValue = ReturnType<typeof useReceiptEventStream>;
