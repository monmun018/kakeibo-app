"use client";

import { Bell } from "lucide-react";
import React from "react";
import { useCollapsedTooltip } from "../shell/desktop/use-collapsed-tooltip";
import { useI18n } from "../i18n-provider";
import { useNotificationCenter } from "./notification-center-provider";

export function NotificationBell({
  collapsed = false,
  className = "",
}: {
  collapsed?: boolean;
  className?: string;
}) {
  const { t } = useI18n();
  const { unreadCount, toggleOpen } = useNotificationCenter();

  const label = t("notifications.title") || "Notifications";

  const tooltip = useCollapsedTooltip(collapsed, label);

  return (
    <>
      <button
        {...tooltip.props}
        type="button"
        onClick={toggleOpen}
        aria-label={`${label}${unreadCount > 0 ? ` (${unreadCount} unread)` : ""}`}
        className={`app-sidebar-link group relative ${
          collapsed ? "app-sidebar-link-collapsed w-full" : "w-full"
        } ${className}`}
      >
        <div className="relative inline-flex h-6 w-6 shrink-0 items-center justify-center">
          <Bell
            className="h-[18px] w-[18px] transition-transform duration-200 group-hover:scale-110"
            strokeWidth={1.9}
          />
          {unreadCount > 0 ? (
            <span
              data-testid="notification-unread-badge"
              className="absolute -right-0.5 -top-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-[var(--color-error-500)] px-1 text-[10px] font-bold leading-none text-white shadow-sm ring-2 ring-[var(--color-surface-default)]"
            >
              {unreadCount > 9 ? "9+" : unreadCount}
            </span>
          ) : null}
        </div>

        {!collapsed ? (
          <div className="flex flex-1 items-center justify-between overflow-hidden">
            <span className="truncate text-[14px] font-medium text-[var(--color-text-strong)]">{label}</span>
            {unreadCount > 0 ? (
              <span className="rounded-full bg-[var(--color-error-50)] px-2 py-0.5 text-[11px] font-bold text-[var(--color-error-700)]">
                {unreadCount} {t("notifications.unreadBadge") || "mới"}
              </span>
            ) : null}
          </div>
        ) : null}
      </button>
      {tooltip.content}
    </>
  );
}
