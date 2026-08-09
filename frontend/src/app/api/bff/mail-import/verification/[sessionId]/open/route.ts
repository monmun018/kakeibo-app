import "server-only";

import { backendFetch } from "../../../../../../../backend/api-client";
import { sessionService } from "../../../../../../../auth/session-service";
import { configuredAppOrigin, privateJson, sessionIdFrom } from "../../../../../auth/shared";
import { assertSameOriginMutation } from "../../../../../security";

type Context = { params: Promise<{ sessionId: string }> };

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const NONCE = /^[A-Za-z0-9_-]{43}$/;

function canonicalRedirectPath(value: unknown): value is string {
  if (typeof value !== "string") return false;
  const match = /^\/api\/mail-import\/verification\/([A-Za-z0-9_-]{43})\/redirect$/.exec(value);
  return match !== null && NONCE.test(match[1]);
}

/** Opens a verification session without allowing an external URI into client JSON. */
export async function POST(request: Request, context: Context): Promise<Response> {
  const origin = configuredAppOrigin();
  if (!origin) return privateJson({ error: "service_unavailable" }, 503);
  const rejected = assertSameOriginMutation(request, origin);
  if (rejected) return rejected;
  const sessionId = sessionIdFrom(request);
  if (!sessionId || !(await sessionService.read(sessionId))) return privateJson({ error: "unauthorized" }, 401);
  const { sessionId: verificationSessionId } = await context.params;
  if (!UUID.test(verificationSessionId)) return privateJson({ error: "not_found" }, 404);
  const secret = process.env.BFF_SHARED_SECRET;
  if (!secret) return privateJson({ error: "service_unavailable" }, 503);
  try {
    const upstream = await backendFetch(sessionId, `/internal/bff/mail-import/verification/${encodeURIComponent(verificationSessionId)}/open`, { method: "POST", headers: { "X-BFF-Secret": secret } });
    if (!upstream.ok) {
      if (upstream.status === 401) return privateJson({ error: "unauthorized" }, 401);
      if (upstream.status === 404) return privateJson({ error: "not_found" }, 404);
      return privateJson({ error: "service_unavailable" }, 503);
    }
    const body: unknown = await upstream.json();
    const redirectPath = body && typeof body === "object" ? (body as { redirectPath?: unknown }).redirectPath : null;
    if (!canonicalRedirectPath(redirectPath)) return privateJson({ error: "service_unavailable" }, 503);
    return privateJson({ redirectPath });
  } catch { return privateJson({ error: "service_unavailable" }, 503); }
}
