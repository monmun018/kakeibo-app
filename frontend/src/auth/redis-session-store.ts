import "server-only";

import { createHash } from "node:crypto";
import type { RedisClientType } from "redis";
import type { TokenSet, WebSession } from "./auth-types";
import { readAuthConfig } from "./config";
import { MemorySessionStore } from "./memory-session-store";
import { getRedisClient } from "./redis-client";
import type {
  CompleteRotationResult,
  PrepareRotationResult,
  RefreshLockStore,
  RotationExpectation,
  SessionStore,
} from "./session-store";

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
session.familyId = tokens.familyId
session.refreshTokenGeneration = tokens.refreshTokenGeneration
session.idleExpiresAt = tokens.idleExpiresAt
session.absoluteExpiresAt = tokens.absoluteExpiresAt
session.tokenType = tokens.tokenType
session.tokenVersion = session.tokenVersion + 1
session.pendingRotationId = cjson.null
redis.call('SET', KEYS[1], cjson.encode(session), 'PXAT', math.min(tokens.idleExpiresAt, tokens.absoluteExpiresAt))
return 2
`;

const PREPARE_ROTATION = `
local value = redis.call('GET', KEYS[1])
if not value then return {0, ''} end
local session = cjson.decode(value)
if session.tokenVersion ~= tonumber(ARGV[1]) then return {1, ''} end
local pending = session.pendingRotationId
if pending == nil or pending == cjson.null then
  pending = ARGV[2]
  session.pendingRotationId = pending
end
local idleExpiry = session.idleExpiresAt or session.refreshTokenExpiresAt
local absoluteExpiry = session.absoluteExpiresAt or session.refreshTokenExpiresAt
redis.call('SET', KEYS[1], cjson.encode(session), 'PXAT', math.min(idleExpiry, absoluteExpiry))
return {2, pending}
`;

const COMPLETE_ROTATION = `
local value = redis.call('GET', KEYS[1])
if not value then return 0 end
local session = cjson.decode(value)
if session.tokenVersion ~= tonumber(ARGV[1]) then return 1 end
local pending = session.pendingRotationId
if pending == nil or pending == cjson.null or pending ~= ARGV[2] then return 2 end
local currentFamily = session.familyId
if currentFamily == nil or currentFamily == cjson.null then currentFamily = '' end
if currentFamily ~= ARGV[3] then return 3 end
local tokens = cjson.decode(ARGV[4])
if ARGV[3] ~= '' and tokens.familyId ~= ARGV[3] then return 3 end
session.accessToken = tokens.accessToken
session.refreshToken = tokens.refreshToken
session.accessTokenExpiresAt = tokens.accessTokenExpiresAt
session.refreshTokenExpiresAt = tokens.refreshTokenExpiresAt
session.familyId = tokens.familyId
session.refreshTokenGeneration = tokens.refreshTokenGeneration
session.idleExpiresAt = tokens.idleExpiresAt
session.absoluteExpiresAt = tokens.absoluteExpiresAt
session.tokenType = tokens.tokenType
session.tokenVersion = session.tokenVersion + 1
session.pendingRotationId = cjson.null
redis.call('SET', KEYS[1], cjson.encode(session), 'PXAT', math.min(tokens.idleExpiresAt, tokens.absoluteExpiresAt))
return 4
`;

const TOUCH_SESSION = `
local value = redis.call('GET', KEYS[1])
if not value then return 0 end
local session = cjson.decode(value)
session.lastSeenAt = tonumber(ARGV[1])
local idleExpiry = session.idleExpiresAt or session.refreshTokenExpiresAt
local absoluteExpiry = session.absoluteExpiresAt or session.refreshTokenExpiresAt
redis.call('SET', KEYS[1], cjson.encode(session), 'PXAT', math.min(idleExpiry, absoluteExpiry))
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

const normalizeSession = (session: WebSession): WebSession => ({
  ...session,
  familyId: session.familyId ?? null,
  refreshTokenGeneration: session.refreshTokenGeneration ?? 0,
  idleExpiresAt: session.idleExpiresAt ?? session.refreshTokenExpiresAt,
  absoluteExpiresAt: session.absoluteExpiresAt ?? session.refreshTokenExpiresAt,
  pendingRotationId: session.pendingRotationId ?? null,
});

const expiry = (session: WebSession | TokenSet): number =>
  Math.min(session.idleExpiresAt, session.absoluteExpiresAt);

export class RedisSessionStore implements SessionStore, RefreshLockStore {
  constructor(private readonly client: RedisClientType) {}

  private sessionKey(sessionId: string): string {
    return `web-session:${digest(sessionId)}`;
  }

  private lockKey(sessionId: string): string {
    return `web-session-lock:${digest(sessionId)}`;
  }

  async create(sessionId: string, session: WebSession): Promise<void> {
    const normalized = normalizeSession(session);
    await this.client.set(this.sessionKey(sessionId), JSON.stringify(normalized), {
      PXAT: expiry(normalized),
    });
  }

  async get(sessionId: string): Promise<WebSession | null> {
    const value = await this.client.get(this.sessionKey(sessionId));
    return value === null ? null : normalizeSession(JSON.parse(value) as WebSession);
  }

  async replaceTokens(
    sessionId: string,
    expectedVersion: number,
    tokens: TokenSet,
  ): Promise<"updated" | "version-conflict" | "missing"> {
    const result = await this.client.eval(REPLACE_TOKENS, {
      keys: [this.sessionKey(sessionId)],
      arguments: [String(expectedVersion), JSON.stringify(tokens)],
    });
    if (result === 2) return "updated";
    if (result === 1) return "version-conflict";
    return "missing";
  }

  async prepareRotation(
    sessionId: string,
    expectedVersion: number,
    proposedId: string,
  ): Promise<PrepareRotationResult> {
    const result = await this.client.eval(PREPARE_ROTATION, {
      keys: [this.sessionKey(sessionId)],
      arguments: [String(expectedVersion), proposedId],
    }) as [number, string];
    if (Number(result[0]) === 2) {
      return { status: "prepared", rotationRequestId: String(result[1]) };
    }
    if (Number(result[0]) === 1) return { status: "version-conflict" };
    return { status: "missing" };
  }

  async completeRotation(
    sessionId: string,
    expectation: RotationExpectation,
    tokens: TokenSet,
  ): Promise<CompleteRotationResult> {
    const result = await this.client.eval(COMPLETE_ROTATION, {
      keys: [this.sessionKey(sessionId)],
      arguments: [
        String(expectation.expectedVersion),
        expectation.pendingRotationId,
        expectation.expectedFamilyId ?? "",
        JSON.stringify(tokens),
      ],
    });
    if (result === 4) return "updated";
    if (result === 3) return "family-conflict";
    if (result === 2) return "pending-conflict";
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
