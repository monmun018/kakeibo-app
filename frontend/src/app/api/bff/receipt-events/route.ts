import { proxySseStream } from "../_lib/sse-proxy";

export const dynamic = "force-dynamic";

/**
 * Legacy compatibility alias piping SSE from /receipts/events via the shared BFF proxy helper.
 */
export async function GET(request: Request): Promise<Response> {
  return proxySseStream(request, "/receipts/events");
}
