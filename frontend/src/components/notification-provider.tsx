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
      shell: "border-[var(--color-success-200)] bg-[var(--color-surface-default)] text-[var(--color-success-950)] shadow-[var(--shadow-raised)]",
      rail: "bg-[var(--color-success-500)]",
      iconWrap: "bg-[var(--color-success-100)] text-[var(--color-success-800)] ring-1 ring-[var(--color-success-200)]",
      action:
        "border-[var(--color-success-200)] bg-[var(--color-surface-muted)] text-[var(--color-success-900)] hover:bg-[var(--color-success-100)]",
      Icon: CheckCircle2,
    };
  }
  if (tone === "error") {
    return {
      shell: "border-[var(--color-error-200)] bg-[var(--color-surface-default)] text-[var(--color-error-950)] shadow-[var(--shadow-raised)]",
      rail: "bg-[var(--color-error-500)]",
      iconWrap: "bg-[var(--color-error-100)] text-[var(--color-error-800)] ring-1 ring-[var(--color-error-200)]",
      action:
        "border-[var(--color-error-200)] bg-[var(--color-surface-muted)] text-[var(--color-error-900)] hover:bg-[var(--color-error-100)]",
      Icon: AlertCircle,
    };
  }
  return {
    shell: "border-[var(--color-info-200)] bg-[var(--color-surface-default)] text-[var(--color-info-950)] shadow-[var(--shadow-raised)]",
    rail: "bg-[var(--color-info-500)]",
    iconWrap: "bg-[var(--color-info-100)] text-[var(--color-info-800)] ring-1 ring-[var(--color-info-200)]",
    action:
      "border-[var(--color-info-200)] bg-[var(--color-surface-muted)] text-[var(--color-info-900)] hover:bg-[var(--color-info-100)]",
    Icon: Info,
  };
}

export function NotificationProvider({ children }: { children: React.ReactNode }) {
  const [items, setItems] = useState<NotificationItem[]>([]);
  const timersRef = useRef<Map<string, number[]>>(new Map());
  const itemsRef = useRef<NotificationItem[]>([]);

  useEffect(() => {
    itemsRef.current = items;
  }, [items]);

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
    const action = itemsRef.current.find((item) => item.id === id)?.onAction;
    setItems((prev) =>
      prev.map((item) => {
        if (item.id !== id) return item;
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
                className={`pointer-events-auto relative w-full max-w-xl overflow-hidden rounded-[var(--radius-lg)] border transition-all duration-200 ease-out ${tone.shell} ${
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
