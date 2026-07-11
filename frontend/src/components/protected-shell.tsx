"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import React, { ReactNode, useEffect, useMemo, useRef, useState } from "react";
import {
  CalendarDays,
  ChartPie,
  ChevronLeft,
  ChevronRight,
  CreditCard,
  FileStack,
  LayoutGrid,
  List,
  LogOut,
  Menu,
  RefreshCw,
  ScanSearch,
  ServerCog,
  Settings,
  Sparkles,
  Tag,
  UserRound,
  Wrench,
  X,
} from "lucide-react";
import { useI18n } from "./i18n-provider";
import { Button } from "./ui/button";
import {
  isNavItemActive,
  navigationGroups,
  resolveActiveNavItem,
  shellUtilityLinks,
  type NavItem,
} from "../lib/navigation";
import { authFetch, clearAuth, getAccessToken, logoutAuth, refreshAuth } from "../lib/auth-client";
import { navigationState } from "../lib/navigation-state";

type Props = {
  title: string;
  description?: string;
  actions?: ReactNode;
  showRouteBreadcrumb?: boolean;
  showContentHeader?: boolean;
  hideContentHeader?: boolean;
  children: ReactNode;
};

type SidebarMode = "desktop" | "mobile";
type ShellStatus = "checking" | "ready" | "redirecting" | "unavailable";

const SIDEBAR_STORAGE_KEY = "sidebar-collapsed";
const SIDEBAR_WIDTH_EXPANDED = "260px";
const SIDEBAR_WIDTH_COLLAPSED = "76px";
const DESKTOP_NAV_ORDER = [
  "dashboard",
  "transactions",
  "calendar",
  "accounts",
  "budgets",
  "categories",
  "tools",
  "import-pdf",
  "receipt-ocr",
  "settings",
];

function moduleFromPath(pathname: string) {
  const segments = pathname.split("/").filter(Boolean);
  if (segments[0] === "tools" && segments[1]) return `${segments[0]}/${segments[1]}`;
  return segments[0] || "dashboard";
}

function resolveItemTarget(pathname: string, startsWith?: string) {
  if (!startsWith) return pathname;
  const module = moduleFromPath(pathname);
  const saved = navigationState.getLastRoute(module);
  return saved?.startsWith(startsWith) ? saved : pathname;
}

function isUtilityLinkActive(pathname: string, href: string) {
  return pathname === href || pathname.startsWith(`${href}/`);
}

function BrandMark({ compact = false }: { compact?: boolean }) {
  return (
    <span
      className={`inline-flex items-center justify-center rounded-[14px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-white shadow-[0_8px_18px_rgba(29,140,112,0.22)] ${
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
  return (
    <div
      className={`flex h-[72px] items-center border-b border-[var(--color-border-subtle)] ${
        collapsed ? "justify-center px-3" : "px-5"
      }`}
    >
      <div className={`flex min-w-0 items-center ${collapsed ? "justify-center" : "w-full gap-3"}`}>
        <BrandMark compact={collapsed} />
        <div
          className={`min-w-0 flex-1 overflow-hidden transition-[max-width,opacity,transform] duration-200 ease-out ${
            collapsed ? "max-w-0 -translate-x-1 opacity-0" : "max-w-[160px] translate-x-0 opacity-100"
          }`}
          aria-hidden={collapsed}
        >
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
          className={`app-shell-icon-button shrink-0 ${
            collapsed ? "absolute -right-4 top-4 h-8 w-8 rounded-full" : ""
          }`}
          aria-label={collapsed ? expandLabel : collapseLabel}
          aria-expanded={!collapsed}
          title={collapsed ? expandLabel : collapseLabel}
        >
          {collapsed ? <ChevronRight className="h-4 w-4" /> : <ChevronLeft className="h-4 w-4" />}
        </button>
      </div>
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
  if (icon === "importPdf") return <FileStack className={cls} aria-hidden="true" strokeWidth={1.9} />;
  if (icon === "receiptOcr") return <ScanSearch className={cls} aria-hidden="true" strokeWidth={1.9} />;
  return <Wrench className={cls} aria-hidden="true" strokeWidth={1.9} />;
}

function SidebarNavItem({
  item,
  pathname,
  collapsed,
  label,
  onNavigate,
}: {
  item: NavItem;
  pathname: string;
  collapsed: boolean;
  label: string;
  onNavigate?: () => void;
}) {
  const active = isNavItemActive(pathname, item);
  const target = resolveItemTarget(item.href, item.startsWith);

  return (
    <Link
      href={target}
      onClick={onNavigate}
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

function UtilityLink({
  href,
  label,
  active,
  compact,
  onNavigate,
}: {
  href: string;
  label: string;
  active: boolean;
  compact?: boolean;
  onNavigate?: () => void;
}) {
  return (
    <Link
      href={href}
      onClick={onNavigate}
      className={`label-lg inline-flex items-center gap-3 rounded-2xl border border-transparent px-3 py-2.5 text-[var(--color-text-base)] transition hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] ${
        active ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]" : ""
      } ${compact ? "justify-center" : ""}`}
      aria-current={active ? "page" : undefined}
      title={compact ? label : undefined}
    >
      <UserRound className="h-4 w-4" />
      {!compact ? <span>{label}</span> : null}
    </Link>
  );
}

function LogoutButton({
  label,
  compact,
  onLogout,
}: {
  label: string;
  compact?: boolean;
  onLogout: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onLogout}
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
  mode,
  navItems,
  pathname,
  collapsed,
  userName,
  planTier,
  onToggleCollapsed,
  onNavigate,
  logout,
}: {
  mode: SidebarMode;
  navItems: NavItem[];
  pathname: string;
  collapsed: boolean;
  userName: string;
  planTier: "free" | "paid";
  onToggleCollapsed: () => void;
  onNavigate?: () => void;
  logout: () => void;
}) {
  const { t, lang, setLang, locales } = useI18n();
  const compact = mode === "desktop" && collapsed;

  return (
    <aside
      className={`relative flex h-full flex-col border-r border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] ${
        mode === "desktop"
          ? `fixed inset-y-0 left-0 z-30 hidden transition-[width] duration-300 ease-out lg:flex ${
              collapsed ? "w-[76px]" : "w-[260px]"
            }`
          : "w-[min(88vw,360px)] shadow-[var(--shadow-raised)]"
      }`}
    >
      {mode === "desktop" ? (
        <SidebarBrand
          collapsed={collapsed}
          onToggle={onToggleCollapsed}
          expandLabel={t("shell.expandSidebar")}
          collapseLabel={t("shell.collapseSidebar")}
        />
      ) : (
        <div className="flex h-[72px] items-center justify-between border-b border-[var(--color-border-subtle)] px-4">
          <div className="flex min-w-0 items-center gap-3 overflow-hidden">
            <BrandMark compact />
            <div className="min-w-0 overflow-hidden">
              <p className="body-lg truncate font-extrabold leading-none text-[var(--color-text-strong)]">
                Kakeibo
              </p>
              <p className="label-sm truncate pt-[3px] font-medium leading-none text-[var(--color-text-muted)]">
                Quản lý tài chính
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onNavigate}
            className="app-shell-icon-button"
            aria-label={t("common.close")}
          >
            <X className="h-4 w-4" />
          </button>
        </div>
      )}

      <div className={`flex-1 overflow-y-auto ${compact ? "px-2 py-5" : "px-4 py-5"}`}>
        <nav className="space-y-1.5" aria-label={t("shell.workspace")}>
          {navItems.map((item) => (
            <SidebarNavItem
              key={item.id}
              item={item}
              pathname={pathname}
              collapsed={compact}
              label={t(item.labelKey)}
              onNavigate={onNavigate}
            />
          ))}
        </nav>
      </div>

      <div className={`border-t border-[var(--color-border-subtle)] ${compact ? "px-2 py-3" : "p-4"}`}>
        {mode === "mobile" ? (
          <section className="rounded-[16px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-3">
            <div className="flex items-center gap-3">
              <span className="label-lg inline-flex h-11 w-11 items-center justify-center rounded-2xl bg-white font-extrabold text-[var(--color-primary-900)]">
                {userName.slice(0, 1).toUpperCase()}
              </span>
              <div className="min-w-0 flex-1">
                <p className="title-sm truncate text-[var(--color-text-strong)]">{userName}</p>
                <p className="body-sm mt-1 text-[var(--color-text-muted)]">
                  {planTier === "paid" ? t("shell.planPaid") : t("shell.planFree")}
                </p>
              </div>
            </div>

            <div className="mt-4 grid gap-1.5">
              {shellUtilityLinks.map((item) => (
                <UtilityLink
                  key={item.id}
                  href={item.href}
                  label={t(item.labelKey)}
                  active={isUtilityLinkActive(pathname, item.href)}
                  onNavigate={onNavigate}
                />
              ))}
            </div>

            <div className="mt-4 rounded-2xl border border-[var(--color-border-default)] bg-white px-3 py-3">
              <p className="eyebrow-label mb-2">{t("common.language")}</p>
              <div className="grid grid-cols-3 gap-1.5">
                {locales.map((loc) => (
                  <button
                    key={loc}
                    type="button"
                    onClick={() => setLang(loc as never)}
                    className={`label-md rounded-xl px-2 py-2 transition focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] ${
                      lang === loc
                        ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                        : "bg-[var(--color-surface-muted)] text-[var(--color-text-muted)] hover:bg-[var(--color-bg-subtle)]"
                    }`}
                  >
                    {loc.toUpperCase()}
                  </button>
                ))}
              </div>
            </div>

            <button
              type="button"
              onClick={logout}
              className="label-lg mt-4 inline-flex w-full items-center justify-center rounded-2xl border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-3 py-3 text-[var(--color-error-800)] transition focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
            >
              {t("common.logout")}
            </button>
          </section>
        ) : (
          <div className="grid gap-1.5">
            {shellUtilityLinks.map((item) => (
              <UtilityLink
                key={item.id}
                href={item.href}
                label={t(item.labelKey)}
                active={isUtilityLinkActive(pathname, item.href)}
                compact={compact}
              />
            ))}
            <LogoutButton label={t("common.logout")} compact={compact} onLogout={logout} />
          </div>
        )}
      </div>
    </aside>
  );
}

function TopHeader({
  shellTitle,
  pageTitle,
  subtitle,
  actions,
  mobileNavOpen,
  onOpenMobileNav,
}: {
  shellTitle: string;
  pageTitle: string;
  subtitle?: string;
  actions?: ReactNode;
  mobileNavOpen: boolean;
  onOpenMobileNav: () => void;
}) {
  const { t } = useI18n();
  const secondaryLabel = pageTitle !== shellTitle ? pageTitle : subtitle;

  return (
    <header className="fixed left-0 right-0 top-0 z-20 flex h-[72px] items-center border-b border-[var(--color-border-subtle)] bg-[rgba(255,255,255,0.92)] px-4 backdrop-blur transition-[left] duration-300 ease-out md:px-5 lg:left-[var(--sidebar-width)] lg:px-6">
      <div className="flex min-w-0 flex-1 items-center gap-3">
        <button
          type="button"
          onClick={onOpenMobileNav}
          className="app-shell-icon-button lg:hidden"
          aria-label={t("shell.toggleNavigation")}
          aria-expanded={mobileNavOpen}
          aria-controls="mobile-sidebar-drawer"
        >
          <Menu className="h-5 w-5" />
        </button>

        <div className="min-w-0 flex-1">
          <p className="eyebrow-label truncate">{t("shell.workspace")}</p>
          <h1 className="title-lg truncate text-[var(--color-text-strong)]">{shellTitle}</h1>
          {secondaryLabel ? (
            <p className="body-sm truncate text-[var(--color-text-muted)]">{secondaryLabel}</p>
          ) : null}
        </div>
      </div>

      <div className="flex shrink-0 items-center gap-2">
        {actions ? <div className="hidden flex-wrap items-center gap-2 sm:flex">{actions}</div> : null}
        <Link
          href="/transactions/new"
          className="inline-flex h-10 w-10 items-center justify-center rounded-2xl bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-white shadow-[0_10px_20px_rgba(29,140,112,0.2)] transition hover:opacity-95 focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
          aria-label={t("nav.newTransaction")}
          title={t("nav.newTransaction")}
        >
          <Sparkles className="h-4 w-4" />
        </Link>
      </div>
    </header>
  );
}

function LoadingShell({ status }: { status: "checking" | "redirecting" }) {
  const { t } = useI18n();

  return (
    <div className="app-shell-bg flex min-h-screen items-center justify-center px-6">
      <div className="app-panel flex w-full max-w-sm flex-col items-center gap-4 p-8 text-center">
        <div className="flex h-14 w-14 items-center justify-center rounded-2xl bg-[var(--brand-soft)] text-[var(--brand)] shadow-[var(--shadow-button-primary)]">
          <div className="h-8 w-8 animate-spin rounded-full border-2 border-current/25 border-t-current" />
        </div>
        <div className="space-y-1">
          <p className="eyebrow-label">Kakeibo</p>
          <p className="title-lg text-[var(--color-text-strong)]">
            {status === "redirecting" ? t("shell.redirectingToLogin") : t("shell.checkingSession")}
          </p>
          <p className="supporting-text">{t("shell.preparingWorkspace")}</p>
        </div>
      </div>
    </div>
  );
}

function ServiceUnavailableShell({
  onRetry,
  onBackToLogin,
}: {
  onRetry: () => void;
  onBackToLogin: () => void;
}) {
  const { t } = useI18n();

  return (
    <main className="relative flex min-h-screen items-center justify-center overflow-hidden bg-[var(--color-bg-canvas)] px-5 py-10 sm:px-8">
      <div className="pointer-events-none absolute -left-24 -top-24 h-80 w-80 rounded-full bg-[var(--color-primary-100)] opacity-70 blur-3xl" />
      <div className="pointer-events-none absolute -bottom-32 -right-20 h-96 w-96 rounded-full bg-[var(--color-accent-100)] opacity-60 blur-3xl" />

      <section className="relative w-full max-w-[920px] overflow-hidden rounded-[28px] border border-[var(--color-border-subtle)] bg-[color:var(--color-surface-default)] shadow-[0_24px_80px_rgba(17,19,18,0.10)]">
        <div className="grid md:grid-cols-[0.9fr_1.1fr]">
          <div className="relative hidden min-h-[520px] overflow-hidden bg-[linear-gradient(145deg,var(--color-primary-950),var(--color-primary-700))] p-10 text-white md:flex md:flex-col md:justify-between">
            <div className="flex items-center gap-3">
              <BrandMark />
              <span className="text-lg font-extrabold tracking-[-0.03em]">Kakeibo</span>
            </div>

            <div className="relative flex items-center justify-center" aria-hidden="true">
              <div className="absolute h-56 w-56 rounded-full border border-white/10" />
              <div className="absolute h-40 w-40 rounded-full border border-white/15" />
              <div className="relative flex h-28 w-28 items-center justify-center rounded-[32px] border border-white/20 bg-white/10 shadow-2xl backdrop-blur-sm">
                <ServerCog className="h-12 w-12 text-[var(--color-primary-200)]" strokeWidth={1.5} />
              </div>
              <span className="absolute right-12 top-2 h-3 w-3 animate-pulse rounded-full bg-[var(--color-accent-300)] motion-reduce:animate-none" />
              <span className="absolute bottom-4 left-10 h-2 w-2 rounded-full bg-[var(--color-primary-300)]" />
            </div>

            <p className="max-w-[260px] text-sm leading-6 text-white/70">
              {t("shell.serviceUnavailableReassurance")}
            </p>
          </div>

          <div className="flex min-h-[520px] flex-col justify-center p-7 sm:p-12 lg:p-14">
            <div className="mb-8 flex items-center gap-3 md:hidden">
              <BrandMark />
              <span className="text-lg font-extrabold tracking-[-0.03em] text-[var(--color-text-strong)]">
                Kakeibo
              </span>
            </div>

            <div className="mb-5 inline-flex w-fit items-center gap-2 rounded-full border border-[var(--color-accent-200)] bg-[var(--color-accent-50)] px-3 py-1.5 text-xs font-bold text-[var(--color-accent-900)]">
              <span className="h-2 w-2 animate-pulse rounded-full bg-[var(--color-accent-600)] motion-reduce:animate-none" />
              {t("shell.serviceUnavailableStatus")}
            </div>

            <h1 className="max-w-md text-[28px] font-extrabold leading-[1.2] tracking-[-0.035em] text-[var(--color-text-strong)] sm:text-[34px]">
              {t("shell.serviceUnavailableTitle")}
            </h1>
            <p className="mt-4 max-w-md text-[15px] leading-7 text-[var(--color-text-muted)]">
              {t("shell.serviceUnavailableDescription")}
            </p>

            <div className="mt-8 flex flex-col gap-3 sm:flex-row">
              <Button type="button" onClick={onRetry} size="lg" leftIcon={<RefreshCw className="h-4 w-4" />}>
                {t("shell.retryConnection")}
              </Button>
              <Button type="button" onClick={onBackToLogin} variant="ghost" size="lg">
                {t("shell.backToLogin")}
              </Button>
            </div>

            <p className="mt-7 border-t border-[var(--color-border-subtle)] pt-5 text-xs leading-5 text-[var(--color-text-muted)] md:hidden">
              {t("shell.serviceUnavailableReassurance")}
            </p>
          </div>
        </div>
      </section>
    </main>
  );
}

function MainContent({
  pathname,
  title,
  description,
  hideContentHeader,
  showContentHeader,
  children,
}: {
  pathname: string;
  title: string;
  description?: string;
  hideContentHeader: boolean;
  showContentHeader: boolean;
  children: ReactNode;
}) {
  const scrollRef = useRef<HTMLElement>(null);

  useEffect(() => {
    if (!scrollRef.current) return;
    scrollRef.current.scrollTop = 0;
    scrollRef.current.scrollLeft = 0;
  }, [pathname]);

  return (
    <main
      ref={scrollRef}
      className="fixed inset-x-0 bottom-0 top-[72px] overflow-y-auto px-4 pb-6 pt-5 transition-[left] duration-300 ease-out md:px-5 lg:left-[var(--sidebar-width)] lg:px-6 lg:pt-6"
    >
      <div className="mx-auto max-w-[1680px] space-y-5">
        {showContentHeader && !hideContentHeader && description ? (
          <section className="app-card px-5 py-5">
            <p className="eyebrow-label">{title}</p>
            <p className="mt-3 headline-sm text-[var(--color-text-strong)]">{description}</p>
          </section>
        ) : null}

        {children}
      </div>
    </main>
  );
}

function AppShell({
  navItems,
  pathname,
  sidebarCollapsed,
  navOpen,
  userName,
  planTier,
  shellTitle,
  pageTitle,
  subtitle,
  actions,
  children,
  onToggleCollapsed,
  onOpenMobileNav,
  onCloseMobileNav,
  logout,
}: {
  navItems: NavItem[];
  pathname: string;
  sidebarCollapsed: boolean;
  navOpen: boolean;
  userName: string;
  planTier: "free" | "paid";
  shellTitle: string;
  pageTitle: string;
  subtitle?: string;
  actions?: ReactNode;
  children: ReactNode;
  onToggleCollapsed: () => void;
  onOpenMobileNav: () => void;
  onCloseMobileNav: () => void;
  logout: () => void;
}) {
  const { t } = useI18n();

  return (
    <div
      className="app-shell-bg h-screen overflow-hidden"
      style={
        {
          "--sidebar-width": sidebarCollapsed ? SIDEBAR_WIDTH_COLLAPSED : SIDEBAR_WIDTH_EXPANDED,
        } as React.CSSProperties
      }
    >
      <Sidebar
        mode="desktop"
        navItems={navItems}
        pathname={pathname}
        collapsed={sidebarCollapsed}
        userName={userName}
        planTier={planTier}
        onToggleCollapsed={onToggleCollapsed}
        logout={logout}
      />

      <div className="h-screen min-w-0 transition-[margin] duration-300 ease-out lg:ml-[var(--sidebar-width)]">
        <TopHeader
          shellTitle={shellTitle}
          pageTitle={pageTitle}
          subtitle={subtitle}
          actions={actions}
          mobileNavOpen={navOpen}
          onOpenMobileNav={onOpenMobileNav}
        />
        {children}
      </div>

      {navOpen ? (
        <div className="fixed inset-0 z-50 lg:hidden" id="mobile-sidebar-drawer">
          <button
            type="button"
            className="absolute inset-0 bg-[rgba(17,19,18,0.34)]"
            onClick={onCloseMobileNav}
            aria-label={t("common.cancel")}
          />
          <div className="absolute inset-y-0 left-0">
            <Sidebar
              mode="mobile"
              navItems={navItems}
              pathname={pathname}
              collapsed={false}
              userName={userName}
              planTier={planTier}
              onToggleCollapsed={onToggleCollapsed}
              onNavigate={onCloseMobileNav}
              logout={logout}
            />
          </div>
        </div>
      ) : null}
    </div>
  );
}

export function ProtectedShell({
  title,
  description,
  actions,
  showRouteBreadcrumb = true,
  showContentHeader = false,
  hideContentHeader = false,
  children,
}: Props) {
  const router = useRouter();
  const replaceRoute = router.replace;
  const pathname = usePathname();
  const [status, setStatus] = useState<ShellStatus>("checking");
  const [retryKey, setRetryKey] = useState(0);
  const [navOpen, setNavOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [userName, setUserName] = useState("User");
  const [planTier, setPlanTier] = useState<"free" | "paid">("free");
  const { t } = useI18n();
  const apiBaseUrl = (process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api").trim().replace(/\/+$/, "");

  const desktopNavItems = useMemo(() => {
    const itemsById = new Map(
      navigationGroups.flatMap((group) => group.items).map((item) => [item.id, item]),
    );
    return DESKTOP_NAV_ORDER.map((id) => itemsById.get(id)).filter((item): item is NavItem => Boolean(item));
  }, []);

  const activeNavItem = useMemo(
    () => resolveActiveNavItem(pathname, desktopNavItems),
    [desktopNavItems, pathname],
  );
  const activeUtilityLink = shellUtilityLinks.find((item) => isUtilityLinkActive(pathname, item.href));
  const shellTitle = activeNavItem
    ? t(activeNavItem.headerTitleKey ?? activeNavItem.labelKey)
    : activeUtilityLink
      ? t(activeUtilityLink.labelKey)
      : title;

  const breadcrumbLabel = useMemo(() => {
    const segments = pathname.split("/").filter(Boolean);
    if (!segments.length) return "";
    const mapped = segments.map((segment, index) => {
      if (segment === "dashboard") return t("nav.dashboard");
      if (segment === "tools") return t("navGroups.tools");
      if (segment === "transactions") return t("nav.transactions");
      if (segment === "calendar") return t("nav.calendar");
      if (segment === "accounts") return t("nav.accounts");
      if (segment === "categories") return t("nav.categories");
      if (segment === "budgets") return t("nav.budgets");
      if (segment === "settings") return t("nav.settings");
      if (segment === "profile") return t("nav.profile");
      if (segment === "import") return t("nav.importPdf");
      if (segment === "import-pdf") return t("nav.importPdf");
      if (segment === "receipt-ocr") return t("nav.receiptOcr");
      if (segment === "history") return t("shell.history");
      if (index > 0 && segments[index - 1] === "history") return t("shell.detail");
      return segment.charAt(0).toUpperCase() + segment.slice(1);
    });
    return mapped.join(" / ");
  }, [pathname, t]);

  useEffect(() => {
    let cancelled = false;
    const localPlan = typeof window !== "undefined" ? localStorage.getItem("planTier") : null;
    if (localPlan === "paid") setPlanTier("paid");
    if (localPlan === "free") setPlanTier("free");

    const loadUser = async () => {
      try {
        let token = getAccessToken();
        if (!token) {
          const refreshResult = await refreshAuth();
          if (cancelled) return;
          if (refreshResult === "unauthenticated") {
            setStatus("redirecting");
            replaceRoute("/");
            return;
          }
          if (refreshResult === "unavailable") {
            setStatus("unavailable");
            return;
          }
          token = getAccessToken();
        }
        if (!token) {
          setStatus("redirecting");
          replaceRoute("/");
          return;
        }
        const res = await authFetch(`${apiBaseUrl}/users/me`);
        if (cancelled) return;
        if (!res.ok) {
          if (res.status === 401 || res.status === 403) {
            clearAuth();
            setStatus("redirecting");
            replaceRoute("/");
            return;
          }
          setStatus("unavailable");
          return;
        }
        const profile = (await res.json()) as { name?: string; email?: string };
        if (cancelled) return;
        const display = profile.name?.trim() || profile.email?.trim();
        if (display) setUserName(display);
        setStatus("ready");
      } catch {
        if (!cancelled) setStatus("unavailable");
      }
    };

    void loadUser();

    return () => {
      cancelled = true;
    };
  }, [apiBaseUrl, replaceRoute, retryKey]);

  useEffect(() => {
    if (typeof window === "undefined") return;
    setSidebarCollapsed(localStorage.getItem(SIDEBAR_STORAGE_KEY) === "1");
  }, []);

  useEffect(() => {
    if (typeof window === "undefined") return;
    localStorage.setItem(SIDEBAR_STORAGE_KEY, sidebarCollapsed ? "1" : "0");
  }, [sidebarCollapsed]);

  useEffect(() => {
    setNavOpen(false);
  }, [pathname]);

  useEffect(() => {
    navigationState.setLastRoute(moduleFromPath(pathname), pathname);
  }, [pathname]);

  useEffect(() => {
    if (!navOpen) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setNavOpen(false);
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [navOpen]);

  const logout = async () => {
    await logoutAuth();
    replaceRoute("/");
  };

  const retryConnection = () => {
    setStatus("checking");
    setRetryKey((value) => value + 1);
  };

  const backToLogin = () => {
    clearAuth();
    setStatus("redirecting");
    replaceRoute("/");
  };

  if (status === "unavailable") {
    return <ServiceUnavailableShell onRetry={retryConnection} onBackToLogin={backToLogin} />;
  }

  if (status !== "ready") {
    return <LoadingShell status={status} />;
  }

  return (
    <AppShell
      navItems={desktopNavItems}
      pathname={pathname}
      sidebarCollapsed={sidebarCollapsed}
      navOpen={navOpen}
      userName={userName}
      planTier={planTier}
      shellTitle={shellTitle}
      pageTitle={title}
      subtitle={showRouteBreadcrumb && breadcrumbLabel !== shellTitle ? breadcrumbLabel : undefined}
      actions={actions}
      onToggleCollapsed={() => setSidebarCollapsed((value) => !value)}
      onOpenMobileNav={() => setNavOpen(true)}
      onCloseMobileNav={() => setNavOpen(false)}
      logout={logout}
    >
      <MainContent
        pathname={pathname}
        title={title}
        description={description}
        hideContentHeader={hideContentHeader}
        showContentHeader={showContentHeader}
      >
        {children}
      </MainContent>
    </AppShell>
  );
}
