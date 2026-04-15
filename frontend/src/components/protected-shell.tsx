"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import React, { ReactNode, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import {
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  Clock3,
  CreditCard,
  FileStack,
  LayoutDashboard,
  ScanSearch,
  Settings2,
  Sparkles,
  UserRound,
  Wrench,
} from "lucide-react";
import { useI18n } from "./i18n-provider";
import {
  isNavItemActive,
  moreMobileNavItems,
  navigationGroups,
  primaryMobileNavItems,
  shellUtilityLinks,
  type NavItem,
} from "../lib/navigation";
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

const SIDEBAR_STORAGE_KEY = "sidebar-collapsed";

function moduleFromPath(pathname: string) {
  const [segment] = pathname.split("/").filter(Boolean);
  return segment || "dashboard";
}

function resolveItemTarget(pathname: string, startsWith?: string) {
  const module = moduleFromPath(pathname);
  const saved = navigationState.getLastRoute(module);
  if (!saved) return pathname;
  if (
    pathname === "/transactions" &&
    (saved === "/transactions/new" || saved.startsWith("/transactions/new/"))
  ) {
    return pathname;
  }
  if (startsWith) {
    return saved.startsWith(startsWith) ? saved : pathname;
  }
  return saved.startsWith(pathname) ? saved : pathname;
}

function isUtilityLinkActive(pathname: string, href: string) {
  return pathname === href || pathname.startsWith(`${href}/`);
}

function BrandMark({ compact = false }: { compact?: boolean }) {
  return (
    <span
      className={`inline-flex items-center justify-center rounded-[9px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-white shadow-[0_2px_8px_rgba(29,140,112,0.267)] ${
        compact ? "h-8 w-8 text-[14px]" : "h-8 w-8 text-[14px]"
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
  if (collapsed) {
    return (
      <div className="group relative flex justify-center">
        <BrandMark compact />
        <button
          type="button"
          onClick={onToggle}
          className="absolute inset-0 inline-flex items-center justify-center rounded-[9px] bg-[var(--color-surface-default)] text-[var(--color-text-base)] opacity-0 transition hover:bg-[var(--color-surface-muted)] group-hover:opacity-100"
          aria-label={expandLabel}
          title={expandLabel}
        >
          <ChevronRight className="h-4 w-4" />
        </button>
      </div>
    );
  }

  return (
    <div className="flex items-center gap-[10px]">
      <BrandMark />
      <div className="min-w-0 flex-1 overflow-hidden">
        <div className="truncate text-[14px] font-extrabold leading-none text-[var(--color-text-strong)]">Kakeibo</div>
        <div className="truncate pt-[3px] text-[10px] font-medium leading-none text-[var(--color-text-muted)]">
          Quản lý tài chính
        </div>
      </div>
      <button
        type="button"
        onClick={onToggle}
        className="inline-flex h-9 w-9 items-center justify-center rounded-[10px] border border-[var(--color-border-default)] bg-white text-[var(--color-text-base)] transition hover:bg-[var(--color-surface-default)]"
        aria-label={collapseLabel}
        title={collapseLabel}
      >
        <ChevronLeft className="h-4 w-4" />
      </button>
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
  if (icon === "dashboard") {
    return <LayoutDashboard className={cls} aria-hidden="true" strokeWidth={1.9} />;
  }
  if (icon === "transactions") {
    return <Clock3 className={cls} aria-hidden="true" strokeWidth={1.9} />;
  }
  if (icon === "newTransaction") {
    return (
      <svg viewBox="0 0 24 24" className={cls} fill="none" aria-hidden="true">
        <circle cx="12" cy="12" r="8" stroke="currentColor" strokeWidth="1.8" />
        <path d="M12 8v8M8 12h8" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      </svg>
    );
  }
  if (icon === "calendar") {
    return <CalendarDays className={cls} aria-hidden="true" strokeWidth={1.9} />;
  }
  if (icon === "accounts") {
    return <CreditCard className={cls} aria-hidden="true" strokeWidth={1.9} />;
  }
  if (icon === "categories") {
    return (
      <svg viewBox="0 0 24 24" className={cls} fill="none" aria-hidden="true">
        <circle cx="7" cy="7" r="3" stroke="currentColor" strokeWidth="1.8" />
        <circle cx="17" cy="7" r="3" stroke="currentColor" strokeWidth="1.8" />
        <circle cx="7" cy="17" r="3" stroke="currentColor" strokeWidth="1.8" />
        <circle cx="17" cy="17" r="3" stroke="currentColor" strokeWidth="1.8" />
      </svg>
    );
  }
  if (icon === "budgets") {
    return (
      <svg viewBox="0 0 24 24" className={cls} fill="none" aria-hidden="true">
        <path
          d="M4 19V5M10 19V9M16 19V12M22 19V7"
          stroke="currentColor"
          strokeWidth="1.8"
          strokeLinecap="round"
        />
      </svg>
    );
  }
  if (icon === "importPdf") {
    return <FileStack className={cls} aria-hidden="true" strokeWidth={1.9} />;
  }
  if (icon === "receiptOcr") {
    return <ScanSearch className={cls} aria-hidden="true" strokeWidth={1.9} />;
  }
  return <Wrench className={cls} aria-hidden="true" strokeWidth={1.9} />;
}

function SidebarNavItem({
  item,
  pathname,
  collapsed,
  label,
  activeItemRef,
}: {
  item: NavItem;
  pathname: string;
  collapsed: boolean;
  label: string;
  activeItemRef?: React.Ref<HTMLAnchorElement>;
}) {
  const active = isNavItemActive(pathname, item);
  const target = resolveItemTarget(item.href, item.startsWith);

  return (
    <Link
      ref={active ? activeItemRef : undefined}
      href={target}
      className={`app-sidebar-link relative z-10 ${active ? "app-sidebar-link-active" : ""} ${collapsed ? "justify-center px-0" : ""}`}
      aria-current={active ? "page" : undefined}
      title={collapsed ? label : undefined}
    >
      <span
        className={`inline-flex h-9 w-9 items-center justify-center rounded-[10px] transition-all duration-200 ${active ? "bg-transparent" : "bg-transparent"} `}
      >
        <NavIcon icon={item.icon} active={active} />
      </span>
      <span
        className={`min-w-0 overflow-hidden transition-[max-width,opacity,transform] duration-200 ease-out ${
          collapsed ? "max-w-0 -translate-x-1 opacity-0" : "max-w-[160px] translate-x-0 opacity-100"
        }`}
      >
        <span className="label-lg block truncate">{label}</span>
      </span>
    </Link>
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
  const pathname = usePathname();
  const [status, setStatus] = useState<"checking" | "ready" | "redirecting">("checking");
  const [navOpen, setNavOpen] = useState(false);
  const [mobileMoreOpen, setMobileMoreOpen] = useState(false);
  const [desktopUserOpen, setDesktopUserOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [userName, setUserName] = useState("User");
  const [planTier, setPlanTier] = useState<"free" | "paid">("free");
  const [desktopNavIndicator, setDesktopNavIndicator] = useState<{ top: number; height: number } | null>(
    null,
  );
  const desktopNavRef = useRef<HTMLElement | null>(null);
  const activeDesktopItemRef = useRef<HTMLAnchorElement | null>(null);
  const { t, lang, setLang, locales } = useI18n();
  const apiBaseUrl = (process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api").trim().replace(/\/+$/, "");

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

  const desktopNavItems = useMemo(
    () => navigationGroups.flatMap((group) => group.items).filter((item) => item.id !== "new-transaction"),
    [],
  );

  const updateDesktopIndicator = () => {
    const node = activeDesktopItemRef.current;
    if (!node || !desktopNavRef.current || sidebarCollapsed) {
      if (sidebarCollapsed) setDesktopNavIndicator(null);
      return;
    }
    const navRect = desktopNavRef.current.getBoundingClientRect();
    const rect = node.getBoundingClientRect();
    setDesktopNavIndicator({
      top: rect.top - navRect.top,
      height: rect.height,
    });
  };

  useEffect(() => {
    const token = typeof window !== "undefined" ? localStorage.getItem("accessToken") : null;
    if (!token) {
      setStatus("redirecting");
      router.replace("/");
      return;
    }
    setStatus("ready");
  }, [router]);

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
    setMobileMoreOpen(false);
    setDesktopUserOpen(false);
  }, [pathname]);

  useLayoutEffect(() => {
    if (sidebarCollapsed) {
      setDesktopNavIndicator(null);
      return;
    }
    const frame = window.requestAnimationFrame(() => {
      updateDesktopIndicator();
    });
    return () => window.cancelAnimationFrame(frame);
  }, [pathname, sidebarCollapsed]);

  useEffect(() => {
    navigationState.setLastRoute(moduleFromPath(pathname), pathname);
  }, [pathname]);

  const logout = () => {
    localStorage.removeItem("accessToken");
    localStorage.removeItem("refreshToken");
    router.replace("/");
  };

  useEffect(() => {
    if (status !== "ready") return;
    const token = typeof window !== "undefined" ? localStorage.getItem("accessToken") : null;
    if (!token) return;
    const localPlan = typeof window !== "undefined" ? localStorage.getItem("planTier") : null;
    if (localPlan === "paid") setPlanTier("paid");
    if (localPlan === "free") setPlanTier("free");
    const localName = typeof window !== "undefined" ? localStorage.getItem("demoUserName") : null;
    if (localName?.trim()) setUserName(localName.trim());

    const loadUser = async () => {
      try {
        const res = await fetch(`${apiBaseUrl}/users/me`, {
          headers: { Authorization: `Bearer ${token}` },
        });
        if (!res.ok) {
          if (res.status === 401 || res.status === 403) {
            localStorage.removeItem("accessToken");
            localStorage.removeItem("refreshToken");
            setStatus("redirecting");
            router.replace("/");
          }
          return;
        }
        const profile = (await res.json()) as { name?: string; email?: string };
        const display = profile.name?.trim() || profile.email?.trim();
        if (display) setUserName(display);
      } catch {
        // Keep the fallback name in shell-only mode.
      }
    };

    void loadUser();
  }, [apiBaseUrl, router, status]);

  const renderUtilityLinks = (compact = false) => (
    <>
      {shellUtilityLinks.map((item) => {
        const active = isUtilityLinkActive(pathname, item.href);
        return (
          <Link
            key={item.id}
            href={item.href}
            className={`label-lg inline-flex items-center gap-3 rounded-2xl px-3 py-2.5 transition ${
              active
                ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                : "text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
            } ${compact ? "justify-center" : ""}`}
            aria-current={active ? "page" : undefined}
          >
            {item.id === "profile" ? <UserRound className="h-4 w-4" /> : <Settings2 className="h-4 w-4" />}
            {!compact ? <span>{t(item.labelKey)}</span> : null}
          </Link>
        );
      })}
    </>
  );

  if (status !== "ready") {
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

  return (
    <div className="app-shell-bg min-h-screen">
      <div className="flex min-h-screen">
        <aside
          className={`fixed inset-y-0 left-0 z-30 hidden border-r border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] transition-[width] duration-300 ease-out lg:flex lg:flex-col ${
            sidebarCollapsed ? "w-[84px]" : "w-[248px]"
          }`}
        >
          <div
            className={`border-b border-[var(--color-border-subtle)] ${sidebarCollapsed ? "px-4 py-4" : "px-5 py-4"}`}
          >
            <SidebarBrand
              collapsed={sidebarCollapsed}
              onToggle={() => setSidebarCollapsed((value) => !value)}
              expandLabel={t("shell.expandSidebar")}
              collapseLabel={t("shell.collapseSidebar")}
            />
          </div>

          <div className="flex-1 overflow-y-auto px-3 py-3">
            <nav ref={desktopNavRef} className="relative space-y-1" aria-label={t("shell.workspace")}>
              {!sidebarCollapsed && desktopNavIndicator ? (
                <div
                  className="pointer-events-none absolute left-0 right-0 rounded-[14px] bg-[rgba(218,244,235,0.72)] transition-[top,height] duration-250 ease-out"
                  style={{ top: desktopNavIndicator.top, height: desktopNavIndicator.height }}
                  aria-hidden="true"
                />
              ) : null}
              {desktopNavItems.map((item) => (
                <SidebarNavItem
                  key={item.id}
                  item={item}
                  pathname={pathname}
                  collapsed={sidebarCollapsed}
                  label={t(item.labelKey)}
                  activeItemRef={activeDesktopItemRef}
                />
              ))}
            </nav>
          </div>

          <div className="border-t border-[var(--color-border-subtle)] p-4">
            <Link
              href="/transactions/new"
              className={`label-lg inline-flex w-full items-center justify-center gap-2 overflow-hidden rounded-[14px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-4 py-2.5 text-white shadow-[0_8px_18px_rgba(29,140,112,0.22)] transition-[padding,opacity] duration-200 hover:opacity-95 ${
                sidebarCollapsed ? "px-0" : ""
              }`}
              title={sidebarCollapsed ? t("nav.newTransaction") : undefined}
            >
              <Sparkles className="h-4 w-4" />
              <span
                className={`overflow-hidden transition-[max-width,opacity] duration-200 ${
                  sidebarCollapsed ? "max-w-0 opacity-0" : "max-w-[160px] opacity-100"
                }`}
              >
                {t("nav.newTransaction")}
              </span>
            </Link>

            <div className="relative mt-3">
              <button
                type="button"
                onClick={() => setDesktopUserOpen((value) => !value)}
                className={`flex w-full items-center rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] transition-[padding,gap,background-color,box-shadow] duration-200 hover:bg-white ${
                  sidebarCollapsed ? "justify-center px-2.5 py-2.5" : "gap-3 px-3 py-3"
                }`}
                aria-expanded={desktopUserOpen}
              >
                <span className="label-lg inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-100)_0%,#ffffff_100%)] font-extrabold text-[var(--color-primary-900)]">
                  {userName.slice(0, 1).toUpperCase()}
                </span>
                <span
                  className={`min-w-0 overflow-hidden text-left transition-[max-width,opacity] duration-200 ${
                    sidebarCollapsed ? "max-w-0 opacity-0" : "max-w-[132px] opacity-100"
                  }`}
                >
                  <span className="title-sm block truncate text-[var(--color-text-strong)]">{userName}</span>
                </span>
              </button>

              {desktopUserOpen ? (
                <div
                  className={`absolute bottom-full z-20 mb-3 rounded-[16px] border border-[var(--color-border-default)] bg-white p-2 shadow-[var(--shadow-raised)] ${
                    sidebarCollapsed ? "left-[72px] w-[220px]" : "left-0 w-full min-w-[220px]"
                  }`}
                >
                  <div className="grid gap-1">{renderUtilityLinks()}</div>
                  <div className="mt-2 rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-3 py-3">
                    <p className="eyebrow-label mb-2">{t("common.language")}</p>
                    <div className="grid grid-cols-3 gap-1.5">
                      {locales.map((loc) => (
                        <button
                          key={loc}
                          type="button"
                          onClick={() => setLang(loc as never)}
                          className={`label-md rounded-[10px] px-2 py-2 transition ${
                            lang === loc
                              ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                              : "bg-white text-[var(--color-text-muted)] hover:bg-[var(--color-bg-subtle)]"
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
                    className="label-lg mt-2 inline-flex w-full items-center justify-center rounded-[12px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-3 py-2.5 text-[var(--color-error-800)] transition hover:bg-[var(--color-error-100)]"
                  >
                    {t("common.logout")}
                  </button>
                </div>
              ) : null}
            </div>
          </div>
        </aside>

        <div
          className="min-w-0 flex-1 lg:ml-[var(--sidebar-width)]"
          style={{ "--sidebar-width": sidebarCollapsed ? "84px" : "248px" } as React.CSSProperties}
        >
          <header className="sticky top-0 z-30 border-b border-[var(--color-border-subtle)] bg-[rgba(246,247,245,0.84)] px-4 py-2.5 backdrop-blur md:px-5 lg:hidden">
            <div className="flex items-center justify-between gap-3">
              <button
                type="button"
                onClick={() => setNavOpen(true)}
                className="inline-flex h-11 w-11 items-center justify-center rounded-2xl border border-[var(--color-border-default)] bg-white text-[var(--color-text-base)]"
                aria-label={t("shell.toggleNavigation")}
              >
                <svg viewBox="0 0 24 24" className="h-5 w-5" fill="none" aria-hidden="true">
                  <path
                    d="M4 7h16M4 12h16M4 17h16"
                    stroke="currentColor"
                    strokeWidth="1.8"
                    strokeLinecap="round"
                  />
                </svg>
              </button>

              <div className="min-w-0 flex-1">
                <p className="eyebrow-label truncate">{t("shell.workspace")}</p>
                <p className="title-lg truncate text-[var(--color-text-strong)]">{title}</p>
                {showRouteBreadcrumb && breadcrumbLabel && breadcrumbLabel !== title ? (
                  <p className="body-sm truncate text-[var(--color-text-muted)]">{breadcrumbLabel}</p>
                ) : null}
              </div>

              <Link
                href="/transactions/new"
                className="inline-flex h-11 w-11 items-center justify-center rounded-2xl bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-white shadow-[0_12px_24px_rgba(29,140,112,0.25)]"
                aria-label={t("nav.newTransaction")}
              >
                <Sparkles className="h-4 w-4" />
              </Link>
            </div>
          </header>

          <main className="px-4 pb-[104px] pt-5 md:px-5 lg:px-6 lg:pb-6 lg:pt-6">
            <div className="mx-auto max-w-[1680px] space-y-5">
              {!hideContentHeader ? (
                <section className="app-shell-frame rounded-[18px] px-4 py-4 md:px-5">
                  <div className="flex flex-col gap-4 lg:flex-row lg:items-end lg:justify-between">
                    <div className="min-w-0">
                      {showRouteBreadcrumb && breadcrumbLabel && breadcrumbLabel !== title ? (
                        <p className="eyebrow-label">{breadcrumbLabel}</p>
                      ) : (
                        <p className="eyebrow-label">{t("shell.workspace")}</p>
                      )}
                      <h1 className="display-sm md:display-md mt-2 text-[var(--color-text-strong)]">
                        {title}
                      </h1>
                      <p className="body-lg mt-2 max-w-3xl text-[var(--color-text-muted)]">
                        {description ?? t("shell.defaultDescription")}
                      </p>
                    </div>
                    {actions ? <div className="flex flex-wrap items-center gap-2">{actions}</div> : null}
                  </div>
                </section>
              ) : null}

              {showContentHeader && !hideContentHeader && description ? (
                <section className="app-card px-5 py-5">
                  <p className="eyebrow-label">{title}</p>
                  <p className="mt-3 headline-sm text-[var(--color-text-strong)]">{description}</p>
                </section>
              ) : null}

              {children}
            </div>
          </main>
        </div>
      </div>

      {navOpen ? (
        <div className="fixed inset-0 z-50 lg:hidden">
          <button
            type="button"
            className="absolute inset-0 bg-[rgba(17,19,18,0.34)]"
            onClick={() => setNavOpen(false)}
            aria-label={t("common.cancel")}
          />
          <div className="absolute inset-y-0 left-0 w-[min(88vw,360px)] bg-white p-4 shadow-[var(--shadow-raised)]">
            <div className="flex items-center justify-between border-b border-[var(--color-border-subtle)] pb-4">
              <div className="flex items-center gap-[10px] overflow-hidden">
                <BrandMark compact />
                <div className="overflow-hidden">
                  <p className="truncate text-[14px] font-extrabold leading-none text-[var(--color-text-strong)]">
                    Kakeibo
                  </p>
                  <p className="truncate pt-[3px] text-[10px] font-medium leading-none text-[var(--color-text-muted)]">
                    Quản lý tài chính
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setNavOpen(false)}
                className="inline-flex h-10 w-10 items-center justify-center rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] text-[var(--color-text-base)]"
              >
                <svg viewBox="0 0 24 24" className="h-4 w-4" fill="none" aria-hidden="true">
                  <path
                    d="M6 6l12 12M18 6 6 18"
                    stroke="currentColor"
                    strokeWidth="1.8"
                    strokeLinecap="round"
                  />
                </svg>
              </button>
            </div>

            <div className="mt-5 space-y-4 overflow-y-auto pb-8">
              <div className="space-y-1.5">
                {desktopNavItems.map((item) => (
                  <SidebarNavItem
                    key={item.id}
                    item={item}
                    pathname={pathname}
                    collapsed={false}
                    label={t(item.labelKey)}
                  />
                ))}
              </div>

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

                <div className="mt-4 grid gap-1.5">{renderUtilityLinks()}</div>

                <div className="mt-4 rounded-2xl border border-[var(--color-border-default)] bg-white px-3 py-3">
                  <p className="eyebrow-label mb-2">{t("common.language")}</p>
                  <div className="grid grid-cols-3 gap-1.5">
                    {locales.map((loc) => (
                      <button
                        key={loc}
                        type="button"
                        onClick={() => setLang(loc as never)}
                        className={`label-md rounded-xl px-2 py-2 transition ${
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
                  className="label-lg mt-4 inline-flex w-full items-center justify-center rounded-2xl border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-3 py-3 text-[var(--color-error-800)]"
                >
                  {t("common.logout")}
                </button>
              </section>
            </div>
          </div>
        </div>
      ) : null}

      {mobileMoreOpen ? (
        <div className="fixed inset-0 z-50 lg:hidden">
          <button
            type="button"
            className="absolute inset-0 bg-[rgba(17,19,18,0.34)]"
            onClick={() => setMobileMoreOpen(false)}
            aria-label={t("common.cancel")}
          />
          <div className="absolute inset-x-3 bottom-3 rounded-[18px] border border-[var(--color-border-default)] bg-white p-3 shadow-[var(--shadow-raised)]">
            <div className="flex items-center justify-between">
              <div>
                <p className="eyebrow-label">{t("shell.more")}</p>
                <p className="title-lg mt-1 text-[var(--color-text-strong)]">{title}</p>
              </div>
              <button
                type="button"
                onClick={() => setMobileMoreOpen(false)}
                className="inline-flex h-10 w-10 items-center justify-center rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] text-[var(--color-text-base)]"
              >
                <svg viewBox="0 0 24 24" className="h-4 w-4" fill="none" aria-hidden="true">
                  <path
                    d="M6 6l12 12M18 6 6 18"
                    stroke="currentColor"
                    strokeWidth="1.8"
                    strokeLinecap="round"
                  />
                </svg>
              </button>
            </div>

            <div className="mt-4 grid gap-2">
              {moreMobileNavItems.map((item) => {
                const active = isNavItemActive(pathname, item);
                const target = resolveItemTarget(item.href, item.startsWith);
                return (
                  <Link
                    key={item.id}
                    href={target}
                    className={`label-lg inline-flex items-center gap-3 rounded-2xl px-4 py-3 transition ${
                      active
                        ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                        : "bg-[var(--color-surface-muted)] text-[var(--color-text-base)] hover:bg-[var(--color-bg-subtle)]"
                    }`}
                  >
                    <NavIcon icon={item.icon} active={active} />
                    <span>{t(item.labelKey)}</span>
                  </Link>
                );
              })}
              {renderUtilityLinks()}
            </div>
          </div>
        </div>
      ) : null}

      <nav className="fixed inset-x-3 bottom-3 z-40 rounded-[18px] border border-[var(--color-border-default)] bg-[rgba(255,255,255,0.96)] p-2 shadow-[var(--shadow-raised)] backdrop-blur lg:hidden">
        <div className="grid grid-cols-5 gap-1">
          {primaryMobileNavItems.map((item) => {
            const active = isNavItemActive(pathname, item);
            const target = resolveItemTarget(item.href, item.startsWith);
            return (
              <Link
                key={item.id}
                href={target}
                className={`inline-flex flex-col items-center justify-center gap-1 rounded-2xl px-1 py-2 transition ${
                  active
                    ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                    : "text-[var(--color-text-muted)]"
                }`}
                aria-current={active ? "page" : undefined}
              >
                <span className="inline-flex h-10 w-10 items-center justify-center rounded-2xl border border-[var(--color-border-subtle)] bg-white">
                  <NavIcon icon={item.icon} active={active} />
                </span>
                <span className="label-sm truncate">{t(item.labelKey)}</span>
              </Link>
            );
          })}

          <button
            type="button"
            onClick={() => setMobileMoreOpen(true)}
            className={`inline-flex flex-col items-center justify-center gap-1 rounded-2xl px-1 py-2 transition ${
              moreMobileNavItems.some((item) => isNavItemActive(pathname, item)) ||
              shellUtilityLinks.some((item) => isUtilityLinkActive(pathname, item.href))
                ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                : "text-[var(--color-text-muted)]"
            }`}
            aria-expanded={mobileMoreOpen}
          >
            <span className="inline-flex h-10 w-10 items-center justify-center rounded-2xl border border-[var(--color-border-subtle)] bg-white">
              <Wrench className="h-4 w-4" />
            </span>
            <span className="label-sm">{t("shell.more")}</span>
          </button>
        </div>

        <Link
          href="/transactions/new"
          className="absolute left-1/2 top-0 inline-flex h-12 w-12 -translate-x-1/2 -translate-y-4 items-center justify-center rounded-full bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] text-white shadow-[0_10px_18px_rgba(29,140,112,0.24)]"
          aria-label={t("nav.newTransaction")}
        >
          <Sparkles className="h-5 w-5" />
        </Link>
      </nav>
    </div>
  );
}
