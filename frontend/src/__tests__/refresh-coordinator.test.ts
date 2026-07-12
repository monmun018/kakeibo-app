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
    const first = deferred<WebSession>(); const second = deferred<WebSession>();
    const refresh = vi.fn((latest: WebSession) => latest.userId === "one" ? first.promise : second.promise);
    await store.create("s1", { ...session(), userId: "one" }); await store.create("s2", { ...session(), userId: "two" });
    const coordinator = new RefreshCoordinator(store, store, { sleep: async () => {}, lockLeaseMs: 100, waitTimeoutMs: 100 });
    const calls = [...Array.from({ length: 10 }, () => coordinator.run("s1", refresh)), coordinator.run("s2", refresh)];
    await vi.waitFor(() => expect(refresh).toHaveBeenCalledTimes(2));
    first.resolve({ ...session(1), userId: "one" }); second.resolve({ ...session(1), userId: "two" });
    const results = await Promise.all(calls); expect(results.slice(0, 10)).toEqual(Array(10).fill({ ...session(1), userId: "one" })); expect(results[10].userId).toBe("two");
  });

  it("releases local and distributed locks after failure", async () => {
    const store = new MemorySessionStore({ now: () => 1 }); await store.create("s1", session());
    const coordinator = new RefreshCoordinator(store, store, { lockLeaseMs: 100, waitTimeoutMs: 100 });
    await expect(coordinator.run("s1", 0, async () => { throw new Error("boom"); })).rejects.toThrow("boom");
    await expect(coordinator.run("s1", 0, async () => session(1))).resolves.toEqual(session(1));
  });

  it.each(["false", "reject"])("aborts refresh and cleans up when lock extension returns %s", async (mode) => {
    vi.useFakeTimers(); const base = new MemorySessionStore({ now: () => 1 }); await base.create("s", session());
    const locks = { acquire: vi.fn().mockResolvedValue(true), extend: mode === "false" ? vi.fn().mockResolvedValue(false) : vi.fn().mockRejectedValue(new Error("redis")), release: vi.fn().mockResolvedValue(true) };
    const coordinator = new RefreshCoordinator(base, locks, { lockLeaseMs: 10 }); let aborted = false;
    const result = coordinator.run("s", 0, async (_latest, signal) => new Promise<WebSession>((_, reject) => signal.addEventListener("abort", () => { aborted = true; reject(signal.reason); })));
    const assertion = expect(result).rejects.toThrow("REFRESH_INFRASTRUCTURE_FAILURE"); await vi.advanceTimersByTimeAsync(5); await assertion;
    expect(aborted).toBe(true); expect(locks.release).toHaveBeenCalledOnce(); vi.useRealTimers();
  });

  it("classifies acquire, wait timeout, read, and release failures as infrastructure errors", async () => {
    const stored = { get: vi.fn().mockResolvedValue(session()) } as never;
    await expect(new RefreshCoordinator(stored, { acquire: vi.fn().mockRejectedValue(new Error()), extend: vi.fn(), release: vi.fn() }).run("s", 0, async () => session(1))).rejects.toThrow("REFRESH_INFRASTRUCTURE_FAILURE");
    const waitLocks = { acquire: vi.fn().mockResolvedValue(false), extend: vi.fn(), release: vi.fn() };
    let now = 0; const waiter = new RefreshCoordinator(stored, waitLocks, { waitTimeoutMs: 2, pollMs: 5, now: () => now, sleep: async (ms) => { now += ms; } });
    await expect(waiter.run("s", 0, async () => session(1))).rejects.toThrow("REFRESH_INFRASTRUCTURE_FAILURE");
    const readStore = { get: vi.fn().mockRejectedValue(new Error("read")) } as never;
    await expect(new RefreshCoordinator(readStore, { acquire: vi.fn().mockResolvedValue(true), extend: vi.fn(), release: vi.fn().mockResolvedValue(true) }).run("s", 0, async () => session(1))).rejects.toThrow("REFRESH_INFRASTRUCTURE_FAILURE");
    await expect(new RefreshCoordinator(stored, { acquire: vi.fn().mockResolvedValue(true), extend: vi.fn(), release: vi.fn().mockRejectedValue(new Error("release")) }).run("s", 0, async () => session(1))).rejects.toThrow("REFRESH_INFRASTRUCTURE_FAILURE");
  });
});
