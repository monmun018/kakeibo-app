vi.mock("server-only", () => ({}));

import { MemorySessionStore } from "../auth/memory-session-store";
import { RefreshCoordinator } from "../auth/refresh-coordinator";
import type { TokenSet, WebSession } from "../auth/auth-types";

function session(userId: string, version = 0): WebSession {
  return {
    userId,
    accessToken: `access-${version}`,
    refreshToken: `refresh-${version}`,
    accessTokenExpiresAt: 10_000,
    refreshTokenExpiresAt: 20_000,
    tokenType: "Bearer",
    tokenVersion: version,
    createdAt: 1_000,
    lastSeenAt: 1_000,
  };
}

function nextTokens(suffix = "next"): TokenSet {
  return {
    accessToken: `access-${suffix}`,
    refreshToken: `refresh-${suffix}`,
    accessTokenExpiresAt: 15_000,
    refreshTokenExpiresAt: 25_000,
    tokenType: "Bearer",
  };
}

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason?: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

describe("RefreshCoordinator", () => {
  it("single-flights ten refreshes for one session", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("s1", session("u1"));
    const pending = deferred<TokenSet>();
    const refresh = vi.fn(() => pending.promise);
    const coordinator = new RefreshCoordinator(store, store);

    const resultsPromise = Promise.all(
      Array.from({ length: 10 }, () => coordinator.run("s1", refresh)),
    );
    await vi.waitFor(() => expect(refresh).toHaveBeenCalledTimes(1));
    pending.resolve(nextTokens());

    const results = await resultsPromise;
    expect(refresh).toHaveBeenCalledTimes(1);
    expect(results).toEqual(Array(10).fill(results[0]));
    expect(results[0]).toEqual(expect.objectContaining({ tokenVersion: 1, ...nextTokens() }));
  });

  it("refreshes independent sessions independently", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("s1", session("u1"));
    await store.create("s2", session("u2"));
    const refresh = vi.fn(async (current: WebSession) => nextTokens(current.userId));
    const coordinator = new RefreshCoordinator(store, store);

    const [first, second] = await Promise.all([
      coordinator.run("s1", refresh),
      coordinator.run("s2", refresh),
    ]);

    expect(refresh).toHaveBeenCalledTimes(2);
    expect(first.accessToken).toBe("access-u1");
    expect(second.accessToken).toBe("access-u2");
  });

  it("releases local and distributed locks after a failed refresh", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("s1", session("u1"));
    const refresh = vi
      .fn<(current: WebSession) => Promise<TokenSet>>()
      .mockRejectedValueOnce(new Error("backend unavailable"))
      .mockResolvedValueOnce(nextTokens());
    const coordinator = new RefreshCoordinator(store, store);

    await expect(coordinator.run("s1", refresh)).rejects.toThrow("backend unavailable");
    await expect(coordinator.run("s1", refresh)).resolves.toEqual(
      expect.objectContaining({ tokenVersion: 1 }),
    );
    expect(refresh).toHaveBeenCalledTimes(2);
  });
});
