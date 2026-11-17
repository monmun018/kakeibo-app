vi.mock("server-only", () => ({}));

import { createHash, randomUUID } from "node:crypto";
import { createClient, type RedisClientType } from "redis";
import type { TokenSet, WebSession } from "../auth/auth-types";
import { RedisSessionStore } from "../auth/redis-session-store";

const redisUrl = process.env.REDIS_TEST_URL;
const describeRedis = redisUrl ? describe : describe.skip;

if (!redisUrl) {
  console.warn("Skipping Redis session integration tests: REDIS_TEST_URL is not set");
}

const tokens = (expiresAt: number): TokenSet => ({
  accessToken: "next-access",
  refreshToken: "next-refresh",
  accessTokenExpiresAt: expiresAt - 1_000,
  refreshTokenExpiresAt: expiresAt,
  familyId: "family-1",
  refreshTokenGeneration: 4,
  idleExpiresAt: expiresAt,
  absoluteExpiresAt: expiresAt + 30_000,
  tokenType: "Bearer",
});

const session = (expiresAt: number): WebSession => ({
  userId: "user-1",
  accessToken: "access",
  refreshToken: "refresh",
  accessTokenExpiresAt: expiresAt - 1_000,
  refreshTokenExpiresAt: expiresAt,
  familyId: "family-1",
  refreshTokenGeneration: 3,
  idleExpiresAt: expiresAt,
  absoluteExpiresAt: expiresAt + 30_000,
  tokenType: "Bearer",
  tokenVersion: 3,
  pendingRotationId: null,
  createdAt: Date.now(),
  lastSeenAt: Date.now(),
  deviceId: null,
  trusted: false,
});

describeRedis("RedisSessionStore", () => {
  let client: RedisClientType;
  let store: RedisSessionStore;
  let prefix: string;
  const keys = new Set<string>();

  const hashed = (id: string) => createHash("sha256").update(id).digest("hex");
  const sessionKey = (id: string) => `web-session:${hashed(id)}`;
  const lockKey = (id: string) => `web-session-lock:${hashed(id)}`;
  const id = (suffix: string) => `${prefix}:${suffix}`;
  const expirationTime = async (key: string) => Number(await client.sendCommand(["PEXPIRETIME", key]));

  beforeEach(async () => {
    prefix = `redis-store-test:${randomUUID()}`;
    client = createClient({ url: redisUrl! });
    await client.connect();
    store = new RedisSessionStore(client);
  });

  afterEach(async () => {
    vi.restoreAllMocks();
    if (client?.isOpen) {
      if (keys.size) await client.del(Array.from(keys));
      await client.close();
    }
    keys.clear();
  });

  it("round-trips sessions under hashed keys with TTL bounded by refresh expiry", async () => {
    const sessionId = id("round-trip");
    keys.add(sessionKey(sessionId));
    const expiry = Date.now() + 5_000;
    const original = session(expiry);

    await store.create(sessionId, original);

    expect(await store.get(sessionId)).toEqual(original);
    expect(await client.exists(`web-session:${sessionId}`)).toBe(0);
    const ttl = await client.pTTL(sessionKey(sessionId));
    expect(ttl).toBeGreaterThan(0);
    expect(await expirationTime(sessionKey(sessionId))).toBeLessThanOrEqual(expiry);
  });

  it("uses the refresh token's absolute expiry for create, replacement, and touch", async () => {
    const realNow = Date.now();
    const createId = id("absolute-create");
    const replaceId = id("absolute-replace");
    const touchId = id("absolute-touch");
    keys.add(sessionKey(createId));
    keys.add(sessionKey(replaceId));
    keys.add(sessionKey(touchId));

    const createExpiry = realNow + 10_000;
    vi.spyOn(Date, "now").mockReturnValue(realNow - 5_000);
    await store.create(createId, session(createExpiry));
    vi.restoreAllMocks();
    expect(await expirationTime(sessionKey(createId))).toBeLessThanOrEqual(createExpiry);

    await store.create(replaceId, session(realNow + 10_000));
    const replaceExpiry = realNow + 20_000;
    vi.spyOn(Date, "now").mockReturnValue(realNow - 5_000);
    expect(await store.replaceTokens(replaceId, 3, tokens(replaceExpiry))).toBe("updated");
    vi.restoreAllMocks();
    expect(await expirationTime(sessionKey(replaceId))).toBeLessThanOrEqual(replaceExpiry);

    const touchExpiry = realNow + 10_000;
    await store.create(touchId, session(touchExpiry));
    vi.spyOn(Date, "now").mockReturnValue(realNow - 5_000);
    await store.touch(touchId);
    vi.restoreAllMocks();
    expect(await expirationTime(sessionKey(touchId))).toBeLessThanOrEqual(touchExpiry);
  });

  it("does not persist sessions whose refresh tokens are already expired", async () => {
    const createId = id("expired-create");
    const replaceId = id("expired-replace");
    const touchId = id("expired-touch");
    keys.add(sessionKey(createId));
    keys.add(sessionKey(replaceId));
    keys.add(sessionKey(touchId));
    const expiredAt = Date.now() - 1;

    await store.create(createId, session(expiredAt));
    expect(await store.get(createId)).toBeNull();
    expect(await client.exists(sessionKey(createId))).toBe(0);

    await store.create(replaceId, session(Date.now() + 10_000));
    expect(await store.replaceTokens(replaceId, 3, tokens(expiredAt))).toBe("updated");
    expect(await store.get(replaceId)).toBeNull();

    await client.set(sessionKey(touchId), JSON.stringify(session(expiredAt)));
    await store.touch(touchId);
    expect(await store.get(touchId)).toBeNull();
  });

  it("atomically replaces the complete token set and increments the version", async () => {
    const sessionId = id("cas");
    keys.add(sessionKey(sessionId));
    const original = session(Date.now() + 10_000);
    await store.create(sessionId, original);
    const nextTokens = tokens(Date.now() + 20_000);

    expect(await store.replaceTokens(sessionId, 4, nextTokens)).toBe("version-conflict");
    expect(await store.replaceTokens(sessionId, 3, nextTokens)).toBe("updated");
    expect(await store.get(sessionId)).toEqual({
      ...original,
      ...nextTokens,
      tokenVersion: 4,
    });
    expect(await store.replaceTokens(id("missing"), 0, nextTokens)).toBe("missing");
    expect(await expirationTime(sessionKey(sessionId))).toBeLessThanOrEqual(nextTokens.refreshTokenExpiresAt);
  });

  it("atomically prepares and completes rotation with family version and pending CAS", async () => {
    const sessionId = id("rotation-cas");
    keys.add(sessionKey(sessionId));
    const original = session(Date.now() + 10_000);
    await store.create(sessionId, original);

    expect(await store.prepareRotation(sessionId, 3, "rotation-a")).toEqual({
      status: "prepared",
      rotationRequestId: "rotation-a",
    });
    expect(await store.prepareRotation(sessionId, 3, "rotation-b")).toEqual({
      status: "prepared",
      rotationRequestId: "rotation-a",
    });
    expect(await store.prepareRotation(sessionId, 4, "rotation-c")).toEqual({ status: "version-conflict" });

    const next = tokens(Date.now() + 20_000);
    expect(
      await store.completeRotation(
        sessionId,
        {
          expectedFamilyId: "family-1",
          expectedVersion: 3,
          pendingRotationId: "stale-id",
        },
        next,
      ),
    ).toBe("pending-conflict");
    expect(
      await store.completeRotation(
        sessionId,
        {
          expectedFamilyId: "family-1",
          expectedVersion: 3,
          pendingRotationId: "rotation-a",
        },
        next,
      ),
    ).toBe("updated");
    expect(await store.get(sessionId)).toEqual({
      ...original,
      ...next,
      lastSeenAt: expect.any(Number),
      tokenVersion: 4,
      pendingRotationId: null,
    });
    expect(await expirationTime(sessionKey(sessionId))).toBeLessThanOrEqual(
      Math.min(next.idleExpiresAt, next.absoluteExpiresAt),
    );
  });

  it("normalizes legacy sessions without inventing an authoritative family", async () => {
    const sessionId = id("legacy");
    keys.add(sessionKey(sessionId));
    const legacy = session(Date.now() + 10_000) as Partial<WebSession>;
    delete legacy.familyId;
    delete legacy.refreshTokenGeneration;
    delete legacy.idleExpiresAt;
    delete legacy.absoluteExpiresAt;
    delete legacy.pendingRotationId;
    await client.set(sessionKey(sessionId), JSON.stringify(legacy), { PXAT: legacy.refreshTokenExpiresAt! });

    expect(await store.get(sessionId)).toMatchObject({
      familyId: null,
      refreshTokenGeneration: 0,
      idleExpiresAt: legacy.refreshTokenExpiresAt,
      absoluteExpiresAt: legacy.refreshTokenExpiresAt,
      pendingRotationId: null,
    });
  });

  it("acquires independent locks and only lets the owner extend or release", async () => {
    const first = id("lock-a");
    const second = id("lock-b");
    keys.add(lockKey(first));
    keys.add(lockKey(second));

    expect(await store.acquire(first, "owner-a", 1_000)).toBe(true);
    expect(await store.acquire(first, "owner-b", 1_000)).toBe(false);
    expect(await store.acquire(second, "owner-b", 1_000)).toBe(true);
    expect(await store.extend(first, "wrong-owner", 2_000)).toBe(false);
    expect(await store.release(first, "wrong-owner")).toBe(false);
    expect(await store.extend(first, "owner-a", 2_000)).toBe(true);
    expect(await store.release(first, "owner-a")).toBe(true);
    expect(await store.release(second, "owner-b")).toBe(true);
  });
});
