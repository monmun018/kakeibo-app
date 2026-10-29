"use client";

import { Dialog, Transition } from "@headlessui/react";
import {
  Bell,
  CalendarDays,
  ChartPie,
  CreditCard,
  Ellipsis,
  FileStack,
  House,
  Landmark,
  List,
  Plus,
  ScanSearch,
  Settings,
  Tag,
  UserRound,
  Wrench,
  X,
} from "lucide-react";
import Link from "next/link";
import { Fragment, useState, type ReactNode } from "react";
import {
  isNavItemActive,
  mobileAddItems,
  moreMobileNavItems,
  primaryMobileNavItems,
  type ActionNavItem,
  type NavItem,
} from "../lib/navigation";
import { useI18n } from "./i18n-provider";
import { useNotificationCenter } from "./notification-center/notification-center-provider";

type OpenSheet = "add" | "more" | null;

function NavigationIcon({ icon, className = "h-5 w-5" }: { icon: NavItem["icon"]; className?: string }) {
  if (icon === "dashboard") return <House className={className} aria-hidden="true" />;
  if (icon === "transactions") return <List className={className} aria-hidden="true" />;
  if (icon === "calendar") return <CalendarDays className={className} aria-hidden="true" />;
  if (icon === "accounts") return <CreditCard className={className} aria-hidden="true" />;
  if (icon === "budgets") return <ChartPie className={className} aria-hidden="true" />;
  if (icon === "categories") return <Tag className={className} aria-hidden="true" />;
  if (icon === "settings") return <Settings className={className} aria-hidden="true" />;
  if (icon === "profile") return <UserRound className={className} aria-hidden="true" />;
  if (icon === "importPdf") return <FileStack className={className} aria-hidden="true" />;
  if (icon === "receiptOcr") return <ScanSearch className={className} aria-hidden="true" />;
  if (icon === "newTransaction") return <Plus className={className} aria-hidden="true" />;
  if (icon === "bank") return <Landmark className={className} aria-hidden="true" />;
  return <Wrench className={className} aria-hidden="true" />;
}

function SheetLink({
  item,
  label,
  onNavigate,
}: {
  item: NavItem | ActionNavItem;
  label: string;
  onNavigate: () => void;
}) {
  return (
    <Link
      href={item.href}
      onClick={onNavigate}
      className="flex min-h-12 items-center gap-3 rounded-[14px] px-3 py-2.5 text-[14px] font-semibold text-[var(--color-text-base)] transition hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
    >
      <span className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-[12px] bg-[var(--brand-soft)] text-[var(--brand-strong)]">
        <NavigationIcon icon={item.icon} className="h-[18px] w-[18px]" />
      </span>
      <span>{label}</span>
    </Link>
  );
}

function BottomSheet({
  open,
  title,
  onClose,
  children,
}: {
  open: boolean;
  title: string;
  onClose: () => void;
  children: ReactNode;
}) {
  const { t } = useI18n();

  return (
    <Transition show={open} as={Fragment}>
      <Dialog onClose={onClose} className="relative z-50 lg:hidden">
        <Transition.Child
          as={Fragment}
          enter="ease-out duration-200"
          enterFrom="opacity-0"
          enterTo="opacity-100"
          leave="ease-in duration-150"
          leaveFrom="opacity-100"
          leaveTo="opacity-0"
        >
          <div className="fixed inset-0 bg-[rgba(17,19,18,0.34)]" aria-hidden="true" />
        </Transition.Child>

        <div className="fixed inset-0 flex items-end">
          <Transition.Child
            as={Fragment}
            enter="ease-out duration-200"
            enterFrom="translate-y-full"
            enterTo="translate-y-0"
            leave="ease-in duration-150"
            leaveFrom="translate-y-0"
            leaveTo="translate-y-full"
          >
            <Dialog.Panel className="app-shell-bottom-sheet-panel w-full rounded-t-[22px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] pb-[calc(1rem+env(safe-area-inset-bottom))] pt-3 shadow-[var(--shadow-raised)]">
              <div
                className="mx-auto mb-3 h-1 w-10 rounded-full bg-[var(--color-border-strong)]"
                aria-hidden="true"
              />
              <div className="flex items-center justify-between gap-3">
                <Dialog.Title className="title-lg text-[var(--color-text-strong)]">{title}</Dialog.Title>
                <button
                  type="button"
                  onClick={onClose}
                  className="app-shell-icon-button"
                  aria-label={t("common.close")}
                >
                  <X className="h-4 w-4" aria-hidden="true" />
                </button>
              </div>
              <div className="mt-3 grid gap-1">{children}</div>
            </Dialog.Panel>
          </Transition.Child>
        </div>
      </Dialog>
    </Transition>
  );
}

export function MobileBottomNavigation({ pathname }: { pathname: string }) {
  const { t } = useI18n();
  const { unreadCount, toggleOpen } = useNotificationCenter();
  const [sheetState, setSheetState] = useState<{ sheet: OpenSheet; pathname: string }>({
    sheet: null,
    pathname,
  });
  const openSheet: OpenSheet = sheetState.pathname === pathname ? sheetState.sheet : null;
  const setOpenSheet = (next: OpenSheet | ((prev: OpenSheet) => OpenSheet)) => {
    setSheetState((prev) => {
      const currentSheet = prev.pathname === pathname ? prev.sheet : null;
      const resolved = typeof next === "function" ? next(currentSheet) : next;
      return { sheet: resolved, pathname };
    });
  };
  const homeItem = primaryMobileNavItems.find((item) => item.id === "dashboard");
  const transactionsItem = primaryMobileNavItems.find((item) => item.id === "transactions");
  const calendarItem = primaryMobileNavItems.find((item) => item.id === "calendar");
  const moreActive =
    moreMobileNavItems.some((item) => isNavItemActive(pathname, item)) || pathname.startsWith("/tools/");

  const renderRouteItem = (item: NavItem | undefined, label: string) => {
    if (!item) return null;
    const active = isNavItemActive(pathname, item);
    return (
      <Link
        href={item.href}
        className={`flex min-w-0 flex-col items-center justify-center gap-1 rounded-[12px] px-1 py-1.5 text-[11px] font-semibold transition focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] ${
          active ? "text-[var(--brand-strong)]" : "text-[var(--color-text-muted)]"
        }`}
        aria-current={active ? "page" : undefined}
      >
        <NavigationIcon icon={item.icon} className="h-5 w-5" />
        <span className="max-w-full truncate">{label}</span>
      </Link>
    );
  };

  return (
    <>
      <nav
        aria-label={t("shell.mobileNavigation")}
        className="app-shell-mobile-navigation fixed inset-x-0 bottom-0 z-40 border-t border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] pb-[env(safe-area-inset-bottom)] shadow-[0_-8px_24px_rgba(20,33,29,0.06)] lg:hidden"
      >
        <div className="mx-auto grid h-[72px] max-w-lg grid-cols-5 gap-1">
          {renderRouteItem(homeItem, t("nav.home"))}
          {renderRouteItem(transactionsItem, t("nav.transactions"))}
          <button
            type="button"
            onClick={() => setOpenSheet("add")}
            className="flex min-w-0 flex-col items-center justify-center gap-1 rounded-[12px] px-1 py-1 text-[11px] font-bold text-[var(--brand-strong)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
            aria-expanded={openSheet === "add"}
          >
            <span className="inline-flex h-10 w-10 items-center justify-center rounded-full bg-[var(--color-primary-800)] text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)]">
              <Plus className="h-5 w-5" aria-hidden="true" />
            </span>
            <span>{t("shell.add")}</span>
          </button>
          {renderRouteItem(calendarItem, t("nav.calendar"))}
          <button
            type="button"
            onClick={() => setOpenSheet("more")}
            className={`relative flex min-w-0 flex-col items-center justify-center gap-1 rounded-[12px] px-1 py-1.5 text-[11px] font-semibold transition focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] ${
              moreActive ? "text-[var(--brand-strong)]" : "text-[var(--color-text-muted)]"
            }`}
            aria-expanded={openSheet === "more"}
          >
            <div className="relative inline-flex items-center justify-center">
              <Ellipsis className="h-5 w-5" aria-hidden="true" />
              {unreadCount > 0 ? (
                <span className="absolute -right-1.5 -top-1 h-2 w-2 rounded-full bg-[var(--color-error-500)]" />
              ) : null}
            </div>
            <span>{t("shell.more")}</span>
          </button>
        </div>
      </nav>

      <BottomSheet
        open={openSheet === "add"}
        title={t("shell.addDataTitle")}
        onClose={() => setOpenSheet(null)}
      >
        {mobileAddItems.map((item) => (
          <SheetLink
            key={item.id}
            item={item}
            label={t(item.labelKey)}
            onNavigate={() => setOpenSheet(null)}
          />
        ))}
      </BottomSheet>

      <BottomSheet open={openSheet === "more"} title={t("shell.more")} onClose={() => setOpenSheet(null)}>
        <button
          type="button"
          onClick={() => {
            setOpenSheet(null);
            toggleOpen();
          }}
          className="flex min-h-12 w-full items-center justify-between gap-3 rounded-[14px] px-3 py-2.5 text-[14px] font-semibold text-[var(--color-text-base)] transition hover:bg-[var(--color-surface-muted)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
        >
          <div className="flex items-center gap-3">
            <span className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-[12px] bg-[var(--brand-soft)] text-[var(--brand-strong)]">
              <Bell className="h-[18px] w-[18px]" />
            </span>
            <span>{t("notifications.title") || "Thông báo"}</span>
          </div>
          {unreadCount > 0 ? (
            <span className="flex h-5 items-center justify-center rounded-full bg-[var(--color-error-500)] px-2 text-xs font-bold text-white shadow-xs">
              {unreadCount}
            </span>
          ) : null}
        </button>

        {moreMobileNavItems.map((item) => (
          <SheetLink
            key={item.id}
            item={item}
            label={t(item.labelKey)}
            onNavigate={() => setOpenSheet(null)}
          />
        ))}
      </BottomSheet>
    </>
  );
}
