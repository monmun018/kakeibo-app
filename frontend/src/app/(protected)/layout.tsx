import type { ReactNode } from "react";
import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { AppShell, AppShellContent } from "../../components/app-shell";
import { isValidSessionId, SESSION_COOKIE_NAME } from "../../auth/cookie";
import { sessionService } from "../../auth/session-service";

export default async function ProtectedLayout({ children }: { children: ReactNode }) {
  const sessionId = (await cookies()).get(SESSION_COOKIE_NAME)?.value;
  if (!sessionId) redirect("/");
  if (!isValidSessionId(sessionId)) redirect("/api/auth/session-expired");

  let session;
  try {
    session = await sessionService.read(sessionId);
  } catch {
    return (
      <AppShell fallbackPage={{ title: "Session service unavailable" }}>
        <AppShellContent
          pathname=""
          title="Session service unavailable"
          description="Your session is still safe. Retry when the service is available."
          hideContentHeader={false}
          showContentHeader
        >
          <section className="app-card p-6" role="alert">
            <h2 className="title-lg">We could not verify your session</h2>
            <p className="mt-2 text-[var(--color-text-muted)]">Please refresh this page to try again.</p>
          </section>
        </AppShellContent>
      </AppShell>
    );
  }
  if (!session) redirect("/api/auth/session-expired");

  return <AppShell>{children}</AppShell>;
}
