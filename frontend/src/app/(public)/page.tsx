import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import LoginPage from "./login-page";
import { isValidSessionId, SESSION_COOKIE_NAME } from "../../auth/cookie";
import { sessionService } from "../../auth/session-service";

export default async function PublicPage() {
  const cookieStore = await cookies();
  const sessionId =
    cookieStore.get(SESSION_COOKIE_NAME)?.value ||
    cookieStore.get("kakeibo_session")?.value ||
    cookieStore.get("__Host-kakeibo_session")?.value;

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
