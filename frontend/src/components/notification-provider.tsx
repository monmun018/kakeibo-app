"use client";

import React, { createContext, useCallback, useContext, useMemo } from "react";
import { toast } from "sonner";
import { AppToaster } from "./toaster";

export type NotificationTone = "success" | "error" | "warning" | "info";

export type NotifyInput = {
  tone: NotificationTone;
  message: string;
  description?: string;
  durationMs?: number;
  actionLabel?: string;
  onAction?: () => Promise<void> | void;
};

export type NotificationContextValue = {
  notify: (input: NotifyInput) => string | number;
  success: (message: string, durationMs?: number) => string | number;
  error: (message: string, durationMs?: number) => string | number;
  warning: (message: string, durationMs?: number) => string | number;
  info: (message: string, durationMs?: number) => string | number;
  close: (id: string | number) => void;
};

const NotificationContext = createContext<NotificationContextValue | undefined>(undefined);

/**
 * Toast Notification Provider wrapping Sonner with Kakeibo's Shadow Toast design.
 */
export function NotificationProvider({ children }: { children: React.ReactNode }) {
  const notify = useCallback((input: NotifyInput) => {
    const opts = {
      description: input.description,
      duration: input.durationMs,
      action:
        input.actionLabel && input.onAction
          ? {
              label: input.actionLabel,
              onClick: () => {
                void input.onAction?.();
              },
            }
          : undefined,
    };

    switch (input.tone) {
      case "success":
        return toast.success(input.message, opts);
      case "error":
        return toast.error(input.message, opts);
      case "warning":
        return toast.warning(input.message, opts);
      case "info":
        return toast.info(input.message, opts);
      default:
        return toast(input.message, opts);
    }
  }, []);

  const success = useCallback((message: string, durationMs?: number) => {
    return toast.success(message, { duration: durationMs });
  }, []);

  const error = useCallback((message: string, durationMs?: number) => {
    return toast.error(message, { duration: durationMs });
  }, []);

  const warning = useCallback((message: string, durationMs?: number) => {
    return toast.warning(message, { duration: durationMs });
  }, []);

  const info = useCallback((message: string, durationMs?: number) => {
    return toast.info(message, { duration: durationMs });
  }, []);

  const close = useCallback((id: string | number) => {
    toast.dismiss(id);
  }, []);

  const value = useMemo(
    () => ({ notify, success, error, warning, info, close }),
    [close, error, info, notify, success, warning],
  );

  return (
    <NotificationContext.Provider value={value}>
      {children}
      <AppToaster />
    </NotificationContext.Provider>
  );
}

/**
 * Hook to trigger toast notifications across client components.
 */
export function useNotification() {
  const context = useContext(NotificationContext);
  if (!context) {
    throw new Error("useNotification must be used within NotificationProvider");
  }
  return context;
}

export { toast };
