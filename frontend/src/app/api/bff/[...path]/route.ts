import { NextResponse, after } from "next/server";
import { receiptThumbnail, withReceiptThumbnailSlot } from "../receipt-thumbnail";
import { backendFetch } from "../../../../backend/api-client";
import { sessionService } from "../../../../auth/session-service";
import { assertSameOriginMutation } from "../../security";
import { configuredAppOrigin, expireSessionCookie, privateJson, sessionIdFrom } from "../../auth/shared";
import {
  JSON_BODY_LIMIT,
  MULTIPART_BODY_LIMIT,
  readBoundedBody,
  validDeclaredBodyLength,
} from "../body-limits";
import { isAllowed, isPrefetchRequest, mutationContentType } from "../proxy-policy";

type RouteContext = { params: Promise<{ path: string[] }> };
type Handler = (request: Request, context: RouteContext) => Promise<Response>;

const REQUEST_HEADERS = ["accept-language", "content-type", "x-correlation-id"];
const RESPONSE_HEADERS = ["content-type", "content-disposition", "content-language", "x-correlation-id"];

function rawPathIsSafe(request: Request, path: readonly string[]): boolean {
  const pathname = new URL(request.url).pathname;
  const prefix = "/api/bff/";
  if (
    !pathname.startsWith(prefix) ||
    pathname.includes("%") ||
    pathname.includes("\\") ||
    pathname.includes("//")
  )
    return false;
  return pathname.slice(prefix.length) === path.join("/");
}

function safeRequestHeaders(request: Request, path: readonly string[]): Headers {
  const headers = new Headers();
  for (const name of REQUEST_HEADERS) {
    const value = request.headers.get(name);
    if (value !== null) headers.set(name, value);
  }
  if (path.length === 3 && path[0] === "drafts" && path[2] === "confirm") {
    const idempotencyKey = request.headers.get("idempotency-key");
    if (idempotencyKey !== null) headers.set("idempotency-key", idempotencyKey);
  }
  if (path[0] === "receipts") {
    const expectedVersion = request.headers.get("x-expected-version");
    if (expectedVersion !== null) headers.set("x-expected-version", expectedVersion);
    const idempotencyKey = request.headers.get("x-idempotency-key") || request.headers.get("idempotency-key");
    if (idempotencyKey !== null) {
      headers.set("x-idempotency-key", idempotencyKey);
      headers.set("idempotency-key", idempotencyKey);
    }
  }
  return headers;
}

function privateResponse(upstream: Response, overrideBody?: BodyInit | null): NextResponse {
  if (upstream.status === 401) {
    return privateJson({ error: "unauthorized" }, 401);
  }
  if (upstream.status === 502 || upstream.status === 503 || upstream.status === 504)
    return privateJson({ error: "service_unavailable" }, 503);
  const headers = new Headers({ "Cache-Control": "private, no-store" });
  for (const name of RESPONSE_HEADERS) {
    const value = upstream.headers.get(name);
    if (value !== null) headers.set(name, value);
  }
  return new NextResponse(overrideBody !== undefined ? overrideBody : upstream.body, {
    status: upstream.status,
    statusText: upstream.statusText,
    headers,
  });
}

function isExportDownloadPath(path: readonly string[]): boolean {
  return path.length === 4 && path[0] === "export" && path[1] === "jobs" && path[3] === "download";
}

function isRevokeSingleSessionPath(path: readonly string[]): boolean {
  return (
    path.length === 5 &&
    path[0] === "users" &&
    path[1] === "me" &&
    path[2] === "sessions" &&
    path[4] === "revoke"
  );
}

function isRevokeAllSessionsPath(path: readonly string[]): boolean {
  return (
    path.length === 4 &&
    path[0] === "users" &&
    path[1] === "me" &&
    path[2] === "sessions" &&
    path[3] === "revoke-all"
  );
}

function isChangePasswordPath(path: readonly string[]): boolean {
  return path.length === 3 && path[0] === "users" && path[1] === "me" && path[2] === "password";
}

const handle: Handler = async (request, context) => {
  const { path } = await context.params;
  if (!Array.isArray(path) || !isAllowed(request.method, path) || !rawPathIsSafe(request, path))
    return privateJson({ error: "not_found" }, 404);

  const method = request.method.toUpperCase();
  if (isExportDownloadPath(path) && isPrefetchRequest(request)) {
    return privateJson(
      {
        error: {
          code: "PREFETCH_NOT_ALLOWED",
          message: "Prefetch is not permitted for protected export downloads",
        },
      },
      403,
    );
  }

  if (method !== "GET" && method !== "HEAD") {
    const appOrigin = configuredAppOrigin();
    if (!appOrigin) return privateJson({ error: "service_unavailable" }, 503);
    const contentPolicy = mutationContentType(path);
    const rejected = assertSameOriginMutation(request, appOrigin, [contentPolicy]);
    if (rejected) return rejected;
    const limit = contentPolicy === "multipart" ? MULTIPART_BODY_LIMIT : JSON_BODY_LIMIT;
    if (!validDeclaredBodyLength(request, limit)) return privateJson({ error: "payload_too_large" }, 413);
  }

  const sessionId = sessionIdFrom(request);
  if (!sessionId) return privateJson({ error: "unauthorized" }, 401);

  const url = new URL(request.url);
  const wantsThumbnail =
    method === "GET" &&
    path.length === 4 &&
    path[0] === "receipts" &&
    path[2] === "preview" &&
    path[3] === "content" &&
    url.searchParams.get("thumbnail") === "1";
  if (wantsThumbnail) url.searchParams.delete("thumbnail");
  const backendPath = `/${path.join("/")}${url.search}`;
  let body: ArrayBuffer | undefined;
  if (method !== "GET" && method !== "HEAD") {
    const limit = mutationContentType(path) === "multipart" ? MULTIPART_BODY_LIMIT : JSON_BODY_LIMIT;
    const result = await readBoundedBody(request, limit);
    if (!result.ok)
      return privateJson(
        { error: result.reason === "too_large" ? "payload_too_large" : "bad_request" },
        result.reason === "too_large" ? 413 : 400,
      );
    body = result.body;
  }

  const upstreamHeaders = safeRequestHeaders(request, path);
  if (method !== "HEAD") {
    const grantId = request.headers.get("x-reauth-grant")?.trim();
    if (grantId) {
      const grant = await sessionService.consumeReauthGrant(sessionId, grantId).catch(() => null);
      if (grant) {
        upstreamHeaders.set("X-Reauth-Proof", grant.proofToken);
      }
    }
  }
  try {
    if (wantsThumbnail) {
      const thumbnail = await withReceiptThumbnailSlot(request.signal, async () => {
        const upstream = await backendFetch(sessionId, backendPath, {
          method,
          headers: upstreamHeaders,
          signal: request.signal,
        });
        return upstream.ok ? receiptThumbnail(upstream) : privateResponse(upstream);
      });
      after(() => {
        console.info(`[bff] ${method} /${path.join("/")} thumbnail → ${thumbnail.status}`);
      });
      return thumbnail;
    }

    const upstream = await backendFetch(sessionId, backendPath, {
      method,
      headers: upstreamHeaders,
      body,
    });

    let responseBodyOverride: BodyInit | null | undefined;
    let currentSessionTerminated = false;

    if (upstream.ok && method === "POST") {
      if (isRevokeAllSessionsPath(path) || isChangePasswordPath(path)) {
        currentSessionTerminated = true;
      } else if (isRevokeSingleSessionPath(path)) {
        const rawText = await upstream.text();
        responseBodyOverride = rawText;
        try {
          const parsed = JSON.parse(rawText) as { revokedCurrentSession?: unknown };
          if (parsed?.revokedCurrentSession === true) {
            currentSessionTerminated = true;
          }
        } catch {
          // Non-JSON upstream response still forwarded verbatim.
        }
      }
    }

    const response = privateResponse(upstream, responseBodyOverride);
    if (currentSessionTerminated) {
      await sessionService.delete(sessionId).catch(() => undefined);
      expireSessionCookie(response);
    }

    // Defer non-critical BFF proxy logging after the response is sent to the client
    after(() => {
      console.info(`[bff] ${method} /${path.join("/")} → ${upstream.status}`);
    });
    return response;
  } catch {
    return privateJson({ error: "service_unavailable" }, 503);
  }
};

export const GET = handle;
export const HEAD = handle;
export const POST = handle;
export const PATCH = handle;
