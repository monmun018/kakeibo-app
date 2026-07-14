import "server-only";

import { createHash } from "node:crypto";
import type { RedisClientType } from "redis";
import type { TokenSet, WebSession } from "./auth-types";
import { getAuthConfig } from "./config";
import { MemorySessionStore, type Clock } from "./memory-session-store";
import { getRedisClient } from "./redis-client";
import type {
  RefreshLockStore,
  SessionStore,
  TokenReplacementResult,
} from "./session-store";

const REPLACE_TOKENS_SCRIPT = `
local raw = redis.call('GET', KEYS[1])
if not raw then return 0 end
local session = cjson.decode(raw)
if session.tokenVersion ~= tonumber(ARGV[1]) then return -1 end
local ttl = tonumber(ARGV[7]) - tonumber(ARGV[6])
if ttl <= 0 then
  redis.call('DEL', KEYS[1])
  return 0
end
session.accessToken = ARGV[2]
session.refreshToken = ARGV[3]
session.accessTokenExpiresAt = tonumber(ARGV[4])
session.refreshTokenExpiresAt = tonumber(ARGV[7])
session.tokenType = ARGV[5]
session.tokenVersion = session.tokenVersion + 1
redis.call('SET', KEYS[1], cjson.encode(session), 'PX', ttl)
return 1
`;

const TOUCH_SCRIPT = `
local raw = redis.call('GET', KEYS[1])
if not raw then return 0 end
local session = cjson.decode(raw)
local ttl = session.refreshTokenExpiresAt - tonumber(ARGV[1])
if ttl <= 0 then
  redis.call('DEL', KEYS[1])
  return 0
end
session.lastSeenAt = tonumber(ARGV[1])
redis.call('SET', KEYS[1], cjson.encode(session), 'PX', ttl)
return 1
`;

const EXTEND_LOCK_SCRIPT = `
if redis.call('GET', KEYS[1]) == ARGV[1] then
  return redis.call('PEXPIRE', KEYS[1], ARGV[2])
end
return 0
`;

const RELEASE_LOCK_SCRIPT = `
if redis.call('GET', KEYS[1]) == ARGV[1] then
  return redis.call('DEL', KEYS[1])
end
return 0
`;

type RedisSessionStoreOptions = {
  keyPrefix?: string;
  clock?: Clock;
};

const systemClock: Clock = { now: () => Date.now() };

export class RedisSessionStore implements SessionStore, RefreshLockStore {
  private readonly keyPrefix: string;
  private readonly clock: Clock;

  constructor(
    private readonly client: RedisClientType,
    options: RedisSessionStoreOptions = {},
  ) {
    this.keyPrefix = options.keyPrefix ?? "";
    this.clock = options.clock ?? systemClock;
  }

  sessionKey(sessionId: string): string {
    return `${this.keyPrefix}web-session:${this.hashSessionId(sessionId)}`;
  }

  lockKey(sessionId: string): string {
    return `${this.keyPrefix}web-session-refresh-lock:${this.hashSessionId(sessionId)}`;
  }

  async create(sessionId: string, session: WebSession): Promise<void> {
    const ttl = session.refreshTokenExpiresAt - this.clock.now();
    if (ttl <= 0) throw new Error("Cannot create an already expired web session");

    const result = await this.client.set(this.sessionKey(sessionId), JSON.stringify(session), {
      PX: ttl,
      NX: true,
    });
    if (result !== "OK") throw new Error("Web session id collision");
  }

  async get(sessionId: string): Promise<WebSession | null> {
    const key = this.sessionKey(sessionId);
    const raw = await this.client.get(key);
    if (!raw) return null;

    const session = JSON.parse(raw) as WebSession;
    if (session.refreshTokenExpiresAt <= this.clock.now()) {
      await this.client.del(key);
      return null;
    }
    return { ...session };
  }

  async replaceTokens(
    sessionId: string,
    expectedVersion: number,
    tokens: TokenSet,
  ): Promise<TokenReplacementResult> {
    const result = Number(
      await this.client.eval(REPLACE_TOKENS_SCRIPT, {
        keys: [this.sessionKey(sessionId)],
        arguments: [
          String(expectedVersion),
          tokens.accessToken,
          tokens.refreshToken,
          String(tokens.accessTokenExpiresAt),
          tokens.tokenType,
          String(this.clock.now()),
          String(tokens.refreshTokenExpiresAt),
        ],
      }),
    );

    if (result === 1) return "updated";
    if (result === -1) return "version-conflict";
    return "missing";
  }

  async touch(sessionId: string): Promise<void> {
    await this.client.eval(TOUCH_SCRIPT, {
      keys: [this.sessionKey(sessionId)],
      arguments: [String(this.clock.now())],
    });
  }

  async delete(sessionId: string): Promise<void> {
    await this.client.sendCommand([
      "DEL",
      this.sessionKey(sessionId),
      this.lockKey(sessionId),
    ]);
  }

  async acquire(sessionId: string, owner: string, leaseMs: number): Promise<boolean> {
    this.requirePositiveLease(leaseMs);
    return (
      (await this.client.set(this.lockKey(sessionId), owner, { PX: leaseMs, NX: true })) ===
      "OK"
    );
  }

  async extend(sessionId: string, owner: string, leaseMs: number): Promise<boolean> {
    this.requirePositiveLease(leaseMs);
    const result = await this.client.eval(EXTEND_LOCK_SCRIPT, {
      keys: [this.lockKey(sessionId)],
      arguments: [owner, String(leaseMs)],
    });
    return Number(result) === 1;
  }

  async release(sessionId: string, owner: string): Promise<boolean> {
    const result = await this.client.eval(RELEASE_LOCK_SCRIPT, {
      keys: [this.lockKey(sessionId)],
      arguments: [owner],
    });
    return Number(result) === 1;
  }

  private hashSessionId(sessionId: string): string {
    return createHash("sha256").update(sessionId).digest("hex");
  }

  private requirePositiveLease(leaseMs: number): void {
    if (!Number.isFinite(leaseMs) || leaseMs <= 0) {
      throw new RangeError("leaseMs must be positive");
    }
  }
}

type CombinedSessionStore = SessionStore & RefreshLockStore;

let singleton: CombinedSessionStore | null = null;

export async function getSessionStore(): Promise<CombinedSessionStore> {
  if (singleton) return singleton;

  const config = getAuthConfig();
  singleton =
    config.sessionStoreDriver === "redis"
      ? new RedisSessionStore(await getRedisClient())
      : new MemorySessionStore();
  return singleton;
}
