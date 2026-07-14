vi.mock("server-only", () => ({}));

import { MemorySessionStore } from "../auth/memory-session-store";
import type { WebSession } from "../auth/auth-types";
import { createAuthHandlers } from "../app/api/auth/auth-handlers";
import { createSessionId, sessionCookieName } from "../auth/cookie";

const tokenPayload = {
  userId: "00000000-0000-0000-0000-000000000001",
  accessToken: "secret-access",
  refreshToken: "secret-refresh",
  accessTokenExpiresAt: 100_000,
  refreshTokenExpiresAt: 200_000,
  tokenType: "Bearer" as const,
};

function request(
  path: string,
  init: RequestInit = {},
  origin = "http://localhost",
): Request {
  const headers = new Headers(init.headers);
  headers.set("Origin", origin);
  return new Request(`${origin}${path}`, { ...init, headers });
}

function handlers(fetchImpl: typeof fetch) {
  const store = new MemorySessionStore({ now: () => 1_000 });
  return {
    store,
    handlers: createAuthHandlers({
      sessions: store,
      fetchImpl,
      backendApiBaseUrl: "http://spring:8080",
      bffSharedSecret: "bff-secret",
      allowedOrigin: "http://localhost",
      environment: "test",
      clock: { now: () => 1_000 },
    }),
  };
}

describe("opaque-session auth routes", () => {
  it("logs in through the private contract without leaking token fields", async () => {
    const fetchImpl = vi.fn<typeof fetch>().mockResolvedValue(
      Response.json(tokenPayload),
    );
    const { handlers: auth } = handlers(fetchImpl);

    const response = await auth.login(
      request("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email: "user@example.com", password: "password123" }),
      }),
    );
    const body = await response.json();

    expect(response.status).toBe(200);
    expect(body).toEqual({ authenticated: true });
    expect(JSON.stringify(body)).not.toMatch(/accessToken|refreshToken/);
    expect(response.headers.get("set-cookie")).toContain("HttpOnly");
    expect(fetchImpl).toHaveBeenCalledWith(
      "http://spring:8080/internal/bff/auth/login",
      expect.objectContaining({
        method: "POST",
        headers: expect.objectContaining({ "X-BFF-Secret": "bff-secret" }),
      }),
    );
  });

  it("rejects cross-origin and unsupported-content mutations before Spring", async () => {
    const fetchImpl = vi.fn<typeof fetch>();
    const { handlers: auth } = handlers(fetchImpl);

    const crossOrigin = await auth.login(
      request(
        "/api/auth/login",
        { method: "POST", headers: { "Content-Type": "application/json" }, body: "{}" },
        "https://evil.example",
      ),
    );
    const wrongContent = await auth.login(
      request("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "text/plain" },
        body: "{}",
      }),
    );

    expect(crossOrigin.status).toBe(403);
    expect(wrongContent.status).toBe(415);
    expect(fetchImpl).not.toHaveBeenCalled();
  });

  it("does not create a session when credentials are invalid", async () => {
    const fetchImpl = vi.fn<typeof fetch>().mockResolvedValue(
      Response.json({ message: "invalid" }, { status: 401 }),
    );
    const { handlers: auth } = handlers(fetchImpl);

    const response = await auth.login(
      request("/api/auth/login", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: "{}",
      }),
    );

    expect(response.status).toBe(401);
    expect(response.headers.get("set-cookie")).toBeNull();
  });

  it("revokes best-effort, deletes the local session, and expires the cookie", async () => {
    const fetchImpl = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 204 }));
    const { handlers: auth, store } = handlers(fetchImpl);
    const sessionId = createSessionId();
    const stored: WebSession = {
      ...tokenPayload,
      tokenVersion: 0,
      createdAt: 1_000,
      lastSeenAt: 1_000,
    };
    await store.create(sessionId, stored);

    const response = await auth.logout(
      request("/api/auth/logout", {
        method: "POST",
        headers: {
          Cookie: `${sessionCookieName("test")}=${sessionId}`,
          "Content-Type": "application/json",
        },
        body: "{}",
      }),
    );

    expect(response.status).toBe(204);
    expect(await store.get(sessionId)).toBeNull();
    expect(response.headers.get("set-cookie")).toMatch(/Max-Age=0/);
    expect(fetchImpl).toHaveBeenCalledWith(
      "http://spring:8080/internal/bff/auth/logout",
      expect.objectContaining({ body: JSON.stringify({ refreshToken: "secret-refresh" }) }),
    );
  });

  it("returns token-free session state", async () => {
    const fetchImpl = vi.fn<typeof fetch>();
    const { handlers: auth, store } = handlers(fetchImpl);
    const sessionId = createSessionId();
    await store.create(sessionId, {
      ...tokenPayload,
      tokenVersion: 0,
      createdAt: 1_000,
      lastSeenAt: 1_000,
    });

    const authenticated = await auth.session(
      new Request("http://localhost/api/auth/session", {
        headers: { Cookie: `${sessionCookieName("test")}=${sessionId}` },
      }),
    );
    const unauthenticated = await auth.session(
      new Request("http://localhost/api/auth/session"),
    );

    expect(await authenticated.json()).toEqual({ authenticated: true });
    expect(unauthenticated.status).toBe(401);
  });

  it("returns 503 without clearing auth state when Redis is unavailable", async () => {
    const fetchImpl = vi.fn<typeof fetch>();
    const { handlers: auth, store } = handlers(fetchImpl);
    vi.spyOn(store, "get").mockRejectedValueOnce(new Error("redis unavailable"));

    const response = await auth.session(
      new Request("http://localhost/api/auth/session", {
        headers: { Cookie: `${sessionCookieName("test")}=${createSessionId()}` },
      }),
    );

    expect(response.status).toBe(503);
    expect(response.headers.get("set-cookie")).toBeNull();
  });

  it("session-expired only clears the cookie and redirects to login", async () => {
    const fetchImpl = vi.fn<typeof fetch>();
    const { handlers: auth } = handlers(fetchImpl);

    const response = await auth.sessionExpired(
      new Request("http://localhost/api/auth/session-expired"),
    );

    expect(response.status).toBe(307);
    expect(response.headers.get("location")).toBe("http://localhost/");
    expect(response.headers.get("set-cookie")).toMatch(/Max-Age=0/);
    expect(fetchImpl).not.toHaveBeenCalled();
  });
});
