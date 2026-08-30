"use client";

import React, { createContext, useCallback, useContext, useMemo, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import type {
  Notification,
  NotificationCategory as BackendCategory,
  NotificationPriority as BackendPriority,
  NotificationType as BackendType,
} from "../../features/notifications/model";
import {
  notificationKeys,
  useDismissAllNotificationsMutation,
  useDismissNotificationMutation,
  useMarkAllNotificationsAsReadMutation,
  useMarkNotificationAsReadMutation,
  useNotifications,
  useUnreadNotificationCount,
} from "../../features/notifications/queries";

export type NotificationCategory =
  | "budget_alert"
  | "receipt_processed"
  | "mail_import_ready"
  | "transaction_recorded"
  | "system"
  | BackendCategory
  | BackendType;

export type NotificationPriority = "high" | "medium" | "low" | BackendPriority;

export type AppNotification = {
  id: string;
  type: NotificationCategory;
  title: string;
  message: string;
  timestamp: string;
  read: boolean;
  priority: NotificationPriority;
  actionUrl?: string;
  actionLabel?: string;
  category?: BackendCategory;
  contentParams?: Record<string, unknown>;
  actionType?: string | null;
  actionParams?: Record<string, unknown>;
  createdAt?: string;
};

export type NotificationCenterContextValue = {
  notifications: AppNotification[];
  unreadCount: number;
  isOpen: boolean;
  setIsOpen: (open: boolean | ((prev: boolean) => boolean)) => void;
  toggleOpen: () => void;
  markAsRead: (id: string) => void;
  markAllAsRead: () => void;
  deleteNotification: (id: string) => void;
  clearAll: () => void;
  dismiss: (id: string) => void;
  dismissAll: () => void;
  isPending: boolean;
  addNotification: (item: unknown) => void;
};

const DEFAULT_CONTEXT_VALUE: NotificationCenterContextValue = {
  notifications: [],
  unreadCount: 0,
  isOpen: false,
  setIsOpen: () => {},
  toggleOpen: () => {},
  markAsRead: () => {},
  markAllAsRead: () => {},
  deleteNotification: () => {},
  clearAll: () => {},
  dismiss: () => {},
  dismissAll: () => {},
  isPending: false,
  addNotification: () => {},
};

const NotificationCenterContext = createContext<NotificationCenterContextValue>(DEFAULT_CONTEXT_VALUE);

export function NotificationCenterProvider({
  children,
}: {
  children: React.ReactNode;
}) {
  const queryClient = useQueryClient();
  const [isOpen, setIsOpenState] = useState(false);

  const setIsOpen = useCallback(
    (openOrUpdater: boolean | ((prev: boolean) => boolean)) => {
      setIsOpenState((prev) => {
        const next =
          typeof openOrUpdater === "function" ? openOrUpdater(prev) : openOrUpdater;
        if (next && !prev) {
          queryClient.invalidateQueries({ queryKey: notificationKeys.list("ALL") });
        }
        return next;
      });
    },
    [queryClient],
  );

  const { data: unreadData } = useUnreadNotificationCount();
  const unreadCount = unreadData?.count ?? 0;

  const { data: listData } = useNotifications("ALL", isOpen);
  const notifications = useMemo<AppNotification[]>(
    () =>
      (listData?.pages.flatMap((page) => page.items) ?? []).map((item) => ({
        id: item.id,
        type: item.type as NotificationCategory,
        title: "",
        message: "",
        timestamp: item.createdAt,
        read: item.read,
        priority: item.priority as NotificationPriority,
        category: item.category,
        contentParams: item.contentParams,
        actionType: item.actionType,
        actionParams: item.actionParams,
        createdAt: item.createdAt,
      })),
    [listData],
  );

  const markReadMutation = useMarkNotificationAsReadMutation();
  const markAllReadMutation = useMarkAllNotificationsAsReadMutation();
  const dismissMutation = useDismissNotificationMutation();
  const dismissAllMutation = useDismissAllNotificationsMutation();

  const toggleOpen = useCallback(() => {
    setIsOpen((prev) => !prev);
  }, [setIsOpen]);

  const markAsRead = useCallback(
    (id: string) => {
      markReadMutation.mutate(id);
    },
    [markReadMutation],
  );

  const markAllAsRead = useCallback(() => {
    markAllReadMutation.mutate();
  }, [markAllReadMutation]);

  const deleteNotification = useCallback(
    (id: string) => {
      dismissMutation.mutate(id);
    },
    [dismissMutation],
  );

  const clearAll = useCallback(() => {
    dismissAllMutation.mutate();
  }, [dismissAllMutation]);

  const isPending =
    markReadMutation.isPending ||
    markAllReadMutation.isPending ||
    dismissMutation.isPending ||
    dismissAllMutation.isPending;

  const value = useMemo(
    () => ({
      notifications,
      unreadCount,
      isOpen,
      setIsOpen,
      toggleOpen,
      markAsRead,
      markAllAsRead,
      deleteNotification,
      clearAll,
      dismiss: deleteNotification,
      dismissAll: clearAll,
      isPending,
      addNotification: () => {},
    }),
    [
      notifications,
      unreadCount,
      isOpen,
      setIsOpen,
      toggleOpen,
      markAsRead,
      markAllAsRead,
      deleteNotification,
      clearAll,
      isPending,
    ],
  );

  return (
    <NotificationCenterContext.Provider value={value}>
      {children}
    </NotificationCenterContext.Provider>
  );
}

export function useNotificationCenter() {
  return useContext(NotificationCenterContext);
}
