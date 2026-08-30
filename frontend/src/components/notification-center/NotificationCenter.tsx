"use client";

import { Dialog, DialogBackdrop, DialogPanel, DialogTitle } from "@headlessui/react";
import {
  AlertTriangle,
  ArrowRight,
  Bell,
  Check,
  CheckCheck,
  FileDown,
  Mail,
  Receipt,
  Sparkles,
  Trash2,
  X,
} from "lucide-react";
import Link from "next/link";
import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { useI18n } from "../i18n-provider";
import { resolveNotificationPresentation } from "../../features/notifications/presentation";
import type {
  Notification,
  NotificationCategory,
  NotificationFilter,
  NotificationType,
} from "../../features/notifications/model";
import {
  notificationKeys,
  useDismissAllNotificationsMutation,
  useDismissNotificationMutation,
  useMarkAllNotificationsAsReadMutation,
  useMarkNotificationAsReadMutation,
  useNotifications,
} from "../../features/notifications/queries";
import { useNotificationCenter } from "./notification-center-provider";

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

    if (diffMins < 1) return t("notifications.justNow") || "Just now";
    if (diffMins < 60) return `${diffMins} ${t("notifications.minutesAgo") || "m ago"}`;
    if (diffHours < 24) return `${diffHours} ${t("notifications.hoursAgo") || "h ago"}`;
    if (diffDays === 1) return t("notifications.yesterday") || "Yesterday";
    if (diffDays < 7) return `${diffDays} ${t("notifications.daysAgo") || "d ago"}`;

    return date.toLocaleDateString(undefined, {
      month: "short",
      day: "numeric",
      year: date.getFullYear() !== new Date().getFullYear() ? "numeric" : undefined,
    });
  } catch {
    return timestamp;
  }
}

function CategoryBadge({
  category,
  type,
}: {
  category?: NotificationCategory;
  type: NotificationType;
}) {
  if (category === "BUDGET" || type === "BUDGET_THRESHOLD_REACHED") {
    return (
      <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-amber-500/10 text-amber-600 ring-1 ring-amber-500/20">
        <AlertTriangle className="h-5 w-5" aria-hidden="true" />
      </div>
    );
  }

  if (category === "RECEIPT" || type === "RECEIPT_READY_FOR_REVIEW") {
    return (
      <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-emerald-500/10 text-emerald-600 ring-1 ring-emerald-500/20">
        <Receipt className="h-5 w-5" aria-hidden="true" />
      </div>
    );
  }

  if (category === "MAIL_IMPORT" || type === "MAIL_IMPORT_READY_FOR_REVIEW") {
    return (
      <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-purple-500/10 text-purple-600 ring-1 ring-purple-500/20">
        <Mail className="h-5 w-5" aria-hidden="true" />
      </div>
    );
  }

  if (category === "EXPORT" || type === "EXPORT_COMPLETED" || type === "EXPORT_FAILED") {
    return (
      <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-sky-500/10 text-sky-600 ring-1 ring-sky-500/20">
        <FileDown className="h-5 w-5" aria-hidden="true" />
      </div>
    );
  }

  return (
    <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-[var(--color-primary-50)] text-[var(--color-primary-600)] ring-1 ring-[var(--color-primary-200)]">
      <Bell className="h-5 w-5" aria-hidden="true" />
    </div>
  );
}

type FailedAction =
  | { type: "MARK_READ"; id: string }
  | { type: "MARK_ALL_READ" }
  | { type: "DISMISS"; id: string }
  | { type: "DISMISS_ALL" };

export function NotificationCenter() {
  const { t } = useI18n();
  const queryClient = useQueryClient();
  const { isOpen, setIsOpen, unreadCount } = useNotificationCenter();
  const [filter, setFilter] = useState<NotificationFilter>("ALL");
  const [actionError, setActionError] = useState<FailedAction | null>(null);

  const prevIsOpenRef = useRef(isOpen);
  useEffect(() => {
    if (isOpen && !prevIsOpenRef.current) {
      queryClient.invalidateQueries({ queryKey: notificationKeys.list(filter) });
    }
    prevIsOpenRef.current = isOpen;
  }, [isOpen, filter, queryClient]);

  const {
    data: listData,
    isLoading,
    isError,
    refetch,
    hasNextPage,
    fetchNextPage,
    isFetchingNextPage,
  } = useNotifications(filter, isOpen);

  const markReadMutation = useMarkNotificationAsReadMutation();
  const markAllReadMutation = useMarkAllNotificationsAsReadMutation();
  const dismissMutation = useDismissNotificationMutation();
  const dismissAllMutation = useDismissAllNotificationsMutation();

  const handleMarkRead = useCallback(
    (id: string) => {
      markReadMutation.mutate(id, {
        onSuccess: () => setActionError(null),
        onError: () => setActionError({ type: "MARK_READ", id }),
      });
    },
    [markReadMutation],
  );

  const handleMarkAllRead = useCallback(() => {
    markAllReadMutation.mutate(undefined, {
      onSuccess: () => setActionError(null),
      onError: () => setActionError({ type: "MARK_ALL_READ" }),
    });
  }, [markAllReadMutation]);

  const handleDismiss = useCallback(
    (id: string) => {
      dismissMutation.mutate(id, {
        onSuccess: () => setActionError(null),
        onError: () => setActionError({ type: "DISMISS", id }),
      });
    },
    [dismissMutation],
  );

  const handleDismissAll = useCallback(() => {
    dismissAllMutation.mutate(undefined, {
      onSuccess: () => setActionError(null),
      onError: () => setActionError({ type: "DISMISS_ALL" }),
    });
  }, [dismissAllMutation]);

  const handleRetryAction = useCallback(() => {
    if (!actionError) return;
    switch (actionError.type) {
      case "MARK_READ":
        handleMarkRead(actionError.id);
        break;
      case "MARK_ALL_READ":
        handleMarkAllRead();
        break;
      case "DISMISS":
        handleDismiss(actionError.id);
        break;
      case "DISMISS_ALL":
        handleDismissAll();
        break;
    }
  }, [actionError, handleMarkRead, handleMarkAllRead, handleDismiss, handleDismissAll]);

  const notifications = useMemo<Notification[]>(
    () => listData?.pages.flatMap((page) => page.items) ?? [],
    [listData],
  );

  const totalCount = listData?.pages[0]?.total;

  return (
    <Dialog
      open={isOpen}
      onClose={() => setIsOpen(false)}
      className="relative z-50"
    >
      {/* Backdrop */}
      <DialogBackdrop
        transition
        className="fixed inset-0 bg-black/40 backdrop-blur-xs transition-opacity duration-300 ease-out data-closed:opacity-0 motion-reduce:transition-none"
      />

      {/* Drawer Container */}
      <div className="fixed inset-0 flex justify-end">
        <DialogPanel
          transition
          className="relative flex h-full w-full max-w-md flex-col border-l border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-2xl transition-transform duration-300 ease-out data-closed:translate-x-full motion-reduce:transition-none sm:w-[420px] max-w-full overflow-x-hidden"
        >
          {/* Header */}
          <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] px-5 py-4">
            <div className="flex items-center gap-2.5 min-w-0">
              <DialogTitle
                id="notification-center-title"
                className="truncate text-base font-bold text-[var(--color-text-strong)]"
              >
                {t("notifications.title") || "Notifications"}
              </DialogTitle>
              {unreadCount > 0 ? (
                <span className="flex h-5 items-center justify-center rounded-full bg-[var(--color-error-500)] px-2 text-xs font-bold text-white shadow-xs">
                  {unreadCount}
                </span>
              ) : null}
            </div>

            {/* Header Actions - 44x44 targets with gap-2 */}
            <div className="flex items-center gap-2 shrink-0">
              {unreadCount > 0 ? (
                <button
                  type="button"
                  onClick={handleMarkAllRead}
                  disabled={markAllReadMutation.isPending}
                  aria-busy={markAllReadMutation.isPending ? "true" : undefined}
                  aria-label={t("notifications.markAllRead") || "Mark all read"}
                  title={t("notifications.markAllRead") || "Mark all read"}
                  className="inline-flex h-11 items-center justify-center gap-1.5 rounded-xl px-3 text-xs font-semibold text-[var(--color-primary-600)] transition hover:bg-[var(--color-primary-50)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)] disabled:opacity-50 disabled:pointer-events-none"
                >
                  <CheckCheck className="h-5 w-5" aria-hidden="true" />
                  <span className="hidden sm:inline">
                    {t("notifications.markAllRead") || "Mark all read"}
                  </span>
                </button>
              ) : null}

              {notifications.length > 0 ? (
                <button
                  type="button"
                  onClick={handleDismissAll}
                  disabled={dismissAllMutation.isPending}
                  aria-busy={dismissAllMutation.isPending ? "true" : undefined}
                  aria-label={t("notifications.clearAll") || "Clear all"}
                  title={t("notifications.clearAll") || "Clear all"}
                  className="inline-flex h-11 w-11 items-center justify-center rounded-xl text-[var(--color-text-muted)] transition hover:bg-[var(--color-error-50)] hover:text-[var(--color-error-600)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)] disabled:opacity-50 disabled:pointer-events-none"
                >
                  <Trash2 className="h-5 w-5" aria-hidden="true" />
                </button>
              ) : null}

              <button
                type="button"
                onClick={() => setIsOpen(false)}
                aria-label={t("notifications.close") || t("common.close") || "Close notifications"}
                title={t("notifications.close") || t("common.close") || "Close notifications"}
                className="inline-flex h-11 w-11 items-center justify-center rounded-xl text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
              >
                <X className="h-5 w-5" aria-hidden="true" />
              </button>
            </div>
          </div>

          {/* Filter Tabs */}
          <div
            role="tablist"
            className="flex items-center gap-1.5 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/50 p-2"
          >
            <button
              type="button"
              role="tab"
              aria-selected={filter === "ALL"}
              onClick={() => setFilter("ALL")}
              className={`flex-1 rounded-xl py-2 px-3 text-xs font-semibold transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)] ${
                filter === "ALL"
                  ? "bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)] hover:bg-[var(--color-surface-default)]/50"
              }`}
            >
              {t("notifications.all") || "All"}
              {filter === "ALL" && totalCount !== undefined ? ` (${totalCount})` : ""}
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={filter === "UNREAD"}
              onClick={() => setFilter("UNREAD")}
              className={`flex-1 rounded-xl py-2 px-3 text-xs font-semibold transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)] ${
                filter === "UNREAD"
                  ? "bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)] hover:bg-[var(--color-surface-default)]/50"
              }`}
            >
              {t("notifications.unread") || "Unread"}
              {unreadCount > 0 ? ` (${unreadCount})` : ""}
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={filter === "ALERTS"}
              onClick={() => setFilter("ALERTS")}
              className={`flex-1 rounded-xl py-2 px-3 text-xs font-semibold transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)] ${
                filter === "ALERTS"
                  ? "bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-xs"
                  : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)] hover:bg-[var(--color-surface-default)]/50"
              }`}
            >
              {t("notifications.alerts") || "Alerts"}
            </button>
          </div>

          {/* Drawer Body */}
          <div className="flex-1 overflow-y-auto p-4 space-y-3">
            {/* Drawer-Attached Action Error Recovery Region */}
            {actionError ? (
              <div
                role="alert"
                data-testid="notification-action-error"
                className="flex items-center justify-between gap-3 rounded-2xl border border-[var(--color-error-200)] bg-[var(--color-error-50)] p-3 text-xs text-[var(--color-error-700)] shadow-xs"
              >
                <div className="flex items-center gap-2 min-w-0">
                  <AlertTriangle
                    className="h-4 w-4 shrink-0 text-[var(--color-error-600)]"
                    aria-hidden="true"
                  />
                  <span className="truncate font-medium">
                    {t("notifications.actionErrorDescription") ||
                      t("notifications.actionErrorTitle") ||
                      "There was a problem updating notifications. Please try again."}
                  </span>
                </div>
                <button
                  type="button"
                  onClick={handleRetryAction}
                  className="inline-flex h-8 shrink-0 items-center justify-center rounded-xl bg-[var(--color-surface-default)] px-3 text-xs font-semibold text-[var(--color-error-700)] shadow-2xs ring-1 ring-[var(--color-error-200)] transition hover:bg-[var(--color-error-50)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
                >
                  {t("notifications.retry") || "Retry"}
                </button>
              </div>
            ) : null}

            {/* Loading / Skeleton State */}
            {isLoading && notifications.length === 0 ? (
              <div data-testid="notification-skeleton" className="space-y-3">
                {[1, 2, 3].map((i) => (
                  <div
                    key={i}
                    className="flex items-start gap-3.5 rounded-2xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-3.5 animate-pulse"
                  >
                    <div className="h-10 w-10 rounded-2xl bg-[var(--color-surface-muted)] shrink-0" />
                    <div className="flex-1 space-y-2 py-1">
                      <div className="h-3.5 w-3/4 rounded bg-[var(--color-surface-muted)]" />
                      <div className="h-3 w-1/2 rounded bg-[var(--color-surface-muted)]" />
                    </div>
                  </div>
                ))}
              </div>
            ) : null}

            {/* Error State (Drawer-Attached) */}
            {isError ? (
              <div className="flex flex-col items-center justify-center rounded-2xl border border-[var(--color-error-200)] bg-[var(--color-error-50)] p-6 text-center">
                <AlertTriangle className="h-8 w-8 text-[var(--color-error-600)]" aria-hidden="true" />
                <h3 className="mt-2 text-sm font-bold text-[var(--color-error-700)]">
                  {t("notifications.errorTitle") || "Unable to load notifications"}
                </h3>
                <p className="mt-1 text-xs text-[var(--color-error-600)] max-w-[260px]">
                  {t("notifications.errorDescription") ||
                    "There was a problem loading your notification inbox."}
                </p>
                <button
                  type="button"
                  onClick={() => refetch()}
                  className="mt-4 inline-flex h-9 items-center justify-center rounded-xl bg-[var(--color-surface-default)] px-4 text-xs font-semibold text-[var(--color-error-700)] shadow-xs ring-1 ring-[var(--color-error-200)] transition hover:bg-[var(--color-error-50)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
                >
                  {t("notifications.retry") || "Retry"}
                </button>
              </div>
            ) : null}

            {/* Empty State */}
            {!isLoading && !isError && notifications.length === 0 ? (
              <div className="flex h-full min-h-[300px] flex-col items-center justify-center p-6 text-center">
                <div className="flex h-14 w-14 items-center justify-center rounded-full bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                  <Bell className="h-6 w-6" aria-hidden="true" />
                </div>
                <h3 className="mt-3 text-sm font-bold text-[var(--color-text-strong)]">
                  {t("notifications.empty") || "No notifications"}
                </h3>
                <p className="mt-1 max-w-[240px] text-xs text-[var(--color-text-muted)]">
                  {t("notifications.emptyDescription") ||
                    "Updates about budgets, statements, and receipts will appear here."}
                </p>
              </div>
            ) : null}

            {/* Notification Items */}
            {!isError && notifications.length > 0
              ? notifications.map((item) => {
                  const presentation = resolveNotificationPresentation(item, t);
                  const isItemMarkingRead =
                    markReadMutation.isPending && markReadMutation.variables === item.id;
                  const isItemDismissing =
                    dismissMutation.isPending && dismissMutation.variables === item.id;

                  return (
                    <div
                      key={item.id}
                      className={`group relative flex items-start gap-3.5 rounded-2xl border p-3.5 transition ${
                        !item.read
                          ? "border-[var(--color-primary-200)] bg-[var(--color-primary-50)]/30"
                          : "border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] hover:bg-[var(--color-surface-muted)]/50"
                      }`}
                    >
                      <CategoryBadge category={item.category} type={item.type} />

                      <div className="min-w-0 flex-1">
                        <div className="flex items-center justify-between gap-2">
                          <h4
                            className={`text-xs font-bold leading-tight truncate ${
                              !item.read
                                ? "text-[var(--color-text-strong)]"
                                : "text-[var(--color-text-muted)]"
                            }`}
                          >
                            {presentation.title}
                          </h4>
                          <span className="shrink-0 text-[11px] text-[var(--color-text-muted)]">
                            {formatRelativeTime(item.createdAt, t)}
                          </span>
                        </div>

                        <p className="mt-1 text-xs leading-relaxed text-[var(--color-text-muted)] break-words">
                          {presentation.message}
                        </p>

                        {presentation.actionUrl ? (
                          <div className="mt-2.5">
                            <Link
                              href={presentation.actionUrl}
                              onClick={() => {
                                handleMarkRead(item.id);
                                setIsOpen(false);
                              }}
                              className="inline-flex min-h-9 items-center gap-1.5 rounded-lg bg-[var(--color-surface-default)] px-3 py-1.5 text-xs font-semibold text-[var(--color-primary-700)] shadow-2xs ring-1 ring-[var(--color-border-default)] transition hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)]"
                            >
                              <span>
                                {presentation.actionLabel ||
                                  t("notifications.viewDetails") ||
                                  "View"}
                              </span>
                              <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
                            </Link>
                          </div>
                        ) : null}
                      </div>

                      {/* Item Actions - 44x44 targets with gap-2 */}
                      <div className="flex shrink-0 items-center gap-2">
                        {!item.read ? (
                          <button
                            type="button"
                            onClick={() => handleMarkRead(item.id)}
                            disabled={isItemMarkingRead}
                            aria-busy={isItemMarkingRead ? "true" : undefined}
                            aria-label={
                              t("notifications.markItemRead", { title: presentation.title }) ||
                              `Mark ${presentation.title} as read`
                            }
                            title={t("notifications.markRead") || "Mark as read"}
                            className="inline-flex h-11 w-11 items-center justify-center rounded-xl text-[var(--color-primary-600)] transition hover:bg-[var(--color-primary-100)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)] disabled:opacity-50 disabled:pointer-events-none"
                          >
                            <Check className="h-5 w-5" aria-hidden="true" />
                          </button>
                        ) : null}

                        <button
                          type="button"
                          onClick={() => handleDismiss(item.id)}
                          disabled={isItemDismissing}
                          aria-busy={isItemDismissing ? "true" : undefined}
                          aria-label={
                            t("notifications.dismissItem", { title: presentation.title }) ||
                            `Dismiss ${presentation.title}`
                          }
                          title={t("notifications.dismiss") || "Dismiss"}
                          className="inline-flex h-11 w-11 items-center justify-center rounded-xl text-[var(--color-text-muted)] transition hover:bg-[var(--color-error-50)] hover:text-[var(--color-error-600)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)] disabled:opacity-50 disabled:pointer-events-none"
                        >
                          <X className="h-5 w-5" aria-hidden="true" />
                        </button>
                      </div>
                    </div>
                  );
                })
              : null}

            {/* Load More Button */}
            {hasNextPage ? (
              <div className="pt-2 pb-1">
                <button
                  type="button"
                  onClick={() => fetchNextPage()}
                  disabled={isFetchingNextPage}
                  aria-busy={isFetchingNextPage ? "true" : undefined}
                  className="w-full py-2.5 rounded-xl border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] text-xs font-semibold text-[var(--color-text-muted)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)] transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--focus-ring)] disabled:opacity-50"
                >
                  {isFetchingNextPage
                    ? t("notifications.loading") || "Loading..."
                    : t("notifications.loadMore") || "Load more"}
                </button>
              </div>
            ) : null}
          </div>
        </DialogPanel>
      </div>
    </Dialog>
  );
}
