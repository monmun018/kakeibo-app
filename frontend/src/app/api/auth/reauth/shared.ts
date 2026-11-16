import "server-only";

import { randomUUID } from "node:crypto";
import { NextResponse } from "next/server";

import { backendFetch } from "../../../../backend/api-client";
import { sessionService } from "../../../../auth/session-service";
import { JSON_BODY_LIMIT, readBoundedBody } from "../../bff/body-limits";
import {
  authMutationRejection,
  clientIpFrom,
  expireSessionCookie,
  privateAuthConfig,
  privateJson,
  sessionIdFrom,
  withPrivateNoStore,
} from "../shared";

type ProofUpstreamPayload = {
  proofToken?: unknown;
  expiresAt?: unknown;
  action?: unknown;
  target?: unknown;
};

async function forwardUpstreamError(upstream: Response): Promise<NextResponse> {
  if (upstream.status === 401) {
    const response = privateJson({ error: "unauthorized" }, 401);
    expireSessionCookie(response);
    return response;
  }
  if (upstream.status === 502 || upstream.status === 503 || upstream.status === 504) {
    return privateJson({ error: "service_unavailable" }, 503);
  }
  const contentType = upstream.headers.get("content-type") ?? "application/json";
  const body = await upstream.text();
  return withPrivateNoStore(
    new NextResponse(body, {
      status: upstream.status,
      headers: { "Content-Type": contentType },
    }),
  );
}

async function callReauthBackend(
  request: Request,
  upstreamPath: string,
): Promise<
  | { ok: false; response: NextResponse }
  | { ok: true; sessionId: string; upstream: Response }
> {
  const rejected = authMutationRejection(request);
  if (rejected) return { ok: false, response: rejected };

  const sessionId = sessionIdFrom(request);
  if (!sessionId) {
    return { ok: false, response: privateJson({ error: "unauthorized" }, 401) };
  }

  const config = privateAuthConfig();
  if (!config) {
    return { ok: false, response: privateJson({ error: "service_unavailable" }, 503) };
  }

  const parsed = await readBoundedBody(request, JSON_BODY_LIMIT);
  if (!parsed.ok) {
    return {
      ok: false,
      response: privateJson(
        { error: parsed.reason === "too_large" ? "payload_too_large" : "bad_request" },
        parsed.reason === "too_large" ? 413 : 400,
      ),
    };
  }

  const headers = new Headers({
    "Content-Type": "application/json",
    "X-BFF-Secret": config.secret,
    "X-BFF-Client-IP": clientIpFrom(request),
  });
  const correlationId = request.headers.get("x-correlation-id");
  if (correlationId) headers.set("X-Correlation-ID", correlationId);
  const acceptLanguage = request.headers.get("accept-language");
  if (acceptLanguage) headers.set("Accept-Language", acceptLanguage);

  const upstream = await backendFetch(
    sessionId,
    upstreamPath,
    {
      method: "POST",
      headers,
      body: parsed.body,
    },
  );

  if (!upstream.ok) {
    return { ok: false, response: await forwardUpstreamError(upstream) };
  }
  return { ok: true, sessionId, upstream };
}

export async function handleReauthProofExchange(
  request: Request,
  upstreamPath: string,
): Promise<NextResponse> {
  try {
    const result = await callReauthBackend(request, upstreamPath);
    if (!result.ok) return result.response;

    let payload: ProofUpstreamPayload;
    try {
      payload = (await result.upstream.json()) as ProofUpstreamPayload;
    } catch {
      return privateJson({ error: "bad_gateway" }, 502);
    }
    if (
      typeof payload.proofToken !== "string" ||
      payload.proofToken.length === 0 ||
      typeof payload.expiresAt !== "string" ||
      typeof payload.action !== "string"
    ) {
      return privateJson({ error: "bad_gateway" }, 502);
    }

    const expiresAtMs = Date.parse(payload.expiresAt);
    if (!Number.isFinite(expiresAtMs) || expiresAtMs <= Date.now()) {
      return privateJson({ error: "bad_gateway" }, 502);
    }

    const grantId = randomUUID();
    const target = typeof payload.target === "string" ? payload.target : "";
    await sessionService.storeReauthGrant(result.sessionId, {
      grantId,
      proofToken: payload.proofToken,
      action: payload.action,
      target,
      expiresAt: expiresAtMs,
    });

    return privateJson({
      verified: true,
      grantId,
      expiresAt: payload.expiresAt,
      action: payload.action,
      target,
    });
  } catch {
    return privateJson({ error: "service_unavailable" }, 503);
  }
}

export async function handleReauthEmailSend(request: Request): Promise<NextResponse> {
  try {
    const result = await callReauthBackend(request, "/reauth/challenges/email");
    if (!result.ok) return result.response;
    const body = await result.upstream.text();
    return withPrivateNoStore(
      new NextResponse(body, {
        status: result.upstream.status,
        headers: {
          "Content-Type": result.upstream.headers.get("content-type") ?? "application/json",
        },
      }),
    );
  } catch {
    return privateJson({ error: "service_unavailable" }, 503);
  }
}
