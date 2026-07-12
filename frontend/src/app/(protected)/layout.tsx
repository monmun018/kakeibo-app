import type { ReactNode } from "react";
import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { AppShell } from "../../components/app-shell";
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
    redirect("/api/auth/session-unavailable");
  }
  if (!session) redirect("/api/auth/session-expired");

  return <AppShell>{children}</AppShell>;
}
