import { describe, expect, it, vi } from "vitest";
vi.mock("server-only", () => ({}));
import { createBackendFetch } from "../backend/api-client";
import { MemorySessionStore } from "../auth/memory-session-store";
import { TokenService, InvalidRefreshError, RefreshUnavailableError } from "../auth/token-service";
import { RefreshCoordinator } from "../auth/refresh-coordinator";
import type { WebSession } from "../auth/auth-types";

const storedSession = (accessTokenExpiresAt: number): WebSession => ({
  userId: "u",
  accessToken: "old",
  refreshToken: "refresh",
  accessTokenExpiresAt,
  refreshTokenExpiresAt: 100_000,
  familyId: "family-1",
  refreshTokenGeneration: 0,
  idleExpiresAt: 100_000,
  absoluteExpiresAt: 200_000,
  tokenType: "Bearer",
  tokenVersion: 0,
  pendingRotationId: null,
  createdAt: 0,
  lastSeenAt: 0,
});
const rotatedResponse = (overrides: Record<string, unknown> = {}) => ({
  userId: "u",
  accessToken: "new",
  refreshToken: "next",
  accessTokenExpiresAt: 200_000,
  refreshTokenExpiresAt: 300_000,
  familyId: "family-1",
  refreshTokenGeneration: 1,
  idleExpiresAt: 300_000,
  absoluteExpiresAt: 400_000,
  tokenType: "Bearer",
  ...overrides,
});

describe("TokenService", () => {
  it("proactively refreshes within the configured 60 second skew", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("s", storedSession(60_999));
    const fetcher = vi.fn(async (_url, init) => {
      expect((await store.get("s"))?.pendingRotationId).toBeTruthy();
      const body = JSON.parse(String(init?.body));
      expect(body).toEqual({
        refreshToken: "refresh",
        rotationRequestId: expect.any(String),
        purpose: "BACKGROUND",
      });
      return new Response(JSON.stringify(rotatedResponse()), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    });
    const service = new TokenService(store, store, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => 1_000,
      fetcher,
    });
    await expect(service.getValidAccessToken("s")).resolves.toEqual({ accessToken: "new", tokenVersion: 1 });
    expect(fetcher).toHaveBeenCalledTimes(1);
  });

  it.each([
    null,
    {},
    {
      userId: "u",
      accessToken: "",
      refreshToken: "r",
      accessTokenExpiresAt: 2_000,
      refreshTokenExpiresAt: 3_000,
      tokenType: "Bearer",
    },
    {
      userId: "u",
      accessToken: "a",
      refreshToken: "r",
      accessTokenExpiresAt: NaN,
      refreshTokenExpiresAt: 3_000,
      tokenType: "Bearer",
    },
    {
      userId: "u",
      accessToken: "a",
      refreshToken: "r",
      accessTokenExpiresAt: 2_000,
      refreshTokenExpiresAt: 1_500,
      tokenType: "Bearer",
    },
    {
      userId: "u",
      accessToken: "a",
      refreshToken: "r",
      accessTokenExpiresAt: 2_000,
      refreshTokenExpiresAt: 3_000,
      tokenType: "bearer",
    },
  ])("preserves the session for malformed successful refresh payload %#", async (payload) => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("s", storedSession(1_000));
    const service = new TokenService(store, store, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => 1_000,
      fetcher: vi.fn().mockResolvedValue(new Response(JSON.stringify(payload), { status: 200 })),
    });
    await expect(service.getValidAccessToken("s")).rejects.toBeInstanceOf(RefreshUnavailableError);
    expect((await store.get("s"))?.refreshToken).toBe("refresh");
  });

  it("preserves the session for truncated successful refresh JSON", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("s", storedSession(1_000));
    const service = new TokenService(store, store, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => 1_000,
      fetcher: vi.fn().mockResolvedValue(new Response("{", { status: 200 })),
    });
    await expect(service.getValidAccessToken("s")).rejects.toBeInstanceOf(RefreshUnavailableError);
    expect(await store.get("s")).not.toBeNull();
  });

  it.each([
    "invalid_grant",
    "family_revoked",
    "token_reuse_detected",
    "session_idle_expired",
    "session_absolute_expired",
    "idempotency_replay_expired",
    "rotation_conflict",
  ])("deletes on typed terminal grant %s", async (code) => {
    const invalidStore = new MemorySessionStore({ now: () => 1_000 });
    await invalidStore.create("s", storedSession(1_000));
    const invalid = new TokenService(invalidStore, invalidStore, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => 1_000,
      fetcher: vi.fn().mockResolvedValue(Response.json({ error: { code } }, { status: 400 })),
    });
    await expect(invalid.getValidAccessToken("s")).rejects.toBeInstanceOf(InvalidRefreshError);
    expect(await invalidStore.get("s")).toBeNull();
  });

  it("retains the session on unavailable refresh", async () => {
    const unavailableStore = new MemorySessionStore({ now: () => 1_000 });
    await unavailableStore.create("s", storedSession(1_000));
    const unavailable = new TokenService(unavailableStore, unavailableStore, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => 1_000,
      fetcher: vi.fn().mockRejectedValue(new TypeError("network")),
    });
    await expect(unavailable.getValidAccessToken("s")).rejects.toBeInstanceOf(RefreshUnavailableError);
    expect(await unavailableStore.get("s")).not.toBeNull();
  });

  it("adopts the backend family for a migrated null-family session", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("s", { ...storedSession(1_000), familyId: null });
    const service = new TokenService(store, store, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => 1_000,
      fetcher: vi.fn().mockResolvedValue(Response.json(rotatedResponse({ familyId: "adopted-family" }))),
    });

    await service.getValidAccessToken("s");
    expect((await store.get("s"))?.familyId).toBe("adopted-family");
  });

  it("retains one pending id after timeout and sends the same id on retry", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("s", storedSession(1_000));
    const requestIds: string[] = [];
    const fetcher = vi.fn(async (_url, init) => {
      requestIds.push(JSON.parse(String(init?.body)).rotationRequestId);
      if (requestIds.length === 1) throw new TypeError("response lost");
      return Response.json(rotatedResponse());
    });
    const service = new TokenService(store, store, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => 1_000,
      fetcher,
    });

    await expect(service.getValidAccessToken("s")).rejects.toBeInstanceOf(RefreshUnavailableError);
    const pending = (await store.get("s"))?.pendingRotationId;
    expect(pending).toBeTruthy();
    await expect(service.getValidAccessToken("s")).resolves.toEqual({ accessToken: "new", tokenVersion: 1 });
    expect(requestIds).toEqual([pending, pending]);
  });

  it.each([400, 401, 503])("retains the session for untyped backend status %s", async (status) => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("s", storedSession(1_000));
    const service = new TokenService(store, store, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => 1_000,
      fetcher: vi.fn().mockResolvedValue(Response.json({ error: { code: "BAD_REQUEST" } }, { status })),
    });

    await expect(service.getValidAccessToken("s")).rejects.toBeInstanceOf(RefreshUnavailableError);
    expect(await store.get("s")).not.toBeNull();
  });

  it("returns 401 and cleans up when an owner reread loses the session", async () => {
    const get = vi.fn().mockResolvedValueOnce(storedSession(1_000)).mockResolvedValueOnce(null);
    const store = { get, delete: vi.fn(), replaceTokens: vi.fn() } as never;
    const locks = {
      acquire: vi.fn().mockResolvedValue(true),
      extend: vi.fn(),
      release: vi.fn().mockResolvedValue(true),
    };
    const service = new TokenService(store, locks, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => 1_000,
    });

    const remove = vi.fn();
    const response = await createBackendFetch({
      tokens: service,
      fetcher: vi.fn(),
      deleteSession: remove,
      baseUrl: "http://api",
      timeoutMs: 100,
    })("s", "/x");
    expect(response.status).toBe(401);
    expect(remove).toHaveBeenCalledWith("s");
  });

  it("returns 401 and cleans up when a waiter final reread loses the session", async () => {
    let now = 1_000;
    const get = vi
      .fn()
      .mockResolvedValueOnce(storedSession(1_000))
      .mockResolvedValueOnce(storedSession(1_000))
      .mockResolvedValueOnce(null);
    const store = { get, delete: vi.fn(), replaceTokens: vi.fn() } as never;
    const locks = { acquire: vi.fn().mockResolvedValue(false), extend: vi.fn(), release: vi.fn() };
    const coordinator = new RefreshCoordinator(store, locks, {
      waitTimeoutMs: 5,
      pollMs: 5,
      now: () => now,
      sleep: async (ms) => {
        now += ms;
      },
    });
    const service = new TokenService(store, locks, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => now,
      coordinator,
    });

    const remove = vi.fn();
    const response = await createBackendFetch({
      tokens: service,
      fetcher: vi.fn(),
      deleteSession: remove,
      baseUrl: "http://api",
      timeoutMs: 100,
    })("s", "/x");
    expect(response.status).toBe(401);
    expect(remove).toHaveBeenCalledWith("s");
  });
});

describe("backendFetch", () => {
  it("uses a valid token without refreshing", async () => {
    const tokens = {
      getValidAccessToken: vi.fn().mockResolvedValue({ accessToken: "access", tokenVersion: 0 }),
    };
    const fetcher = vi.fn().mockResolvedValue(new Response("ok"));
    const response = await createBackendFetch({
      tokens,
      fetcher,
      deleteSession: vi.fn(),
      baseUrl: "http://api",
      timeoutMs: 100,
    })("s", "/x");
    expect(await response.text()).toBe("ok");
    expect(tokens.getValidAccessToken).toHaveBeenCalledWith("s", {});
    expect(fetcher).toHaveBeenCalledTimes(1);
  });

  it("force refreshes and replays a mutation body exactly once after 401", async () => {
    const tokens = {
      getValidAccessToken: vi
        .fn()
        .mockResolvedValueOnce({ accessToken: "old", tokenVersion: 0 })
        .mockResolvedValueOnce({ accessToken: "new", tokenVersion: 1 }),
    };
    const fetcher = vi
      .fn()
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(new Response("ok"));
    const client = createBackendFetch({
      tokens,
      fetcher,
      deleteSession: vi.fn(),
      baseUrl: "http://api",
      timeoutMs: 100,
    });
    expect((await client("s", "/x", { method: "POST", body: JSON.stringify({ x: 1 }) })).status).toBe(200);
    expect(tokens.getValidAccessToken).toHaveBeenLastCalledWith("s", {
      forceRefresh: true,
      observedVersion: 0,
    });
    expect(fetcher).toHaveBeenCalledTimes(2);
    expect(new TextDecoder().decode((fetcher.mock.calls[1][1] as RequestInit).body as Uint8Array)).toBe(
      JSON.stringify({ x: 1 }),
    );
  });

  it("adopts a concurrently rotated token using the rejected attempt version without private refresh", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("s", { ...storedSession(200_000), refreshTokenExpiresAt: 300_000 });
    const privateRefresh = vi.fn();
    const tokens = new TokenService(store, store, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
      now: () => 1_000,
      fetcher: privateRefresh,
    });
    const authorizations: string[] = [];
    const fetcher = vi.fn(async (_url, init) => {
      authorizations.push(new Headers(init?.headers).get("authorization")!);
      if (authorizations.length === 1) {
        await store.replaceTokens("s", 0, {
          accessToken: "v1",
          refreshToken: "r1",
          accessTokenExpiresAt: 200_000,
          refreshTokenExpiresAt: 300_000,
          familyId: "family-1",
          refreshTokenGeneration: 1,
          idleExpiresAt: 300_000,
          absoluteExpiresAt: 400_000,
          tokenType: "Bearer",
        });
        return new Response(null, { status: 401 });
      }
      return new Response("ok");
    });
    const remove = vi.fn();
    const client = createBackendFetch({
      tokens,
      fetcher,
      deleteSession: remove,
      baseUrl: "http://api",
      timeoutMs: 100,
    });
    expect((await client("s", "/x")).status).toBe(200);
    expect(authorizations).toEqual(["Bearer old", "Bearer v1"]);
    expect(fetcher).toHaveBeenCalledTimes(2);
    expect(privateRefresh).not.toHaveBeenCalled();
    expect(remove).not.toHaveBeenCalled();
    expect((await store.get("s"))?.tokenVersion).toBe(1);
  });

  it("deletes on a second 401 without a third call", async () => {
    const remove = vi.fn();
    const fetcher = vi.fn().mockResolvedValue(new Response(null, { status: 401 }));
    const client = createBackendFetch({
      tokens: { getValidAccessToken: vi.fn().mockResolvedValue({ accessToken: "a", tokenVersion: 0 }) },
      fetcher,
      deleteSession: remove,
      baseUrl: "http://api",
      timeoutMs: 100,
    });
    expect((await client("s", "/x")).status).toBe(401);
    expect(fetcher).toHaveBeenCalledTimes(2);
    expect(remove).toHaveBeenCalledWith("s");
  });

  it.each([502, 503])("maps backend %s to recoverable 503 and retains session", async (status) => {
    const remove = vi.fn();
    const client = createBackendFetch({
      tokens: { getValidAccessToken: vi.fn().mockResolvedValue({ accessToken: "a", tokenVersion: 0 }) },
      fetcher: vi.fn().mockResolvedValue(new Response(null, { status })),
      deleteSession: remove,
      baseUrl: "http://api",
      timeoutMs: 100,
    });
    expect((await client("s", "/x")).status).toBe(503);
    expect(remove).not.toHaveBeenCalled();
  });

  it("maps network failure to recoverable 503 and retains session", async () => {
    const remove = vi.fn();
    const client = createBackendFetch({
      tokens: { getValidAccessToken: vi.fn().mockResolvedValue({ accessToken: "a", tokenVersion: 0 }) },
      fetcher: vi.fn().mockRejectedValue(new TypeError("network")),
      deleteSession: remove,
      baseUrl: "http://api",
      timeoutMs: 100,
    });
    expect((await client("s", "/x")).status).toBe(503);
    expect(remove).not.toHaveBeenCalled();
  });

  it("maps a session-store get exception to 503 and retains the session", async () => {
    const remove = vi.fn();
    const store = {
      get: vi.fn().mockRejectedValue(new Error("redis get failed")),
      delete: vi.fn(),
      replaceTokens: vi.fn(),
    };
    const locks = { acquire: vi.fn(), extend: vi.fn(), release: vi.fn() };
    const tokens = new TokenService(store as never, locks, {
      backendUrl: "http://api",
      bffSecret: "secret",
      refreshTimeoutMs: 100,
    });
    const client = createBackendFetch({
      tokens,
      fetcher: vi.fn(),
      deleteSession: remove,
      baseUrl: "http://api",
      timeoutMs: 100,
    });

    expect((await client("s", "/x")).status).toBe(503);
    expect(remove).not.toHaveBeenCalled();
    expect(store.delete).not.toHaveBeenCalled();
  });

  it.each(["stream", "form"])(
    "buffers a one-shot %s body once and replays identical bytes and content type",
    async (kind) => {
      const body =
        kind === "stream"
          ? new ReadableStream({
              start(controller) {
                controller.enqueue(new TextEncoder().encode("stream-body"));
                controller.close();
              },
            })
          : (() => {
              const form = new FormData();
              form.set("field", "value");
              return form;
            })();
      const captures: Array<{ bytes: Uint8Array; type: string | null }> = [];
      const fetcher = vi.fn(async (_url, init) => {
        captures.push({
          bytes: new Uint8Array(await new Response(init?.body).arrayBuffer()),
          type: new Headers(init?.headers).get("content-type"),
        });
        return new Response(null, { status: captures.length === 1 ? 401 : 200 });
      });
      const client = createBackendFetch({
        tokens: { getValidAccessToken: vi.fn().mockResolvedValue({ accessToken: "a", tokenVersion: 0 }) },
        fetcher,
        deleteSession: vi.fn(),
        baseUrl: "http://api",
        timeoutMs: 100,
      });
      expect((await client("s", "/x", { method: "POST", body })).status).toBe(200);
      expect(fetcher).toHaveBeenCalledTimes(2);
      expect(captures[1].bytes).toEqual(captures[0].bytes);
      expect(captures[1].type).toBe(captures[0].type);
      if (kind === "form") expect(captures[0].type).toContain("multipart/form-data; boundary=");
    },
  );

  it("combines caller cancellation with the attempt timeout", async () => {
    const controller = new AbortController();
    const fetcher = vi.fn(
      (_url, init) =>
        new Promise<Response>((_, reject) => {
          if (init?.signal?.aborted) reject(init.signal.reason);
          else init?.signal?.addEventListener("abort", () => reject(init.signal?.reason));
        }),
    );
    const client = createBackendFetch({
      tokens: { getValidAccessToken: vi.fn().mockResolvedValue({ accessToken: "a", tokenVersion: 0 }) },
      fetcher,
      deleteSession: vi.fn(),
      baseUrl: "http://api",
      timeoutMs: 10_000,
    });
    const result = client("s", "/x", { signal: controller.signal });
    controller.abort();
    expect((await result).status).toBe(503);
    expect(fetcher).toHaveBeenCalledOnce();
  });
});
