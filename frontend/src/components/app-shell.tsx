"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import React, { ReactNode, useEffect, useLayoutEffect, useRef, useState } from "react";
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
import { useI18n } from "./i18n-provider";
import {
  isNavItemActive,
  primaryDesktopNavItems,
  secondaryDesktopNavItems,
  utilityDesktopNavItems,
  type NavItem,
} from "../lib/navigation";
import { MobileBottomNavigation } from "./mobile-bottom-navigation";
import { sidebarPreferenceCookie, SIDEBAR_PREFERENCE_KEY } from "../lib/sidebar-preference";
import { NotificationBell } from "./notification-center/NotificationBell";
import { useHeaderStore } from "../stores/header-store";
import { clearQueryCache } from "../lib/query-client";
import { navigateToLogin } from "../lib/bff-navigation";

export type AppShellPageMetadata = {
  title: string;
  description?: string;
  actions?: ReactNode;
  showRouteBreadcrumb?: boolean;
  showContentHeader?: boolean;
  hideContentHeader?: boolean;
};

const SIDEBAR_WIDTH_EXPANDED = "260px";
const SIDEBAR_WIDTH_COLLAPSED = "76px";

function persistSidebarPreference(collapsed: boolean) {
  try {
    localStorage.setItem(SIDEBAR_PREFERENCE_KEY, collapsed ? "1" : "0");
  } catch {
    // Preference persistence is best-effort; keep the shell interactive when storage is blocked.
  }
  try {
    document.cookie = sidebarPreferenceCookie(collapsed, window.location.protocol === "https:");
  } catch {
    // Cookie policies must not prevent local sidebar interaction.
  }
}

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
  const [open, setOpen] = useState(() => active);

  useEffect(() => {
    if (active) {
      setOpen(true);
    }
  }, [active]);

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
              className="ml-auto inline-flex h-6 w-6 items-center justify-center rounded-md text-[var(--color-text-muted)] hover:bg-[rgba(0,0,0,0.05)] hover:text-[var(--color-text-strong)] dark:hover:bg-[rgba(255,255,255,0.08)]"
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
                (child.matchPaths ? child.matchPaths.some((p) => pathname === p || pathname.startsWith(`${p}/`)) : false);
              const childLabel = t(child.labelKey);

              return (
                <Link
                  key={child.id}
                  href={child.href}
                  className={`flex items-center gap-2.5 rounded-[12px] px-3 py-2 text-[13.5px] font-medium transition-[background-color,color] ${
                    childActive
                      ? "bg-[rgba(218,244,235,0.78)] text-[var(--brand-strong)] font-semibold dark:bg-[rgba(44,184,150,0.18)] dark:text-[var(--color-primary-700)]"
                      : "text-[var(--color-text-muted)] hover:bg-[rgba(218,244,235,0.4)] hover:text-[var(--color-text-strong)] dark:hover:bg-[rgba(255,255,255,0.05)]"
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
    <Link
      href={item.href}
      className={`app-sidebar-link relative z-10 ${active ? "app-sidebar-link-active" : ""} ${
        collapsed ? "justify-center gap-0 px-0" : ""
      }`}
      aria-current={active ? "page" : undefined}
      title={collapsed ? label : undefined}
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

function Sidebar({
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
      className={`app-shell-sidebar z-30 hidden h-full shrink-0 flex-col border-r border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] lg:flex ${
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

export function AppShellContent({
  pathname,
  title,
  description,
  actions,
  hideContentHeader,
  showContentHeader,
  children,
}: {
  pathname: string;
  title: string;
  description?: string;
  actions?: ReactNode;
  hideContentHeader: boolean;
  showContentHeader: boolean;
  children: ReactNode;
}) {
  if (hideContentHeader) {
    return <>{children}</>;
  }

  return (
    <div className="mx-auto w-full max-w-7xl space-y-4">
      {(showContentHeader && description) || actions ? (
        <section className="app-card px-5 py-5">
          <div className="flex flex-col gap-4 sm:flex-row sm:items-end sm:justify-between">
            <div className="min-w-0">
              <h1 className="title-lg text-[var(--color-text-strong)]">{title}</h1>
              {description ? (
                <p className="body-md mt-2 max-w-3xl text-[var(--color-text-muted)]">{description}</p>
              ) : null}
            </div>
            {actions ? <div className="flex shrink-0 flex-wrap items-center gap-2">{actions}</div> : null}
          </div>
        </section>
      ) : null}
      {children}
    </div>
  );
}

function ShellFrame({
  pathname,
  sidebarCollapsed,
  sidebarReady,
  sidebarTransitionsEnabled,
  children,
  onToggleCollapsed,
  logout,
  logoutPending,
}: {
  pathname: string;
  sidebarCollapsed: boolean;
  sidebarReady: boolean;
  sidebarTransitionsEnabled: boolean;
  children: ReactNode;
  onToggleCollapsed: () => void;
  logout: () => void;
  logoutPending: boolean;
}) {
  const headerTitle = useHeaderStore((s) => s.title);
  const headerControls = useHeaderStore((s) => s.controls);
  const headerActions = useHeaderStore((s) => s.actions);
  const headerHidden = useHeaderStore((s) => s.hidden);

  const hasHeaderContent = Boolean(headerTitle || headerControls || headerActions);

  return (
    <div
      data-testid="app-shell-root"
      className="app-shell-bg flex h-screen overflow-hidden"
      data-sidebar-ready={sidebarReady}
      style={
        {
          "--sidebar-width": sidebarCollapsed ? SIDEBAR_WIDTH_COLLAPSED : SIDEBAR_WIDTH_EXPANDED,
          "--sidebar-transition-duration": sidebarTransitionsEnabled ? "300ms" : "0ms",
        } as React.CSSProperties
      }
    >
      <Sidebar
        primaryItems={primaryDesktopNavItems}
        secondaryItems={secondaryDesktopNavItems}
        utilityItems={utilityDesktopNavItems}
        pathname={pathname}
        collapsed={sidebarCollapsed}
        ready={sidebarReady}
        transitionsEnabled={sidebarTransitionsEnabled}
        onToggleCollapsed={onToggleCollapsed}
        logout={logout}
        logoutPending={logoutPending}
      />

      <div
        data-testid="app-shell-content-column"
        className={`app-shell-frame flex h-full min-w-0 flex-1 flex-col overflow-hidden border-0 ${
          sidebarReady ? "" : "lg:invisible"
        }`}
      >
        {!headerHidden && hasHeaderContent ? (
          <header
            data-testid="app-shell-top-header"
            className="app-shell-header sticky top-0 z-20 flex h-[72px] shrink-0 items-center border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)]/85 backdrop-blur-md transition-colors"
          >
            <div className="mx-auto flex w-full max-w-7xl items-center justify-between">
              <div className="flex min-w-0 flex-1 items-center gap-2 sm:gap-4">
                <h1 className="shrink-0 whitespace-nowrap text-lg font-bold tracking-normal text-[var(--color-text-strong)] sm:text-2xl">
                  {headerTitle}
                </h1>
                {headerControls ? (
                  <div className="flex min-w-0 items-center gap-1.5 sm:gap-2">{headerControls}</div>
                ) : null}
              </div>
              {headerActions ? (
                <div className="flex shrink-0 items-center gap-1.5 sm:gap-2">{headerActions}</div>
              ) : null}
            </div>
          </header>
        ) : null}

        <main
          data-testid="app-shell"
          className="app-shell-main flex-1 min-w-0 overflow-y-auto pb-24 pt-4 md:pb-12 lg:pb-12"
        >
          <div className="mx-auto max-w-[1680px]">{children}</div>
        </main>
      </div>

      <MobileBottomNavigation pathname={pathname} />
    </div>
  );
}

export function AppShell({
  children,
  initialSidebarCollapsed = false,
  initialSidebarPreferenceKnown = true,
}: {
  children: ReactNode;
  initialSidebarCollapsed?: boolean;
  initialSidebarPreferenceKnown?: boolean;
}) {
  const pathname = usePathname();
  const [sidebarCollapsed, setSidebarCollapsed] = useState(initialSidebarCollapsed);
  const [sidebarReady, setSidebarReady] = useState(initialSidebarPreferenceKnown);
  const [sidebarTransitionsEnabled, setSidebarTransitionsEnabled] = useState(initialSidebarPreferenceKnown);
  const [logoutPending, setLogoutPending] = useState(false);

  useLayoutEffect(() => {
    if (initialSidebarPreferenceKnown) return;
    let next = false;
    try {
      next = localStorage.getItem(SIDEBAR_PREFERENCE_KEY) === "1";
    } catch {
      // Fall back to expanded when the legacy preference cannot be read.
    }
    persistSidebarPreference(next);
    setSidebarCollapsed(next);
    setSidebarReady(true);
    let secondFrame: number | undefined;
    const firstFrame = window.requestAnimationFrame(() => {
      secondFrame = window.requestAnimationFrame(() => setSidebarTransitionsEnabled(true));
    });
    return () => {
      window.cancelAnimationFrame(firstFrame);
      if (secondFrame !== undefined) window.cancelAnimationFrame(secondFrame);
    };
  }, [initialSidebarPreferenceKnown]);

  const toggleSidebar = () => {
    const next = !sidebarCollapsed;
    setSidebarCollapsed(next);
    persistSidebarPreference(next);
  };

  const logout = async () => {
    if (logoutPending) return;
    setLogoutPending(true);
    try {
      const response = await fetch("/api/auth/logout", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: "{}",
      });
      if (!response.ok) return;
      clearQueryCache();
      navigateToLogin();
    } catch {
      // Keep the current shell usable when logout could not be confirmed.
    } finally {
      setLogoutPending(false);
    }
  };

  return (
    <ShellFrame
      pathname={pathname}
      sidebarCollapsed={sidebarCollapsed}
      sidebarReady={sidebarReady}
      sidebarTransitionsEnabled={sidebarTransitionsEnabled}
      onToggleCollapsed={toggleSidebar}
      logout={logout}
      logoutPending={logoutPending}
    >
      {children}
    </ShellFrame>
  );
}
