"use client";

import React, { createContext, useContext } from "react";
import { usePathname } from "next/navigation";
import { useReceiptEventStream } from "../features/receipts/hooks/useReceiptEventStream";
import { useNotification } from "../components/notification-provider";

type ReceiptRealtimeContextValue = ReturnType<typeof useReceiptEventStream>;

const ReceiptRealtimeContext = createContext<ReceiptRealtimeContextValue | null>(null);

function useSafeNotification() {
  try {
    return useNotification();
  } catch {
    return null;
  }
}

function useSafePathname() {
  try {
    return usePathname();
  } catch {
    return null;
  }
}

/**
 * Provides application-wide real-time event streaming for receipt processing, draft updates,
 * and completion toasts via the NotificationProvider.
 */
export function ReceiptRealtimeProvider({ children }: { children: React.ReactNode }) {
  const pathname = useSafePathname();
  const notification = useSafeNotification();

  const isPublicPage = pathname === "/" || pathname === "/login" || pathname === "/signup";

  const stream = useReceiptEventStream({
    enabled: !isPublicPage,
    onNotify: (message, variant = "info") => {
      if (!notification) return;
      if (variant === "success") {
        notification.success(message);
      } else if (variant === "error") {
        notification.error(message);
      } else {
        notification.info(message);
      }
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
