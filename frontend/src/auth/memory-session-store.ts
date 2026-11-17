import "server-only";

import type { ReauthGrant, TokenSet, WebSession } from "./auth-types";
import type {
  CompleteRotationResult,
  PrepareRotationResult,
  RefreshLockStore,
  RotationExpectation,
  SessionStore,
} from "./session-store";

export type Clock = { now(): number };

type Lock = {
  owner: string;
  expiresAt: number;
};

const systemClock: Clock = { now: () => Date.now() };

const normalizeSession = (session: WebSession): WebSession => {
  const { rolledOver: _ignored, ...rest } = session as WebSession & { rolledOver?: unknown };
  void _ignored;
  return {
    ...rest,
    familyId: session.familyId ?? null,
    deviceId: session.deviceId ?? null,
    trusted: session.trusted ?? false,
    refreshTokenGeneration: session.refreshTokenGeneration ?? 0,
    idleExpiresAt: session.idleExpiresAt ?? session.refreshTokenExpiresAt,
    absoluteExpiresAt: session.absoluteExpiresAt ?? session.refreshTokenExpiresAt,
    pendingRotationId: session.pendingRotationId ?? null,
  };
};

const cloneSession = (session: WebSession): WebSession => normalizeSession({ ...session });

const sessionExpiry = (session: WebSession): number =>
  Math.min(session.idleExpiresAt, session.absoluteExpiresAt);

const validateLease = (leaseMs: number): void => {
  if (!Number.isSafeInteger(leaseMs) || leaseMs <= 0) {
    throw new RangeError("leaseMs must be a positive safe integer");
  }
};

export class MemorySessionStore implements SessionStore, RefreshLockStore {
  private readonly sessions = new Map<string, WebSession>();
  private readonly locks = new Map<string, Lock>();
  private readonly reauthGrants = new Map<string, ReauthGrant>();

  constructor(private readonly clock: Clock = systemClock) {}

  async create(sessionId: string, session: WebSession): Promise<void> {
    this.sessions.set(sessionId, normalizeSession(cloneSession(session)));
  }

  async get(sessionId: string): Promise<WebSession | null> {
    const session = this.sessions.get(sessionId);
    if (!session) return null;
    if (sessionExpiry(session) <= this.clock.now()) {
      this.sessions.delete(sessionId);
      return null;
    }
    return cloneSession(session);
  }

  async replaceTokens(
    sessionId: string,
    expectedVersion: number,
    tokens: TokenSet,
  ): Promise<"updated" | "version-conflict" | "missing"> {
    const session = this.sessions.get(sessionId);
    if (!session) return "missing";
    if (sessionExpiry(session) <= this.clock.now()) {
      this.sessions.delete(sessionId);
      return "missing";
    }
    if (session.tokenVersion !== expectedVersion) return "version-conflict";
    this.sessions.set(
      sessionId,
      normalizeSession({
        ...session,
        ...tokens,
        tokenVersion: session.tokenVersion + 1,
        pendingRotationId: null,
      }),
    );
    return "updated";
  }

  async prepareRotation(
    sessionId: string,
    expectedVersion: number,
    proposedId: string,
  ): Promise<PrepareRotationResult> {
    const session = this.sessions.get(sessionId);
    if (!session || sessionExpiry(session) <= this.clock.now()) {
      this.sessions.delete(sessionId);
      return { status: "missing" };
    }
    if (session.tokenVersion !== expectedVersion) return { status: "version-conflict" };
    const rotationRequestId = session.pendingRotationId ?? proposedId;
    this.sessions.set(sessionId, { ...session, pendingRotationId: rotationRequestId });
    return { status: "prepared", rotationRequestId };
  }

  async completeRotation(
    sessionId: string,
    expectation: RotationExpectation,
    tokens: TokenSet,
  ): Promise<CompleteRotationResult> {
    const session = this.sessions.get(sessionId);
    if (!session || sessionExpiry(session) <= this.clock.now()) {
      this.sessions.delete(sessionId);
      return "missing";
    }
    if (session.tokenVersion !== expectation.expectedVersion) return "version-conflict";
    if (session.pendingRotationId !== expectation.pendingRotationId) return "pending-conflict";
    if (session.familyId !== expectation.expectedFamilyId) return "family-conflict";
    if (!tokens.rolledOver && expectation.expectedFamilyId !== null && tokens.familyId !== expectation.expectedFamilyId) {
      return "family-conflict";
    }
    this.sessions.set(
      sessionId,
      normalizeSession({
        ...session,
        ...tokens,
        deviceId: tokens.deviceId ?? session.deviceId ?? null,
        trusted: tokens.trusted ?? session.trusted ?? false,
        lastSeenAt: tokens.idleExpiresAt > session.idleExpiresAt ? this.clock.now() : session.lastSeenAt,
        tokenVersion: session.tokenVersion + 1,
        pendingRotationId: null,
      }),
    );
    return "updated";
  }

  async touch(sessionId: string): Promise<void> {
    const session = this.sessions.get(sessionId);
    if (!session) return;
    const now = this.clock.now();
    if (sessionExpiry(session) <= now) {
      this.sessions.delete(sessionId);
      return;
    }
    this.sessions.set(sessionId, {
      ...session,
      lastSeenAt: now,
    });
  }

  async delete(sessionId: string): Promise<void> {
    this.sessions.delete(sessionId);
    const prefix = `${sessionId}:`;
    for (const key of this.reauthGrants.keys()) {
      if (key.startsWith(prefix)) {
        this.reauthGrants.delete(key);
      }
    }
  }

  async storeReauthGrant(sessionId: string, grant: ReauthGrant): Promise<void> {
    if (grant.expiresAt <= this.clock.now()) return;
    this.reauthGrants.set(`${sessionId}:${grant.grantId}`, { ...grant });
  }

  async consumeReauthGrant(sessionId: string, grantId: string): Promise<ReauthGrant | null> {
    const key = `${sessionId}:${grantId}`;
    const grant = this.reauthGrants.get(key);
    this.reauthGrants.delete(key);
    if (!grant || grant.expiresAt <= this.clock.now()) return null;
    return { ...grant };
  }

  async acquire(sessionId: string, owner: string, leaseMs: number): Promise<boolean> {
    validateLease(leaseMs);
    const current = this.liveLock(sessionId);
    if (current) return false;
    this.locks.set(sessionId, { owner, expiresAt: this.clock.now() + leaseMs });
    return true;
  }

  async extend(sessionId: string, owner: string, leaseMs: number): Promise<boolean> {
    validateLease(leaseMs);
    const current = this.liveLock(sessionId);
    if (!current || current.owner !== owner) return false;
    this.locks.set(sessionId, { owner, expiresAt: this.clock.now() + leaseMs });
    return true;
  }

  async release(sessionId: string, owner: string): Promise<boolean> {
    const current = this.liveLock(sessionId);
    if (!current || current.owner !== owner) return false;
    this.locks.delete(sessionId);
    return true;
  }

  private liveLock(sessionId: string): Lock | null {
    const lock = this.locks.get(sessionId);
    if (!lock) return null;
    if (lock.expiresAt <= this.clock.now()) {
      this.locks.delete(sessionId);
      return null;
    }
    return lock;
  }
}
