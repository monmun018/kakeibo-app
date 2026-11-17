import "server-only";

import { createHash } from "node:crypto";
import type { RedisClientType } from "redis";
import type { ReauthGrant, TokenSet, WebSession } from "./auth-types";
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

const CREATE_SESSION = `
local expiry = tonumber(ARGV[2])
local time = redis.call('TIME')
local redisNow = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
local now = math.max(redisNow, tonumber(ARGV[3]))
if expiry <= now then
  redis.call('DEL', KEYS[1])
  return 0
end
redis.call('SET', KEYS[1], ARGV[1], 'PXAT', expiry)
return 1
`;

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
if tokens.deviceId ~= nil and tokens.deviceId ~= cjson.null then session.deviceId = tokens.deviceId end
if tokens.trusted ~= nil and tokens.trusted ~= cjson.null then session.trusted = tokens.trusted end
session.tokenVersion = session.tokenVersion + 1
session.pendingRotationId = cjson.null
local expiry = math.min(tokens.idleExpiresAt, tokens.absoluteExpiresAt)
local time = redis.call('TIME')
local redisNow = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
local now = math.max(redisNow, tonumber(ARGV[3]))
if expiry <= now then
  redis.call('DEL', KEYS[1])
else
  redis.call('SET', KEYS[1], cjson.encode(session), 'PXAT', expiry)
end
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
local expiry = math.min(idleExpiry, absoluteExpiry)
local time = redis.call('TIME')
local redisNow = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
local now = math.max(redisNow, tonumber(ARGV[3]))
if expiry <= now then
  redis.call('DEL', KEYS[1])
  return {0, ''}
end
redis.call('SET', KEYS[1], cjson.encode(session), 'PXAT', expiry)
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
if ARGV[3] ~= '' and not tokens.rolledOver and tokens.familyId ~= ARGV[3] then return 3 end
session.accessToken = tokens.accessToken
session.refreshToken = tokens.refreshToken
session.accessTokenExpiresAt = tokens.accessTokenExpiresAt
session.refreshTokenExpiresAt = tokens.refreshTokenExpiresAt
session.familyId = tokens.familyId
session.refreshTokenGeneration = tokens.refreshTokenGeneration
local previousIdleExpiresAt = session.idleExpiresAt or session.refreshTokenExpiresAt
session.idleExpiresAt = tokens.idleExpiresAt
session.absoluteExpiresAt = tokens.absoluteExpiresAt
session.tokenType = tokens.tokenType
if tokens.deviceId ~= nil and tokens.deviceId ~= cjson.null then session.deviceId = tokens.deviceId end
if tokens.trusted ~= nil and tokens.trusted ~= cjson.null then session.trusted = tokens.trusted end
session.tokenVersion = session.tokenVersion + 1
session.pendingRotationId = cjson.null
local expiry = math.min(tokens.idleExpiresAt, tokens.absoluteExpiresAt)
local time = redis.call('TIME')
local redisNow = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
local now = math.max(redisNow, tonumber(ARGV[5]))
if tokens.idleExpiresAt > previousIdleExpiresAt then session.lastSeenAt = now end
if expiry <= now then
  redis.call('DEL', KEYS[1])
else
  redis.call('SET', KEYS[1], cjson.encode(session), 'PXAT', expiry)
end
return 4
`;

const TOUCH_SESSION = `
local value = redis.call('GET', KEYS[1])
if not value then return 0 end
local session = cjson.decode(value)
session.lastSeenAt = tonumber(ARGV[1])
local idleExpiry = session.idleExpiresAt or session.refreshTokenExpiresAt
local absoluteExpiry = session.absoluteExpiresAt or session.refreshTokenExpiresAt
local expiry = math.min(idleExpiry, absoluteExpiry)
local time = redis.call('TIME')
local redisNow = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
local now = math.max(redisNow, tonumber(ARGV[1]))
if expiry <= now then
  redis.call('DEL', KEYS[1])
else
  redis.call('SET', KEYS[1], cjson.encode(session), 'PXAT', expiry)
end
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
  deviceId: session.deviceId ?? null,
  trusted: session.trusted ?? false,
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

  private reauthGrantKey(sessionId: string, grantId: string): string {
    return `web-reauth:${digest(sessionId)}:${grantId}`;
  }

  async create(sessionId: string, session: WebSession): Promise<void> {
    const normalized = normalizeSession(session);
    await this.client.eval(CREATE_SESSION, {
      keys: [this.sessionKey(sessionId)],
      arguments: [JSON.stringify(normalized), String(expiry(normalized)), String(Date.now())],
    });
  }

  async storeReauthGrant(sessionId: string, grant: ReauthGrant): Promise<void> {
    if (grant.expiresAt <= Date.now()) return;
    await this.client.set(this.reauthGrantKey(sessionId, grant.grantId), JSON.stringify(grant), {
      PXAT: grant.expiresAt,
    });
  }

  async consumeReauthGrant(sessionId: string, grantId: string): Promise<ReauthGrant | null> {
    const value = await this.client.getDel(this.reauthGrantKey(sessionId, grantId));
    if (value === null) return null;
    try {
      const parsed = JSON.parse(value) as ReauthGrant;
      if (!parsed || typeof parsed.proofToken !== "string" || parsed.expiresAt <= Date.now()) {
        return null;
      }
      return parsed;
    } catch {
      return null;
    }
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
      arguments: [String(expectedVersion), JSON.stringify(tokens), String(Date.now())],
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
    const result = (await this.client.eval(PREPARE_ROTATION, {
      keys: [this.sessionKey(sessionId)],
      arguments: [String(expectedVersion), proposedId, String(Date.now())],
    })) as [number, string];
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
        String(Date.now()),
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
