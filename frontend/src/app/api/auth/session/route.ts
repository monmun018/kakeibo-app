import { NextResponse } from "next/server";

import { sessionService } from "../../../../auth/session-service";
import { privateJson, sessionIdFrom } from "../shared";

export async function GET(request: Request): Promise<NextResponse> {
  const sessionId = sessionIdFrom(request);
  try {
    const current = sessionId ? await sessionService.read(sessionId) : null;
    return privateJson({ authenticated: Boolean(current) }, current ? 200 : 401);
  } catch {
    return privateJson({ authenticated: false }, 503);
  }
}
