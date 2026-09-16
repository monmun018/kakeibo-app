import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import LoginPage from "./login-page";
import { isValidSessionId, SESSION_COOKIE_NAME } from "../../auth/cookie";
import { sessionService } from "../../auth/session-service";

export default async function PublicPage() {
  const cookieStore = await cookies();
  const sessionId = cookieStore.get(SESSION_COOKIE_NAME)?.value;

  if (!sessionId) {
    const googleClientId = (
      process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID ||
      process.env.GOOGLE_CLIENT_ID ||
      ""
    ).trim();
    return <LoginPage googleClientId={googleClientId} />;
  }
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
