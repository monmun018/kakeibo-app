import type { ReactNode } from "react";
import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { DeviceProvider } from "../../components/device-provider";
import { NotificationCenter } from "../../components/notification-center/NotificationCenter";
import { NotificationCenterProvider } from "../../components/notification-center/notification-center-provider";
import { SessionActivity } from "../../auth/session-activity";
import { RealtimeProvider } from "../../providers/RealtimeProvider";
import { isValidSessionId, SESSION_COOKIE_NAME } from "../../auth/cookie";
import { sessionService } from "../../auth/session-service";
import { resolveServerDeviceState } from "../../lib/server-device";
import { parseSidebarPreference, SIDEBAR_PREFERENCE_KEY } from "../../lib/sidebar-preference";

export default async function ProtectedLayout({ children }: { children: ReactNode }) {
  const cookieStore = await cookies();
  const sessionId = cookieStore.get(SESSION_COOKIE_NAME)?.value;
  if (!sessionId) redirect("/");
  if (!isValidSessionId(sessionId)) redirect("/api/auth/session-expired");

  let session;
  try {
    session = await sessionService.read(sessionId);
  } catch {
    redirect("/api/auth/session-unavailable");
  }
  if (!session) redirect("/api/auth/session-expired");

  const { device, hasExplicitOverride } = await resolveServerDeviceState();
  const sidebarPreference = parseSidebarPreference(cookieStore.get(SIDEBAR_PREFERENCE_KEY)?.value);
  const appShellProps = {
    initialSidebarCollapsed: sidebarPreference ?? false,
    initialSidebarPreferenceKnown: sidebarPreference !== undefined,
  };

  let shell: ReactNode;
  if (device === "mobile") {
    const { MobileAppShell } = await import("../../components/shell/mobile/AppShell");
    shell = <MobileAppShell {...appShellProps}>{children}</MobileAppShell>;
  } else {
    const { DesktopAppShell } = await import("../../components/shell/desktop/AppShell");
    shell = <DesktopAppShell {...appShellProps}>{children}</DesktopAppShell>;
  }

  return (
    <DeviceProvider device={device} locked={hasExplicitOverride}>
      <SessionActivity key={session.userId} />
      <RealtimeProvider key={session.userId} userId={session.userId}>
        <NotificationCenterProvider>
          {shell}
          <NotificationCenter />
        </NotificationCenterProvider>
      </RealtimeProvider>
    </DeviceProvider>
  );
}
