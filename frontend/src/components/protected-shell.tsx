"use client";

import Image from "next/image";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import React, { ReactNode, useEffect, useState } from "react";
import { useI18n } from "./i18n-provider";
import { isNavItemActive, navigationGroups } from "../lib/navigation";
import { navigationState } from "../lib/navigation-state";

type Props = {
  title: string;
  description?: string;
  actions?: ReactNode;
  showRouteBreadcrumb?: boolean;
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

function NavIcon({
  icon,
  active,
}: {
  icon: "dashboard" | "transactions" | "newTransaction" | "calendar" | "accounts" | "categories" | "budgets" | "import";
  active: boolean;
}) {
  const cls = active ? "text-blue-700" : "text-slate-500";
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

export function ProtectedShell({ title, description, actions, showRouteBreadcrumb = true, hideContentHeader = false, children }: Props) {
  const router = useRouter();
  const pathname = usePathname();
  const [status, setStatus] = useState<"checking" | "ready" | "redirecting">("checking");
  const [navOpen, setNavOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [userMenuOpen, setUserMenuOpen] = useState(false);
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
      if (segment === "history") return "History";
      if (index > 0 && segments[index - 1] === "history") return "Detail";
      return segment.charAt(0).toUpperCase() + segment.slice(1);
    });
    return mapped.join(" / ");
  })();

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
  }, [pathname]);

  useEffect(() => {
    setSidebarCollapsed(navigationState.getSidebarCollapsed());
  }, []);

  useEffect(() => {
    navigationState.setLastRoute(moduleFromPath(pathname), pathname);
  }, [pathname]);

  const toggleSidebarCollapse = () => {
    setSidebarCollapsed((prev) => {
      const next = !prev;
      navigationState.setSidebarCollapsed(next);
      return next;
    });
  };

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
  }, [apiBaseUrl, status]);

  const renderUserMenuItems = () => (
    <>
      <div className="rounded-lg border border-slate-200 px-3 py-2">
        <p className="mb-2 inline-flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-slate-500">
          <UserMenuIcon kind="language" />
          {t("common.language")}
        </p>
        <div className="grid grid-cols-3 gap-1">
          {locales.map((loc) => (
            <button
              key={loc}
              type="button"
              onClick={() => setLang(loc as any)}
              className={`rounded-md px-2 py-1 text-xs font-semibold transition ${
                lang === loc ? "bg-blue-100 text-blue-700" : "bg-slate-100 text-slate-600 hover:bg-slate-200"
              }`}
            >
              {loc.toUpperCase()}
            </button>
          ))}
        </div>
      </div>
      <Link
        href="/profile"
        className="inline-flex items-center gap-2 rounded-lg px-3 py-2 text-sm font-semibold text-slate-700 transition hover:bg-slate-100"
      >
        <UserMenuIcon kind="profile" />
        {t("nav.profile")}
      </Link>
      <Link
        href="/settings"
        className="inline-flex items-center gap-2 rounded-lg px-3 py-2 text-sm font-semibold text-slate-700 transition hover:bg-slate-100"
      >
        <UserMenuIcon kind="settings" />
        {t("nav.settings")}
      </Link>
      <button
        onClick={logout}
        className="inline-flex items-center gap-2 rounded-lg px-3 py-2 text-left text-sm font-semibold text-rose-700 transition hover:bg-rose-50"
      >
        <UserMenuIcon kind="logout" />
        {t("common.logout")}
      </button>
    </>
  );

  if (status !== "ready") {
    return (
      <div className="min-h-screen flex items-center justify-center bg-slate-50">
        <div className="flex flex-col items-center gap-3 text-slate-600">
          <div className="h-10 w-10 animate-spin rounded-full border-2 border-slate-300 border-t-blue-500" />
          <p className="text-sm">{status === "redirecting" ? "Redirecting to login..." : "Checking session..."}</p>
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-slate-50 lg:grid lg:grid-cols-[auto_1fr]">
      <aside
        className={`hidden overflow-hidden border-r border-slate-200 bg-white transition-[width] duration-300 ease-in-out lg:flex lg:flex-col ${
          sidebarCollapsed ? "lg:w-[88px]" : "lg:w-[260px]"
        }`}
      >
        <div className="flex h-[59px] items-center justify-between border-b border-slate-200 px-4">
          <Link href="/dashboard" className="inline-flex items-center gap-2 truncate text-base font-bold text-slate-900">
            <Image src="/icon.png" alt="Kakeibo" width={20} height={20} className="h-5 w-5 rounded" />
            <span
              className={`overflow-hidden whitespace-nowrap transition-all duration-200 ${
                sidebarCollapsed ? "max-w-0 -translate-x-1 opacity-0" : "max-w-[120px] translate-x-0 opacity-100"
              }`}
            >
              Kakeibo
            </span>
          </Link>
          <button
            type="button"
            onClick={toggleSidebarCollapse}
            className="rounded-lg border border-slate-200 p-1 text-slate-600 transition hover:bg-slate-100"
            title={sidebarCollapsed ? "Expand sidebar" : "Collapse sidebar"}
          >
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" className="h-4 w-4">
              {sidebarCollapsed ? (
                <path d="M9 6l6 6-6 6" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
              ) : (
                <path d="M15 6l-6 6 6 6" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
              )}
            </svg>
          </button>
        </div>

        <nav className="flex-1 overflow-y-auto px-3 py-4">
          {navigationGroups.map((group) => (
            <section key={group.id} className="mb-6">
              <p
                className={`mb-2 overflow-hidden whitespace-nowrap px-2 text-xs font-semibold uppercase tracking-wide text-slate-400 transition-all duration-200 ${
                  sidebarCollapsed ? "max-h-0 max-w-0 -translate-y-1 opacity-0" : "max-h-8 max-w-[220px] translate-y-0 opacity-100"
                }`}
              >
                {t(group.labelKey)}
              </p>
              <div className="grid gap-1">
                {group.items.map((item) => {
                  const active = isNavItemActive(pathname, item);
                  const target = resolveItemTarget(item.href, item.startsWith);
                  return (
                    <Link
                      key={item.href}
                      href={target}
                      className={`rounded-lg px-3 py-2 text-sm font-semibold transition ${
                        active ? "bg-blue-50 text-blue-700" : "text-slate-600 hover:bg-slate-100"
                      } ${sidebarCollapsed ? "text-center" : ""}`}
                      title={sidebarCollapsed ? t(item.labelKey) : undefined}
                    >
                      <span className={`inline-flex items-center ${sidebarCollapsed ? "justify-center" : "gap-2"}`}>
                        <NavIcon icon={item.icon} active={active} />
                        <span
                          className={`overflow-hidden whitespace-nowrap transition-all duration-200 ${
                            sidebarCollapsed ? "max-w-0 -translate-x-1 opacity-0" : "max-w-[160px] translate-x-0 opacity-100"
                          }`}
                        >
                          {t(item.labelKey)}
                        </span>
                      </span>
                    </Link>
                  );
                })}
              </div>
            </section>
          ))}
        </nav>

        <div className="relative border-t border-slate-200 p-3">
          <button
            type="button"
            onClick={() => setUserMenuOpen((open) => !open)}
            className={`flex w-full items-center gap-2 rounded-lg border border-slate-200 px-3 py-2 text-left transition hover:bg-slate-50 ${
              sidebarCollapsed ? "justify-center" : ""
            }`}
            aria-expanded={userMenuOpen}
          >
            <span className="inline-flex h-8 w-8 items-center justify-center rounded-full bg-slate-100 text-xs font-bold text-slate-700">
              {userName.slice(0, 1).toUpperCase()}
            </span>
            <span
              className={`min-w-0 flex-1 overflow-hidden transition-all duration-200 ${
                sidebarCollapsed ? "max-w-0 -translate-x-1 opacity-0" : "max-w-[170px] translate-x-0 opacity-100"
              }`}
            >
              <span className="block truncate text-sm font-semibold text-slate-800">{userName}</span>
              <span className={`inline-flex items-center rounded-full px-2 py-0.5 text-[10px] font-semibold uppercase ${
                planTier === "paid" ? "bg-amber-100 text-amber-700" : "bg-slate-100 text-slate-600"
              }`}>
                {planTier === "paid" ? "Paid" : "Free"}
              </span>
            </span>
          </button>

          {userMenuOpen && (
            <div
              className={`absolute z-20 grid gap-1 rounded-lg border border-slate-200 bg-white p-2 shadow-lg ${
                sidebarCollapsed ? "bottom-3 left-24 w-56" : "bottom-16 left-3 right-3"
              }`}
            >
              {renderUserMenuItems()}
            </div>
          )}
        </div>
      </aside>

      <div className="min-w-0">
        <header className="border-b border-slate-200 bg-white/90 backdrop-blur">
          <div className="flex h-[58px] items-center justify-between gap-3 px-4">
            <div className="flex min-w-0 items-center gap-2">
              <button
                type="button"
                aria-expanded={navOpen}
                onClick={() => setNavOpen((open) => !open)}
                className="flex h-10 w-10 items-center justify-center rounded-lg border border-slate-200 text-slate-700 transition hover:bg-slate-100 lg:hidden"
              >
                <span className="sr-only">Toggle navigation</span>
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" className="h-5 w-5">
                  {navOpen ? (
                    <path d="M6 18L18 6M6 6l12 12" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
                  ) : (
                    <path d="M4 7h16M4 12h16M4 17h16" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
                  )}
                </svg>
              </button>
              <div className="min-w-0">
                <p className="truncate text-sm font-semibold text-slate-700">{title}</p>
                {showRouteBreadcrumb && breadcrumbLabel && breadcrumbLabel !== title && (
                  <p className="truncate text-xs text-slate-400">{breadcrumbLabel}</p>
                )}
              </div>
            </div>

            <Link href="/dashboard" className="text-sm font-bold text-slate-900 lg:hidden">
              Kakeibo
            </Link>
          </div>

          {navOpen && (
            <nav className="grid gap-2 border-t border-slate-200 px-4 py-3 lg:hidden">
              {navigationGroups.map((group) => (
                <section key={group.id}>
                  <p className="mb-1 text-xs font-semibold uppercase tracking-wide text-slate-400">{t(group.labelKey)}</p>
                  <div className="grid gap-1">
                    {group.items.map((item) => {
                      const active = isNavItemActive(pathname, item);
                      const target = resolveItemTarget(item.href, item.startsWith);
                      return (
                        <Link
                          key={item.href}
                          href={target}
                          className={`rounded-lg px-3 py-2 text-sm font-semibold transition ${
                            active ? "bg-blue-50 text-blue-700" : "text-slate-600 hover:bg-slate-100"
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
                  className="flex w-full items-center gap-2 rounded-lg border border-slate-200 px-3 py-2 text-left transition hover:bg-slate-50"
                  aria-expanded={userMenuOpen}
                >
                  <span className="inline-flex h-7 w-7 items-center justify-center rounded-full bg-slate-100 text-xs font-bold text-slate-700">
                    {userName.slice(0, 1).toUpperCase()}
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-sm font-semibold text-slate-800">{userName}</span>
                    <span className={`inline-flex items-center rounded-full px-2 py-0.5 text-[10px] font-semibold uppercase ${
                      planTier === "paid" ? "bg-amber-100 text-amber-700" : "bg-slate-100 text-slate-600"
                    }`}>
                      {planTier === "paid" ? "Paid" : "Free"}
                    </span>
                  </span>
                </button>
                {userMenuOpen && <div className="mt-2 grid gap-1">{renderUserMenuItems()}</div>}
              </section>
            </nav>
          )}
        </header>

        <main className="px-4 py-8 md:px-6 lg:px-8">
          <div className="space-y-6">
            {!hideContentHeader && (
              <div className="flex min-h-[58px] flex-wrap items-center justify-between gap-4">
                <div>
                  <p className="text-sm font-semibold uppercase tracking-wide text-slate-500">{title}</p>
                  {description && <p className="text-slate-600">{description}</p>}
                </div>
                {actions}
              </div>
            )}
            {children}
          </div>
        </main>
      </div>
    </div>
  );
}
