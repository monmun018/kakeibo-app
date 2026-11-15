"use client";

import "../../../app/mobile.css";
import dynamic from "next/dynamic";
import { usePathname } from "next/navigation";
import type { ReactNode } from "react";
import { useDevice } from "../../device-provider";
import { MobileBottomNavigation } from "../../mobile-bottom-navigation";
import type { DeviceShellProps } from "../desktop/AppShell";
import { ShellHeader } from "../ShellHeader";

export type MobileAppShellProps = {
  children: ReactNode;
  initialSidebarCollapsed?: boolean;
  initialSidebarPreferenceKnown?: boolean;
};

const LazyDesktopAppShell = dynamic<DeviceShellProps>(
  () => import("../desktop/AppShell").then((mod) => mod.DesktopAppShell),
  {
    loading: () => (
      <div
        data-testid="app-shell-transition"
        className="app-shell-bg flex h-screen overflow-hidden"
      />
    ),
  },
);

/**
 * Mobile-only protected layout shell: mounts only the persistent mobile header,
 * scrollable main canvas, and bottom navigation bar unless an unlocked viewport transition widens to desktop.
 */
export function MobileAppShell({
  children,
  initialSidebarCollapsed = false,
  initialSidebarPreferenceKnown = true,
}: MobileAppShellProps) {
  const activeDevice = useDevice();
  const pathname = usePathname();

  if (activeDevice === "desktop") {
    return (
      <LazyDesktopAppShell
        initialSidebarCollapsed={initialSidebarCollapsed}
        initialSidebarPreferenceKnown={initialSidebarPreferenceKnown}
      >
        {children}
      </LazyDesktopAppShell>
    );
  }

  return (
    <div
      data-testid="app-shell-root"
      data-device-shell="mobile"
      className="app-shell-bg flex h-screen overflow-hidden"
    >
      <div
        data-testid="app-shell-content-column"
        className="app-shell-frame flex h-full min-w-0 flex-1 flex-col overflow-hidden border-0"
      >
        <ShellHeader variant="mobile" />

        <main data-testid="app-shell" className="app-shell-main flex-1 min-w-0 overflow-y-auto pt-4">
          <div className="mx-auto max-w-[1680px]">{children}</div>
        </main>
      </div>

      <MobileBottomNavigation pathname={pathname} />
    </div>
  );
}
