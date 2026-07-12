import { NextResponse } from "next/server";

import { sessionService } from "../../../../auth/session-service";
import { sessionIdFrom } from "../shared";

export async function GET(request: Request): Promise<NextResponse> {
  const sessionId = sessionIdFrom(request);
  const current = sessionId ? await sessionService.read(sessionId) : null;
  return NextResponse.json(
    { authenticated: Boolean(current) },
    current ? undefined : { status: 401 },
  );
}
