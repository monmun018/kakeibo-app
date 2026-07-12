import "server-only";

import { NextResponse } from "next/server";

import type { TokenSet } from "../../../auth/auth-types";
import {
  SESSION_COOKIE_NAME,
  isValidSessionId,
  sessionCookieOptions,
} from "../../../auth/cookie";
import { sessionService } from "../../../auth/session-service";
import { assertSameOriginMutation } from "../security";

type PrivateAuthResponse = TokenSet & { userId: string };

const cookieOptions = () => sessionCookieOptions("production");

export function authMutationRejection(request: Request): NextResponse | null {
  const allowedOrigin = process.env.APP_ORIGIN;
  if (!allowedOrigin) {
    return NextResponse.json({ authenticated: false }, { status: 500 });
  }
  return assertSameOriginMutation(request, allowedOrigin);
}

export function sessionIdFrom(request: Request): string | null {
  const raw = request.headers.get("cookie")
    ?.split(";")
    .map((part) => part.trim())
    .find((part) => part.startsWith(`${SESSION_COOKIE_NAME}=`))
    ?.slice(SESSION_COOKIE_NAME.length + 1);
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
    typeof candidate.userId === "string" && candidate.userId.length > 0 &&
    typeof candidate.accessToken === "string" && candidate.accessToken.length > 0 &&
    typeof candidate.refreshToken === "string" && candidate.refreshToken.length > 0 &&
    typeof candidate.accessTokenExpiresAt === "number" &&
    Number.isSafeInteger(candidate.accessTokenExpiresAt) &&
    candidate.accessTokenExpiresAt > Date.now() &&
    typeof candidate.refreshTokenExpiresAt === "number" &&
    Number.isSafeInteger(candidate.refreshTokenExpiresAt) &&
    candidate.refreshTokenExpiresAt >= candidate.accessTokenExpiresAt &&
    candidate.tokenType === "Bearer"
  );
}

function privateRequest(operation: "register" | "login" | "google", value: unknown): unknown {
  if (!value || typeof value !== "object") return value;
  const input = value as Record<string, unknown>;
  if (operation === "login") {
    return { email: input.email, password: input.password };
  }
  if (operation === "google") {
    return { idToken: input.idToken, locale: input.locale };
  }
  const name = typeof input.name === "string"
    ? input.name
    : [input.firstName, input.lastName]
        .filter((part): part is string => typeof part === "string" && part.trim().length > 0)
        .map((part) => part.trim())
        .join(" ");
  return {
    email: input.email,
    password: input.password,
    name,
    locale: input.locale,
  };
}

export async function authenticate(
  request: Request,
  operation: "register" | "login" | "google",
): Promise<NextResponse> {
  const rejected = authMutationRejection(request);
  if (rejected) return rejected;

  let credentials: unknown;
  try {
    credentials = await request.json();
  } catch {
    return NextResponse.json({ authenticated: false }, { status: 400 });
  }

  const backendUrl = process.env.INTERNAL_API_BASE_URL?.replace(/\/+$/, "");
  const secret = process.env.BFF_SHARED_SECRET;
  if (!backendUrl || !secret) {
    return NextResponse.json({ authenticated: false }, { status: 500 });
  }

  let upstream: Response;
  try {
    upstream = await fetch(`${backendUrl}/internal/bff/auth/${operation}`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-BFF-Secret": secret,
      },
      body: JSON.stringify(privateRequest(operation, credentials)),
    });
  } catch {
    return NextResponse.json({ authenticated: false }, { status: 503 });
  }
  if (!upstream.ok) {
    const status = upstream.status >= 400 && upstream.status < 500 ? upstream.status : 502;
    return NextResponse.json({ authenticated: false }, { status });
  }

  let bootstrap: unknown;
  try {
    bootstrap = await upstream.json();
  } catch {
    return NextResponse.json({ authenticated: false }, { status: 502 });
  }
  if (!privateAuthResponse(bootstrap)) {
    return NextResponse.json({ authenticated: false }, { status: 502 });
  }

  const { userId, ...tokens } = bootstrap;
  const { sessionId } = await sessionService.create(userId, tokens);
  const response = NextResponse.json({ authenticated: true });
  response.cookies.set(SESSION_COOKIE_NAME, sessionId, cookieOptions());
  return response;
}

export function privateAuthConfig(): { backendUrl: string; secret: string } | null {
  const backendUrl = process.env.INTERNAL_API_BASE_URL?.replace(/\/+$/, "");
  const secret = process.env.BFF_SHARED_SECRET;
  return backendUrl && secret ? { backendUrl, secret } : null;
}
