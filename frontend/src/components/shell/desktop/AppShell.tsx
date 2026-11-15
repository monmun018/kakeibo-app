"use client";

import "../../../app/desktop.css";
import dynamic from "next/dynamic";
import { usePathname } from "next/navigation";
import React, { type ReactNode, useLayoutEffect, useState } from "react";
import { useDevice } from "../../device-provider";
import { navigateToLogin } from "../../../lib/bff-navigation";
import {
  primaryDesktopNavItems,
  secondaryDesktopNavItems,
  utilityDesktopNavItems,
} from "../../../lib/navigation";
import { clearQueryCache } from "../../../lib/query-client";
import { sidebarPreferenceCookie, SIDEBAR_PREFERENCE_KEY } from "../../../lib/sidebar-preference";
import type { MobileAppShellProps } from "../mobile/AppShell";
import { DesktopSidebar } from "./Sidebar";
import { ShellHeader } from "../ShellHeader";

const SIDEBAR_WIDTH_EXPANDED = "260px";
const SIDEBAR_WIDTH_COLLAPSED = "76px";

const LazyMobileAppShell = dynamic<MobileAppShellProps>(
  () => import("../mobile/AppShell").then((mod) => mod.MobileAppShell),
  {
    loading: () => (
      <div
        data-testid="app-shell-transition"
        className="app-shell-bg flex h-screen overflow-hidden"
      />
    ),
  },
);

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

export type DeviceShellProps = {
  children: ReactNode;
  initialSidebarCollapsed?: boolean;
  initialSidebarPreferenceKnown?: boolean;
};

/**
 * PC-only protected layout shell: mounts only the desktop sidebar, persistent sticky top header,
 * and scrollable main canvas without embedding mobile navigation markup or mobile CSS.
 */
export function DesktopAppShell({
  children,
  initialSidebarCollapsed = false,
  initialSidebarPreferenceKnown = true,
}: DeviceShellProps) {
  const activeDevice = useDevice();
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

  if (activeDevice === "mobile") {
    return (
      <LazyMobileAppShell
        initialSidebarCollapsed={sidebarCollapsed}
        initialSidebarPreferenceKnown={sidebarReady}
      >
        {children}
      </LazyMobileAppShell>
    );
  }

  return (
    <div
      data-testid="app-shell-root"
      data-device-shell="desktop"
      className="app-shell-bg flex h-screen overflow-hidden"
      data-sidebar-ready={sidebarReady}
      style={
        {
          "--sidebar-width": sidebarCollapsed ? SIDEBAR_WIDTH_COLLAPSED : SIDEBAR_WIDTH_EXPANDED,
          "--sidebar-transition-duration": sidebarTransitionsEnabled ? "300ms" : "0ms",
        } as React.CSSProperties
      }
    >
      <DesktopSidebar
        primaryItems={primaryDesktopNavItems}
        secondaryItems={secondaryDesktopNavItems}
        utilityItems={utilityDesktopNavItems}
        pathname={pathname}
        collapsed={sidebarCollapsed}
        ready={sidebarReady}
        transitionsEnabled={sidebarTransitionsEnabled}
        onToggleCollapsed={toggleSidebar}
        logout={logout}
        logoutPending={logoutPending}
      />

      <div
        data-testid="app-shell-content-column"
        className={`app-shell-frame flex h-full min-w-0 flex-1 flex-col overflow-hidden border-0 ${
          sidebarReady ? "" : "lg:invisible"
        }`}
      >
        <ShellHeader variant="desktop" />

        <main data-testid="app-shell" className="app-shell-main flex-1 min-w-0 overflow-y-auto pb-12 pt-4">
          <div className="mx-auto max-w-[1680px]">{children}</div>
        </main>
      </div>
    </div>
  );
}
