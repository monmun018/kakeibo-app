"use client";

import type { ReactNode } from "react";
import { ChevronRight, Search, X } from "lucide-react";
import { TextField } from "../../../components/ui/field";
import { cn } from "../../../lib/cn";

export type SettingsSectionId =
  | "account"
  | "preferences"
  | "categories"
  | "security"
  | "notifications"
  | "data";

export type SettingsNavItem = {
  id: SettingsSectionId;
  label: string;
  subtitle?: string;
  valueSummary?: string;
  icon: ReactNode;
  isAccountCard?: boolean;
};

export type SettingsNavGroup = {
  id: string;
  label: string;
  items: SettingsNavItem[];
};

type SettingsLayoutProps = {
  groups: SettingsNavGroup[];
  activeSection: SettingsSectionId;
  mobileDetailOpen: boolean;
  onSelectSection: (section: SettingsSectionId) => void;
  searchQuery: string;
  onSearchChange: (value: string) => void;
  searchPlaceholder: string;
  clearSearchLabel: string;
  navAriaLabel: string;
  children: ReactNode;
};

/**
 * Two-pane Notion-inspired Settings layout on desktop (left nav rail + flat right pane)
 * and iOS Settings Master-Detail drill-down navigation on mobile.
 */
export function SettingsLayout({
  groups,
  activeSection,
  mobileDetailOpen,
  onSelectSection,
  searchQuery,
  onSearchChange,
  searchPlaceholder,
  clearSearchLabel,
  navAriaLabel,
  children,
}: SettingsLayoutProps) {
  const hasSearch = Boolean(searchQuery.trim());
  const showMobileDetail = mobileDetailOpen || hasSearch;

  const searchBox = (
    <div className="relative">
      <Search
        className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--color-text-muted)]"
        aria-hidden="true"
      />
      <TextField
        size="sm"
        type="search"
        value={searchQuery}
        onChange={(event) => onSearchChange(event.target.value)}
        placeholder={searchPlaceholder}
        aria-label={searchPlaceholder}
        controlClassName="border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)]/75 pl-9 pr-8 text-sm focus:bg-[var(--color-surface-default)] [&::-webkit-search-cancel-button]:appearance-none"
      />
      {searchQuery ? (
        <button
          type="button"
          onClick={() => onSearchChange("")}
          aria-label={clearSearchLabel}
          className="absolute right-2 top-1/2 inline-flex h-5 w-5 -translate-y-1/2 items-center justify-center rounded-md text-[var(--color-text-muted)] transition-colors hover:bg-[var(--color-surface-default)] hover:text-[var(--color-text-strong)] focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]"
        >
          <X className="h-3.5 w-3.5" aria-hidden="true" />
        </button>
      ) : null}
    </div>
  );

  return (
    <div className="mx-auto w-full max-w-7xl pb-8">
      <div className="flex flex-col gap-5 lg:grid lg:grid-cols-[224px_minmax(0,1fr)] lg:items-start lg:gap-10">
        {/* Left Navigation Rail (Desktop) & iOS-Style Grouped List (Mobile Index) */}
        <aside className="w-full min-w-0 self-start lg:sticky lg:top-0">
          {/* Search box: always visible on desktop; visible on mobile index or while searching */}
          <div className={cn(mobileDetailOpen && !hasSearch ? "hidden lg:block" : "block")}>{searchBox}</div>

          {/* Mobile Level 1: iOS Settings Grouped Inset List */}
          {!showMobileDetail ? (
            <nav aria-label={navAriaLabel} className="mt-4 space-y-5 lg:hidden">
              {groups.map((group) => (
                <div key={group.id} className="space-y-1.5">
                  <p className="px-2 text-xs font-medium uppercase tracking-wide text-[var(--color-text-muted)]">
                    {group.label}
                  </p>
                  <div className="divide-y divide-[var(--color-border-subtle)] overflow-hidden rounded-[14px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)]">
                    {group.items.map((item) => (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => onSelectSection(item.id)}
                        className={cn(
                          "flex w-full items-center gap-3 px-3.5 text-left transition-colors active:bg-[var(--color-primary-50)] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-[var(--color-primary-500)]",
                          item.isAccountCard ? "min-h-[64px] py-3" : "min-h-[50px] py-2.5",
                        )}
                      >
                        <span
                          className={cn(
                            "inline-flex shrink-0 items-center justify-center rounded-[9px]",
                            item.isAccountCard
                              ? "h-10 w-10 rounded-full"
                              : "h-8 w-8 bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]",
                          )}
                        >
                          {item.icon}
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="block truncate text-[15px] font-medium text-[var(--color-text-strong)]">
                            {item.label}
                          </span>
                          {item.subtitle ? (
                            <span className="mt-0.5 block truncate text-xs text-[var(--color-text-muted)]">
                              {item.subtitle}
                            </span>
                          ) : null}
                        </span>
                        {item.valueSummary ? (
                          <span className="shrink-0 text-xs font-medium text-[var(--color-text-muted)]">
                            {item.valueSummary}
                          </span>
                        ) : null}
                        <ChevronRight
                          className="h-4 w-4 shrink-0 text-[var(--color-text-muted)]/75"
                          aria-hidden="true"
                        />
                      </button>
                    ))}
                  </div>
                </div>
              ))}
            </nav>
          ) : null}

          {/* Desktop Grouped Navigation */}
          <nav aria-label={navAriaLabel} className="mt-5 hidden space-y-5 lg:block">
            {groups.map((group) => (
              <div key={group.id}>
                <p className="mb-1.5 px-2.5 text-xs font-medium text-[var(--color-text-muted)]">
                  {group.label}
                </p>
                <div className="space-y-0.5">
                  {group.items.map((item) => {
                    const active = !hasSearch && activeSection === item.id;
                    return (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => {
                          onSearchChange("");
                          onSelectSection(item.id);
                        }}
                        aria-current={active ? "page" : undefined}
                        className={cn(
                          "flex w-full items-center gap-2.5 rounded-[8px] border px-2.5 py-1.5 text-left text-[14px] transition-[background-color,border-color,color,box-shadow] duration-150 focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)]",
                          active
                            ? "border-[rgba(131,216,191,0.7)] bg-[rgba(218,244,235,0.78)] font-semibold text-[var(--brand-strong)] shadow-[inset_0_1px_0_rgba(255,255,255,0.85)]"
                            : "border-transparent font-medium text-[var(--color-text-muted)] hover:bg-[rgba(218,244,235,0.45)] hover:text-[var(--color-text-strong)]",
                        )}
                      >
                        <span
                          className={cn(
                            "inline-flex h-5 w-5 shrink-0 items-center justify-center",
                            active ? "text-[var(--brand-strong)]" : "text-[var(--color-text-muted)]",
                          )}
                        >
                          {item.icon}
                        </span>
                        <span className="min-w-0 flex-1 truncate">{item.label}</span>
                      </button>
                    );
                  })}
                </div>
              </div>
            ))}
          </nav>
        </aside>

        {/* Right Flat Content Pane (Always visible on desktop; Level 2 detail on mobile) */}
        <div
          className={cn(
            "min-h-[480px] w-full min-w-0 max-w-2xl",
            showMobileDetail ? "block" : "hidden lg:block",
          )}
        >
          {children}
        </div>
      </div>
    </div>
  );
}

export function SettingsPaneHeader({ title, description }: { title: string; description?: string }) {
  return (
    <div className="border-b border-[var(--color-border-subtle)] pb-3.5 lg:pb-4">
      <h2 className="hidden text-xl font-bold tracking-tight text-[var(--color-text-strong)] lg:block">
        {title}
      </h2>
      {description ? (
        <p className="wrap-anywhere text-sm text-[var(--color-text-muted)] lg:mt-1">{description}</p>
      ) : null}
    </div>
  );
}

export function SettingsGroup({
  title,
  children,
  className,
}: {
  title?: string;
  children: ReactNode;
  className?: string;
}) {
  return (
    <section className={cn("py-6 first:pt-5", className)}>
      {title ? (
        <h3 className="mb-3 border-b border-[var(--color-border-subtle)] pb-2 text-sm font-semibold text-[var(--color-text-strong)]">
          {title}
        </h3>
      ) : null}
      <div className="space-y-4">{children}</div>
    </section>
  );
}

export function SettingsRow({
  title,
  description,
  control,
  comingSoon = false,
  comingSoonLabel = "Coming soon",
  danger = false,
}: {
  title: string;
  description?: string;
  control?: ReactNode;
  comingSoon?: boolean;
  comingSoonLabel?: string;
  danger?: boolean;
}) {
  return (
    <div
      data-setting-state={comingSoon ? "coming-soon" : undefined}
      aria-disabled={comingSoon ? "true" : undefined}
      className={cn(
        "flex flex-col gap-3 py-1 sm:flex-row sm:items-center sm:justify-between sm:gap-6",
        comingSoon && "cursor-not-allowed opacity-60",
      )}
    >
      <div className="min-w-0 flex-1">
        <p
          className={cn(
            "text-sm font-medium",
            danger ? "text-[var(--color-error-800)]" : "text-[var(--color-text-strong)]",
          )}
        >
          {title}
        </p>
        {description ? (
          <p className="mt-0.5 text-xs leading-relaxed text-[var(--color-text-muted)]">{description}</p>
        ) : null}
      </div>
      <div className="shrink-0">
        {comingSoon ? (
          <span className="inline-flex rounded-full border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] px-2.5 py-0.5 text-xs text-[var(--color-text-muted)]">
            {comingSoonLabel}
          </span>
        ) : (
          control
        )}
      </div>
    </div>
  );
}
