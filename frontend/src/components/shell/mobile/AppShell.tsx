"use client";

import "../../../app/mobile.css";
import { usePathname } from "next/navigation";
import type { ReactNode } from "react";
import { MobileBottomNavigation } from "../../mobile-bottom-navigation";
import { ShellHeader } from "../ShellHeader";

export type MobileAppShellProps = {
  children: ReactNode;
};

/**
 * Mobile-only protected layout shell: mounts only the persistent mobile header,
 * scrollable main canvas, and bottom navigation bar without embedding desktop sidebar DOM or CSS.
 */
export function MobileAppShell({ children }: MobileAppShellProps) {
  const pathname = usePathname();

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
