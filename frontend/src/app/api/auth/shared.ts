import "server-only";

import { NextResponse } from "next/server";

import type { TokenSet } from "../../../auth/auth-types";
import {
  SESSION_COOKIE_NAME,
  isValidSessionId,
  remainingCookieMaxAgeSeconds,
  sessionCookieOptions,
} from "../../../auth/cookie";
import { sessionService } from "../../../auth/session-service";
import { assertSameOriginMutation } from "../security";
import { JSON_BODY_LIMIT, readBoundedBody } from "../bff/body-limits";
import { readAuthConfig } from "../../../auth/config";

type PrivateAuthResponse = TokenSet & { userId: string };

const cookieOptions = (maxAgeSeconds?: number) =>
  sessionCookieOptions(
    "production",
    process.env.APP_ORIGIN,
    maxAgeSeconds === undefined ? undefined : { maxAgeSeconds },
  );
const PRIVATE_NO_STORE = "private, no-store";

export function setSessionCookie(
  response: NextResponse,
  sessionId: string,
  options?: { trusted?: boolean; absoluteExpiresAt?: number },
): void {
  const maxAgeSeconds =
    options?.trusted && options.absoluteExpiresAt !== undefined
      ? remainingCookieMaxAgeSeconds(options.absoluteExpiresAt)
      : undefined;
  response.cookies.set(SESSION_COOKIE_NAME, sessionId, cookieOptions(maxAgeSeconds));
}

export function clientIpFrom(request: Request): string {
  return (
    request.headers.get("x-real-ip")?.trim() ||
    request.headers.get("x-forwarded-for")?.split(",")[0]?.trim() ||
    "unknown"
  );
}

export function withPrivateNoStore<T extends Response>(response: T): T {
  response.headers.set("Cache-Control", PRIVATE_NO_STORE);
  return response;
}

export function privateJson(body: unknown, status = 200): NextResponse {
  return NextResponse.json(body, {
    status,
    headers: { "Cache-Control": PRIVATE_NO_STORE },
  });
}

export function configuredAppOrigin(): string | null {
  const configured = process.env.APP_ORIGIN;
  if (!configured) return null;
  try {
    const parsed = new URL(configured);
    if (
      (parsed.protocol !== "http:" && parsed.protocol !== "https:") ||
      parsed.username ||
      parsed.password ||
      (configured !== parsed.origin && configured !== `${parsed.origin}/`)
    )
      return null;
    return parsed.origin;
  } catch {
    return null;
  }
}

export function authMutationRejection(request: Request): NextResponse | null {
  const allowedOrigin = configuredAppOrigin();
  if (!allowedOrigin) {
    return privateJson({ authenticated: false }, 503);
  }
  return assertSameOriginMutation(request, allowedOrigin);
}

export function sessionIdFrom(request: Request): string | null {
  const parts =
    request.headers
      .get("cookie")
      ?.split(";")
      .map((part) => part.trim()) || [];
  const found = parts.find((part) => part.startsWith(`${SESSION_COOKIE_NAME}=`));
  if (!found) return null;
  const raw = found.split("=").slice(1).join("=");
  return isValidSessionId(raw) ? raw : null;
}

export function expireSessionCookie(response: NextResponse): void {
  response.cookies.set(SESSION_COOKIE_NAME, "", {
    ...cookieOptions(),
    maxAge: 0,
  });
}

function privateAuthResponse(value: unknown): value is PrivateAuthResponse {
  if (!value || typeof value !== "object") return false;
  const candidate = value as Record<string, unknown>;
  return (
    typeof candidate.userId === "string" &&
    candidate.userId.length > 0 &&
    typeof candidate.accessToken === "string" &&
    candidate.accessToken.length > 0 &&
    typeof candidate.refreshToken === "string" &&
    candidate.refreshToken.length > 0 &&
    typeof candidate.accessTokenExpiresAt === "number" &&
    Number.isSafeInteger(candidate.accessTokenExpiresAt) &&
    candidate.accessTokenExpiresAt > Date.now() &&
    typeof candidate.refreshTokenExpiresAt === "number" &&
    Number.isSafeInteger(candidate.refreshTokenExpiresAt) &&
    candidate.refreshTokenExpiresAt >= candidate.accessTokenExpiresAt &&
    typeof candidate.familyId === "string" &&
    candidate.familyId.length > 0 &&
    Number.isSafeInteger(candidate.refreshTokenGeneration) &&
    (candidate.refreshTokenGeneration as number) >= 0 &&
    Number.isSafeInteger(candidate.idleExpiresAt) &&
    candidate.idleExpiresAt === candidate.refreshTokenExpiresAt &&
    Number.isSafeInteger(candidate.absoluteExpiresAt) &&
    (candidate.absoluteExpiresAt as number) >= (candidate.idleExpiresAt as number) &&
    (candidate.deviceId === undefined ||
      candidate.deviceId === null ||
      typeof candidate.deviceId === "string") &&
    (candidate.trusted === undefined || typeof candidate.trusted === "boolean") &&
    candidate.tokenType === "Bearer"
  );
}

function privateRequest(
  request: Request,
  operation: "register" | "login" | "google",
  value: unknown,
): unknown {
  if (!value || typeof value !== "object") return value;
  const input = value as Record<string, unknown>;
  const trustedField =
    typeof input.trustedDevice === "boolean" ? { trustedDevice: input.trustedDevice } : {};
  if (operation === "login") {
    return { email: input.email, password: input.password, ...trustedField };
  }
  if (operation === "google") {
    return { idToken: input.idToken, locale: input.locale, ...trustedField };
  }
  const name =
    typeof input.name === "string"
      ? input.name
      : [input.firstName, input.lastName]
          .filter((part): part is string => typeof part === "string" && part.trim().length > 0)
          .map((part) => part.trim())
          .join(" ");
  const clientIdentifier = request.headers.get("x-real-ip")?.trim() || "unknown";
  if (clientIdentifier === "unknown") {
    console.warn("Registration client identifier unavailable; using shared unknown rate-limit bucket");
  }
  return {
    email: input.email,
    password: input.password,
    name,
    locale: input.locale,
    clientIdentifier,
    ...trustedField,
  };
}

const AUTH_ERROR_CONTRACTS = {
  AUTH_EMAIL_ALREADY_REGISTERED: { status: 409, message: "Email already registered" },
  AUTH_INVALID_CREDENTIALS: { status: 401, message: "Authentication failed" },
  AUTH_RATE_LIMITED: { status: 429, message: "Too many authentication attempts" },
  AUTH_GOOGLE_FAILED: { status: 401, message: "Google authentication failed" },
} as const;

async function publicAuthError(upstream: Response): Promise<NextResponse | null> {
  let payload: unknown;
  try {
    payload = await upstream.json();
  } catch {
    return null;
  }
  if (!payload || typeof payload !== "object") return null;
  const error = (payload as Record<string, unknown>).error;
  if (!error || typeof error !== "object") return null;
  const candidate = error as Record<string, unknown>;
  const code = candidate.code;
  if (code === "VALIDATION_ERROR" && upstream.status === 400) {
    const details = candidate.details;
    const fields =
      details && typeof details === "object" ? (details as Record<string, unknown>).fields : undefined;
    const safeFields =
      fields && typeof fields === "object"
        ? Object.fromEntries(
            Object.entries(fields as Record<string, unknown>).flatMap(([field, value]) => {
              if (!value || typeof value !== "object") return [];
              const violation = value as Record<string, unknown>;
              if (typeof violation.messageKey !== "string") return [];
              return [
                [
                  field,
                  {
                    messageKey: violation.messageKey,
                    ...(typeof violation.constraint === "string" ? { constraint: violation.constraint } : {}),
                  },
                ],
              ];
            }),
          )
        : {};
    return privateJson(
      {
        error: { code, message: "Validation failed", details: { fields: safeFields } },
      },
      400,
    );
  }
  if (typeof code !== "string" || !(code in AUTH_ERROR_CONTRACTS)) return null;
  const contract = AUTH_ERROR_CONTRACTS[code as keyof typeof AUTH_ERROR_CONTRACTS];
  if (upstream.status !== contract.status) return null;

  const publicError: Record<string, unknown> = { code, message: contract.message };
  let retryAfterSeconds: number | undefined;
  if (code === "AUTH_RATE_LIMITED") {
    const details = candidate.details;
    const candidateRetryAfter =
      details && typeof details === "object"
        ? (details as Record<string, unknown>).retryAfterSeconds
        : undefined;
    if (
      typeof candidateRetryAfter === "number" &&
      Number.isSafeInteger(candidateRetryAfter) &&
      candidateRetryAfter > 0
    ) {
      retryAfterSeconds = candidateRetryAfter;
      publicError.details = { retryAfterSeconds };
    }
  }
  const response = privateJson({ error: publicError }, contract.status);
  if (retryAfterSeconds !== undefined) response.headers.set("Retry-After", String(retryAfterSeconds));
  return response;
}

export async function authenticate(
  request: Request,
  operation: "register" | "login" | "google",
): Promise<NextResponse> {
  const rejected = authMutationRejection(request);
  if (rejected) return rejected;

  const body = await readBoundedBody(request, JSON_BODY_LIMIT);
  if (!body.ok) {
    return privateJson({ authenticated: false }, body.reason === "too_large" ? 413 : 400);
  }
  let credentials: unknown;
  try {
    credentials = JSON.parse(new TextDecoder().decode(body.body));
  } catch {
    return privateJson({ authenticated: false }, 400);
  }

  const backendUrl = process.env.INTERNAL_API_BASE_URL?.replace(/\/+$/, "");
  const secret = process.env.BFF_SHARED_SECRET;
  if (!backendUrl || !secret) {
    return privateJson({ authenticated: false }, 500);
  }

  let upstream: Response;
  try {
    const timeout = AbortSignal.timeout(readAuthConfig().backendRequestTimeoutMs);
    const userAgent = request.headers.get("user-agent");
    upstream = await fetch(`${backendUrl}/internal/bff/auth/${operation}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-BFF-Secret": secret,
        ...(userAgent ? { "User-Agent": userAgent } : {}),
      },
      body: JSON.stringify(privateRequest(request, operation, credentials)),
      signal: AbortSignal.any([request.signal, timeout]),
    });
  } catch {
    return privateJson({ authenticated: false }, 503);
  }
  if (!upstream.ok) {
    const stableError = await publicAuthError(upstream);
    if (stableError) return stableError;
    const status = upstream.status >= 400 && upstream.status < 500 ? upstream.status : 502;
    return privateJson({ authenticated: false }, status);
  }

  let bootstrap: unknown;
  try {
    bootstrap = await upstream.json();
  } catch {
    return privateJson({ authenticated: false }, 502);
  }
  if (!privateAuthResponse(bootstrap)) {
    return privateJson({ authenticated: false }, 502);
  }

  const { userId, ...tokens } = bootstrap;
  let sessionId: string;
  let sessionAbsoluteExpiresAt: number;
  let sessionTrusted: boolean;
  try {
    const created = await sessionService.create(userId, tokens);
    sessionId = created.sessionId;
    sessionAbsoluteExpiresAt = created.session?.absoluteExpiresAt ?? tokens.absoluteExpiresAt;
    sessionTrusted = Boolean(created.session?.trusted ?? tokens.trusted);
  } catch {
    return privateJson({ authenticated: false }, 503);
  }
  const response = privateJson({ authenticated: true });
  setSessionCookie(response, sessionId, {
    trusted: sessionTrusted,
    absoluteExpiresAt: sessionAbsoluteExpiresAt,
  });
  return response;
}

export function privateAuthConfig(): { backendUrl: string; secret: string; timeoutMs: number } | null {
  const backendUrl = process.env.INTERNAL_API_BASE_URL?.replace(/\/+$/, "");
  const secret = process.env.BFF_SHARED_SECRET;
  return backendUrl && secret
    ? { backendUrl, secret, timeoutMs: readAuthConfig().backendRequestTimeoutMs }
    : null;
}
