vi.mock("server-only", () => ({}));

import { MemorySessionStore } from "../auth/memory-session-store";
import { createSessionId, sessionCookieName } from "../auth/cookie";
import { createBffProxy } from "../app/api/bff/proxy";
import { isAllowed } from "../app/api/bff/proxy-policy";

describe("BFF proxy policy", () => {
  it.each([
    ["GET", ["accounts"]],
    ["POST", ["accounts"]],
    ["PATCH", ["categories", "id"]],
    ["GET", ["transactions"]],
    ["POST", ["budgets"]],
    ["GET", ["reports", "net-worth"]],
    ["PATCH", ["users", "me"]],
    ["POST", ["receipts", "uploads", "register"]],
    ["POST", ["drafts", "id", "confirm"]],
    ["GET", ["tools", "import-pdf", "history"]],
  ])("allows %s /%s", (method, path) => {
    expect(isAllowed(method, path)).toBe(true);
  });

  it.each([
    ["POST", ["auth", "refresh"]],
    ["GET", ["internal", "bff", "auth"]],
    ["GET", ["actuator", "health"]],
    ["GET", ["unknown"]],
    ["DELETE", ["transactions", "id"]],
    ["GET", ["transactions", "..", "users"]],
    ["GET", ["transactions", "%2e%2e", "users"]],
    ["GET", ["transactions", "%2Fusers"]],
  ])("rejects %s /%s", (method, path) => {
    expect(isAllowed(method, path)).toBe(false);
  });
});

describe("BFF proxy forwarding", () => {
  async function fixture() {
    const sessions = new MemorySessionStore({ now: () => 1_000 });
    const sessionId = createSessionId();
    await sessions.create(sessionId, {
      userId: "u1",
      accessToken: "access",
      refreshToken: "refresh",
      accessTokenExpiresAt: 10_000,
      refreshTokenExpiresAt: 20_000,
      tokenType: "Bearer",
      tokenVersion: 0,
      createdAt: 1_000,
      lastSeenAt: 1_000,
    });
    const backendFetch = vi.fn<
      (sessionId: string, path: string, init?: RequestInit) => Promise<Response>
    >(async () =>
      Response.json(
        { ok: true },
        {
          headers: {
            "Set-Cookie": "backend-cookie=forbidden",
            Connection: "keep-alive",
            "X-Upstream": "kept",
          },
        },
      ),
    );
    const proxy = createBffProxy({
      sessions,
      backendFetch,
      allowedOrigin: "http://localhost",
      environment: "test",
    });
    return { sessionId, sessions, backendFetch, proxy };
  }

  it("passes query, body, content type, locale, and correlation id", async () => {
    const { sessionId, backendFetch, proxy } = await fixture();
    const response = await proxy(
      new Request("http://localhost/api/bff/transactions?page=2", {
        method: "POST",
        headers: {
          Origin: "http://localhost",
          Cookie: `${sessionCookieName("test")}=${sessionId}`,
          Authorization: "Bearer browser-token-must-not-pass",
          "Content-Type": "application/json",
          "Accept-Language": "vi",
          "X-Correlation-Id": "correlation-1",
        },
        body: JSON.stringify({ amount: 100 }),
      }),
      ["transactions"],
    );

    expect(response.status).toBe(200);
    expect(response.headers.get("cache-control")).toBe("private, no-store");
    expect(response.headers.get("set-cookie")).toBeNull();
    expect(response.headers.get("connection")).toBeNull();
    expect(response.headers.get("x-upstream")).toBe("kept");
    expect(backendFetch).toHaveBeenCalledWith(
      sessionId,
      "/transactions?page=2",
      expect.objectContaining({ method: "POST" }),
    );
    const forwardedInit = backendFetch.mock.calls[0][2]!;
    expect(new TextDecoder().decode(forwardedInit.body as ArrayBuffer)).toBe(
      JSON.stringify({ amount: 100 }),
    );
    const forwarded = new Headers(forwardedInit.headers);
    expect(forwarded.get("content-type")).toBe("application/json");
    expect(forwarded.get("accept-language")).toBe("vi");
    expect(forwarded.get("x-correlation-id")).toBe("correlation-1");
    expect(forwarded.get("authorization")).toBeNull();
    expect(forwarded.get("cookie")).toBeNull();
  });

  it("rejects missing sessions, traversal, and wrong-origin mutations", async () => {
    const { sessionId, backendFetch, proxy } = await fixture();
    const missing = await proxy(
      new Request("http://localhost/api/bff/transactions"),
      ["transactions"],
    );
    const traversal = await proxy(
      new Request("http://localhost/api/bff/transactions/%252e%252e/users", {
        headers: { Cookie: `${sessionCookieName("test")}=${sessionId}` },
      }),
      ["transactions", "%2e%2e", "users"],
    );
    const wrongOrigin = await proxy(
      new Request("http://localhost/api/bff/transactions", {
        method: "POST",
        headers: {
          Origin: "https://evil.example",
          Cookie: `${sessionCookieName("test")}=${sessionId}`,
          "Content-Type": "application/json",
        },
        body: "{}",
      }),
      ["transactions"],
    );

    expect(missing.status).toBe(401);
    expect(traversal.status).toBe(404);
    expect(wrongOrigin.status).toBe(403);
    expect(backendFetch).not.toHaveBeenCalled();
  });

  it("returns a recoverable 503 instead of logging out when Redis is unavailable", async () => {
    const { sessionId, sessions, backendFetch, proxy } = await fixture();
    vi.spyOn(sessions, "get").mockRejectedValueOnce(new Error("redis unavailable"));

    const response = await proxy(
      new Request("http://localhost/api/bff/accounts", {
        headers: { Cookie: `${sessionCookieName("test")}=${sessionId}` },
      }),
      ["accounts"],
    );

    expect(response.status).toBe(503);
    expect(backendFetch).not.toHaveBeenCalled();
  });
});
