import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import LoginPage from "./login-page";
import { isValidSessionId, SESSION_COOKIE_NAMES } from "../../auth/cookie";
import { sessionService } from "../../auth/session-service";

export default async function PublicPage() {
  const cookieStore = await cookies();
  const sessionId = SESSION_COOKIE_NAMES.map((cookieName) => cookieStore.get(cookieName)?.value).find(
    (value): value is string => Boolean(value),
  );

  if (!sessionId) return <LoginPage />;
  if (!isValidSessionId(sessionId)) redirect("/api/auth/session-expired");

  let session;
  try {
    session = await sessionService.read(sessionId);
  } catch {
    redirect("/api/auth/session-unavailable");
  }

  if (session) redirect("/transactions/new");
  redirect("/api/auth/session-expired");
}
