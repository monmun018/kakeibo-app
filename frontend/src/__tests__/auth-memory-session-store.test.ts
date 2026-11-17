vi.mock("server-only", () => ({}));

import { MemorySessionStore } from "../auth/memory-session-store";
import type { TokenSet, WebSession } from "../auth/auth-types";

const tokens = (overrides: Partial<TokenSet> = {}): TokenSet => ({
  accessToken: "next-access",
  refreshToken: "next-refresh",
  accessTokenExpiresAt: 1_500,
  refreshTokenExpiresAt: 3_000,
  familyId: "family-1",
  refreshTokenGeneration: 1,
  idleExpiresAt: 3_000,
  absoluteExpiresAt: 8_000,
  tokenType: "Bearer",
  ...overrides,
});

const session = (overrides: Partial<WebSession> = {}): WebSession => ({
  userId: "user-1",
  accessToken: "access",
  refreshToken: "refresh",
  accessTokenExpiresAt: 1_200,
  refreshTokenExpiresAt: 2_000,
  familyId: "family-1",
  deviceId: null,
  trusted: false,
  refreshTokenGeneration: 0,
  idleExpiresAt: 2_000,
  absoluteExpiresAt: 8_000,
  tokenType: "Bearer",
  tokenVersion: 0,
  pendingRotationId: null,
  createdAt: 900,
  lastSeenAt: 900,
  ...overrides,
});

describe("MemorySessionStore", () => {
  it("expires sessions and rejects stale token versions", async () => {
    const clock = { now: () => 1_000 };
    const store = new MemorySessionStore(clock);
    await store.create("sid", session());

    expect(await store.replaceTokens("sid", 1, tokens())).toBe("version-conflict");
    clock.now = () => 2_001;
    expect(await store.get("sid")).toBeNull();
  });

  it("replaces the complete token set and increments the version", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("sid", session());

    expect(await store.replaceTokens("sid", 0, tokens())).toBe("updated");
    expect(await store.get("sid")).toEqual({
      ...session(),
      ...tokens(),
      tokenVersion: 1,
    });
    expect(await store.replaceTokens("missing", 0, tokens())).toBe("missing");
  });

  it("atomically accepts only one concurrent replacement for a version", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("sid", session());
    const first = tokens({ accessToken: "first", refreshToken: "first-refresh" });
    const second = tokens({ accessToken: "second", refreshToken: "second-refresh" });

    const results = await Promise.all([
      store.replaceTokens("sid", 0, first),
      store.replaceTokens("sid", 0, second),
    ]);

    expect(results.sort()).toEqual(["updated", "version-conflict"].sort());
    expect(await store.get("sid")).toEqual({
      ...session(),
      ...first,
      tokenVersion: 1,
    });
  });

  it("persists and reuses one pending rotation id for the same token version", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("sid", session());

    expect(await store.prepareRotation("sid", 0, "rotation-a")).toEqual({
      status: "prepared",
      rotationRequestId: "rotation-a",
    });
    expect(await store.prepareRotation("sid", 0, "rotation-b")).toEqual({
      status: "prepared",
      rotationRequestId: "rotation-a",
    });
    expect((await store.get("sid"))?.pendingRotationId).toBe("rotation-a");
    expect(await store.prepareRotation("sid", 1, "rotation-c")).toEqual({ status: "version-conflict" });
    expect(await store.prepareRotation("missing", 0, "rotation-c")).toEqual({ status: "missing" });
  });

  it("completes only the exact family version and pending rotation", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("sid", session());
    await store.prepareRotation("sid", 0, "rotation-a");

    expect(
      await store.completeRotation(
        "sid",
        {
          expectedFamilyId: "family-1",
          expectedVersion: 0,
          pendingRotationId: "rotation-a",
        },
        tokens(),
      ),
    ).toBe("updated");
    expect(await store.get("sid")).toEqual({
      ...session(),
      ...tokens(),
      lastSeenAt: 1_000,
      tokenVersion: 1,
      pendingRotationId: null,
    });
    expect(
      await store.completeRotation(
        "sid",
        {
          expectedFamilyId: "family-1",
          expectedVersion: 0,
          pendingRotationId: "rotation-a",
        },
        tokens(),
      ),
    ).toBe("version-conflict");
  });

  it("adopts an authoritative family only for a migrated null-family session", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    await store.create("sid", session({ familyId: null }));
    await store.prepareRotation("sid", 0, "rotation-a");

    expect(
      await store.completeRotation(
        "sid",
        {
          expectedFamilyId: null,
          expectedVersion: 0,
          pendingRotationId: "stale-id",
        },
        tokens(),
      ),
    ).toBe("pending-conflict");
    expect(
      await store.completeRotation(
        "sid",
        {
          expectedFamilyId: "wrong-family",
          expectedVersion: 0,
          pendingRotationId: "rotation-a",
        },
        tokens(),
      ),
    ).toBe("family-conflict");
    expect(
      await store.completeRotation(
        "sid",
        {
          expectedFamilyId: null,
          expectedVersion: 0,
          pendingRotationId: "rotation-a",
        },
        tokens(),
      ),
    ).toBe("updated");
    expect((await store.get("sid"))?.familyId).toBe("family-1");
  });

  it("clones sessions on writes and reads", async () => {
    const store = new MemorySessionStore({ now: () => 1_000 });
    const original = session();
    await store.create("sid", original);
    original.accessToken = "mutated-after-write";

    const firstRead = await store.get("sid");
    expect(firstRead?.accessToken).toBe("access");
    firstRead!.accessToken = "mutated-after-read";
    expect((await store.get("sid"))?.accessToken).toBe("access");
  });

  it("touches live sessions and deletes sessions", async () => {
    const clock = { now: () => 1_100 };
    const store = new MemorySessionStore(clock);
    await store.create("sid", session());

    await store.touch("sid");
    expect((await store.get("sid"))?.lastSeenAt).toBe(1_100);
    await store.delete("sid");
    expect(await store.get("sid")).toBeNull();
  });

  it("preserves a concurrent token replacement when touching a session", async () => {
    const clock = { now: () => 1_000 };
    const store = new MemorySessionStore(clock);
    await store.create("sid", session());
    clock.now = () => 1_100;
    const refreshed = tokens({
      accessToken: "refreshed-access",
      refreshToken: "refreshed-refresh",
      accessTokenExpiresAt: 2_500,
      refreshTokenExpiresAt: 4_000,
    });

    await Promise.all([store.touch("sid"), store.replaceTokens("sid", 0, refreshed)]);

    expect(await store.get("sid")).toEqual({
      ...session(),
      ...refreshed,
      tokenVersion: 1,
      lastSeenAt: 1_100,
    });
  });

  it("only extends or releases locks for their owner", async () => {
    const clock = { now: () => 1_000 };
    const store = new MemorySessionStore(clock);

    expect(await store.acquire("sid", "owner-a", 100)).toBe(true);
    expect(await store.acquire("sid", "owner-b", 100)).toBe(false);
    expect(await store.extend("sid", "owner-b", 200)).toBe(false);
    expect(await store.release("sid", "owner-b")).toBe(false);
    expect(await store.extend("sid", "owner-a", 200)).toBe(true);
    clock.now = () => 1_250;
    expect(await store.acquire("sid", "owner-b", 100)).toBe(true);
    expect(await store.release("sid", "owner-a")).toBe(false);
    expect(await store.release("sid", "owner-b")).toBe(true);
  });

  it.each([0, -1, 1.5, Number.NaN, Number.POSITIVE_INFINITY])(
    "rejects invalid lock lease %s",
    async (leaseMs) => {
      const store = new MemorySessionStore({ now: () => 1_000 });
      await expect(store.acquire("sid", "owner", leaseMs)).rejects.toThrow("leaseMs");
      await expect(store.extend("sid", "owner", leaseMs)).rejects.toThrow("leaseMs");
    },
  );
});
