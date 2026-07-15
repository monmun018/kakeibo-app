import "server-only";

import type { TokenSet, WebSession } from "./auth-types";
import type { RefreshLockStore, SessionStore } from "./session-store";

export type Clock = { now(): number };

type Lock = {
  owner: string;
  expiresAt: number;
};

const systemClock: Clock = { now: () => Date.now() };

const cloneSession = (session: WebSession): WebSession => ({ ...session });

const validateLease = (leaseMs: number): void => {
  if (!Number.isSafeInteger(leaseMs) || leaseMs <= 0) {
    throw new RangeError("leaseMs must be a positive safe integer");
  }
};

export class MemorySessionStore implements SessionStore, RefreshLockStore {
  private readonly sessions = new Map<string, WebSession>();
  private readonly locks = new Map<string, Lock>();

  constructor(private readonly clock: Clock = systemClock) {}

  async create(sessionId: string, session: WebSession): Promise<void> {
    this.sessions.set(sessionId, cloneSession(session));
  }

  async get(sessionId: string): Promise<WebSession | null> {
    const session = this.sessions.get(sessionId);
    if (!session) return null;
    if (session.refreshTokenExpiresAt <= this.clock.now()) {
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
    if (session.refreshTokenExpiresAt <= this.clock.now()) {
      this.sessions.delete(sessionId);
      return "missing";
    }
    if (session.tokenVersion !== expectedVersion) return "version-conflict";
    this.sessions.set(sessionId, {
      ...session,
      ...tokens,
      tokenVersion: session.tokenVersion + 1,
    });
    return "updated";
  }

  async touch(sessionId: string): Promise<void> {
    const session = this.sessions.get(sessionId);
    if (!session) return;
    const now = this.clock.now();
    if (session.refreshTokenExpiresAt <= now) {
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
