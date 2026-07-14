import "server-only";

import type { TokenSet, WebSession } from "./auth-types";
import type {
  RefreshLockStore,
  SessionStore,
  TokenReplacementResult,
} from "./session-store";

export type Clock = {
  now(): number;
};

type Lock = {
  owner: string;
  expiresAt: number;
};

const systemClock: Clock = { now: () => Date.now() };

function cloneSession(session: WebSession): WebSession {
  return { ...session };
}

export class MemorySessionStore implements SessionStore, RefreshLockStore {
  private readonly sessions = new Map<string, WebSession>();
  private readonly locks = new Map<string, Lock>();

  constructor(private readonly clock: Clock = systemClock) {}

  async create(sessionId: string, session: WebSession): Promise<void> {
    this.sessions.set(sessionId, cloneSession(session));
  }

  async get(sessionId: string): Promise<WebSession | null> {
    const session = this.activeSession(sessionId);
    return session ? cloneSession(session) : null;
  }

  async replaceTokens(
    sessionId: string,
    expectedVersion: number,
    tokens: TokenSet,
  ): Promise<TokenReplacementResult> {
    const session = this.activeSession(sessionId);
    if (!session) return "missing";
    if (session.tokenVersion !== expectedVersion) return "version-conflict";

    this.sessions.set(sessionId, {
      ...session,
      ...tokens,
      tokenVersion: session.tokenVersion + 1,
    });
    return "updated";
  }

  async touch(sessionId: string): Promise<void> {
    const session = this.activeSession(sessionId);
    if (session) session.lastSeenAt = this.clock.now();
  }

  async delete(sessionId: string): Promise<void> {
    this.sessions.delete(sessionId);
    this.locks.delete(sessionId);
  }

  async acquire(sessionId: string, owner: string, leaseMs: number): Promise<boolean> {
    this.requirePositiveLease(leaseMs);
    const lock = this.activeLock(sessionId);
    if (lock) return false;

    this.locks.set(sessionId, { owner, expiresAt: this.clock.now() + leaseMs });
    return true;
  }

  async extend(sessionId: string, owner: string, leaseMs: number): Promise<boolean> {
    this.requirePositiveLease(leaseMs);
    const lock = this.activeLock(sessionId);
    if (!lock || lock.owner !== owner) return false;

    lock.expiresAt = this.clock.now() + leaseMs;
    return true;
  }

  async release(sessionId: string, owner: string): Promise<boolean> {
    const lock = this.activeLock(sessionId);
    if (!lock || lock.owner !== owner) return false;

    this.locks.delete(sessionId);
    return true;
  }

  private activeSession(sessionId: string): WebSession | null {
    const session = this.sessions.get(sessionId);
    if (!session) return null;
    if (session.refreshTokenExpiresAt <= this.clock.now()) {
      this.sessions.delete(sessionId);
      this.locks.delete(sessionId);
      return null;
    }
    return session;
  }

  private activeLock(sessionId: string): Lock | null {
    const lock = this.locks.get(sessionId);
    if (!lock) return null;
    if (lock.expiresAt <= this.clock.now()) {
      this.locks.delete(sessionId);
      return null;
    }
    return lock;
  }

  private requirePositiveLease(leaseMs: number): void {
    if (!Number.isFinite(leaseMs) || leaseMs <= 0) {
      throw new RangeError("leaseMs must be positive");
    }
  }
}
