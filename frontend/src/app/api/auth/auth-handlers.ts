import "server-only";

import { NextResponse } from "next/server";
import type { TokenSet, WebSession } from "../../../auth/auth-types";
import {
  readSessionId,
  sessionCookieName,
  sessionCookieOptions,
} from "../../../auth/cookie";
import { SessionService } from "../../../auth/session-service";
import type { SessionStore } from "../../../auth/session-store";
import { assertSameOriginMutation } from "../security";

type Environment = "development" | "production" | "test";
type Clock = { now(): number };

type AuthHandlerDependencies = {
  sessions: SessionStore;
  fetchImpl: typeof fetch;
  backendApiBaseUrl: string;
  bffSharedSecret: string;
  allowedOrigin: string;
  environment: Environment;
  clock?: Clock;
  timeoutMs?: number;
};

type PrivateAuthResponse = TokenSet & { userId: string };

export function createAuthHandlers(dependencies: AuthHandlerDependencies) {
  const sessionService = new SessionService(dependencies.sessions, dependencies.clock);
  const cookieName = sessionCookieName(dependencies.environment);
  const cookieOptions = sessionCookieOptions(dependencies.environment);

  async function authenticate(request: Request, operation: string): Promise<Response> {
    const rejected = assertSameOriginMutation(request, {
      allowedOrigin: dependencies.allowedOrigin,
    });
    if (rejected) return rejected;

    let springResponse: Response;
    try {
      springResponse = await dependencies.fetchImpl(
        `${dependencies.backendApiBaseUrl}/internal/bff/auth/${operation}`,
        {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "X-BFF-Secret": dependencies.bffSharedSecret,
          },
          body: await request.text(),
          signal: AbortSignal.timeout(dependencies.timeoutMs ?? 10_000),
          cache: "no-store",
        },
      );
    } catch {
      return Response.json({ error: { code: "SERVICE_UNAVAILABLE" } }, { status: 503 });
    }

    if (!springResponse.ok) {
      return new Response(springResponse.body, {
        status: springResponse.status,
        headers: {
          "Content-Type": springResponse.headers.get("content-type") ?? "application/json",
          "Cache-Control": "private, no-store",
        },
      });
    }

    const payload = (await springResponse.json()) as PrivateAuthResponse;
    let sessionId: string;
    try {
      ({ sessionId } = await sessionService.create(payload.userId, {
        accessToken: payload.accessToken,
        refreshToken: payload.refreshToken,
        accessTokenExpiresAt: payload.accessTokenExpiresAt,
        refreshTokenExpiresAt: payload.refreshTokenExpiresAt,
        tokenType: payload.tokenType,
      }));
    } catch {
      return Response.json({ error: { code: "SERVICE_UNAVAILABLE" } }, { status: 503 });
    }
    const response = NextResponse.json(
      { authenticated: true },
      { headers: { "Cache-Control": "private, no-store" } },
    );
    response.cookies.set(cookieName, sessionId, cookieOptions);
    return response;
  }

  return {
    register: (request: Request) => authenticate(request, "register"),
    login: (request: Request) => authenticate(request, "login"),
    google: (request: Request) => authenticate(request, "google"),

    async logout(request: Request): Promise<Response> {
      const rejected = assertSameOriginMutation(request, {
        allowedOrigin: dependencies.allowedOrigin,
      });
      if (rejected) return rejected;

      const sessionId = readSessionId(request, dependencies.environment);
      let session: WebSession | null = null;
      try {
        session = sessionId ? await dependencies.sessions.get(sessionId) : null;
      } catch {
        // The browser cookie is still cleared when Redis is unavailable.
      }
      if (session) {
        try {
          await dependencies.fetchImpl(
            `${dependencies.backendApiBaseUrl}/internal/bff/auth/logout`,
            {
              method: "POST",
              headers: {
                "Content-Type": "application/json",
                "X-BFF-Secret": dependencies.bffSharedSecret,
              },
              body: JSON.stringify({ refreshToken: session.refreshToken }),
              signal: AbortSignal.timeout(dependencies.timeoutMs ?? 10_000),
              cache: "no-store",
            },
          );
        } catch {
          // Local logout remains authoritative when Spring is temporarily unavailable.
        }
      }
      if (sessionId) {
        try {
          await dependencies.sessions.delete(sessionId);
        } catch {
          // Redis TTL remains the final cleanup boundary.
        }
      }

      const response = new NextResponse(null, {
        status: 204,
        headers: { "Cache-Control": "private, no-store" },
      });
      response.cookies.set(cookieName, "", { ...cookieOptions, maxAge: 0 });
      return response;
    },

    async session(request: Request): Promise<Response> {
      const sessionId = readSessionId(request, dependencies.environment);
      let session: WebSession | null;
      try {
        session = sessionId ? await dependencies.sessions.get(sessionId) : null;
      } catch {
        return Response.json(
          { error: { code: "SERVICE_UNAVAILABLE" } },
          { status: 503, headers: { "Cache-Control": "private, no-store" } },
        );
      }
      if (!session) {
        return Response.json(
          { authenticated: false },
          { status: 401, headers: { "Cache-Control": "private, no-store" } },
        );
      }
      await dependencies.sessions.touch(sessionId!);
      return Response.json(
        { authenticated: true },
        { headers: { "Cache-Control": "private, no-store" } },
      );
    },

    async sessionExpired(request: Request): Promise<Response> {
      const response = NextResponse.redirect(new URL("/", request.url), 307);
      response.cookies.set(cookieName, "", { ...cookieOptions, maxAge: 0 });
      response.headers.set("Cache-Control", "private, no-store");
      return response;
    },
  };
}
