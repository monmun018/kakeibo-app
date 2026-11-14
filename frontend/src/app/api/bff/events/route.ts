import { proxySseStream } from "../_lib/sse-proxy";

export const dynamic = "force-dynamic";

/**
 * Pipes authenticated Server-Sent Events (SSE) from the shared backend /events stream to the client.
 */
export async function GET(request: Request): Promise<Response> {
  return proxySseStream(request, "/events");
}
