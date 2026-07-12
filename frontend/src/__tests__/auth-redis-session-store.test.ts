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
  tokenType: "Bearer",
});

const session = (expiresAt: number): WebSession => ({
  userId: "user-1",
  accessToken: "access",
  refreshToken: "refresh",
  accessTokenExpiresAt: expiresAt - 1_000,
  refreshTokenExpiresAt: expiresAt,
  tokenType: "Bearer",
  tokenVersion: 3,
  createdAt: Date.now(),
  lastSeenAt: Date.now(),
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

  beforeEach(async () => {
    prefix = `redis-store-test:${randomUUID()}`;
    client = createClient({ url: redisUrl! });
    await client.connect();
    store = new RedisSessionStore(client);
  });

  afterEach(async () => {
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
    expect(ttl).toBeLessThanOrEqual(expiry - Date.now());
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
    expect(await client.pTTL(sessionKey(sessionId))).toBeLessThanOrEqual(
      nextTokens.refreshTokenExpiresAt - Date.now(),
    );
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
