import type { ReactNode } from "react";
import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { AppShell } from "../../components/app-shell";
import { isValidSessionId, SESSION_COOKIE_NAMES } from "../../auth/cookie";
import { sessionService } from "../../auth/session-service";
import { parseSidebarPreference, SIDEBAR_PREFERENCE_KEY } from "../../lib/sidebar-preference";

export default async function ProtectedLayout({ children }: { children: ReactNode }) {
  const cookieStore = await cookies();
  const sessionId = SESSION_COOKIE_NAMES.map((cookieName) => cookieStore.get(cookieName)?.value).find(
    (value): value is string => Boolean(value),
  );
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
  return (
    <AppShell
      initialSidebarCollapsed={sidebarPreference ?? false}
      initialSidebarPreferenceKnown={sidebarPreference !== undefined}
    >
      {children}
    </AppShell>
  );
}
