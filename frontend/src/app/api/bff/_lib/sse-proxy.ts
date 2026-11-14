import { sessionIdFrom } from "../../auth/shared";
import { backendSseFetch } from "../../../../backend/api-client";

/**
 * Shared hardened BFF SSE proxy forwarding session-authenticated streams to backend endpoints
 * without exposing bearer tokens in URLs, propagating cursors and upstream abort signals cleanly.
 */
export async function proxySseStream(request: Request, upstreamPath: string): Promise<Response> {
  const sessionId = sessionIdFrom(request);
  if (!sessionId) {
    return new Response(JSON.stringify({ error: "unauthorized" }), {
      status: 401,
      headers: { "Content-Type": "application/json" },
    });
  }

  const upstreamHeaders = new Headers();
  upstreamHeaders.set("Accept", "text/event-stream");

  const requestUrl = new URL(request.url);
  const lastEventId =
    request.headers.get("last-event-id") ||
    requestUrl.searchParams.get("lastEventId") ||
    requestUrl.searchParams.get("cursor");
  let upstreamPathWithQuery = upstreamPath;
  if (lastEventId) {
    upstreamHeaders.set("Last-Event-ID", lastEventId);
    const sep = upstreamPath.includes("?") ? "&" : "?";
    upstreamPathWithQuery = `${upstreamPath}${sep}lastEventId=${encodeURIComponent(lastEventId)}`;
  }

  try {
    const upstreamResponse = await backendSseFetch(sessionId, upstreamPathWithQuery, {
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
        "X-Accel-Buffering": "no",
      },
    });
  } catch {
    return new Response(JSON.stringify({ error: "service_unavailable" }), {
      status: 503,
      headers: { "Content-Type": "application/json" },
    });
  }
}
