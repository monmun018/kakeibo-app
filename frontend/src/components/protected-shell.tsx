"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import React, { ReactNode, useEffect, useMemo, useState } from "react";
import { useI18n } from "./i18n-provider";
import { isNavItemActive, navigationGroups } from "../lib/navigation";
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

function moduleFromPath(pathname: string) {
  const [segment] = pathname.split("/").filter(Boolean);
  return segment || "dashboard";
}

function resolveItemTarget(pathname: string, startsWith?: string) {
  const module = moduleFromPath(pathname);
  const saved = navigationState.getLastRoute(module);
  if (!saved) return pathname;
  if (pathname === "/transactions" && (saved === "/transactions/new" || saved.startsWith("/transactions/new/"))) {
    return pathname;
  }
  if (startsWith) {
    return saved.startsWith(startsWith) ? saved : pathname;
  }
  return saved.startsWith(pathname) ? saved : pathname;
}

function BrandMark({ compact = false }: { compact?: boolean }) {
  return (
    <span
      className={`inline-flex items-center justify-center rounded-[14px] bg-[var(--brand)] shadow-[var(--shadow-button-primary)] ${
        compact ? "h-10 w-10" : "h-11 w-11"
      }`}
    >
      <svg viewBox="0 0 20 20" className={compact ? "h-[18px] w-[18px] fill-white" : "h-5 w-5 fill-white"} aria-hidden="true">
        <path d="M4 3.5h4.2v5.1L13 3.5h3.2l-5.1 5.2 5.4 7.8h-3.5L9.2 10.8 8.2 11.9v4.6H4z" />
      </svg>
    </span>
  );
}

function NavIcon({
  icon,
  active,
}: {
  icon: "dashboard" | "transactions" | "newTransaction" | "calendar" | "accounts" | "categories" | "budgets" | "import";
  active: boolean;
}) {
  const cls = active ? "text-[var(--brand-strong)]" : "text-[var(--color-text-muted)]";
  if (icon === "dashboard") {
    return (
      <svg viewBox="0 0 24 24" className={`h-4 w-4 ${cls}`} fill="none" aria-hidden="true">
        <path d="M3 13h8V3H3v10Zm10 8h8V11h-8v10ZM3 21h8v-6H3v6Zm10-10h8V3h-8v8Z" fill="currentColor" />
      </svg>
    );
  }
  if (icon === "transactions") {
    return (
      <svg viewBox="0 0 24 24" className={`h-4 w-4 ${cls}`} fill="none" aria-hidden="true">
        <path d="M7 7h14M7 12h14M7 17h14M3 7h.01M3 12h.01M3 17h.01" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      </svg>
    );
  }
  if (icon === "newTransaction") {
    return (
      <svg viewBox="0 0 24 24" className={`h-4 w-4 ${cls}`} fill="none" aria-hidden="true">
        <circle cx="12" cy="12" r="8" stroke="currentColor" strokeWidth="1.8" />
        <path d="M12 8v8M8 12h8" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      </svg>
    );
  }
  if (icon === "calendar") {
    return (
      <svg viewBox="0 0 24 24" className={`h-4 w-4 ${cls}`} fill="none" aria-hidden="true">
        <rect x="3.5" y="5" width="17" height="15.5" rx="2.5" stroke="currentColor" strokeWidth="1.8" />
        <path d="M3.5 9.5h17M8 3.5v3M16 3.5v3" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      </svg>
    );
  }
  if (icon === "accounts") {
    return (
      <svg viewBox="0 0 24 24" className={`h-4 w-4 ${cls}`} fill="none" aria-hidden="true">
        <rect x="3" y="6" width="18" height="12" rx="2" stroke="currentColor" strokeWidth="1.8" />
        <path d="M3 10h18" stroke="currentColor" strokeWidth="1.8" />
      </svg>
    );
  }
  if (icon === "categories") {
    return (
      <svg viewBox="0 0 24 24" className={`h-4 w-4 ${cls}`} fill="none" aria-hidden="true">
        <circle cx="7" cy="7" r="3" stroke="currentColor" strokeWidth="1.8" />
        <circle cx="17" cy="7" r="3" stroke="currentColor" strokeWidth="1.8" />
        <circle cx="7" cy="17" r="3" stroke="currentColor" strokeWidth="1.8" />
        <circle cx="17" cy="17" r="3" stroke="currentColor" strokeWidth="1.8" />
      </svg>
    );
  }
  if (icon === "budgets") {
    return (
      <svg viewBox="0 0 24 24" className={`h-4 w-4 ${cls}`} fill="none" aria-hidden="true">
        <path d="M4 19V5M10 19V9M16 19V12M22 19V7" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      </svg>
    );
  }
  return (
    <svg viewBox="0 0 24 24" className={`h-4 w-4 ${cls}`} fill="none" aria-hidden="true">
      <path d="M12 3v12m0 0-4-4m4 4 4-4M5 21h14" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
}

function UserMenuIcon({ kind }: { kind: "profile" | "language" | "settings" | "logout" }) {
  if (kind === "profile") {
    return (
      <svg viewBox="0 0 24 24" className="h-4 w-4 text-slate-500" fill="none" aria-hidden="true">
        <circle cx="12" cy="8" r="3.2" stroke="currentColor" strokeWidth="1.8" />
        <path d="M5.5 19c1.3-3 4-4.5 6.5-4.5s5.2 1.5 6.5 4.5" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      </svg>
    );
  }
  if (kind === "language") {
    return (
      <svg viewBox="0 0 24 24" className="h-4 w-4 text-slate-500" fill="none" aria-hidden="true">
        <path d="M4 6h10M9 4v2m0 0c0 4.2-2 7.3-5 9" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
        <path d="M14 12h6m-3-3v6" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      </svg>
    );
  }
  if (kind === "settings") {
    return (
      <svg viewBox="0 0 24 24" className="h-4 w-4 text-slate-500" fill="none" aria-hidden="true">
        <circle cx="12" cy="12" r="3" stroke="currentColor" strokeWidth="1.8" />
        <path
          d="M19.4 15a1 1 0 0 0 .2 1.1l.1.1a1 1 0 0 1 0 1.4l-1.1 1.1a1 1 0 0 1-1.4 0l-.1-.1a1 1 0 0 0-1.1-.2 1 1 0 0 0-.6.9V20a1 1 0 0 1-1 1h-1.6a1 1 0 0 1-1-1v-.2a1 1 0 0 0-.6-.9 1 1 0 0 0-1.1.2l-.1.1a1 1 0 0 1-1.4 0l-1.1-1.1a1 1 0 0 1 0-1.4l.1-.1a1 1 0 0 0 .2-1.1 1 1 0 0 0-.9-.6H4a1 1 0 0 1-1-1v-1.6a1 1 0 0 1 1-1h.2a1 1 0 0 0 .9-.6 1 1 0 0 0-.2-1.1l-.1-.1a1 1 0 0 1 0-1.4L5.9 4a1 1 0 0 1 1.4 0l.1.1a1 1 0 0 0 1.1.2 1 1 0 0 0 .6-.9V3a1 1 0 0 1 1-1h1.6a1 1 0 0 1 1 1v.2a1 1 0 0 0 .6.9 1 1 0 0 0 1.1-.2l.1-.1a1 1 0 0 1 1.4 0l1.1 1.1a1 1 0 0 1 0 1.4l-.1.1a1 1 0 0 0-.2 1.1 1 1 0 0 0 .9.6H20a1 1 0 0 1 1 1v1.6a1 1 0 0 1-1 1h-.2a1 1 0 0 0-.9.6Z"
          stroke="currentColor"
          strokeWidth="1.2"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </svg>
    );
  }
  return (
    <svg viewBox="0 0 24 24" className="h-4 w-4 text-rose-500" fill="none" aria-hidden="true">
      <path d="M9 6V4h8v16H9v-2" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
      <path d="M14 12H3m0 0 3-3m-3 3 3 3" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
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
  const [userMenuOpen, setUserMenuOpen] = useState(false);
  const [desktopToolsOpen, setDesktopToolsOpen] = useState(false);
  const [desktopMoreOpen, setDesktopMoreOpen] = useState(false);
  const [userName, setUserName] = useState("User");
  const [planTier, setPlanTier] = useState<"free" | "paid">("free");
  const { t, lang, setLang, locales } = useI18n();
  const apiBaseUrl = (process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api").trim().replace(/\/+$/, "");
  const breadcrumbLabel = (() => {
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
  })();

  const primaryMobileItems = useMemo(
    () =>
      [
        navigationGroups[0]?.items[0],
        navigationGroups[1]?.items[0],
        navigationGroups[1]?.items[1],
        navigationGroups[1]?.items[5],
      ].filter(Boolean),
    [],
  );

  const desktopPrimaryItems = useMemo(
    () =>
      [
        navigationGroups[0]?.items[0],
        navigationGroups[1]?.items[0],
        navigationGroups[1]?.items[1],
        navigationGroups[1]?.items[2],
        navigationGroups[1]?.items[3],
      ].filter(Boolean),
    [],
  );

  const desktopToolItems = useMemo(() => navigationGroups.find((group) => group.id === "tools")?.items ?? [], []);
  const desktopMoreItems = useMemo(() => [navigationGroups[1]?.items[4], navigationGroups[1]?.items[5]].filter(Boolean), []);

  useEffect(() => {
    const token = typeof window !== "undefined" ? localStorage.getItem("accessToken") : null;
    if (!token) {
      setStatus("redirecting");
      router.replace("/");
    } else {
      setStatus("ready");
    }
  }, [router]);

  useEffect(() => {
    setNavOpen(false);
    setUserMenuOpen(false);
    setDesktopToolsOpen(false);
    setDesktopMoreOpen(false);
  }, [pathname]);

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
        // keep fallback user label
      }
    };
    loadUser();
  }, [apiBaseUrl, status, router]);

  const renderUserMenuItems = () => (
    <>
      <div className="rounded-2xl border border-slate-200 px-3 py-2">
        <p className="mb-2 inline-flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-slate-500">
          <UserMenuIcon kind="language" />
          {t("common.language")}
        </p>
        <div className="grid grid-cols-3 gap-1">
          {locales.map((loc) => (
            <button
              key={loc}
              type="button"
              onClick={() => setLang(loc as never)}
              className={`rounded-xl px-2 py-1.5 text-xs font-semibold transition ${
                lang === loc ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]" : "bg-slate-100 text-slate-600 hover:bg-slate-200"
              }`}
            >
              {loc.toUpperCase()}
            </button>
          ))}
        </div>
      </div>
      <Link href="/profile" className="inline-flex items-center gap-2 rounded-xl px-3 py-2 text-sm font-semibold text-slate-700 transition hover:bg-slate-100">
        <UserMenuIcon kind="profile" />
        {t("nav.profile")}
      </Link>
      <Link href="/settings" className="inline-flex items-center gap-2 rounded-xl px-3 py-2 text-sm font-semibold text-slate-700 transition hover:bg-slate-100">
        <UserMenuIcon kind="settings" />
        {t("nav.settings")}
      </Link>
      <button onClick={logout} className="inline-flex items-center gap-2 rounded-xl px-3 py-2 text-left text-sm font-semibold text-rose-700 transition hover:bg-rose-50">
        <UserMenuIcon kind="logout" />
        {t("common.logout")}
      </button>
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
            <p className="text-base font-semibold text-slate-900">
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
      <div className="min-w-0 pb-24 lg:pb-0">
        <header className="sticky top-0 z-30 px-3 pt-3 md:px-5 lg:px-6">
          <div className="app-surface-strong flex min-h-[76px] items-center justify-between gap-3 rounded-[30px] px-4 py-3.5">
            <div className="flex min-w-0 items-center gap-3">
              <button
                type="button"
                aria-expanded={navOpen}
                onClick={() => setNavOpen((open) => !open)}
                className="flex h-11 w-11 items-center justify-center rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-base)] transition hover:bg-[var(--color-surface-muted)] lg:hidden"
              >
                <span className="sr-only">{t("shell.toggleNavigation")}</span>
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" className="h-5 w-5">
                  {navOpen ? (
                    <path d="M6 18L18 6M6 6l12 12" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
                  ) : (
                    <path d="M4 7h16M4 12h16M4 17h16" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
                  )}
                </svg>
              </button>

              <Link href="/dashboard" className="hidden min-w-0 items-center gap-3 truncate lg:inline-flex">
                <BrandMark />
                <span className="min-w-0">
                  <span className="block truncate text-base font-bold text-slate-900">Kakeibo</span>
                  <span className="block truncate text-xs font-medium text-slate-500">{t("shell.personalFinanceCockpit")}</span>
                </span>
              </Link>

              <nav className="hidden min-w-0 items-center gap-1 lg:flex">
                {desktopPrimaryItems.map((item) => {
                  const active = isNavItemActive(pathname, item);
                  const target = resolveItemTarget(item.href, item.startsWith);
                  return (
                    <Link
                      key={item.href}
                      href={target}
                      className={`inline-flex items-center gap-2 rounded-2xl px-3 py-2.5 text-sm font-semibold transition ${
                        active
                          ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                          : "text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
                      }`}
                    >
                      <NavIcon icon={item.icon} active={active} />
                      <span>{t(item.labelKey)}</span>
                    </Link>
                  );
                })}

                <div className="relative">
                  <button
                    type="button"
                    onClick={() => {
                      setDesktopToolsOpen((open) => !open);
                      setDesktopMoreOpen(false);
                      setUserMenuOpen(false);
                    }}
                    className={`inline-flex items-center gap-2 rounded-2xl px-3 py-2.5 text-sm font-semibold transition ${
                      desktopToolItems.some((item) => isNavItemActive(pathname, item))
                        ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                        : "text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
                    }`}
                    aria-expanded={desktopToolsOpen}
                  >
                    <NavIcon icon="import" active={desktopToolItems.some((item) => isNavItemActive(pathname, item))} />
                    <span>{t("navGroups.tools")}</span>
                  </button>
                  {desktopToolsOpen ? (
                    <div className="absolute left-0 top-[calc(100%+10px)] z-20 grid min-w-[220px] gap-1 rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-2 shadow-[var(--shadow-raised)]">
                      {desktopToolItems.map((item) => {
                        const active = isNavItemActive(pathname, item);
                        const target = resolveItemTarget(item.href, item.startsWith);
                        return (
                          <Link
                            key={item.href}
                            href={target}
                            className={`inline-flex items-center gap-2 rounded-xl px-3 py-2 text-sm font-semibold transition ${
                              active
                                ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                                : "text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
                            }`}
                          >
                            <NavIcon icon={item.icon} active={active} />
                            <span>{t(item.labelKey)}</span>
                          </Link>
                        );
                      })}
                    </div>
                  ) : null}
                </div>

                <div className="relative">
                  <button
                    type="button"
                    onClick={() => {
                      setDesktopMoreOpen((open) => !open);
                      setDesktopToolsOpen(false);
                      setUserMenuOpen(false);
                    }}
                    className={`inline-flex items-center gap-2 rounded-2xl px-3 py-2.5 text-sm font-semibold transition ${
                      desktopMoreItems.some((item) => isNavItemActive(pathname, item))
                        ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                        : "text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
                    }`}
                    aria-expanded={desktopMoreOpen}
                  >
                    <span>{t("shell.more")}</span>
                  </button>
                  {desktopMoreOpen ? (
                    <div className="absolute left-0 top-[calc(100%+10px)] z-20 grid min-w-[220px] gap-1 rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-2 shadow-[var(--shadow-raised)]">
                      {desktopMoreItems.map((item) => {
                        const active = isNavItemActive(pathname, item);
                        const target = resolveItemTarget(item.href, item.startsWith);
                        return (
                          <Link
                            key={item.href}
                            href={target}
                            className={`inline-flex items-center gap-2 rounded-xl px-3 py-2 text-sm font-semibold transition ${
                              active
                                ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]"
                                : "text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
                            }`}
                          >
                            <NavIcon icon={item.icon} active={active} />
                            <span>{t(item.labelKey)}</span>
                          </Link>
                        );
                      })}
                    </div>
                  ) : null}
                </div>
              </nav>

              <div className="min-w-0 lg:hidden">
                <p className="eyebrow-label truncate">{t("shell.workspace")}</p>
                <p className="truncate text-base font-semibold text-slate-900">{title}</p>
                {showRouteBreadcrumb && breadcrumbLabel && breadcrumbLabel !== title ? <p className="truncate text-xs text-slate-500">{breadcrumbLabel}</p> : null}
              </div>
            </div>

            <div className="hidden min-w-0 items-center gap-3 sm:flex">
              {actions}
              <Link
                href="/transactions/new"
                className="inline-flex items-center gap-2 rounded-2xl bg-[var(--brand)] px-4 py-2.5 text-sm font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:bg-[var(--brand-strong)]"
              >
                <span className="inline-flex h-5 w-5 items-center justify-center rounded-full bg-white/20 text-base leading-none">+</span>
                {t("shell.capture")}
              </Link>
              <div className="relative hidden lg:block">
                <button
                  type="button"
                  onClick={() => {
                    setUserMenuOpen((open) => !open);
                    setDesktopToolsOpen(false);
                    setDesktopMoreOpen(false);
                  }}
                  className="app-surface-subtle flex items-center gap-2 rounded-2xl px-3 py-2.5 text-left transition hover:bg-[var(--color-surface-default)]"
                  aria-expanded={userMenuOpen}
                >
                  <span className="inline-flex h-9 w-9 items-center justify-center rounded-full bg-slate-100 text-xs font-bold text-slate-700">
                    {userName.slice(0, 1).toUpperCase()}
                  </span>
                  <span className="min-w-0 max-w-[140px]">
                    <span className="block truncate text-sm font-semibold text-slate-800">{userName}</span>
                    <span className={`mt-1 inline-flex items-center rounded-full px-2 py-0.5 text-[10px] font-semibold uppercase ${
                      planTier === "paid" ? "bg-amber-100 text-amber-700" : "bg-slate-100 text-slate-600"
                    }`}>
                      {planTier === "paid" ? t("shell.planPaid") : t("shell.planFree")}
                    </span>
                  </span>
                </button>
                {userMenuOpen ? (
                  <div className="absolute right-0 top-[calc(100%+10px)] z-20 grid min-w-[240px] gap-1 rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-2 shadow-[var(--shadow-raised)]">
                    {renderUserMenuItems()}
                  </div>
                ) : null}
              </div>
            </div>
          </div>

          {navOpen && (
            <nav className="app-surface-strong mt-3 grid gap-3 rounded-[28px] border border-slate-200 px-4 py-4 lg:hidden">
              {navigationGroups.map((group) => (
                <section key={group.id}>
                  <p className="mb-1 text-[11px] font-semibold uppercase tracking-[0.24em] text-slate-400">{t(group.labelKey)}</p>
                  <div className="grid gap-1.5">
                    {group.items.map((item) => {
                      const active = isNavItemActive(pathname, item);
                      const target = resolveItemTarget(item.href, item.startsWith);
                      return (
                        <Link
                          key={item.href}
                          href={target}
                          className={`rounded-2xl px-3 py-3 text-sm font-semibold transition ${
                            active ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]" : "text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
                          }`}
                        >
                          <span className="inline-flex items-center gap-2">
                            <NavIcon icon={item.icon} active={active} />
                            <span>{t(item.labelKey)}</span>
                          </span>
                        </Link>
                      );
                    })}
                  </div>
                </section>
              ))}
              <section className="mt-2 border-t border-slate-200 pt-2">
                <button
                  type="button"
                  onClick={() => setUserMenuOpen((open) => !open)}
                  className="app-surface-subtle flex w-full items-center gap-2 rounded-2xl px-3 py-3 text-left transition hover:bg-[var(--color-surface-default)]"
                  aria-expanded={userMenuOpen}
                >
                  <span className="inline-flex h-7 w-7 items-center justify-center rounded-full bg-slate-100 text-xs font-bold text-slate-700">
                    {userName.slice(0, 1).toUpperCase()}
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-sm font-semibold text-slate-800">{userName}</span>
                    <span className={`mt-1 inline-flex items-center rounded-full px-2 py-0.5 text-[10px] font-semibold uppercase ${
                      planTier === "paid" ? "bg-amber-100 text-amber-700" : "bg-slate-100 text-slate-600"
                    }`}>
                      {planTier === "paid" ? t("shell.planPaid") : t("shell.planFree")}
                    </span>
                  </span>
                </button>
                {userMenuOpen && (
                  <div className="mt-2 grid gap-1 rounded-2xl border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-2">
                    {renderUserMenuItems()}
                  </div>
                )}
              </section>
            </nav>
          )}
        </header>

        <main className="px-3 py-5 md:px-5 lg:px-6 lg:py-6">
          <div className="space-y-6">
            {showContentHeader && !hideContentHeader && (
              <div className="app-card flex min-h-[96px] flex-wrap items-center justify-between gap-4 px-5 py-5">
                <div className="space-y-2">
                  <p className="eyebrow-label">{title}</p>
                  <div>
                    <p className="section-heading">{title}</p>
                    {description && <p className="supporting-text mt-1">{description}</p>}
                  </div>
                </div>
                {actions}
              </div>
            )}
            {children}
          </div>
        </main>

        <nav className="fixed inset-x-3 bottom-3 z-40 rounded-[26px] border border-[var(--color-border-default)] bg-[var(--color-surface-default)] p-2 shadow-[var(--shadow-raised)] lg:hidden">
          <div className="grid grid-cols-4 gap-1">
            {primaryMobileItems.map((item) => {
              const active = isNavItemActive(pathname, item);
              const target = resolveItemTarget(item.href, item.startsWith);
              return (
                <Link
                  key={item.href}
                  href={target}
                  className={`rounded-2xl px-2 py-2 text-center text-[11px] font-semibold transition ${
                    active ? "bg-[var(--brand-soft)] text-[var(--brand-strong)]" : "text-slate-500"
                  }`}
                >
                  <span className="mb-1 inline-flex h-9 w-9 items-center justify-center rounded-xl border border-slate-200 bg-white">
                    <NavIcon icon={item.icon} active={active} />
                  </span>
                  <span className="block truncate">{t(item.labelKey)}</span>
                </Link>
              );
            })}
          </div>
        </nav>
      </div>
    </div>
  );
}
