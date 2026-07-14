import "server-only";

import { readSessionId } from "../../../auth/cookie";
import type { SessionStore } from "../../../auth/session-store";
import { assertSameOriginMutation } from "../security";
import { isAllowed, normalizePath } from "./proxy-policy";

type Environment = "development" | "production" | "test";

type ProxyDependencies = {
  sessions: SessionStore;
  backendFetch: (sessionId: string, path: string, init?: RequestInit) => Promise<Response>;
  allowedOrigin: string;
  environment: Environment;
};

const FORWARDED_REQUEST_HEADERS = [
  "accept",
  "accept-language",
  "content-type",
  "idempotency-key",
  "x-correlation-id",
  "x-request-id",
] as const;

const DROPPED_RESPONSE_HEADERS = new Set([
  "connection",
  "keep-alive",
  "proxy-authenticate",
  "proxy-authorization",
  "set-cookie",
  "te",
  "trailer",
  "transfer-encoding",
  "upgrade",
]);

function errorResponse(status: number, code: string): Response {
  return Response.json(
    { error: { code } },
    { status, headers: { "Cache-Control": "private, no-store" } },
  );
}

export function createBffProxy(dependencies: ProxyDependencies) {
  return async function proxy(request: Request, path: readonly string[]): Promise<Response> {
    const method = request.method.toUpperCase();
    const normalized = normalizePath(path);
    if (!normalized || !isAllowed(method, normalized)) return errorResponse(404, "NOT_FOUND");

    if (method !== "GET" && method !== "HEAD") {
      const rejected = assertSameOriginMutation(request, {
        allowedOrigin: dependencies.allowedOrigin,
        allowedContentTypes: ["application/json", "multipart/form-data"],
      });
      if (rejected) return rejected;
    }

    const sessionId = readSessionId(request, dependencies.environment);
    let sessionExists = false;
    try {
      sessionExists = Boolean(sessionId && (await dependencies.sessions.get(sessionId)));
    } catch {
      return errorResponse(503, "SERVICE_UNAVAILABLE");
    }
    if (!sessionId || !sessionExists) {
      return errorResponse(401, "UNAUTHENTICATED");
    }

    const incomingUrl = new URL(request.url);
    const backendPath = `/${normalized.map(encodeURIComponent).join("/")}${incomingUrl.search}`;
    const headers = new Headers();
    for (const name of FORWARDED_REQUEST_HEADERS) {
      const value = request.headers.get(name);
      if (value) headers.set(name, value);
    }

    let body: ArrayBuffer | undefined;
    if (method !== "GET" && method !== "HEAD") body = await request.arrayBuffer();

    const upstream = await dependencies.backendFetch(sessionId, backendPath, {
      method,
      headers,
      body,
    });
    const responseHeaders = new Headers();
    upstream.headers.forEach((value, name) => {
      if (!DROPPED_RESPONSE_HEADERS.has(name.toLowerCase())) responseHeaders.set(name, value);
    });
    responseHeaders.set("Cache-Control", "private, no-store");

    return new Response(upstream.body, {
      status: upstream.status,
      statusText: upstream.statusText,
      headers: responseHeaders,
    });
  };
}
