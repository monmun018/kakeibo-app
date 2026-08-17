"use client";

import {
  AlertTriangle,
  ArrowRight,
  Bell,
  Check,
  CheckCheck,
  Mail,
  Receipt,
  Sparkles,
  Trash2,
  X,
} from "lucide-react";
import Link from "next/link";
import React, { useEffect, useMemo, useState } from "react";
import { useI18n } from "../i18n-provider";
import {
  AppNotification,
  NotificationCategory,
  useNotificationCenter,
} from "./notification-center-provider";

function formatRelativeTime(
  timestamp: string,
  t: (key: string, params?: Record<string, string | number>) => string,
): string {
  try {
    const date = new Date(timestamp);
    const now = Date.now();
    const diffMs = now - date.getTime();
    const diffMins = Math.floor(diffMs / (1000 * 60));
    const diffHours = Math.floor(diffMs / (1000 * 60 * 60));
    const diffDays = Math.floor(diffMs / (1000 * 60 * 60 * 24));

    if (diffMins < 1) return t("notifications.justNow") || "Vừa xong";
    if (diffMins < 60) return `${diffMins} ${t("notifications.minutesAgo") || "phút trước"}`;
    if (diffHours < 24) return `${diffHours} ${t("notifications.hoursAgo") || "giờ trước"}`;
    if (diffDays === 1) return t("notifications.yesterday") || "Hôm qua";
    if (diffDays < 7) return `${diffDays} ${t("notifications.daysAgo") || "ngày trước"}`;

    return date.toLocaleDateString(undefined, {
      month: "short",
      day: "numeric",
      year: date.getFullYear() !== new Date().getFullYear() ? "numeric" : undefined,
    });
  } catch {
    return timestamp;
  }
}

function CategoryBadge({ type }: { type: NotificationCategory }) {
  switch (type) {
    case "budget_alert":
      return (
        <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-2xl bg-amber-500/10 text-amber-600 ring-1 ring-amber-500/20">
          <AlertTriangle className="h-4 w-4" />
        </div>
      );
    case "receipt_processed":
      return (
        <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-2xl bg-emerald-500/10 text-emerald-600 ring-1 ring-emerald-500/20">
          <Receipt className="h-4 w-4" />
        </div>
      );
    case "mail_import_ready":
      return (
        <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-2xl bg-purple-500/10 text-purple-600 ring-1 ring-purple-500/20">
          <Mail className="h-4 w-4" />
        </div>
      );
    case "transaction_recorded":
      return (
        <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-2xl bg-sky-500/10 text-sky-600 ring-1 ring-sky-500/20">
          <Sparkles className="h-4 w-4" />
        </div>
      );
    case "system":
    default:
      return (
        <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-2xl bg-[var(--color-primary-50)] text-[var(--color-primary-600)] ring-1 ring-[var(--color-primary-200)]">
          <Bell className="h-4 w-4" />
        </div>
      );
  }
}

export function NotificationCenter() {
  const { t } = useI18n();
  const {
    notifications,
    unreadCount,
    isOpen,
    setIsOpen,
    markAsRead,
    markAllAsRead,
    deleteNotification,
    clearAll,
  } = useNotificationCenter();

  const [filter, setFilter] = useState<"all" | "unread" | "alerts">("all");

  // Close on Escape
  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape" && isOpen) {
        setIsOpen(false);
      }
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [isOpen, setIsOpen]);

  // Lock body scroll when open on mobile
  useEffect(() => {
    if (isOpen) {
      document.body.style.overflow = "hidden";
    } else {
      document.body.style.overflow = "";
    }
    return () => {
      document.body.style.overflow = "";
    };
  }, [isOpen]);

  const filteredNotifications = useMemo(() => {
    return notifications.filter((item) => {
      if (filter === "unread") return !item.read;
      if (filter === "alerts") return item.type === "budget_alert" || item.priority === "high";
      return true;
    });
  }, [notifications, filter]);

  if (!isOpen) return null;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="notification-center-title"
      className="fixed inset-0 z-50 flex justify-end"
    >
      {/* Backdrop */}
      <div
        onClick={() => setIsOpen(false)}
        className="fixed inset-0 bg-black/40 backdrop-blur-xs transition-opacity duration-300 animate-in fade-in"
        aria-hidden="true"
      />

      {/* Drawer Panel */}
      <div className="relative z-10 flex h-full w-full max-w-md flex-col border-l border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-2xl transition-transform duration-300 animate-in slide-in-from-right sm:w-[420px]">
        {/* Header */}
        <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] px-5 py-4">
          <div className="flex items-center gap-2.5">
            <h2
              id="notification-center-title"
              className="text-base font-bold text-[var(--color-text-strong)]"
            >
              {t("notifications.title") || "Thông báo"}
            </h2>
            {unreadCount > 0 ? (
              <span className="flex h-5 items-center justify-center rounded-full bg-[var(--color-error-500)] px-2 text-xs font-bold text-white shadow-xs">
                {unreadCount}
              </span>
            ) : null}
          </div>

          <div className="flex items-center gap-1.5">
            {unreadCount > 0 ? (
              <button
                type="button"
                onClick={markAllAsRead}
                title={t("notifications.markAllRead") || "Đánh dấu tất cả đã đọc"}
                className="inline-flex h-8 items-center gap-1 rounded-xl px-2.5 text-xs font-semibold text-[var(--color-primary-600)] transition hover:bg-[var(--color-primary-50)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
              >
                <CheckCheck className="h-3.5 w-3.5" />
                <span className="hidden sm:inline">
                  {t("notifications.markAllRead") || "Đã đọc"}
                </span>
              </button>
            ) : null}

            {notifications.length > 0 ? (
              <button
                type="button"
                onClick={clearAll}
                title={t("notifications.clearAll") || "Xóa tất cả"}
                className="inline-flex h-8 w-8 items-center justify-center rounded-xl text-[var(--color-text-muted)] transition hover:bg-[var(--color-error-50)] hover:text-[var(--color-error-600)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
              >
                <Trash2 className="h-4 w-4" />
              </button>
            ) : null}

            <button
              type="button"
              onClick={() => setIsOpen(false)}
              aria-label={t("common.close") || "Close"}
              className="inline-flex h-8 w-8 items-center justify-center rounded-xl text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        </div>

        {/* Filter Tabs */}
        <div className="flex items-center gap-1.5 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/50 px-4 py-2.5">
          <button
            type="button"
            onClick={() => setFilter("all")}
            className={`rounded-xl px-3 py-1.5 text-xs font-semibold transition ${
              filter === "all"
                ? "bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs"
                : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
            }`}
          >
            {t("notifications.all") || "Tất cả"} ({notifications.length})
          </button>
          <button
            type="button"
            onClick={() => setFilter("unread")}
            className={`rounded-xl px-3 py-1.5 text-xs font-semibold transition ${
              filter === "unread"
                ? "bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs"
                : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
            }`}
          >
            {t("notifications.unread") || "Chưa đọc"} ({unreadCount})
          </button>
          <button
            type="button"
            onClick={() => setFilter("alerts")}
            className={`rounded-xl px-3 py-1.5 text-xs font-semibold transition ${
              filter === "alerts"
                ? "bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs"
                : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]"
            }`}
          >
            {t("notifications.alerts") || "Cảnh báo"}
          </button>
        </div>

        {/* Notification List */}
        <div className="flex-1 overflow-y-auto p-4 space-y-2.5">
          {filteredNotifications.length === 0 ? (
            <div className="flex h-full flex-col items-center justify-center p-6 text-center">
              <div className="flex h-14 w-14 items-center justify-center rounded-full bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                <Bell className="h-6 w-6" />
              </div>
              <h3 className="mt-3 text-sm font-bold text-[var(--color-text-strong)]">
                {t("notifications.empty") || "Không có thông báo nào"}
              </h3>
              <p className="mt-1 max-w-[240px] text-xs text-[var(--color-text-muted)]">
                {t("notifications.emptyDescription") ||
                  "Các cập nhật về ngân sách, sao kê và hóa đơn sẽ xuất hiện tại đây."}
              </p>
            </div>
          ) : (
            filteredNotifications.map((item) => (
              <div
                key={item.id}
                className={`group relative flex items-start gap-3.5 rounded-2xl border p-3.5 transition ${
                  !item.read
                    ? "border-[var(--color-primary-200)] bg-[var(--color-primary-50)]/30"
                    : "border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] hover:bg-[var(--color-surface-muted)]/50"
                }`}
              >
                <CategoryBadge type={item.type} />

                <div className="min-w-0 flex-1">
                  <div className="flex items-center justify-between gap-2">
                    <h4
                      className={`text-xs font-bold leading-tight ${
                        !item.read
                          ? "text-[var(--color-text-strong)]"
                          : "text-[var(--color-text-muted)]"
                      }`}
                    >
                      {item.title}
                    </h4>
                    <span className="shrink-0 text-[11px] text-[var(--color-text-muted)]">
                      {formatRelativeTime(item.timestamp, t)}
                    </span>
                  </div>

                  <p className="mt-1 text-xs leading-relaxed text-[var(--color-text-muted)]">
                    {item.message}
                  </p>

                  {item.actionUrl ? (
                    <div className="mt-2.5">
                      <Link
                        href={item.actionUrl}
                        onClick={() => {
                          markAsRead(item.id);
                          setIsOpen(false);
                        }}
                        className="inline-flex items-center gap-1.5 rounded-lg bg-[var(--color-surface-default)] px-2.5 py-1 text-xs font-semibold text-[var(--color-primary-700)] shadow-2xs ring-1 ring-[var(--color-border-default)] transition hover:bg-[var(--color-surface-muted)]"
                      >
                        <span>{item.actionLabel || t("notifications.viewDetails") || "Xem"}</span>
                        <ArrowRight className="h-3 w-3" />
                      </Link>
                    </div>
                  ) : null}
                </div>

                {/* Item Actions */}
                <div className="flex shrink-0 flex-col items-center gap-1 opacity-80 group-hover:opacity-100">
                  {!item.read ? (
                    <button
                      type="button"
                      onClick={() => markAsRead(item.id)}
                      title={t("notifications.markRead") || "Đánh dấu đã đọc"}
                      className="inline-flex h-6 w-6 items-center justify-center rounded-lg text-[var(--color-primary-600)] transition hover:bg-[var(--color-primary-100)]"
                    >
                      <Check className="h-3.5 w-3.5" />
                    </button>
                  ) : null}

                  <button
                    type="button"
                    onClick={() => deleteNotification(item.id)}
                    title={t("notifications.delete") || "Xóa"}
                    className="inline-flex h-6 w-6 items-center justify-center rounded-lg text-[var(--color-text-muted)] transition hover:bg-[var(--color-error-50)] hover:text-[var(--color-error-600)]"
                  >
                    <X className="h-3.5 w-3.5" />
                  </button>
                </div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
}
