import { NextResponse } from "next/server";

import { sessionService } from "../../../../auth/session-service";
import {
  authMutationRejection,
  expireSessionCookie,
  privateAuthConfig,
  privateJson,
  sessionIdFrom,
  withPrivateNoStore,
} from "../shared";

export async function POST(request: Request): Promise<NextResponse> {
  const rejected = authMutationRejection(request);
  if (rejected) return rejected;

  const sessionId = sessionIdFrom(request);
  if (sessionId) {
    try {
      const current = await sessionService.read(sessionId);
      if (current) {
        const config = privateAuthConfig();
        if (!config) return privateJson({ error: "service_unavailable" }, 503);

        const upstream = await fetch(`${config.backendUrl}/internal/bff/auth/logout`, {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "X-BFF-Secret": config.secret,
          },
          body: JSON.stringify({ refreshToken: current.refreshToken }),
          signal: AbortSignal.any([request.signal, AbortSignal.timeout(config.timeoutMs)]),
        });
        if (!upstream.ok) return privateJson({ error: "service_unavailable" }, 503);
        await sessionService.delete(sessionId);
      }
    } catch {
      return privateJson({ error: "service_unavailable" }, 503);
    }
  }

  const response = new NextResponse(null, { status: 204 });
  expireSessionCookie(response);
  return withPrivateNoStore(response);
}
