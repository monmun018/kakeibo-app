import { describe, expect, it, vi } from "vitest";
vi.mock("server-only", () => ({}));
import { RefreshCoordinator, RefreshSessionMissingError } from "../auth/refresh-coordinator";
import { MemorySessionStore } from "../auth/memory-session-store";
import type { WebSession } from "../auth/auth-types";

const session = (version = 0): WebSession => ({
  userId: "u",
  accessToken: `a${version}`,
  refreshToken: `r${version}`,
  accessTokenExpiresAt: 10_000,
  refreshTokenExpiresAt: 20_000,
  familyId: "family-1",
  refreshTokenGeneration: version,
  idleExpiresAt: 20_000,
  absoluteExpiresAt: 30_000,
  tokenType: "Bearer",
  tokenVersion: version,
  pendingRotationId: null,
  createdAt: 0,
  lastSeenAt: 0,
});
const deferred = <T>() => {
  let resolve!: (value: T) => void;
  let reject!: (reason: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
};

describe("RefreshCoordinator", () => {
  it("single-flights callers for one session but not different sessions", async () => {
    const store = new MemorySessionStore({ now: () => 1 });
    await store.create("s1", session());
    await store.create("s2", session());
    const first = deferred<WebSession>();
    const second = deferred<WebSession>();
    const refresh = vi.fn((latest: WebSession) => (latest.userId === "one" ? first.promise : second.promise));
    await store.create("s1", { ...session(), userId: "one" });
    await store.create("s2", { ...session(), userId: "two" });
    const coordinator = new RefreshCoordinator(store, store, {
      sleep: async () => {},
      lockLeaseMs: 100,
      waitTimeoutMs: 100,
    });
    const calls = [
      ...Array.from({ length: 10 }, () => coordinator.run("s1", refresh)),
      coordinator.run("s2", refresh),
    ];
    await vi.waitFor(() => expect(refresh).toHaveBeenCalledTimes(2));
    first.resolve({ ...session(1), userId: "one" });
    second.resolve({ ...session(1), userId: "two" });
    const results = await Promise.all(calls);
    expect(results.slice(0, 10)).toEqual(Array(10).fill({ ...session(1), userId: "one" }));
    expect(results[10].userId).toBe("two");
  });

  it("releases local and distributed locks after failure", async () => {
    const store = new MemorySessionStore({ now: () => 1 });
    await store.create("s1", session());
    const coordinator = new RefreshCoordinator(store, store, { lockLeaseMs: 100, waitTimeoutMs: 100 });
    await expect(
      coordinator.run("s1", 0, async () => {
        throw new Error("boom");
      }),
    ).rejects.toThrow("boom");
    await expect(coordinator.run("s1", 0, async () => session(1))).resolves.toEqual(session(1));
  });

  it.each(["false", "reject"])(
    "aborts refresh and cleans up when lock extension returns %s",
    async (mode) => {
      vi.useFakeTimers();
      const base = new MemorySessionStore({ now: () => 1 });
      await base.create("s", session());
      const locks = {
        acquire: vi.fn().mockResolvedValue(true),
        extend:
          mode === "false" ? vi.fn().mockResolvedValue(false) : vi.fn().mockRejectedValue(new Error("redis")),
        release: vi.fn().mockResolvedValue(true),
      };
      const coordinator = new RefreshCoordinator(base, locks, { lockLeaseMs: 10 });
      let aborted = false;
      const result = coordinator.run(
        "s",
        0,
        async (_latest, signal) =>
          new Promise<WebSession>((_, reject) =>
            signal.addEventListener("abort", () => {
              aborted = true;
              reject(signal.reason);
            }),
          ),
      );
      const assertion = expect(result).rejects.toThrow("REFRESH_INFRASTRUCTURE_FAILURE");
      await vi.advanceTimersByTimeAsync(5);
      await assertion;
      expect(aborted).toBe(true);
      expect(locks.release).toHaveBeenCalledOnce();
      vi.useRealTimers();
    },
  );

  it("classifies acquire, wait timeout, read, and release failures as infrastructure errors", async () => {
    const stored = { get: vi.fn().mockResolvedValue(session()) } as never;
    await expect(
      new RefreshCoordinator(stored, {
        acquire: vi.fn().mockRejectedValue(new Error()),
        extend: vi.fn(),
        release: vi.fn(),
      }).run("s", 0, async () => session(1)),
    ).rejects.toThrow("REFRESH_INFRASTRUCTURE_FAILURE");
    const waitLocks = { acquire: vi.fn().mockResolvedValue(false), extend: vi.fn(), release: vi.fn() };
    let now = 0;
    const waiter = new RefreshCoordinator(stored, waitLocks, {
      waitTimeoutMs: 2,
      pollMs: 5,
      now: () => now,
      sleep: async (ms) => {
        now += ms;
      },
    });
    await expect(waiter.run("s", 0, async () => session(1))).rejects.toThrow(
      "REFRESH_INFRASTRUCTURE_FAILURE",
    );
    const readStore = { get: vi.fn().mockRejectedValue(new Error("read")) } as never;
    await expect(
      new RefreshCoordinator(readStore, {
        acquire: vi.fn().mockResolvedValue(true),
        extend: vi.fn(),
        release: vi.fn().mockResolvedValue(true),
      }).run("s", 0, async () => session(1)),
    ).rejects.toThrow("REFRESH_INFRASTRUCTURE_FAILURE");
    await expect(
      new RefreshCoordinator(stored, {
        acquire: vi.fn().mockResolvedValue(true),
        extend: vi.fn(),
        release: vi.fn().mockRejectedValue(new Error("release")),
      }).run("s", 0, async () => session(1)),
    ).rejects.toThrow("REFRESH_INFRASTRUCTURE_FAILURE");
  });

  it("classifies a missing session on the owner reread separately from infrastructure failure", async () => {
    const stored = { get: vi.fn().mockResolvedValue(null) } as never;
    const locks = {
      acquire: vi.fn().mockResolvedValue(true),
      extend: vi.fn(),
      release: vi.fn().mockResolvedValue(true),
    };

    await expect(
      new RefreshCoordinator(stored, locks).run("s", 0, async () => session(1)),
    ).rejects.toBeInstanceOf(RefreshSessionMissingError);
  });

  it("classifies a missing session on the waiter final reread separately from infrastructure failure", async () => {
    let now = 0;
    const stored = { get: vi.fn().mockResolvedValueOnce(session(0)).mockResolvedValueOnce(null) } as never;
    const locks = { acquire: vi.fn().mockResolvedValue(false), extend: vi.fn(), release: vi.fn() };
    const coordinator = new RefreshCoordinator(stored, locks, {
      waitTimeoutMs: 5,
      pollMs: 5,
      now: () => now,
      sleep: async (ms) => {
        now += ms;
      },
    });

    await expect(coordinator.run("s", 0, async () => session(1))).rejects.toBeInstanceOf(
      RefreshSessionMissingError,
    );
    expect(locks.acquire).toHaveBeenCalledOnce();
  });

  it("performs a final deadline reread and returns a newly rotated session", async () => {
    let now = 0;
    const get = vi
      .fn()
      .mockResolvedValueOnce(session(0))
      .mockResolvedValueOnce(session(0))
      .mockResolvedValueOnce(session(1));
    const locks = { acquire: vi.fn().mockResolvedValue(false), extend: vi.fn(), release: vi.fn() };
    const coordinator = new RefreshCoordinator({ get } as never, locks, {
      waitTimeoutMs: 5,
      pollMs: 5,
      now: () => now,
      sleep: async (ms) => {
        now += ms;
      },
    });

    await expect(coordinator.run("s", 0, async () => session(2))).resolves.toEqual(session(1));
    expect(locks.acquire).toHaveBeenCalledOnce();
  });

  it("lets a slow successful owner finish without an avoidable waiter failure", async () => {
    const store = new MemorySessionStore({ now: () => 1 });
    await store.create("s", session(0));
    let held = false;
    const locks = {
      acquire: vi.fn(async () => {
        if (held) return false;
        held = true;
        return true;
      }),
      extend: vi.fn().mockResolvedValue(true),
      release: vi.fn(async () => {
        held = false;
        return true;
      }),
    };
    const ownerDone = deferred<WebSession>();
    const owner = new RefreshCoordinator(store, locks, {
      lockLeaseMs: 20,
      waitTimeoutMs: 10,
      pollMs: 5,
      now: () => 1,
    });
    const waiter = new RefreshCoordinator(store, locks, {
      lockLeaseMs: 20,
      waitTimeoutMs: 10,
      pollMs: 5,
      now: () => 1,
      sleep: async () => {
        await store.replaceTokens("s", 0, { ...session(1), tokenVersion: undefined } as never);
        ownerDone.resolve(session(1));
      },
    });
    const ownerResult = owner.run("s", 0, () => ownerDone.promise);
    await vi.waitFor(() => expect(locks.acquire).toHaveBeenCalledOnce());

    await expect(waiter.run("s", 0, async () => session(2))).resolves.toMatchObject({ tokenVersion: 1 });
    await expect(ownerResult).resolves.toEqual(session(1));
  });

  it("makes one bounded acquire attempt after the deadline and refreshes from a reread", async () => {
    let now = 0;
    const get = vi.fn().mockResolvedValue(session(0));
    const stored = { get } as never;
    const locks = {
      acquire: vi.fn().mockResolvedValueOnce(false).mockResolvedValueOnce(true),
      extend: vi.fn().mockResolvedValue(true),
      release: vi.fn().mockResolvedValue(true),
    };
    const refresh = vi.fn().mockResolvedValue(session(1));
    const coordinator = new RefreshCoordinator(stored, locks, {
      lockLeaseMs: 20,
      waitTimeoutMs: 5,
      pollMs: 5,
      now: () => now,
      sleep: async (ms) => {
        now += ms;
      },
    });

    await expect(coordinator.run("s", 0, refresh)).resolves.toEqual(session(1));
    expect(locks.acquire).toHaveBeenCalledTimes(2);
    expect(refresh).toHaveBeenCalledOnce();
    expect(locks.release).toHaveBeenCalledOnce();
  });

  it("returns recoverable infrastructure failure after the single bounded retry is exhausted", async () => {
    let now = 0;
    const get = vi.fn().mockResolvedValue(session(0));
    const stored = { get } as never;
    const locks = { acquire: vi.fn().mockResolvedValue(false), extend: vi.fn(), release: vi.fn() };
    const coordinator = new RefreshCoordinator(stored, locks, {
      waitTimeoutMs: 5,
      pollMs: 5,
      now: () => now,
      sleep: async (ms) => {
        now += ms;
      },
    });

    await expect(coordinator.run("s", 0, async () => session(1))).rejects.toThrow(
      "REFRESH_INFRASTRUCTURE_FAILURE",
    );
    expect(locks.acquire).toHaveBeenCalledTimes(2);
    expect(get).toHaveBeenCalledTimes(4);
  });
});
