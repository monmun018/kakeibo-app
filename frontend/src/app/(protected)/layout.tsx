import type { ReactNode } from "react";
import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { AppShell } from "../../components/app-shell";
import { NotificationCenter } from "../../components/notification-center/NotificationCenter";
import { NotificationCenterProvider } from "../../components/notification-center/notification-center-provider";
import { RealtimeProvider } from "../../providers/RealtimeProvider";
import { isValidSessionId, SESSION_COOKIE_NAME } from "../../auth/cookie";
import { sessionService } from "../../auth/session-service";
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

  const sidebarPreference = parseSidebarPreference(cookieStore.get(SIDEBAR_PREFERENCE_KEY)?.value);
  const appShellProps = {
    initialSidebarCollapsed: sidebarPreference ?? false,
    initialSidebarPreferenceKnown: sidebarPreference !== undefined,
  };
  return (
    <RealtimeProvider key={session.userId} userId={session.userId}>
      <NotificationCenterProvider>
        <AppShell {...appShellProps}>{children}</AppShell>
        <NotificationCenter />
      </NotificationCenterProvider>
    </RealtimeProvider>
  );
}
