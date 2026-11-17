vi.mock("server-only", () => ({}));

const sessionMocks = vi.hoisted(() => ({
  create: vi.fn(),
  read: vi.fn(),
  delete: vi.fn(),
}));

vi.mock("../auth/session-service", () => ({
  sessionService: sessionMocks,
}));

const foregroundSnapshot = vi.hoisted(() => vi.fn());
vi.mock("../auth/token-service", async (importOriginal) => ({
  ...await importOriginal<typeof import("../auth/token-service")>(),
  tokenService: { getValidAccessTokenWithSession: foregroundSnapshot },
}));


import { POST as login } from "../app/api/auth/login/route";
import { POST as register } from "../app/api/auth/register/route";
import { POST as google } from "../app/api/auth/google/route";
import { POST as logout } from "../app/api/auth/logout/route";
import { GET as session, POST as sessionActivity } from "../app/api/auth/session/route";
import { requireHttpsAuthOrigin } from "../auth/config";
import { GET as sessionExpired } from "../app/api/auth/session-expired/route";
import { GET as sessionUnavailable } from "../app/api/auth/session-unavailable/route";
import { sessionIdFrom } from "../app/api/auth/shared";

const tokenResponse = {
  userId: "6e7ba9b4-90f0-41cd-9c60-85d870640ede",
  accessToken: "private-access",
  refreshToken: "private-refresh",
  accessTokenExpiresAt: 2_000,
  refreshTokenExpiresAt: 3_000,
  familyId: "00000000-0000-0000-0000-000000000001",
  refreshTokenGeneration: 0,
  idleExpiresAt: 3_000,
  absoluteExpiresAt: 8_000,
  tokenType: "Bearer",
};

const mutation = (path: string, body: unknown, headers: Record<string, string> = {}) =>
  new Request(`https://app.example${path}`, {
    method: "POST",
    headers: {
      Origin: "https://app.example",
      "Content-Type": "application/json",
      ...headers,
    },
    body: JSON.stringify(body),
  });

const expectNoStore = (response: Response) =>
  expect(response.headers.get("cache-control")).toBe("private, no-store");

describe("opaque-session auth Route Handlers", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    process.env.INTERNAL_API_BASE_URL = "http://spring:8080/";
    process.env.BFF_SHARED_SECRET = "bff-secret";
    process.env.APP_ORIGIN = "https://app.example";
    process.env.BACKEND_REQUEST_TIMEOUT_MS = "10000";
    vi.spyOn(Date, "now").mockReturnValue(1_000);
    sessionMocks.create.mockReset().mockResolvedValue({ sessionId: "A".repeat(43) });
    sessionMocks.read.mockReset();
    sessionMocks.delete.mockReset().mockResolvedValue(undefined);
  });

  it("refreshes through the same-origin activity route and synchronizes the trusted cookie", async () => {
    foregroundSnapshot.mockReset().mockResolvedValue({ trusted: true, absoluteExpiresAt: 61_000 });
    const response = await sessionActivity(mutation("/api/auth/session", {}, {
      Cookie: `kakeibo_session=${"A".repeat(43)}`,
    }));

    expect(foregroundSnapshot).toHaveBeenCalledWith("A".repeat(43), { purpose: "foreground" });
    expect(response.status).toBe(200);
    expect(response.headers.get("set-cookie")).toMatch(/Max-Age=60/);
    expect(response.headers.get("set-cookie")).toMatch(/Secure/i);
    expectNoStore(response);
  });

  it("rejects cross-origin activity before the refresh flow", async () => {
    foregroundSnapshot.mockReset();
    const response = await sessionActivity(mutation("/api/auth/session", {}, {
      Origin: "https://untrusted.example",
      Cookie: `kakeibo_session=${"A".repeat(43)}`,
    }));

    expect(response.status).toBe(403);
    expect(foregroundSnapshot).not.toHaveBeenCalled();
    expect(response.headers.get("set-cookie")).toBeNull();
  });

  it("requires an exact HTTPS origin under the production cookie policy", () => {
    const production = { AUTH_REQUIRE_HTTPS: "true" };
    for (const origin of [undefined, "http://app.example", "https://app.example/path"]) {
      expect(() => requireHttpsAuthOrigin({ ...production, APP_ORIGIN: origin })).toThrow(/HTTPS origin/);
    }
    expect(() => requireHttpsAuthOrigin({ ...production, APP_ORIGIN: "https://app.example" })).not.toThrow();
  });

  it.each([
    ["login", login],
    ["register", register],
    ["google", google],
  ] as const)("rejects declared and chunked oversized %s bodies before Spring", async (name, handler) => {
    const fetcher = vi.spyOn(globalThis, "fetch");
    const declared = mutation(`/api/auth/${name}`, {}, { "Content-Length": String(1024 * 1024 + 1) });
    expect((await handler(declared)).status).toBe(413);

    const chunked = new Request(`https://app.example/api/auth/${name}`, {
      method: "POST",
      headers: { Origin: "https://app.example", "Content-Type": "application/json" },
      body: new ReadableStream({
        start(controller) {
          controller.enqueue(new Uint8Array(1024 * 1024));
          controller.enqueue(new Uint8Array([1]));
          controller.close();
        },
      }),
      duplex: "half",
    } as RequestInit);
    const response = await handler(chunked);
    expect(response.status).toBe(413);
    expectNoStore(response);
    expect(fetcher).not.toHaveBeenCalled();
  });

  it("rejects malformed JSON before Spring", async () => {
    const fetcher = vi.spyOn(globalThis, "fetch");
    const request = new Request("https://app.example/api/auth/login", {
      method: "POST",
      headers: { Origin: "https://app.example", "Content-Type": "application/json" },
      body: "{",
    });
    const response = await login(request);
    expect(response.status).toBe(400);
    expect(fetcher).not.toHaveBeenCalled();
    expectNoStore(response);
  });

  it("maps a stalled or aborted Spring authentication request to sanitized 503 without session or cookie", async () => {
    process.env.BACKEND_REQUEST_TIMEOUT_MS = "1";
    vi.spyOn(globalThis, "fetch").mockImplementation(
      async (_input, init) =>
        new Promise((_resolve, reject) => {
          init?.signal?.addEventListener("abort", () => reject(init.signal?.reason), { once: true });
        }),
    );
    const response = await login(mutation("/api/auth/login", { email: "a@example.com", password: "secret" }));
    expect(response.status).toBe(503);
    expect(await response.json()).toEqual({ authenticated: false });
    expect(response.headers.get("set-cookie")).toBeNull();
    expect(sessionMocks.create).not.toHaveBeenCalled();
    expectNoStore(response);
  });

  it("bounds Spring logout revoke and preserves the session on timeout", async () => {
    process.env.BACKEND_REQUEST_TIMEOUT_MS = "1";
    sessionMocks.read.mockResolvedValue({ ...tokenResponse, tokenVersion: 0, createdAt: 1, lastSeenAt: 1 });
    vi.spyOn(globalThis, "fetch").mockImplementation(
      async (_input, init) =>
        new Promise((_resolve, reject) => {
          init?.signal?.addEventListener("abort", () => reject(init.signal?.reason), { once: true });
        }),
    );
    const response = await logout(
      mutation("/api/auth/logout", {}, { Cookie: `kakeibo_session=${"A".repeat(43)}` }),
    );
    expect(response.status).toBe(503);
    expect(sessionMocks.delete).not.toHaveBeenCalled();
    expect(response.headers.get("set-cookie")).toBeNull();
    expectNoStore(response);
  });

  it("serves a non-sensitive exact 503 page without expiring a session cookie", async () => {
    const response = await sessionUnavailable(
      new Request("https://evil.example/api/auth/session-unavailable?next=https://evil.example"),
    );
    expect(response.status).toBe(503);
    expect(response.headers.get("content-type")).toMatch(/^text\/html/);
    expect(response.headers.get("set-cookie")).toBeNull();
    expectNoStore(response);
    const html = await response.text();
    expect(html).toContain("Service temporarily unavailable");
    expect(html).not.toMatch(/AppShell|private-access|private-refresh|navigation/i);
  });

  it.each([
    ["login", login, { email: "a@example.com", password: "secret" }],
    ["register", register, { email: "a@example.com", password: "secret", name: "A", locale: "en" }],
    ["google", google, { idToken: "google-id-token", locale: "vi" }],
  ] as const)("maps %s to Spring, stores tokens, and returns no tokens", async (name, handler, body) => {
    const fetcher = vi.spyOn(globalThis, "fetch").mockResolvedValue(Response.json(tokenResponse));

    const response = await handler(
      mutation(`/api/auth/${name}`, body, name === "register" ? { "X-Real-IP": "203.0.113.9" } : {}),
    );

    expect(fetcher).toHaveBeenCalledWith(
      `http://spring:8080/internal/bff/auth/${name}`,
      expect.objectContaining({
        method: "POST",
        headers: expect.objectContaining({
          "Content-Type": "application/json",
          "X-BFF-Secret": "bff-secret",
        }),
        body: JSON.stringify(name === "register" ? { ...body, clientIdentifier: "203.0.113.9" } : body),
      }),
    );
    expect(sessionMocks.create).toHaveBeenCalledWith(tokenResponse.userId, {
      accessToken: tokenResponse.accessToken,
      refreshToken: tokenResponse.refreshToken,
      accessTokenExpiresAt: tokenResponse.accessTokenExpiresAt,
      refreshTokenExpiresAt: tokenResponse.refreshTokenExpiresAt,
      familyId: tokenResponse.familyId,
      refreshTokenGeneration: tokenResponse.refreshTokenGeneration,
      idleExpiresAt: tokenResponse.idleExpiresAt,
      absoluteExpiresAt: tokenResponse.absoluteExpiresAt,
      tokenType: "Bearer",
    });
    const responseBody = await response.json();
    expect(responseBody).toEqual({ authenticated: true });
    expect(JSON.stringify(responseBody)).not.toMatch(/accessToken|refreshToken/);
    expect(response.headers.get("set-cookie")).toContain("kakeibo_session=" + "A".repeat(43));
    expect(response.headers.get("set-cookie")).toMatch(/HttpOnly/i);
    expect(response.headers.get("set-cookie")).toMatch(/Secure/i);
    expect(response.headers.get("set-cookie")).toMatch(/SameSite=lax/i);
    expect(response.headers.get("set-cookie")).toMatch(/Path=\//i);
    expect(response.headers.get("set-cookie")).not.toMatch(/Domain=/i);
    expectNoStore(response);
  });

  it("rejects a wrong Origin before reading credentials or contacting Spring", async () => {
    const fetcher = vi.spyOn(globalThis, "fetch");
    const request = mutation("/api/auth/login", { password: "secret" }, { Origin: "https://evil.example" });
    const json = vi.spyOn(request, "json");

    const response = await login(request);

    expect(response.status).toBe(403);
    expect(json).not.toHaveBeenCalled();
    expect(fetcher).not.toHaveBeenCalled();
    expectNoStore(response);
  });

  it("uses the configured origin rather than trusting the incoming request URL", async () => {
    const fetcher = vi.spyOn(globalThis, "fetch");
    const request = mutation("/api/auth/login", { password: "secret" }, { Origin: "https://evil.example" });
    Object.defineProperty(request, "url", { value: "https://evil.example/api/auth/login" });

    const response = await login(request);

    expect(response.status).toBe(403);
    expect(fetcher).not.toHaveBeenCalled();
    expectNoStore(response);
  });

  it("rejects a wrong content type before reading credentials or contacting Spring", async () => {
    const fetcher = vi.spyOn(globalThis, "fetch");
    const request = mutation("/api/auth/login", { password: "secret" }, { "Content-Type": "text/plain" });
    const json = vi.spyOn(request, "json");

    const response = await login(request);

    expect(response.status).toBe(415);
    expect(json).not.toHaveBeenCalled();
    expect(fetcher).not.toHaveBeenCalled();
    expectNoStore(response);
  });

  it("does not create a session or leak a private error on invalid credentials", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      Response.json({ message: "bad", accessToken: "must-not-leak" }, { status: 401 }),
    );

    const response = await login(mutation("/api/auth/login", { email: "a@example.com", password: "wrong" }));

    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({ authenticated: false });
    expect(sessionMocks.create).not.toHaveBeenCalled();
    expectNoStore(response);
  });

  it("forwards only the stable invalid-credentials contract without creating a session", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      Response.json(
        {
          error: { code: "AUTH_INVALID_CREDENTIALS", message: "Authentication failed" },
        },
        { status: 401 },
      ),
    );

    const response = await login(mutation("/api/auth/login", { email: "a@example.com", password: "wrong" }));

    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({
      error: { code: "AUTH_INVALID_CREDENTIALS", message: "Authentication failed" },
    });
    expect(sessionMocks.create).not.toHaveBeenCalled();
    expectNoStore(response);
  });

  it("forwards a validated rate-limit duration and Retry-After header", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      Response.json(
        {
          error: {
            code: "AUTH_RATE_LIMITED",
            message: "Too many authentication attempts",
            details: { retryAfterSeconds: 121 },
          },
        },
        { status: 429, headers: { "Retry-After": "121" } },
      ),
    );

    const response = await login(mutation("/api/auth/login", { email: "a@example.com", password: "wrong" }));

    expect(response.status).toBe(429);
    expect(response.headers.get("retry-after")).toBe("121");
    expect(await response.json()).toEqual({
      error: {
        code: "AUTH_RATE_LIMITED",
        message: "Too many authentication attempts",
        details: { retryAfterSeconds: 121 },
      },
    });
  });

  it("forwards only safe validation field metadata", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      Response.json(
        {
          error: {
            code: "VALIDATION_ERROR",
            message: "raw validation message",
            details: {
              fields: {
                email: {
                  messageKey: "apiErrors.validation.email",
                  constraint: "Email",
                  rejectedValue: "private",
                },
              },
              internal: "must-not-leak",
            },
          },
        },
        { status: 400 },
      ),
    );

    const response = await login(mutation("/api/auth/login", { email: "bad", password: "secret" }));

    expect(response.status).toBe(400);
    expect(await response.json()).toEqual({
      error: {
        code: "VALIDATION_ERROR",
        message: "Validation failed",
        details: { fields: { email: { messageKey: "apiErrors.validation.email", constraint: "Email" } } },
      },
    });
  });

  it("maps the product registration fields to the private Spring contract", async () => {
    const fetcher = vi.spyOn(globalThis, "fetch").mockResolvedValue(Response.json(tokenResponse));

    await register(
      mutation(
        "/api/auth/register",
        {
          email: "ada@example.com",
          password: "secret",
          firstName: "Ada",
          lastName: "Lovelace",
          phone: "ignored",
          locale: "en",
          clientIdentifier: "browser-spoof",
        },
        { "X-Real-IP": "203.0.113.9", "X-Forwarded-For": "198.51.100.44" },
      ),
    );

    expect(fetcher).toHaveBeenCalledWith(
      "http://spring:8080/internal/bff/auth/register",
      expect.objectContaining({
        body: JSON.stringify({
          email: "ada@example.com",
          password: "secret",
          name: "Ada Lovelace",
          locale: "en",
          clientIdentifier: "203.0.113.9",
        }),
      }),
    );
  });

  it("warns without PII and uses the shared unknown bucket when the trusted client header is missing", async () => {
    const warn = vi.spyOn(console, "warn").mockImplementation(() => undefined);
    const fetcher = vi.spyOn(globalThis, "fetch").mockResolvedValue(Response.json(tokenResponse));

    await register(
      mutation(
        "/api/auth/register",
        {
          email: "ada@example.com",
          password: "secret",
          name: "Ada Lovelace",
          locale: "en",
          clientIdentifier: "browser-spoof",
        },
        { "X-Forwarded-For": "198.51.100.44" },
      ),
    );

    expect(warn).toHaveBeenCalledWith(
      "Registration client identifier unavailable; using shared unknown rate-limit bucket",
    );
    expect(warn.mock.calls.flat().join(" ")).not.toMatch(/ada@example\.com|198\.51\.100\.44|browser-spoof/);
    expect(fetcher).toHaveBeenCalledWith(
      "http://spring:8080/internal/bff/auth/register",
      expect.objectContaining({
        body: JSON.stringify({
          email: "ada@example.com",
          password: "secret",
          name: "Ada Lovelace",
          locale: "en",
          clientIdentifier: "unknown",
        }),
      }),
    );
  });

  it.each([
    [
      "login",
      login,
      { email: "a@example.com", password: "secret", admin: true },
      { email: "a@example.com", password: "secret" },
    ],
    [
      "google",
      google,
      { idToken: "id-token", locale: "vi", accessToken: "injected" },
      { idToken: "id-token", locale: "vi" },
    ],
  ] as const)("allowlists the %s private request fields", async (name, handler, browserBody, privateBody) => {
    const fetcher = vi.spyOn(globalThis, "fetch").mockResolvedValue(Response.json(tokenResponse));

    await handler(mutation(`/api/auth/${name}`, browserBody));

    expect(fetcher).toHaveBeenCalledWith(
      `http://spring:8080/internal/bff/auth/${name}`,
      expect.objectContaining({ body: JSON.stringify(privateBody) }),
    );
  });

  it("rejects malformed or already expired private token responses", async () => {
    vi.spyOn(Date, "now").mockReturnValue(5_000);
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      Response.json({
        ...tokenResponse,
        accessTokenExpiresAt: 4_000,
        refreshTokenExpiresAt: 4_500,
      }),
    );

    const response = await login(mutation("/api/auth/login", { email: "a@example.com", password: "secret" }));

    expect(response.status).toBe(502);
    expect(sessionMocks.create).not.toHaveBeenCalled();
    expectNoStore(response);
  });

  it("returns a sanitized recoverable error without a cookie when session creation fails", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(Response.json(tokenResponse));
    sessionMocks.create.mockRejectedValue(new Error("redis unavailable private-access"));

    const response = await login(mutation("/api/auth/login", { email: "a@example.com", password: "secret" }));

    expect(response.status).toBe(503);
    expect(await response.json()).toEqual({ authenticated: false });
    expect(response.headers.get("set-cookie")).toBeNull();
    expectNoStore(response);
  });

  it("revokes the stored refresh token and removes the local session and cookie after backend confirmation", async () => {
    sessionMocks.read.mockResolvedValue({ ...tokenResponse, tokenVersion: 0, createdAt: 1, lastSeenAt: 1 });
    const fetcher = vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response(null, { status: 204 }));
    const request = mutation("/api/auth/logout", {}, { Cookie: `kakeibo_session=${"A".repeat(43)}` });

    const response = await logout(request);

    expect(fetcher).toHaveBeenCalledWith(
      "http://spring:8080/internal/bff/auth/logout",
      expect.objectContaining({ body: JSON.stringify({ refreshToken: "private-refresh" }) }),
    );
    expect(sessionMocks.delete).toHaveBeenCalledWith("A".repeat(43));
    expect(response.status).toBe(204);
    expect(response.headers.get("set-cookie")).toMatch(/kakeibo_session=;/);
    expect(response.headers.get("set-cookie")).toMatch(/Max-Age=0/);
    expectNoStore(response);
  });

  it.each(["storage", "backend"])("preserves the session when %s is unavailable during logout", async (failure) => {
    if (failure === "storage") {
      sessionMocks.read.mockRejectedValue(new Error("redis unavailable"));
    } else {
      sessionMocks.read.mockResolvedValue({ ...tokenResponse });
      vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response(null, { status: 503 }));
    }

    const response = await logout(mutation("/api/auth/logout", {}, {
      Cookie: `kakeibo_session=${"A".repeat(43)}`,
    }));

    expect(response.status).toBe(503);
    expect(sessionMocks.delete).not.toHaveBeenCalled();
    expect(response.headers.get("set-cookie")).toBeNull();
    expectNoStore(response);
  });

  it("reports only authenticated session status", async () => {
    sessionMocks.read
      .mockResolvedValueOnce({ userId: "u", refreshToken: "private" })
      .mockResolvedValueOnce(null);
    const valid = new Request("https://app.example/api/auth/session", {
      headers: { Cookie: `kakeibo_session=${"A".repeat(43)}` },
    });
    const stale = new Request("https://app.example/api/auth/session", {
      headers: { Cookie: `kakeibo_session=${"B".repeat(43)}` },
    });

    const authenticated = await session(valid);
    expect(await authenticated.json()).toEqual({ authenticated: true });
    expectNoStore(authenticated);
    const invalid = await session(stale);
    expect(invalid.status).toBe(401);
    expect(await invalid.json()).toEqual({ authenticated: false });
    expectNoStore(invalid);
  });

  it("returns a sanitized recoverable session status on store failure", async () => {
    sessionMocks.read.mockRejectedValue(new Error("redis details"));
    const request = new Request("https://app.example/api/auth/session", {
      headers: { Cookie: `kakeibo_session=${"A".repeat(43)}` },
    });

    const response = await session(request);

    expect(response.status).toBe(503);
    expect(await response.json()).toEqual({ authenticated: false });
    expect(response.headers.get("set-cookie")).toBeNull();
    expectNoStore(response);
  });

  it("session-expired deletes Redis state, clears the cookie, and redirects safely", async () => {
    const fetcher = vi.spyOn(globalThis, "fetch");
    const response = await sessionExpired(
      new Request("https://app.example/api/auth/session-expired?next=https://evil.example", {
        headers: { Cookie: `kakeibo_session=${"A".repeat(43)}` },
      }),
    );

    expect(response.status).toBe(307);
    expect(response.headers.get("location")).toBe("https://app.example/");
    expect(response.headers.get("set-cookie")).toMatch(/Max-Age=0/);
    expect(sessionMocks.delete).toHaveBeenCalledWith("A".repeat(43));
    expect(fetcher).not.toHaveBeenCalled();
    expectNoStore(response);
  });

  it("ignores the legacy host-prefixed cookie when reading the canonical session", () => {
    const request = new Request("https://app.example/api/auth/session", {
      headers: { Cookie: `__Host-kakeibo_session=${"A".repeat(43)}` },
    });

    expect(sessionIdFrom(request)).toBeNull();
  });

  it("redirects session-expired to configured origin despite hostile request URL", async () => {
    const response = await sessionExpired(
      new Request("https://evil.example/api/auth/session-expired?next=https://evil.example"),
    );

    expect(response.headers.get("location")).toBe("https://app.example/");
    expectNoStore(response);
  });

  it("normalizes one APP_ORIGIN trailing slash", async () => {
    process.env.APP_ORIGIN = "https://app.example/";
    vi.spyOn(globalThis, "fetch").mockResolvedValue(Response.json(tokenResponse));

    const response = await login(mutation("/api/auth/login", { email: "a@example.com", password: "secret" }));

    expect(response.status).toBe(200);
    expectNoStore(response);
  });

  it.each([
    undefined,
    "not a URL",
    "ftp://app.example",
    "https://user:password@app.example",
    "https://app.example/path",
    "https://app.example/?query=1",
    "https://app.example/#fragment",
    "https://app.example//",
  ])("fails closed for invalid APP_ORIGIN %s", async (configured) => {
    if (configured === undefined) delete process.env.APP_ORIGIN;
    else process.env.APP_ORIGIN = configured;
    const fetcher = vi.spyOn(globalThis, "fetch");

    const response = await login(mutation("/api/auth/login", { password: "secret" }));

    expect(response.status).toBe(503);
    expect(await response.json()).toEqual({ authenticated: false });
    expect(fetcher).not.toHaveBeenCalled();
    expectNoStore(response);
  });

  it("expires its cookie on session-expired when APP_ORIGIN is invalid", async () => {
    process.env.APP_ORIGIN = "https://app.example/path";

    const response = await sessionExpired(new Request("https://evil.example/api/auth/session-expired"));

    expect(response.status).toBe(503);
    expect(response.headers.get("location")).toBeNull();
    expect(response.headers.get("set-cookie")).toMatch(/Max-Age=0/);
    expectNoStore(response);
  });
});
