"use client";

import {
  CalendarDays,
  ChartPie,
  ChevronDown,
  CreditCard,
  FileStack,
  Landmark,
  LayoutGrid,
  List,
  LogOut,
  PanelLeftClose,
  PanelLeftOpen,
  ScanSearch,
  Settings,
  Tag,
  UserRound,
  Wrench,
} from "lucide-react";
import Link from "next/link";
import { useState, type FocusEvent, type MouseEvent } from "react";
import { createPortal } from "react-dom";
import { isNavItemActive, type NavItem } from "../../../lib/navigation";
import { useI18n } from "../../i18n-provider";
import { NotificationBell } from "../../notification-center/NotificationBell";

function BrandMark({ compact = false }: { compact?: boolean }) {
  return (
    <span
      className={`inline-flex items-center justify-center rounded-[14px] bg-[var(--color-primary-800)] text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)] ${
        compact ? "h-9 w-9 text-[16px]" : "h-10 w-10 text-[18px]"
      }`}
    >
      <span className="font-extrabold leading-none">K</span>
    </span>
  );
}

function SidebarBrand({
  collapsed,
  onToggle,
  expandLabel,
  collapseLabel,
}: {
  collapsed: boolean;
  onToggle: () => void;
  expandLabel: string;
  collapseLabel: string;
}) {
  const label = collapsed ? expandLabel : collapseLabel;

  return (
    <div
      className={`flex h-[72px] items-center border-b border-[var(--color-border-subtle)] ${
        collapsed ? "justify-center px-3" : "px-5"
      }`}
    >
      {collapsed ? (
        <button
          type="button"
          onClick={onToggle}
          className="group relative inline-flex h-12 w-12 shrink-0 items-center justify-center rounded-2xl transition hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
          aria-label={label}
          aria-expanded={false}
          aria-describedby="sidebar-toggle-tooltip"
        >
          <span
            data-testid="sidebar-brand-mark"
            className="transition-opacity duration-150 group-hover:opacity-0 group-focus-visible:opacity-0"
          >
            <BrandMark compact />
          </span>
          <span
            data-testid="sidebar-expand-icon"
            className="absolute inset-0 inline-flex items-center justify-center opacity-0 transition-opacity duration-150 group-hover:opacity-100 group-focus-visible:opacity-100"
            aria-hidden="true"
          >
            <PanelLeftOpen className="h-5 w-5" strokeWidth={1.8} />
          </span>
          <span
            id="sidebar-toggle-tooltip"
            role="tooltip"
            className="pointer-events-none invisible absolute left-[calc(100%+12px)] top-1/2 z-50 -translate-y-1/2 whitespace-nowrap rounded-xl border border-white/10 bg-[var(--color-neutral-950)] px-3 py-2 text-sm font-semibold text-white opacity-0 shadow-[var(--shadow-raised)] transition-[opacity,visibility] duration-150 group-hover:visible group-hover:opacity-100 group-focus-visible:visible group-focus-visible:opacity-100"
          >
            {label}
          </span>
        </button>
      ) : (
        <div className="flex min-w-0 w-full items-center gap-3">
          <BrandMark />
          <div className="min-w-0 flex-1 overflow-hidden">
            <div className="title-lg truncate font-extrabold leading-tight text-[var(--color-text-strong)]">
              Kakeibo
            </div>
            <div className="supporting-text truncate font-medium leading-tight text-[var(--color-text-muted)]">
              Quản lý tài chính
            </div>
          </div>
          <button
            type="button"
            onClick={onToggle}
            className="app-shell-icon-button group relative shrink-0"
            aria-label={label}
            aria-expanded={true}
            aria-describedby="sidebar-toggle-tooltip"
          >
            <PanelLeftClose className="h-5 w-5" strokeWidth={1.8} aria-hidden="true" />
            <span
              id="sidebar-toggle-tooltip"
              role="tooltip"
              className="pointer-events-none invisible absolute right-0 top-[calc(100%+10px)] z-50 whitespace-nowrap rounded-xl border border-white/10 bg-[var(--color-neutral-950)] px-3 py-2 text-sm font-semibold text-white opacity-0 shadow-[var(--shadow-raised)] transition-[opacity,visibility] duration-150 group-hover:visible group-hover:opacity-100 group-focus-visible:visible group-focus-visible:opacity-100"
            >
              {label}
            </span>
          </button>
        </div>
      )}
    </div>
  );
}

function NavIcon({
  icon,
  active,
  className = "h-4 w-4",
}: {
  icon: NavItem["icon"];
  active: boolean;
  className?: string;
}) {
  const cls = `${className} ${active ? "text-[var(--brand-strong)]" : "text-[var(--color-text-muted)]"}`;
  if (icon === "dashboard") return <LayoutGrid className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "transactions") return <List className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "newTransaction") {
    return (
      <svg viewBox="0 0 24 24" className={cls} fill="none" aria-hidden="true">
        <circle cx="12" cy="12" r="8" stroke="currentColor" strokeWidth="1.8" />
        <path d="M12 8v8M8 12h8" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      </svg>
    );
  }
  if (icon === "calendar") return <CalendarDays className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "accounts") return <CreditCard className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "categories") return <Tag className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "budgets") return <ChartPie className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "tools") return <Wrench className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "settings") return <Settings className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "profile") return <UserRound className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "importPdf") return <FileStack className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "receiptOcr") return <ScanSearch className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "bank") return <Landmark className={cls} aria-hidden="true" strokeWidth={1.9} />;
  return <Wrench className={cls} aria-hidden="true" strokeWidth={1.9} />;
}

function SidebarNavItem({
  item,
  pathname,
  collapsed,
  label,
}: {
  item: NavItem;
  pathname: string;
  collapsed: boolean;
  label: string;
}) {
  const { t } = useI18n();
  const active = isNavItemActive(pathname, item);
  const hasChildren = Boolean(item.children && item.children.length > 0);
  const [tooltipPosition, setTooltipPosition] = useState<{ left: number; top: number } | null>(null);
  const showTooltip = (event: MouseEvent<HTMLAnchorElement> | FocusEvent<HTMLAnchorElement>) => {
    if (!collapsed) return;
    const rect = event.currentTarget.getBoundingClientRect();
    setTooltipPosition({ left: rect.right + 12, top: rect.top + rect.height / 2 });
  };
  const [open, setOpen] = useState(() => active);
  const [prevActive, setPrevActive] = useState(active);
  if (active !== prevActive) {
    setPrevActive(active);
    if (active) {
      setOpen(true);
    }
  }

  if (hasChildren && !collapsed) {
    return (
      <div className="flex flex-col">
        <div className="flex items-center">
          <Link
            href={item.href}
            onClick={() => setOpen(true)}
            className={`app-sidebar-link relative z-10 flex-1 ${active ? "app-sidebar-link-active" : ""}`}
            aria-current={active ? "page" : undefined}
            title={label}
          >
            <span className="inline-flex h-6 w-6 shrink-0 items-center justify-center">
              <NavIcon icon={item.icon} active={active} className="h-[18px] w-[18px]" />
            </span>
            <span className="min-w-0 flex-1 truncate">{label}</span>
            <button
              type="button"
              onClick={(e) => {
                e.preventDefault();
                e.stopPropagation();
                setOpen((prev) => !prev);
              }}
              className="ml-auto inline-flex h-6 w-6 items-center justify-center rounded-md text-[var(--color-text-muted)] hover:bg-[rgba(0,0,0,0.05)] hover:text-[var(--color-text-strong)]"
              aria-label={open ? "Collapse submenu" : "Expand submenu"}
            >
              <ChevronDown
                className={`h-3.5 w-3.5 transition-transform duration-200 ${open ? "rotate-0" : "-rotate-90"}`}
              />
            </button>
          </Link>
        </div>

        {open && item.children ? (
          <div className="mt-1 space-y-1 pl-7">
            {item.children.map((child) => {
              const childActive =
                pathname === child.href ||
                (child.startsWith ? pathname.startsWith(child.startsWith) : false) ||
                (child.matchPaths
                  ? child.matchPaths.some((p) => pathname === p || pathname.startsWith(`${p}/`))
                  : false);
              const childLabel = t(child.labelKey);

              return (
                <Link
                  key={child.id}
                  href={child.href}
                  className={`flex items-center gap-2.5 rounded-[12px] px-3 py-2 text-[13.5px] font-medium transition-[background-color,color] ${
                    childActive
                      ? "bg-[rgba(218,244,235,0.78)] text-[var(--brand-strong)] font-semibold"
                      : "text-[var(--color-text-muted)] hover:bg-[rgba(218,244,235,0.4)] hover:text-[var(--color-text-strong)]"
                  }`}
                  aria-current={childActive ? "page" : undefined}
                  title={childLabel}
                >
                  <span
                    className={`h-1.5 w-1.5 shrink-0 rounded-full transition-colors ${
                      childActive ? "bg-[var(--brand-strong)]" : "bg-[var(--color-text-muted)] opacity-50"
                    }`}
                  />
                  <span className="truncate">{childLabel}</span>
                </Link>
              );
            })}
          </div>
        ) : null}
      </div>
    );
  }

  return (
    <>
      <Link
        href={item.href}
        onMouseEnter={showTooltip}
        onMouseLeave={() => setTooltipPosition(null)}
        onFocus={showTooltip}
        onBlur={() => setTooltipPosition(null)}
        aria-label={collapsed ? label : undefined}
        className={`app-sidebar-link relative z-10 ${active ? "app-sidebar-link-active" : ""} ${
          collapsed ? "app-sidebar-link-collapsed" : ""
        }`}
        aria-current={active ? "page" : undefined}
      >
        <span className="inline-flex h-6 w-6 shrink-0 items-center justify-center">
          <NavIcon icon={item.icon} active={active} className="h-[18px] w-[18px]" />
        </span>
        <span
          className={`min-w-0 overflow-hidden transition-[max-width,opacity,transform] duration-200 ease-out ${
            collapsed ? "max-w-0 -translate-x-1 opacity-0" : "max-w-[190px] translate-x-0 opacity-100"
          }`}
          aria-hidden={collapsed}
        >
          <span className="block truncate">{label}</span>
        </span>
      </Link>
      {collapsed &&
        tooltipPosition &&
        createPortal(
          <span
            role="tooltip"
            aria-label={label}
            style={{ left: tooltipPosition.left, top: tooltipPosition.top }}
            className="pointer-events-none fixed z-50 -translate-y-1/2 whitespace-nowrap rounded-xl border border-white/10 bg-[var(--color-neutral-950)] px-3 py-2 text-sm font-semibold text-white shadow-[var(--shadow-raised)]"
          >
            {label}
          </span>,
          document.body,
        )}
    </>
  );
}

function LogoutButton({
  label,
  compact,
  onLogout,
  pending,
}: {
  label: string;
  compact?: boolean;
  onLogout: () => void;
  pending: boolean;
}) {
  return (
    <button
      type="button"
      onClick={onLogout}
      disabled={pending}
      aria-busy={pending}
      className={`label-lg inline-flex items-center gap-3 rounded-2xl border border-transparent px-3 py-2.5 text-[var(--color-error-800)] transition hover:bg-[var(--color-error-50)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] ${
        compact ? "justify-center" : ""
      }`}
      title={compact ? label : undefined}
    >
      <LogOut className="h-4 w-4" />
      {!compact ? <span>{label}</span> : null}
    </button>
  );
}

/**
 * Dedicated desktop left sidebar navigation rendered exclusively inside DesktopAppShell.
 */
export function DesktopSidebar({
  primaryItems,
  secondaryItems,
  utilityItems,
  pathname,
  collapsed,
  ready,
  transitionsEnabled,
  onToggleCollapsed,
  logout,
  logoutPending,
}: {
  primaryItems: NavItem[];
  secondaryItems: NavItem[];
  utilityItems: NavItem[];
  pathname: string;
  collapsed: boolean;
  ready: boolean;
  transitionsEnabled: boolean;
  onToggleCollapsed: () => void;
  logout: () => void;
  logoutPending: boolean;
}) {
  const { t } = useI18n();

  return (
    <aside
      data-testid="app-shell-sidebar"
      className={`app-shell-sidebar z-30 flex h-full shrink-0 flex-col border-r border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] ${
        collapsed ? "w-[76px]" : "w-[260px]"
      } ${ready ? "" : "lg:invisible"} ${
        transitionsEnabled ? "transition-[width] duration-300 ease-out" : "transition-none"
      }`}
    >
      <SidebarBrand
        collapsed={collapsed}
        onToggle={onToggleCollapsed}
        expandLabel={t("shell.expandSidebar")}
        collapseLabel={t("shell.collapseSidebar")}
      />

      <div className={`flex-1 overflow-y-auto ${collapsed ? "px-2 py-4" : "px-4 py-4"}`}>
        <div className={`mb-3 flex flex-col gap-2 ${collapsed ? "items-center" : ""}`}>
          <NotificationBell collapsed={collapsed} />
        </div>

        <nav className="space-y-1.5" aria-label={t("shell.primaryNavigation")}>
          {primaryItems.map((item) => (
            <SidebarNavItem
              key={item.id}
              item={item}
              pathname={pathname}
              collapsed={collapsed}
              label={t(item.labelKey)}
            />
          ))}
        </nav>

        <div className="my-5 border-t border-[var(--color-border-subtle)]" aria-hidden="true" />
        {!collapsed ? <p className="eyebrow-label mb-2 px-3">{t("shell.secondaryNavigation")}</p> : null}
        <nav className="space-y-1.5" aria-label={t("shell.secondaryNavigation")}>
          {secondaryItems.map((item) => (
            <SidebarNavItem
              key={item.id}
              item={item}
              pathname={pathname}
              collapsed={collapsed}
              label={t(item.labelKey)}
            />
          ))}
        </nav>
      </div>

      <div className={`border-t border-[var(--color-border-subtle)] ${collapsed ? "px-2 py-3" : "p-4"}`}>
        <nav className="grid gap-1.5" aria-label={t("navGroups.system")}>
          {utilityItems.map((item) => (
            <SidebarNavItem
              key={item.id}
              item={item}
              pathname={pathname}
              collapsed={collapsed}
              label={t(item.labelKey)}
            />
          ))}
        </nav>
        <div className="mt-1.5 grid">
          <LogoutButton
            label={t("common.logout")}
            compact={collapsed}
            onLogout={logout}
            pending={logoutPending}
          />
        </div>
      </div>
    </aside>
  );
}
