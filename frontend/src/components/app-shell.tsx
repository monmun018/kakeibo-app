"use client";

import type { ReactNode } from "react";
import type { DeviceType } from "../lib/device";
import { DeviceProvider, useDevice } from "./device-provider";
import { DesktopAppShell } from "./shell/desktop/AppShell";
import { MobileAppShell } from "./shell/mobile/AppShell";

export type AppShellPageMetadata = {
  title: string;
  description?: string;
  actions?: ReactNode;
  showRouteBreadcrumb?: boolean;
  showContentHeader?: boolean;
  hideContentHeader?: boolean;
};

export function AppShellContent({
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

/**
 * Dispatcher wrapper primarily used in component tests; protected routes in production choose
 * DesktopAppShell or MobileAppShell directly on the server based on request headers.
 */
export function AppShell({
  children,
  device,
  initialSidebarCollapsed = false,
  initialSidebarPreferenceKnown = true,
}: {
  children: ReactNode;
  device?: DeviceType;
  initialSidebarCollapsed?: boolean;
  initialSidebarPreferenceKnown?: boolean;
}) {
  const detectedDevice = useDevice();
  const activeDevice = device ?? detectedDevice;

  const shellContent =
    activeDevice === "mobile" ? (
      <MobileAppShell
        initialSidebarCollapsed={initialSidebarCollapsed}
        initialSidebarPreferenceKnown={initialSidebarPreferenceKnown}
      >
        {children}
      </MobileAppShell>
    ) : (
      <DesktopAppShell
        initialSidebarCollapsed={initialSidebarCollapsed}
        initialSidebarPreferenceKnown={initialSidebarPreferenceKnown}
      >
        {children}
      </DesktopAppShell>
    );

  if (device) {
    return (
      <DeviceProvider device={device} locked>
        {shellContent}
      </DeviceProvider>
    );
  }

  return shellContent;
}
