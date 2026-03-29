"use client";

import { AlertCircle, CheckCircle2, Info } from "lucide-react";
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
    return {
      shell: "border-emerald-200/90 bg-emerald-50/95 text-emerald-950 shadow-[0_18px_40px_rgba(5,150,105,0.18)]",
      rail: "bg-emerald-500",
      iconWrap: "bg-emerald-100 text-emerald-700 ring-1 ring-emerald-200",
      action:
        "border-emerald-300/70 bg-white/80 text-emerald-900 hover:bg-emerald-100/80",
      Icon: CheckCircle2,
    };
  }
  if (tone === "error") {
    return {
      shell: "border-rose-200/90 bg-rose-50/95 text-rose-950 shadow-[0_18px_40px_rgba(225,29,72,0.18)]",
      rail: "bg-rose-500",
      iconWrap: "bg-rose-100 text-rose-700 ring-1 ring-rose-200",
      action:
        "border-rose-300/70 bg-white/80 text-rose-900 hover:bg-rose-100/80",
      Icon: AlertCircle,
    };
  }
  return {
    shell: "border-sky-200/90 bg-sky-50/95 text-sky-950 shadow-[0_18px_40px_rgba(2,132,199,0.18)]",
    rail: "bg-sky-500",
    iconWrap: "bg-sky-100 text-sky-700 ring-1 ring-sky-200",
    action:
      "border-sky-300/70 bg-white/80 text-sky-900 hover:bg-sky-100/80",
    Icon: Info,
  };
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
        <div className="pointer-events-none fixed inset-x-0 top-3 z-[120] flex flex-col items-center gap-2 px-4 sm:top-4">
          {items.map((item, index) => {
            const tone = toneClass(item.tone);
            const Icon = tone.Icon;
            return (
              <div
                key={item.id}
                aria-live={item.tone === "error" ? "assertive" : "polite"}
                className={`pointer-events-auto relative w-full max-w-xl overflow-hidden rounded-2xl border backdrop-blur transition-all duration-200 ease-out ${tone.shell} ${
                  item.entered && !item.leaving ? "translate-y-0 opacity-100" : "-translate-y-5 opacity-0"
                } ${index === 0 ? "scale-100" : "scale-[0.99]"}`}
              >
                <div className={`absolute inset-y-0 left-0 w-1 ${tone.rail}`} />
                <div className="flex items-start justify-between gap-3 px-4 py-3.5 pl-5">
                  <div className="flex min-w-0 items-start gap-3">
                    <span className={`mt-0.5 inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-full ${tone.iconWrap}`}>
                      <Icon className="h-4 w-4" />
                    </span>
                    <p className="min-w-0 text-sm font-medium leading-5">{item.message}</p>
                  </div>
                  {item.actionLabel && (
                    <button
                      type="button"
                      disabled={item.actionLoading}
                      onClick={() => void onAction(item.id)}
                      className={`shrink-0 rounded-lg border px-2.5 py-1 text-xs font-semibold transition disabled:cursor-not-allowed disabled:opacity-60 ${tone.action}`}
                    >
                      {item.actionLoading ? "..." : item.actionLabel}
                    </button>
                  )}
                </div>
              </div>
            );
          })}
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
