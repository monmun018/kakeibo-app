"use client";

import React, {
  createContext,
  useCallback,
  useContext,
  useMemo,
  useState,
} from "react";
import { useUnreadNotificationCount } from "../../features/notifications/queries";

export type NotificationCenterContextValue = {
  unreadCount: number;
  isOpen: boolean;
  setIsOpen: (open: boolean | ((prev: boolean) => boolean)) => void;
  toggleOpen: () => void;
};

const DEFAULT_CONTEXT_VALUE: NotificationCenterContextValue = {
  unreadCount: 0,
  isOpen: false,
  setIsOpen: () => {},
  toggleOpen: () => {},
};

const NotificationCenterContext =
  createContext<NotificationCenterContextValue>(DEFAULT_CONTEXT_VALUE);

export function NotificationCenterProvider({
  children,
}: {
  children: React.ReactNode;
}) {
  const [isOpen, setIsOpen] = useState(false);
  const { data: unreadData } = useUnreadNotificationCount();
  const unreadCount = unreadData?.count ?? 0;

  const toggleOpen = useCallback(() => {
    setIsOpen((prev) => !prev);
  }, []);

  const value = useMemo(
    () => ({
      unreadCount,
      isOpen,
      setIsOpen,
      toggleOpen,
    }),
    [unreadCount, isOpen, toggleOpen],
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
