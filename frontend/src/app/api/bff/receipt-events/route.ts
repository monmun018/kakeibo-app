import { sessionIdFrom } from "../../auth/shared";
import { tokenService } from "../../../../auth/token-service";

export const dynamic = "force-dynamic";

/**
 * Pipes authenticated Server-Sent Events (SSE) from the backend /receipts/events stream to the client.
 */
export async function GET(request: Request): Promise<Response> {
  const sessionId = sessionIdFrom(request);
  if (!sessionId) {
    return new Response(JSON.stringify({ error: "unauthorized" }), {
      status: 401,
      headers: { "Content-Type": "application/json" },
    });
  }

  let tokenSnapshot;
  try {
    tokenSnapshot = await tokenService.getValidAccessToken(sessionId);
  } catch {
    return new Response(JSON.stringify({ error: "unauthorized" }), {
      status: 401,
      headers: { "Content-Type": "application/json" },
    });
  }

  const baseUrl =
    process.env.INTERNAL_API_BASE_URL ||
    process.env.NEXT_PUBLIC_API_BASE_URL ||
    "http://localhost:8080";
  const upstreamUrl = new URL("/receipts/events", baseUrl);

  const upstreamHeaders = new Headers();
  upstreamHeaders.set("Authorization", `Bearer ${tokenSnapshot.accessToken}`);
  upstreamHeaders.set("Accept", "text/event-stream");

  const requestUrl = new URL(request.url);
  const lastEventId =
    request.headers.get("last-event-id") ||
    requestUrl.searchParams.get("lastEventId") ||
    requestUrl.searchParams.get("cursor");
  if (lastEventId) {
    upstreamHeaders.set("Last-Event-ID", lastEventId);
    upstreamUrl.searchParams.set("lastEventId", lastEventId);
  }

  try {
    const upstreamResponse = await fetch(upstreamUrl, {
      headers: upstreamHeaders,
      signal: request.signal,
    });

    if (!upstreamResponse.ok || !upstreamResponse.body) {
      return new Response(upstreamResponse.statusText, {
        status: upstreamResponse.status,
      });
    }

    return new Response(upstreamResponse.body, {
      status: 200,
      headers: {
        "Content-Type": "text/event-stream",
        "Cache-Control": "no-cache, no-transform",
        Connection: "keep-alive",
      },
    });
  } catch (error) {
    return new Response(JSON.stringify({ error: "service_unavailable" }), {
      status: 503,
      headers: { "Content-Type": "application/json" },
    });
  }
}
