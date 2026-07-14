vi.mock("server-only", () => ({}));

import { randomUUID } from "node:crypto";
import { createClient, type RedisClientType } from "redis";
import { RedisSessionStore } from "../auth/redis-session-store";
import type { TokenSet, WebSession } from "../auth/auth-types";

const redisUrl = process.env.REDIS_TEST_URL;
const describeRedis = redisUrl ? describe : describe.skip;

if (!redisUrl) {
  console.warn("Skipping Redis session integration tests: REDIS_TEST_URL is not set");
}

function tokens(now: number, suffix = "next"): TokenSet {
  return {
    accessToken: `access-${suffix}`,
    refreshToken: `refresh-${suffix}`,
    accessTokenExpiresAt: now + 30_000,
    refreshTokenExpiresAt: now + 60_000,
    tokenType: "Bearer",
  };
}

function session(now: number, tokenVersion = 3): WebSession {
  return {
    userId: "user-1",
    ...tokens(now, "initial"),
    tokenVersion,
    createdAt: now,
    lastSeenAt: now,
  };
}

describeRedis("RedisSessionStore", () => {
  let client: RedisClientType;
  let prefix: string;
  let store: RedisSessionStore;

  beforeAll(async () => {
    client = createClient({ url: redisUrl });
    await client.connect();
  });

  beforeEach(() => {
    prefix = `test:${randomUUID()}:`;
    store = new RedisSessionStore(client, { keyPrefix: prefix });
  });

  afterEach(async () => {
    for await (const batch of client.scanIterator({ MATCH: `${prefix}*`, COUNT: 100 })) {
      if (batch.length > 0) await client.sendCommand(["DEL", ...batch]);
    }
  });

  afterAll(async () => {
    await client?.quit();
  });

  it("round-trips a session without exposing the raw id in Redis keys", async () => {
    const now = Date.now();
    const id = "raw-session-id-must-not-be-a-key";
    await store.create(id, session(now));

    expect(await store.get(id)).toEqual(session(now));
    const keys: string[] = [];
    for await (const batch of client.scanIterator({ MATCH: `${prefix}*` })) keys.push(...batch);
    expect(keys).toHaveLength(1);
    expect(keys[0]).not.toContain(id);
  });

  it("sets TTL no later than the refresh-token expiry", async () => {
    const now = Date.now();
    const id = "ttl-session";
    await store.create(id, session(now));

    const ttl = await client.pTTL(store.sessionKey(id));
    expect(ttl).toBeGreaterThan(55_000);
    expect(ttl).toBeLessThanOrEqual(60_000);
  });

  it("rejects stale CAS and atomically replaces the complete token set", async () => {
    const now = Date.now();
    const id = "cas-session";
    await store.create(id, session(now));

    expect(await store.replaceTokens(id, 4, tokens(now))).toBe("version-conflict");
    expect(await store.replaceTokens(id, 3, tokens(now))).toBe("updated");
    expect(await store.get(id)).toEqual(
      expect.objectContaining({
        ...tokens(now),
        tokenVersion: 4,
        userId: "user-1",
      }),
    );
    expect(await store.replaceTokens(id, 3, tokens(now, "stale"))).toBe(
      "version-conflict",
    );
  });

  it("touches and deletes sessions", async () => {
    const now = Date.now();
    const id = "touch-session";
    await store.create(id, session(now));
    await store.touch(id);
    expect((await store.get(id))?.lastSeenAt).toBeGreaterThanOrEqual(now);

    await store.delete(id);
    expect(await store.get(id)).toBeNull();
  });

  it("releases and extends locks only for their owner", async () => {
    expect(await store.acquire("s1", "owner-a", 5_000)).toBe(true);
    expect(await store.acquire("s1", "owner-b", 5_000)).toBe(false);
    expect(await store.extend("s1", "owner-b", 5_000)).toBe(false);
    expect(await store.release("s1", "wrong-owner")).toBe(false);
    expect(await store.extend("s1", "owner-a", 5_000)).toBe(true);
    expect(await store.release("s1", "owner-a")).toBe(true);
  });

  it("uses independent lock keys for independent sessions", async () => {
    expect(await store.acquire("s1", "owner", 5_000)).toBe(true);
    expect(await store.acquire("s2", "owner", 5_000)).toBe(true);
    expect(store.lockKey("s1")).not.toBe(store.lockKey("s2"));
  });
});
