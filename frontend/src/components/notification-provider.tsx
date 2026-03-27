"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";

type NotificationTone = "success" | "error" | "info";

type NotifyInput = {
  tone: NotificationTone;
  message: string;
  durationMs?: number;
  actionLabel?: string;
  onAction?: () => Promise<void> | void;
};

type NotificationItem = {
  id: string;
  tone: NotificationTone;
  message: string;
  actionLabel?: string;
  onAction?: () => Promise<void> | void;
  actionLoading: boolean;
  entered: boolean;
  leaving: boolean;
};

type NotificationContextValue = {
  notify: (input: NotifyInput) => string;
  success: (message: string, durationMs?: number) => string;
  error: (message: string, durationMs?: number) => string;
  info: (message: string, durationMs?: number) => string;
  close: (id: string) => void;
};

const NotificationContext = createContext<NotificationContextValue | undefined>(undefined);

const ENTER_DELAY_MS = 10;
const LEAVE_DURATION_MS = 220;
const DEFAULT_DURATION_MS = 3200;

function generateId() {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `notify-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
}

function toneClass(tone: NotificationTone) {
  if (tone === "success") {
    return "border-emerald-200 bg-emerald-50 text-emerald-800";
  }
  if (tone === "error") {
    return "border-rose-200 bg-rose-50 text-rose-800";
  }
  return "border-slate-200 bg-white text-slate-800";
}

export function NotificationProvider({ children }: { children: React.ReactNode }) {
  const [items, setItems] = useState<NotificationItem[]>([]);
  const timersRef = useRef<Map<string, number[]>>(new Map());

  const registerTimer = useCallback((id: string, timer: number) => {
    const current = timersRef.current.get(id) || [];
    timersRef.current.set(id, [...current, timer]);
  }, []);

  const clearTimers = useCallback((id: string) => {
    const timers = timersRef.current.get(id);
    if (!timers) return;
    timers.forEach((timer) => window.clearTimeout(timer));
    timersRef.current.delete(id);
  }, []);

  const remove = useCallback((id: string) => {
    clearTimers(id);
    setItems((prev) => prev.filter((item) => item.id !== id));
  }, [clearTimers]);

  const close = useCallback((id: string) => {
    setItems((prev) => prev.map((item) => (item.id === id ? { ...item, leaving: true } : item)));
    const removeTimer = window.setTimeout(() => remove(id), LEAVE_DURATION_MS);
    registerTimer(id, removeTimer);
  }, [registerTimer, remove]);

  const notify = useCallback((input: NotifyInput) => {
    const id = generateId();
    const durationMs = input.durationMs ?? DEFAULT_DURATION_MS;
    const nextItem: NotificationItem = {
      id,
      tone: input.tone,
      message: input.message,
      actionLabel: input.actionLabel,
      onAction: input.onAction,
      actionLoading: false,
      entered: false,
      leaving: false,
    };
    setItems((prev) => [...prev, nextItem]);

    const enterTimer = window.setTimeout(() => {
      setItems((prev) => prev.map((item) => (item.id === id ? { ...item, entered: true } : item)));
    }, ENTER_DELAY_MS);
    registerTimer(id, enterTimer);

    if (durationMs > 0) {
      const dismissTimer = window.setTimeout(() => close(id), durationMs);
      registerTimer(id, dismissTimer);
    }
    return id;
  }, [close, registerTimer]);

  const success = useCallback((message: string, durationMs?: number) => notify({ tone: "success", message, durationMs }), [notify]);
  const error = useCallback((message: string, durationMs?: number) => notify({ tone: "error", message, durationMs }), [notify]);
  const info = useCallback((message: string, durationMs?: number) => notify({ tone: "info", message, durationMs }), [notify]);

  const onAction = useCallback(async (id: string) => {
    let action: NotificationItem["onAction"];
    setItems((prev) =>
      prev.map((item) => {
        if (item.id !== id) return item;
        action = item.onAction;
        return { ...item, actionLoading: true };
      }),
    );
    if (!action) {
      close(id);
      return;
    }
    try {
      await action();
    } finally {
      close(id);
    }
  }, [close]);

  useEffect(() => {
    return () => {
      timersRef.current.forEach((timers) => {
        timers.forEach((timer) => window.clearTimeout(timer));
      });
      timersRef.current.clear();
    };
  }, []);

  const value = useMemo<NotificationContextValue>(
    () => ({ notify, success, error, info, close }),
    [close, error, info, notify, success],
  );

  return (
    <NotificationContext.Provider value={value}>
      {children}
      {items.length > 0 && (
        <div className="pointer-events-none fixed inset-x-0 top-4 z-[120] flex flex-col items-center gap-2 px-4">
          {items.map((item) => (
            <div
              key={item.id}
              aria-live="polite"
              className={`pointer-events-auto w-full max-w-xl rounded-lg border px-4 py-3 text-sm shadow-lg transition-all duration-200 ease-out ${toneClass(item.tone)} ${
                item.entered && !item.leaving ? "translate-y-0 opacity-100" : "-translate-y-4 opacity-0"
              }`}
            >
              <div className="flex items-center justify-between gap-3">
                <p>{item.message}</p>
                {item.actionLabel && (
                  <button
                    type="button"
                    disabled={item.actionLoading}
                    onClick={() => void onAction(item.id)}
                    className="rounded-md border border-current/30 bg-white px-2.5 py-1 text-xs font-semibold text-current hover:bg-white/80 disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    {item.actionLoading ? "..." : item.actionLabel}
                  </button>
                )}
              </div>
            </div>
          ))}
        </div>
      )}
    </NotificationContext.Provider>
  );
}

export function useNotification() {
  const context = useContext(NotificationContext);
  if (!context) {
    throw new Error("useNotification must be used within NotificationProvider");
  }
  return context;
}
