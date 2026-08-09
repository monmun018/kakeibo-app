import "server-only";

import { backendFetch } from "../../../../../../backend/api-client";
import { sessionService } from "../../../../../../auth/session-service";
import { privateJson, sessionIdFrom } from "../../../../auth/shared";

type Context = { params: Promise<{ nonce: string }> };

const NONCE = /^[A-Za-z0-9_-]{43}$/;
const GOOGLE_VERIFICATION_HOSTS = new Set(["accounts.google.com", "mail.google.com"]);

function isAllowedGoogleVerificationLocation(value: string): boolean {
  try {
    const location = new URL(value);
    return location.protocol === "https:"
      && location.username === ""
      && location.password === ""
      && location.port === ""
      && GOOGLE_VERIFICATION_HOSTS.has(location.hostname.toLowerCase());
  } catch {
    return false;
  }
}

/** Consumes a one-time verification redirect and forwards only its Location header. */
export async function GET(request: Request, context: Context): Promise<Response> {
  const sessionId = sessionIdFrom(request);
  if (!sessionId || !(await sessionService.read(sessionId))) return privateJson({ error: "unauthorized" }, 401);
  const secret = process.env.BFF_SHARED_SECRET;
  if (!secret) return privateJson({ error: "service_unavailable" }, 503);
  const { nonce } = await context.params;
  if (!NONCE.test(nonce)) return privateJson({ error: "not_found" }, 404);
  try {
    const upstream = await backendFetch(sessionId, `/internal/bff/mail-import/verification/redirect/${encodeURIComponent(nonce)}`, { headers: { "X-BFF-Secret": secret }, redirect: "manual" });
    const location = upstream.headers.get("location");
    if (upstream.status !== 302 || !location) {
      if (upstream.status === 401) return privateJson({ error: "unauthorized" }, 401);
      if (upstream.status === 404) return privateJson({ error: "not_found" }, 404);
      return privateJson({ error: "service_unavailable" }, 503);
    }
    if (!isAllowedGoogleVerificationLocation(location)) return privateJson({ error: "service_unavailable" }, 503);
    return new Response(null, { status: 302, headers: { Location: location, "Cache-Control": "private, no-store" } });
  } catch { return privateJson({ error: "service_unavailable" }, 503); }
}
