import { describe, expect, it, vi } from "vitest";
vi.mock("server-only", () => ({}));
import { RefreshCoordinator } from "../auth/refresh-coordinator";
import { MemorySessionStore } from "../auth/memory-session-store";
import type { WebSession } from "../auth/auth-types";

const session = (version = 0): WebSession => ({ userId: "u", accessToken: `a${version}`, refreshToken: `r${version}`, accessTokenExpiresAt: 10_000, refreshTokenExpiresAt: 20_000, tokenType: "Bearer", tokenVersion: version, createdAt: 0, lastSeenAt: 0 });
const deferred = <T>() => { let resolve!: (value: T) => void; let reject!: (reason: unknown) => void; const promise = new Promise<T>((res, rej) => { resolve = res; reject = rej; }); return { promise, resolve, reject }; };

describe("RefreshCoordinator", () => {
  it("single-flights callers for one session but not different sessions", async () => {
    const store = new MemorySessionStore({ now: () => 1 });
    await store.create("s1", session()); await store.create("s2", session());
    const gate = deferred<WebSession>();
    const refresh = vi.fn(() => gate.promise);
    const coordinator = new RefreshCoordinator(store, store, { sleep: async () => {}, lockLeaseMs: 100, waitTimeoutMs: 100 });
    const calls = [...Array.from({ length: 10 }, () => coordinator.run("s1", refresh)), coordinator.run("s2", refresh)];
    await vi.waitFor(() => expect(refresh).toHaveBeenCalledTimes(2));
    gate.resolve(session(1));
    expect(await Promise.all(calls)).toEqual(Array(11).fill(session(1)));
  });

  it("releases local and distributed locks after failure", async () => {
    const store = new MemorySessionStore({ now: () => 1 }); await store.create("s1", session());
    const coordinator = new RefreshCoordinator(store, store, { lockLeaseMs: 100, waitTimeoutMs: 100 });
    await expect(coordinator.run("s1", 0, async () => { throw new Error("boom"); })).rejects.toThrow("boom");
    await expect(coordinator.run("s1", 0, async () => session(1))).resolves.toEqual(session(1));
  });
});
