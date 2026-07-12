import { describe, expect, it, vi } from "vitest";
vi.mock("server-only", () => ({}));
import { createBackendFetch } from "../backend/api-client";
import { MemorySessionStore } from "../auth/memory-session-store";
import { TokenService, InvalidRefreshError, RefreshUnavailableError } from "../auth/token-service";
import type { WebSession } from "../auth/auth-types";

const storedSession = (accessTokenExpiresAt: number): WebSession => ({ userId: "u", accessToken: "old", refreshToken: "refresh", accessTokenExpiresAt, refreshTokenExpiresAt: 100_000, tokenType: "Bearer", tokenVersion: 0, createdAt: 0, lastSeenAt: 0 });

describe("TokenService", () => {
  it("proactively refreshes within the configured 60 second skew", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 }); await store.create("s", storedSession(60_999));
    const fetcher = vi.fn().mockResolvedValue(new Response(JSON.stringify({ userId: "u", accessToken: "new", refreshToken: "next", accessTokenExpiresAt: 200_000, refreshTokenExpiresAt: 300_000, tokenType: "Bearer" }), { status: 200, headers: { "Content-Type": "application/json" } }));
    const service = new TokenService(store, store, { backendUrl: "http://api", bffSecret: "secret", refreshTimeoutMs: 100, now: () => 1_000, fetcher });
    await expect(service.getValidAccessToken("s")).resolves.toBe("new"); expect(fetcher).toHaveBeenCalledTimes(1);
  });

  it("deletes on invalid refresh but retains the session on unavailable refresh", async () => {
    const invalidStore = new MemorySessionStore({ now: () => 1_000 }); await invalidStore.create("s", storedSession(1_000));
    const invalid = new TokenService(invalidStore, invalidStore, { backendUrl: "http://api", bffSecret: "secret", refreshTimeoutMs: 100, now: () => 1_000, fetcher: vi.fn().mockResolvedValue(new Response(null, { status: 401 })) });
    await expect(invalid.getValidAccessToken("s")).rejects.toBeInstanceOf(InvalidRefreshError); expect(await invalidStore.get("s")).toBeNull();
    const unavailableStore = new MemorySessionStore({ now: () => 1_000 }); await unavailableStore.create("s", storedSession(1_000));
    const unavailable = new TokenService(unavailableStore, unavailableStore, { backendUrl: "http://api", bffSecret: "secret", refreshTimeoutMs: 100, now: () => 1_000, fetcher: vi.fn().mockRejectedValue(new TypeError("network")) });
    await expect(unavailable.getValidAccessToken("s")).rejects.toBeInstanceOf(RefreshUnavailableError); expect(await unavailableStore.get("s")).not.toBeNull();
  });
});

describe("backendFetch", () => {
  it("uses a valid token without refreshing", async () => {
    const tokens = { getValidAccessToken: vi.fn().mockResolvedValue("access") };
    const fetcher = vi.fn().mockResolvedValue(new Response("ok"));
    const response = await createBackendFetch({ tokens, fetcher, deleteSession: vi.fn(), baseUrl: "http://api", timeoutMs: 100 })("s", "/x");
    expect(await response.text()).toBe("ok"); expect(tokens.getValidAccessToken).toHaveBeenCalledWith("s", {}); expect(fetcher).toHaveBeenCalledTimes(1);
  });

  it("force refreshes and replays a mutation body exactly once after 401", async () => {
    const tokens = { getValidAccessToken: vi.fn().mockResolvedValueOnce("old").mockResolvedValueOnce("new") };
    const fetcher = vi.fn().mockResolvedValueOnce(new Response(null, { status: 401 })).mockResolvedValueOnce(new Response("ok"));
    const client = createBackendFetch({ tokens, fetcher, deleteSession: vi.fn(), baseUrl: "http://api", timeoutMs: 100 });
    expect((await client("s", "/x", { method: "POST", body: JSON.stringify({ x: 1 }) })).status).toBe(200);
    expect(tokens.getValidAccessToken).toHaveBeenLastCalledWith("s", { forceRefresh: true }); expect(fetcher).toHaveBeenCalledTimes(2);
    expect((fetcher.mock.calls[1][1] as RequestInit).body).toBe(JSON.stringify({ x: 1 }));
  });

  it("deletes on a second 401 without a third call", async () => {
    const remove = vi.fn(); const fetcher = vi.fn().mockResolvedValue(new Response(null, { status: 401 }));
    const client = createBackendFetch({ tokens: { getValidAccessToken: vi.fn().mockResolvedValue("a") }, fetcher, deleteSession: remove, baseUrl: "http://api", timeoutMs: 100 });
    expect((await client("s", "/x")).status).toBe(401); expect(fetcher).toHaveBeenCalledTimes(2); expect(remove).toHaveBeenCalledWith("s");
  });

  it.each([502, 503])("maps backend %s to recoverable 503 and retains session", async (status) => {
    const remove = vi.fn(); const client = createBackendFetch({ tokens: { getValidAccessToken: vi.fn().mockResolvedValue("a") }, fetcher: vi.fn().mockResolvedValue(new Response(null, { status })), deleteSession: remove, baseUrl: "http://api", timeoutMs: 100 });
    expect((await client("s", "/x")).status).toBe(503); expect(remove).not.toHaveBeenCalled();
  });

  it("maps network failure to recoverable 503 and retains session", async () => {
    const remove = vi.fn(); const client = createBackendFetch({ tokens: { getValidAccessToken: vi.fn().mockResolvedValue("a") }, fetcher: vi.fn().mockRejectedValue(new TypeError("network")), deleteSession: remove, baseUrl: "http://api", timeoutMs: 100 });
    expect((await client("s", "/x")).status).toBe(503); expect(remove).not.toHaveBeenCalled();
  });
});
