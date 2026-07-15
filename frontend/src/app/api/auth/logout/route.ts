import { NextResponse } from "next/server";

import { sessionService } from "../../../../auth/session-service";
import {
  authMutationRejection,
  expireSessionCookie,
  privateAuthConfig,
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
      const config = privateAuthConfig();
      if (current && config) {
        try {
          await fetch(`${config.backendUrl}/internal/bff/auth/logout`, {
            method: "POST",
            headers: {
              "Content-Type": "application/json",
              "X-BFF-Secret": config.secret,
            },
            body: JSON.stringify({ refreshToken: current.refreshToken }),
            signal: AbortSignal.any([request.signal, AbortSignal.timeout(config.timeoutMs)]),
          });
        } catch {
          // Spring logout is best effort; local logout must still complete.
        }
      }
    } catch {
      // Storage failure must not prevent browser-side logout.
    }
    try {
      await sessionService.delete(sessionId);
    } catch {
      // The cookie is still expired so the opaque identifier leaves the browser.
    }
  }

  const response = new NextResponse(null, { status: 204 });
  expireSessionCookie(response);
  return withPrivateNoStore(response);
}
