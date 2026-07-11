"use client";

import { AlertCircle, CheckCircle2, Info, LoaderCircle, TriangleAlert, X } from "lucide-react";
import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from "react";
import { useI18n } from "./i18n-provider";

type NotificationTone = "success" | "error" | "warning" | "info";

type NotifyInput = {
  tone: NotificationTone;
  message: string;
  description?: string;
  durationMs?: number;
  actionLabel?: string;
  onAction?: () => Promise<void> | void;
};

type NotificationItem = {
  id: string;
  tone: NotificationTone;
  message: string;
  description?: string;
  actionLabel?: string;
  onAction?: () => Promise<void> | void;
  actionLoading: boolean;
  entered: boolean;
  leaving: boolean;
  durationMs: number;
  createdAt: number;
};

type NotificationContextValue = {
  notify: (input: NotifyInput) => string;
  success: (message: string, durationMs?: number) => string;
  error: (message: string, durationMs?: number) => string;
  warning: (message: string, durationMs?: number) => string;
  info: (message: string, durationMs?: number) => string;
  close: (id: string) => void;
};

const NotificationContext = createContext<NotificationContextValue | undefined>(undefined);

const ENTER_DELAY_MS = 10;
const LEAVE_DURATION_MS = 200;
const DEFAULT_DURATION_MS: Record<NotificationTone, number> = {
  success: 3500,
  info: 5000,
  warning: 6000,
  error: 8000,
};
const MAX_VISIBLE = 3;

function generateId() {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `notify-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}`;
}

const TONE_ICON = {
  success: CheckCircle2,
  error: AlertCircle,
  warning: TriangleAlert,
  info: Info,
} as const;

const TONE_STYLES: Record<NotificationTone, { accent: string; icon: string; iconSurface: string; progress: string; action: string }> = {
  success: {
    accent: "bg-[var(--color-success-500)]",
    icon: "text-[var(--color-success-700)]",
    iconSurface: "bg-[var(--color-success-50)] ring-[var(--color-success-200)]",
    progress: "bg-[var(--color-success-500)]",
    action: "bg-[var(--color-success-50)] text-[var(--color-success-800)] hover:bg-[var(--color-success-100)]",
  },
  error: {
    accent: "bg-[var(--color-error-500)]",
    icon: "text-[var(--color-error-700)]",
    iconSurface: "bg-[var(--color-error-50)] ring-[var(--color-error-200)]",
    progress: "bg-[var(--color-error-500)]",
    action: "bg-[var(--color-error-50)] text-[var(--color-error-800)] hover:bg-[var(--color-error-100)]",
  },
  warning: {
    accent: "bg-[var(--color-accent-500)]",
    icon: "text-[var(--color-accent-800)]",
    iconSurface: "bg-[var(--color-accent-50)] ring-[var(--color-accent-200)]",
    progress: "bg-[var(--color-accent-500)]",
    action: "bg-[var(--color-accent-50)] text-[var(--color-accent-900)] hover:bg-[var(--color-accent-100)]",
  },
  info: {
    accent: "bg-[var(--color-info-500)]",
    icon: "text-[var(--color-info-700)]",
    iconSurface: "bg-[var(--color-info-50)] ring-[var(--color-info-200)]",
    progress: "bg-[var(--color-info-500)]",
    action: "bg-[var(--color-info-50)] text-[var(--color-info-800)] hover:bg-[var(--color-info-100)]",
  },
};

export function NotificationProvider({ children }: { children: React.ReactNode }) {
  const { t } = useI18n();
  const [items, setItems] = useState<NotificationItem[]>([]);
  const [paused, setPaused] = useState(false);
  const timersRef = useRef<Map<string, number[]>>(new Map());
  const itemsRef = useRef<NotificationItem[]>([]);
  const pausedAtRef = useRef<number | null>(null);
  const pauseAccumRef = useRef<Map<string, number>>(new Map());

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

  const remove = useCallback(
    (id: string) => {
      clearTimers(id);
      pauseAccumRef.current.delete(id);
      setItems((prev) => prev.filter((item) => item.id !== id));
    },
    [clearTimers],
  );

  const close = useCallback(
    (id: string) => {
      setItems((prev) => prev.map((item) => (item.id === id ? { ...item, leaving: true } : item)));
      const removeTimer = window.setTimeout(() => remove(id), LEAVE_DURATION_MS);
      registerTimer(id, removeTimer);
    },
    [registerTimer, remove],
  );

  const notify = useCallback(
    (input: NotifyInput) => {
      const id = generateId();
      const durationMs = input.durationMs ?? DEFAULT_DURATION_MS[input.tone];
      const nextItem: NotificationItem = {
        id,
        tone: input.tone,
        message: input.message,
        description: input.description,
        actionLabel: input.actionLabel,
        onAction: input.onAction,
        actionLoading: false,
        entered: false,
        leaving: false,
        durationMs,
        createdAt: Date.now(),
      };
      setItems((prev) => {
        const next = [...prev, nextItem];
        if (next.length <= MAX_VISIBLE) return next;
        const overflow = next.length - MAX_VISIBLE;
        const toDrop = next.slice(0, overflow);
        toDrop.forEach((item) => clearTimers(item.id));
        return next.slice(overflow);
      });

      const enterTimer = window.setTimeout(() => {
        setItems((prev) => prev.map((item) => (item.id === id ? { ...item, entered: true } : item)));
      }, ENTER_DELAY_MS);
      registerTimer(id, enterTimer);

      if (durationMs > 0) {
        const dismissTimer = window.setTimeout(() => close(id), durationMs);
        registerTimer(id, dismissTimer);
      }
      return id;
    },
    [clearTimers, close, registerTimer],
  );

  const success = useCallback(
    (message: string, durationMs?: number) => notify({ tone: "success", message, durationMs }),
    [notify],
  );
  const error = useCallback(
    (message: string, durationMs?: number) => notify({ tone: "error", message, durationMs }),
    [notify],
  );
  const warning = useCallback(
    (message: string, durationMs?: number) => notify({ tone: "warning", message, durationMs }),
    [notify],
  );
  const info = useCallback(
    (message: string, durationMs?: number) => notify({ tone: "info", message, durationMs }),
    [notify],
  );

  const onAction = useCallback(
    async (id: string) => {
      const action = itemsRef.current.find((item) => item.id === id)?.onAction;
      clearTimers(id);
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
        close(id);
      } catch {
        setItems((prev) => prev.map((item) => (item.id === id ? { ...item, actionLoading: false } : item)));
      }
    },
    [clearTimers, close],
  );

  const handlePauseEnter = useCallback(() => {
    if (paused) return;
    setPaused(true);
    pausedAtRef.current = Date.now();
    itemsRef.current.forEach((item) => clearTimers(item.id));
  }, [clearTimers, paused]);

  const handlePauseLeave = useCallback(() => {
    if (!paused) return;
    const pauseStart = pausedAtRef.current ?? Date.now();
    const pausedFor = Date.now() - pauseStart;
    pausedAtRef.current = null;
    setPaused(false);

    itemsRef.current.forEach((item) => {
      if (item.leaving || item.durationMs <= 0) return;
      const prevAccum = pauseAccumRef.current.get(item.id) ?? 0;
      const nextAccum = prevAccum + pausedFor;
      pauseAccumRef.current.set(item.id, nextAccum);

      const elapsed = Date.now() - item.createdAt - nextAccum;
      const remaining = Math.max(0, item.durationMs - elapsed);
      if (remaining <= 0) {
        close(item.id);
        return;
      }
      const dismissTimer = window.setTimeout(() => close(item.id), remaining);
      registerTimer(item.id, dismissTimer);
    });
  }, [close, paused, registerTimer]);

  useEffect(() => {
    return () => {
      timersRef.current.forEach((timers) => {
        timers.forEach((timer) => window.clearTimeout(timer));
      });
      timersRef.current.clear();
      pauseAccumRef.current.clear();
    };
  }, []);

  const value = useMemo<NotificationContextValue>(
    () => ({ notify, success, error, warning, info, close }),
    [close, error, info, notify, success, warning],
  );

  const visibleItems = items.slice(-MAX_VISIBLE);

  return (
    <NotificationContext.Provider value={value}>
      {children}
      {visibleItems.length > 0 ? (
        <div
          className="pointer-events-none fixed inset-x-3 top-[max(12px,env(safe-area-inset-top))] z-[120] flex flex-col items-stretch gap-2.5 sm:inset-x-auto sm:right-6 sm:top-6 sm:items-end"
          onMouseEnter={handlePauseEnter}
          onMouseLeave={handlePauseLeave}
          onFocus={handlePauseEnter}
          onBlur={handlePauseLeave}
        >
          {visibleItems.map((item) => {
            const Icon = TONE_ICON[item.tone];
            const tone = TONE_STYLES[item.tone];
            const isAutoDismiss = item.durationMs > 0 && !item.leaving;
            const showProgress = isAutoDismiss;
            return (
              <div
                key={item.id}
                aria-live={item.tone === "error" ? "assertive" : "polite"}
                role={item.tone === "error" ? "alert" : "status"}
                data-entered={item.entered}
                data-leaving={item.leaving}
                aria-atomic="true"
                className={`pointer-events-auto relative w-full overflow-hidden rounded-[16px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] shadow-[var(--shadow-raised)] transition-[transform,opacity] duration-200 ease-out will-change-transform motion-reduce:transform-none motion-reduce:transition-none sm:w-[390px] ${
                  item.entered && !item.leaving
                    ? "translate-x-0 translate-y-0 scale-100 opacity-100"
                    : "translate-x-2 translate-y-2 scale-[0.98] opacity-0"
                }`}
              >
                <span className={`absolute inset-y-0 left-0 w-1 ${tone.accent}`} aria-hidden="true" />
                <div className="flex items-start gap-3 py-3 pl-4 pr-2 sm:py-3.5">
                  <span className={`mt-0.5 inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-full ring-1 ${tone.icon} ${tone.iconSurface}`}>
                    <Icon className="h-[17px] w-[17px]" strokeWidth={2.25} aria-hidden="true" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <p className="text-[14px] font-semibold leading-5 text-[var(--color-text-strong)]">
                      {item.message}
                    </p>
                    {item.description ? (
                      <p className="mt-1 text-[13px] leading-5 text-[var(--color-text-muted)]">
                        {item.description}
                      </p>
                    ) : null}
                    {item.actionLabel ? (
                      <button
                        type="button"
                        disabled={item.actionLoading}
                        onClick={() => void onAction(item.id)}
                        aria-busy={item.actionLoading || undefined}
                        className={`mt-2.5 inline-flex min-h-9 items-center gap-1.5 rounded-[10px] px-3 text-[13px] font-semibold transition focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] disabled:cursor-wait disabled:opacity-60 ${tone.action}`}
                      >
                        {item.actionLoading ? <LoaderCircle className="h-3.5 w-3.5 animate-spin motion-reduce:animate-none" aria-hidden="true" /> : null}
                        {item.actionLabel}
                      </button>
                    ) : null}
                  </div>
                  <button
                    type="button"
                    onClick={() => close(item.id)}
                    aria-label={t("notifications.dismiss")}
                    className="-mt-1 inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
                  >
                    <X className="h-3.5 w-3.5" />
                  </button>
                </div>
                {showProgress ? (
                  <div className="absolute inset-x-0 bottom-0 h-[2px] bg-[var(--color-border-subtle)]">
                    <div
                      aria-hidden="true"
                      className={`h-full origin-right motion-reduce:hidden ${tone.progress}`}
                      style={{
                        animation: `notification-progress ${item.durationMs}ms linear forwards`,
                        animationPlayState: paused ? "paused" : "running",
                      }}
                    />
                  </div>
                ) : null}
              </div>
            );
          })}
        </div>
      ) : null}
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
