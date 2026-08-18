"use client";

import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";

export type NotificationCategory =
  | "budget_alert"
  | "receipt_processed"
  | "mail_import_ready"
  | "transaction_recorded"
  | "system";

export type NotificationPriority = "high" | "medium" | "low";

export type AppNotification = {
  id: string;
  type: NotificationCategory;
  title: string;
  message: string;
  timestamp: string; // ISO string
  read: boolean;
  priority: NotificationPriority;
  actionUrl?: string;
  actionLabel?: string;
};

type NotificationCenterContextValue = {
  notifications: AppNotification[];
  unreadCount: number;
  isOpen: boolean;
  setIsOpen: (open: boolean) => void;
  toggleOpen: () => void;
  markAsRead: (id: string) => void;
  markAllAsRead: () => void;
  deleteNotification: (id: string) => void;
  clearAll: () => void;
  addNotification: (
    item: Omit<AppNotification, "id" | "timestamp" | "read"> & {
      id?: string;
      timestamp?: string;
      read?: boolean;
    },
  ) => void;
};

const STORAGE_KEY = "kakeibo_in_app_notifications";

const DEFAULT_NOTIFICATIONS: AppNotification[] = [
  {
    id: "notif-budget-alert-1",
    type: "budget_alert",
    title: "Cảnh báo ngân sách Ăn uống",
    message: "Bạn đã chi tiêu đạt 85% hạn mức ngân sách tháng này. Hãy cân đối cho các ngày còn lại.",
    timestamp: new Date(Date.now() - 1000 * 60 * 25).toISOString(), // 25 mins ago
    read: false,
    priority: "high",
    actionUrl: "/budgets",
    actionLabel: "Xem ngân sách",
  },
  {
    id: "notif-mail-import-1",
    type: "mail_import_ready",
    title: "Sao kê email mới cần duyệt",
    message: "Hệ thống đã tự động quét thấy 3 giao dịch mới từ hóa đơn điện tử.",
    timestamp: new Date(Date.now() - 1000 * 60 * 180).toISOString(), // 3 hours ago
    read: false,
    priority: "medium",
    actionUrl: "/tools/mail-import",
    actionLabel: "Duyệt giao dịch",
  },
  {
    id: "notif-system-welcome",
    type: "system",
    title: "Chào mừng đến với Kakeibo 2.0",
    message: "Trải nghiệm quản lý tài chính theo phương pháp Kakeibo Nhật Bản trực quan và bảo mật.",
    timestamp: new Date(Date.now() - 1000 * 60 * 60 * 24).toISOString(), // 1 day ago
    read: true,
    priority: "low",
  },
];

const NotificationCenterContext = createContext<NotificationCenterContextValue | undefined>(
  undefined,
);

function loadStoredNotifications(): AppNotification[] {
  if (typeof window === "undefined") return DEFAULT_NOTIFICATIONS;
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(DEFAULT_NOTIFICATIONS));
      return DEFAULT_NOTIFICATIONS;
    }
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : DEFAULT_NOTIFICATIONS;
  } catch {
    return DEFAULT_NOTIFICATIONS;
  }
}

function saveNotifications(items: AppNotification[]) {
  if (typeof window === "undefined") return;
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(items));
  } catch {
    // best-effort persistence
  }
}

export function NotificationCenterProvider({ children }: { children: React.ReactNode }) {
  const [notifications, setNotifications] = useState<AppNotification[]>(() =>
    loadStoredNotifications(),
  );
  const [isOpen, setIsOpen] = useState(false);
  const [mounted, setMounted] = useState(false);

  useEffect(() => {
    setNotifications(loadStoredNotifications());
    setMounted(true);
  }, []);

  useEffect(() => {
    if (mounted) {
      saveNotifications(notifications);
    }
  }, [notifications, mounted]);

  const unreadCount = useMemo(
    () => notifications.filter((item) => !item.read).length,
    [notifications],
  );

  const toggleOpen = useCallback(() => {
    setIsOpen((prev) => !prev);
  }, []);

  const markAsRead = useCallback((id: string) => {
    setNotifications((prev) =>
      prev.map((item) => (item.id === id ? { ...item, read: true } : item)),
    );
  }, []);

  const markAllAsRead = useCallback(() => {
    setNotifications((prev) => prev.map((item) => ({ ...item, read: true })));
  }, []);

  const deleteNotification = useCallback((id: string) => {
    setNotifications((prev) => prev.filter((item) => item.id !== id));
  }, []);

  const clearAll = useCallback(() => {
    setNotifications([]);
  }, []);

  const addNotification = useCallback(
    (
      item: Omit<AppNotification, "id" | "timestamp" | "read"> & {
        id?: string;
        timestamp?: string;
        read?: boolean;
      },
    ) => {
      const newItem: AppNotification = {
        id: item.id || `notif-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
        type: item.type,
        title: item.title,
        message: item.message,
        timestamp: item.timestamp || new Date().toISOString(),
        read: item.read ?? false,
        priority: item.priority || "medium",
        actionUrl: item.actionUrl,
        actionLabel: item.actionLabel,
      };
      setNotifications((prev) => [newItem, ...prev]);
    },
    [],
  );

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
      addNotification,
    }),
    [
      notifications,
      unreadCount,
      isOpen,
      toggleOpen,
      markAsRead,
      markAllAsRead,
      deleteNotification,
      clearAll,
      addNotification,
    ],
  );

  return (
    <NotificationCenterContext.Provider value={value}>
      {children}
    </NotificationCenterContext.Provider>
  );
}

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
  addNotification: () => {},
};

export function useNotificationCenter() {
  const context = useContext(NotificationCenterContext);
  return context ?? DEFAULT_CONTEXT_VALUE;
}
