import "server-only";

import { createHash } from "node:crypto";
import type { RedisClientType } from "redis";
import type { TokenSet, WebSession } from "./auth-types";
import { readAuthConfig } from "./config";
import { MemorySessionStore } from "./memory-session-store";
import { getRedisClient } from "./redis-client";
import type { RefreshLockStore, SessionStore } from "./session-store";

const REPLACE_TOKENS = `
local value = redis.call('GET', KEYS[1])
if not value then return 0 end
local session = cjson.decode(value)
if session.tokenVersion ~= tonumber(ARGV[1]) then return 1 end
local tokens = cjson.decode(ARGV[2])
session.accessToken = tokens.accessToken
session.refreshToken = tokens.refreshToken
session.accessTokenExpiresAt = tokens.accessTokenExpiresAt
session.refreshTokenExpiresAt = tokens.refreshTokenExpiresAt
session.tokenType = tokens.tokenType
session.tokenVersion = session.tokenVersion + 1
local ttl = tokens.refreshTokenExpiresAt - tonumber(ARGV[3])
if ttl <= 0 then
  redis.call('DEL', KEYS[1])
  return 0
end
redis.call('PSETEX', KEYS[1], ttl, cjson.encode(session))
return 2
`;

const TOUCH_SESSION = `
local value = redis.call('GET', KEYS[1])
if not value then return 0 end
local session = cjson.decode(value)
local ttl = session.refreshTokenExpiresAt - tonumber(ARGV[1])
if ttl <= 0 then
  redis.call('DEL', KEYS[1])
  return 0
end
session.lastSeenAt = tonumber(ARGV[1])
redis.call('PSETEX', KEYS[1], ttl, cjson.encode(session))
return 1
`;

const EXTEND_LOCK = `
if redis.call('GET', KEYS[1]) == ARGV[1] then
  return redis.call('PEXPIRE', KEYS[1], ARGV[2])
end
return 0
`;

const RELEASE_LOCK = `
if redis.call('GET', KEYS[1]) == ARGV[1] then
  return redis.call('DEL', KEYS[1])
end
return 0
`;

const digest = (sessionId: string): string => createHash("sha256").update(sessionId).digest("hex");

const validateLease = (leaseMs: number): void => {
  if (!Number.isSafeInteger(leaseMs) || leaseMs <= 0) {
    throw new RangeError("leaseMs must be a positive safe integer");
  }
};

export class RedisSessionStore implements SessionStore, RefreshLockStore {
  constructor(private readonly client: RedisClientType) {}

  private sessionKey(sessionId: string): string {
    return `web-session:${digest(sessionId)}`;
  }

  private lockKey(sessionId: string): string {
    return `web-session-lock:${digest(sessionId)}`;
  }

  async create(sessionId: string, session: WebSession): Promise<void> {
    const ttl = session.refreshTokenExpiresAt - Date.now();
    const key = this.sessionKey(sessionId);
    if (ttl <= 0) {
      await this.client.del(key);
      return;
    }
    await this.client.set(key, JSON.stringify(session), { PX: ttl });
  }

  async get(sessionId: string): Promise<WebSession | null> {
    const value = await this.client.get(this.sessionKey(sessionId));
    return value === null ? null : (JSON.parse(value) as WebSession);
  }

  async replaceTokens(
    sessionId: string,
    expectedVersion: number,
    tokens: TokenSet,
  ): Promise<"updated" | "version-conflict" | "missing"> {
    const result = await this.client.eval(REPLACE_TOKENS, {
      keys: [this.sessionKey(sessionId)],
      arguments: [String(expectedVersion), JSON.stringify(tokens), String(Date.now())],
    });
    if (result === 2) return "updated";
    if (result === 1) return "version-conflict";
    return "missing";
  }

  async touch(sessionId: string): Promise<void> {
    await this.client.eval(TOUCH_SESSION, {
      keys: [this.sessionKey(sessionId)],
      arguments: [String(Date.now())],
    });
  }

  async delete(sessionId: string): Promise<void> {
    await this.client.del(this.sessionKey(sessionId));
  }

  async acquire(sessionId: string, owner: string, leaseMs: number): Promise<boolean> {
    validateLease(leaseMs);
    return (
      (await this.client.set(this.lockKey(sessionId), owner, {
        NX: true,
        PX: leaseMs,
      })) === "OK"
    );
  }

  async extend(sessionId: string, owner: string, leaseMs: number): Promise<boolean> {
    validateLease(leaseMs);
    return (
      (await this.client.eval(EXTEND_LOCK, {
        keys: [this.lockKey(sessionId)],
        arguments: [owner, String(leaseMs)],
      })) === 1
    );
  }

  async release(sessionId: string, owner: string): Promise<boolean> {
    return (
      (await this.client.eval(RELEASE_LOCK, {
        keys: [this.lockKey(sessionId)],
        arguments: [owner],
      })) === 1
    );
  }
}

export async function getSessionStore(): Promise<SessionStore & RefreshLockStore> {
  const config = readAuthConfig();
  if (config.sessionStoreDriver === "memory") return new MemorySessionStore();
  return new RedisSessionStore(await getRedisClient(config.redisUrl!));
}
