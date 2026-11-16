import { NextResponse } from "next/server";

import { sessionService } from "../../../../auth/session-service";
import { InvalidRefreshError, tokenService } from "../../../../auth/token-service";
import { authMutationRejection, privateJson, sessionIdFrom, setSessionCookie } from "../shared";

export async function GET(request: Request): Promise<NextResponse> {
  const sessionId = sessionIdFrom(request);
  try {
    const current = sessionId ? await sessionService.read(sessionId) : null;
    return privateJson({ authenticated: Boolean(current) }, current ? 200 : 401);
  } catch {
    return privateJson({ authenticated: false }, 503);
  }
}

export async function POST(request: Request): Promise<NextResponse> {
  const rejected = authMutationRejection(request);
  if (rejected) return rejected;
  const sessionId = sessionIdFrom(request);
  if (!sessionId) return privateJson({ authenticated: false }, 401);

  try {
    const session = await tokenService.getValidAccessTokenWithSession(sessionId, { purpose: "foreground" });
    const response = privateJson({ authenticated: true });
    // The activity route can repair a Set-Cookie lost after a successful rollover.
    if (session.trusted) setSessionCookie(response, sessionId, session);
    return response;
  } catch (error) {
    return privateJson({ authenticated: false }, error instanceof InvalidRefreshError ? 401 : 503);
  }
}
