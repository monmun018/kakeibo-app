"use client";

import { usePathname } from "next/navigation";
import type { DeviceType } from "../../lib/device";
import { resolveRouteHeaderTitleKey } from "../../lib/navigation";
import { useHeaderStore } from "../../stores/header-store";
import { useI18n } from "../i18n-provider";

/**
 * Persistent sticky header rendered inside the active device shell.
 * Resolves a route fallback title from navigation metadata so client route transitions
 * never unmount the 72px header bar while destination pages or Suspense skeletons load.
 */
export function ShellHeader({ variant }: { variant: DeviceType }) {
  const pathname = usePathname();
  const { t } = useI18n();

  const headerTitle = useHeaderStore((s) => s.title);
  const headerControls = useHeaderStore((s) => s.controls);
  const headerActions = useHeaderStore((s) => s.actions);
  const headerHidden = useHeaderStore((s) => s.hidden);

  const fallbackTitleKey = resolveRouteHeaderTitleKey(pathname);
  const fallbackTitle = fallbackTitleKey ? t(fallbackTitleKey) : null;
  const resolvedTitle = headerTitle ?? fallbackTitle;

  const hasHeaderContent = Boolean(resolvedTitle || headerControls || headerActions);
  if (headerHidden || !hasHeaderContent) {
    return null;
  }

  const isDesktop = variant === "desktop";

  return (
    <header
      data-testid="app-shell-top-header"
      className="app-shell-header sticky top-0 z-20 flex h-[72px] shrink-0 items-center border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)]/85 backdrop-blur-md transition-colors"
    >
      <div className="mx-auto flex w-full max-w-7xl items-center justify-between">
        <div
          className={`flex min-w-0 flex-1 items-center ${isDesktop ? "gap-4" : "gap-2"}`}
        >
          {resolvedTitle ? (
            <h1
              className={`shrink-0 whitespace-nowrap font-bold tracking-normal text-[var(--color-text-strong)] ${
                isDesktop ? "text-2xl" : "text-lg"
              }`}
            >
              {resolvedTitle}
            </h1>
          ) : null}
          {headerControls ? (
            <div className={`flex min-w-0 items-center ${isDesktop ? "gap-2" : "gap-1.5"}`}>
              {headerControls}
            </div>
          ) : null}
        </div>
        {headerActions ? (
          <div className={`flex shrink-0 items-center ${isDesktop ? "gap-2" : "gap-1.5"}`}>
            {headerActions}
          </div>
        ) : null}
      </div>
    </header>
  );
}
