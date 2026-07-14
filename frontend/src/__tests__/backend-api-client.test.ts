vi.mock("server-only", () => ({}));

import { BackendApiClient } from "../backend/api-client";
import { MemorySessionStore } from "../auth/memory-session-store";
import { RefreshCoordinator } from "../auth/refresh-coordinator";
import { InvalidRefreshTokenError, TokenService } from "../auth/token-service";
import type { TokenSet, WebSession } from "../auth/auth-types";

function session(overrides: Partial<WebSession> = {}): WebSession {
  return {
    userId: "u1",
    accessToken: "access-old",
    refreshToken: "refresh-old",
    accessTokenExpiresAt: 100_000,
    refreshTokenExpiresAt: 200_000,
    tokenType: "Bearer",
    tokenVersion: 0,
    createdAt: 1_000,
    lastSeenAt: 1_000,
    ...overrides,
  };
}

function tokens(): TokenSet {
  return {
    accessToken: "access-new",
    refreshToken: "refresh-new",
    accessTokenExpiresAt: 150_000,
    refreshTokenExpiresAt: 250_000,
    tokenType: "Bearer",
  };
}

async function fixture(overrides: {
  current?: WebSession;
  refreshTokens?: (refreshToken: string) => Promise<TokenSet>;
  fetchImpl?: typeof fetch;
} = {}) {
  const store = new MemorySessionStore({ now: () => 1_000 });
  await store.create("sid", overrides.current ?? session());
  const refreshTokens = vi.fn(overrides.refreshTokens ?? (async () => tokens()));
  const tokenService = new TokenService(
    store,
    new RefreshCoordinator(store, store),
    {
      clock: { now: () => 1_000 },
      refreshSkewMs: 60_000,
      refreshTokens,
    },
  );
  const fetchImpl = vi.fn(overrides.fetchImpl ?? (async () => new Response("ok")));
  const client = new BackendApiClient({
    baseUrl: "http://spring:8080",
    sessions: store,
    tokenService,
    fetchImpl,
    timeoutMs: 10_000,
  });
  return { store, refreshTokens, fetchImpl, client };
}

describe("TokenService and BackendApiClient", () => {
  it("uses a valid token without refreshing", async () => {
    const { client, refreshTokens, fetchImpl } = await fixture();

    const response = await client.fetch("sid", "/users/me");

    expect(response.status).toBe(200);
    expect(refreshTokens).not.toHaveBeenCalled();
    expect(fetchImpl).toHaveBeenCalledTimes(1);
    expect(new Headers(fetchImpl.mock.calls[0][1]?.headers).get("Authorization")).toBe(
      "Bearer access-old",
    );
  });

  it("proactively refreshes inside the configured skew", async () => {
    const { client, refreshTokens, fetchImpl } = await fixture({
      current: session({ accessTokenExpiresAt: 60_000 }),
    });

    await client.fetch("sid", "/users/me");

    expect(refreshTokens).toHaveBeenCalledOnce();
    expect(new Headers(fetchImpl.mock.calls[0][1]?.headers).get("Authorization")).toBe(
      "Bearer access-new",
    );
  });

  it("forces one refresh and retries exactly once after a 401", async () => {
    const fetchImpl = vi
      .fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(new Response("ok", { status: 200 }));
    const { client, refreshTokens } = await fixture({ fetchImpl });

    expect((await client.fetch("sid", "/users/me")).status).toBe(200);
    expect(refreshTokens).toHaveBeenCalledOnce();
    expect(fetchImpl).toHaveBeenCalledTimes(2);
  });

  it("does not make a third call and deletes the session after a second 401", async () => {
    const fetchImpl = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(null, { status: 401 }),
    );
    const { client, store } = await fixture({ fetchImpl });

    expect((await client.fetch("sid", "/users/me")).status).toBe(401);
    expect(fetchImpl).toHaveBeenCalledTimes(2);
    expect(await store.get("sid")).toBeNull();
  });

  it("deletes the session when refresh is invalid", async () => {
    const fetchImpl = vi.fn<typeof fetch>().mockResolvedValue(
      new Response(null, { status: 401 }),
    );
    const { client, store } = await fixture({
      fetchImpl,
      refreshTokens: async () => {
        throw new InvalidRefreshTokenError();
      },
    });

    expect((await client.fetch("sid", "/users/me")).status).toBe(401);
    expect(await store.get("sid")).toBeNull();
  });

  it.each([
    ["Spring 503", async () => new Response(null, { status: 503 })],
    ["network error", async () => Promise.reject(new TypeError("network down"))],
  ])("retains the session on %s", async (_label, implementation) => {
    const { client, store } = await fixture({ fetchImpl: implementation as typeof fetch });

    expect((await client.fetch("sid", "/users/me")).status).toBe(503);
    expect(await store.get("sid")).not.toBeNull();
  });
});
