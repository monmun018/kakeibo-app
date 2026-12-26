"use client";

import { Menu, MenuButton, MenuItem, MenuItems } from "@headlessui/react";
import { ChevronsUpDown, LogOut, Settings, UserRound } from "lucide-react";
import Link from "next/link";
import { cn } from "../../../lib/cn";
import { useI18n } from "../../i18n-provider";
import { useCollapsedTooltip } from "./use-collapsed-tooltip";

type SidebarAccountMenuProps = {
  collapsed: boolean;
  onLogout: () => void;
  logoutPending: boolean;
  userLabel?: string;
  pathname?: string;
};

const linkClassName =
  "flex w-full items-center gap-2.5 rounded-[8px] px-2.5 py-2 text-sm text-[var(--color-text-base)] transition-colors data-focus:bg-[rgba(218,244,235,0.65)] data-focus:font-medium data-focus:text-[var(--brand-strong)]";

export function SidebarAccountMenu({
  collapsed,
  onLogout,
  logoutPending,
  userLabel,
  pathname,
}: SidebarAccountMenuProps) {
  const { t } = useI18n();
  const label = userLabel?.trim() || t("shell.accountMenu");
  const initial = userLabel?.trim() ? userLabel.trim().charAt(0).toUpperCase() : null;
  const tooltip = useCollapsedTooltip(collapsed, label);
  const active = Boolean(
    pathname &&
    (pathname === "/settings" ||
      pathname.startsWith("/settings/") ||
      pathname === "/profile" ||
      pathname.startsWith("/profile/") ||
      pathname === "/tools/backup" ||
      pathname.startsWith("/tools/backup/")),
  );

  return (
    <Menu as="div" className="relative">
      {({ open }) => (
        <>
          <MenuButton
            {...tooltip.props}
            type="button"
            aria-label={label}
            data-active={active ? "true" : undefined}
            className={cn(
              "app-sidebar-link relative z-10 w-full",
              active && "app-sidebar-link-active",
              collapsed && "app-sidebar-link-collapsed",
            )}
          >
            <span className="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-[7px] bg-[var(--color-primary-800)] text-[11px] font-bold text-[var(--color-text-inverse)]">
              {initial ?? <UserRound className="h-3.5 w-3.5" aria-hidden="true" />}
            </span>
            <span
              className={cn(
                "flex min-w-0 flex-1 items-center justify-between gap-2 overflow-hidden transition-[max-width,opacity,transform] duration-200 ease-out",
                collapsed ? "max-w-0 -translate-x-1 opacity-0" : "max-w-[180px] translate-x-0 opacity-100",
              )}
              aria-hidden={collapsed}
            >
              <span
                className={cn(
                  "truncate",
                  active
                    ? "font-semibold text-[var(--brand-strong)]"
                    : "font-medium text-[var(--color-text-strong)]",
                )}
              >
                {label}
              </span>
              <ChevronsUpDown
                className={cn(
                  "h-3.5 w-3.5 shrink-0",
                  active ? "text-[var(--brand-strong)]" : "text-[var(--color-text-muted)]",
                )}
                aria-hidden="true"
              />
            </span>
          </MenuButton>
          {!open && tooltip.content}

          <MenuItems
            modal={false}
            className="absolute bottom-full left-0 z-50 mb-1.5 w-[212px] rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-1 shadow-[var(--shadow-raised)]"
          >
            <MenuItem as={Link} href="/settings?section=account" className={linkClassName}>
              <UserRound className="h-4 w-4 shrink-0 text-[var(--color-text-muted)]" aria-hidden="true" />
              <span>{t("nav.profile")}</span>
            </MenuItem>
            <MenuItem as={Link} href="/settings" className={linkClassName}>
              <Settings className="h-4 w-4 shrink-0 text-[var(--color-text-muted)]" aria-hidden="true" />
              <span>{t("nav.settings")}</span>
            </MenuItem>
            <div className="my-1 border-t border-[var(--color-border-subtle)]" aria-hidden="true" />
            <MenuItem
              as="button"
              type="button"
              onClick={onLogout}
              disabled={logoutPending}
              aria-busy={logoutPending}
              className={cn(
                "flex w-full items-center gap-2.5 rounded-[8px] px-2.5 py-2 text-left text-sm text-[var(--color-error-800)] transition-colors data-focus:bg-[var(--color-error-50)] data-focus:font-medium",
                logoutPending && "cursor-not-allowed opacity-50",
              )}
            >
              <LogOut className="h-4 w-4 shrink-0" aria-hidden="true" />
              <span>{t("common.logout")}</span>
            </MenuItem>
          </MenuItems>
        </>
      )}
    </Menu>
  );
}
