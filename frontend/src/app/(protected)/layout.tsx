import type { ReactNode } from "react";
import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import { AppShell } from "../../components/app-shell";
import { isValidSessionId, sessionCookieName } from "../../auth/cookie";
import { getSessionStore } from "../../auth/redis-session-store";

export default async function ProtectedLayout({ children }: { children: ReactNode }) {
  const environment = process.env.NODE_ENV ?? "development";
  const cookieStore = await cookies();
  const rawSessionId = cookieStore.get(sessionCookieName(environment))?.value;

  if (!rawSessionId) redirect("/");
  if (!isValidSessionId(rawSessionId)) redirect("/api/auth/session-expired");

  const session = await (await getSessionStore()).get(rawSessionId);
  if (!session) redirect("/api/auth/session-expired");

  return <AppShell>{children}</AppShell>;
}
