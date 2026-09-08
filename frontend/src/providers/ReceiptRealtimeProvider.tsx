"use client";

import React, { createContext, useContext } from "react";
import { useReceiptEventStream } from "../features/receipts/hooks/useReceiptEventStream";
import { useNotification } from "../components/notification-provider";

type ReceiptRealtimeContextValue = ReturnType<typeof useReceiptEventStream>;

const ReceiptRealtimeContext = createContext<ReceiptRealtimeContextValue | null>(null);

/**
 * Provides application-wide real-time event streaming for receipt processing, draft updates,
 * and completion toasts via the NotificationProvider.
 */
export function ReceiptRealtimeProvider({ children }: { children: React.ReactNode }) {
  const notification = useNotification();

  const stream = useReceiptEventStream({
    onNotify: (message) => {
      notification.success(message);
    },
  });

  return (
    <ReceiptRealtimeContext.Provider value={stream}>
      {children}
    </ReceiptRealtimeContext.Provider>
  );
}

/**
 * Accesses the global receipt event stream controller if active in the current view tree.
 */
export function useReceiptRealtime() {
  return useContext(ReceiptRealtimeContext);
}
