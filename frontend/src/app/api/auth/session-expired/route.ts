import { NextResponse } from "next/server";

import {
  configuredAppOrigin,
  expireSessionCookie,
  privateJson,
  sessionIdFrom,
  withPrivateNoStore,
} from "../shared";
import { sessionService } from "../../../../auth/session-service";

export async function GET(request: Request): Promise<NextResponse> {
  const sessionId = sessionIdFrom(request);
  if (sessionId) {
    try {
      await sessionService.delete(sessionId);
    } catch {
      // Expiring the opaque browser cookie remains the safe fallback.
    }
  }
  const origin = configuredAppOrigin();
  const response = origin
    ? NextResponse.redirect(`${origin}/`)
    : privateJson({ authenticated: false }, 503);
  expireSessionCookie(response);
  return withPrivateNoStore(response);
}
