import "server-only";

import { randomUUID } from "node:crypto";
import type { TokenSet, WebSession } from "./auth-types";
import type { RefreshLockStore, SessionStore } from "./session-store";

export class SessionNotFoundError extends Error {
  constructor() {
    super("Web session is missing or expired");
    this.name = "SessionNotFoundError";
  }
}

export class RefreshLockTimeoutError extends Error {
  constructor() {
    super("Timed out waiting for a concurrent token refresh");
    this.name = "RefreshLockTimeoutError";
  }
}

type RefreshCoordinatorOptions = {
  lockLeaseMs?: number;
  waitTimeoutMs?: number;
  pollIntervalMs?: number;
  sleep?: (milliseconds: number) => Promise<void>;
};

type RefreshOperation = (current: WebSession) => Promise<TokenSet>;

const delay = (milliseconds: number) =>
  new Promise<void>((resolve) => setTimeout(resolve, milliseconds));

export class RefreshCoordinator {
  private readonly flights = new Map<string, Promise<WebSession>>();
  private readonly lockLeaseMs: number;
  private readonly waitTimeoutMs: number;
  private readonly pollIntervalMs: number;
  private readonly sleep: (milliseconds: number) => Promise<void>;

  constructor(
    private readonly sessions: SessionStore,
    private readonly locks: RefreshLockStore,
    options: RefreshCoordinatorOptions = {},
  ) {
    this.lockLeaseMs = options.lockLeaseMs ?? 10_000;
    this.waitTimeoutMs = options.waitTimeoutMs ?? 10_000;
    this.pollIntervalMs = options.pollIntervalMs ?? 50;
    this.sleep = options.sleep ?? delay;
  }

  async run(sessionId: string, refresh: RefreshOperation): Promise<WebSession> {
    const currentFlight = this.flights.get(sessionId);
    if (currentFlight) return currentFlight;

    const observed = await this.sessions.get(sessionId);
    if (!observed) throw new SessionNotFoundError();

    const flightAfterRead = this.flights.get(sessionId);
    if (flightAfterRead) return flightAfterRead;

    const flight = this.runDistributed(sessionId, observed, refresh).finally(() => {
      if (this.flights.get(sessionId) === flight) this.flights.delete(sessionId);
    });
    this.flights.set(sessionId, flight);
    return flight;
  }

  private async runDistributed(
    sessionId: string,
    observed: WebSession,
    refresh: RefreshOperation,
  ): Promise<WebSession> {
    const owner = randomUUID();
    const acquired = await this.locks.acquire(sessionId, owner, this.lockLeaseMs);
    if (!acquired) return this.waitForNewerSession(sessionId, observed.tokenVersion);

    try {
      const latest = await this.sessions.get(sessionId);
      if (!latest) throw new SessionNotFoundError();
      if (latest.tokenVersion > observed.tokenVersion) return latest;

      const tokens = await this.refreshWithLease(sessionId, owner, latest, refresh);
      const replacement = await this.sessions.replaceTokens(
        sessionId,
        latest.tokenVersion,
        tokens,
      );
      if (replacement === "missing") throw new SessionNotFoundError();

      const updated = await this.sessions.get(sessionId);
      if (!updated) throw new SessionNotFoundError();
      return updated;
    } finally {
      await this.locks.release(sessionId, owner);
    }
  }

  private async refreshWithLease(
    sessionId: string,
    owner: string,
    current: WebSession,
    refresh: RefreshOperation,
  ): Promise<TokenSet> {
    const timer = setInterval(() => {
      void this.locks.extend(sessionId, owner, this.lockLeaseMs).catch(() => undefined);
    }, Math.max(100, Math.floor(this.lockLeaseMs / 2)));
    timer.unref?.();
    try {
      return await refresh(current);
    } finally {
      clearInterval(timer);
    }
  }

  private async waitForNewerSession(
    sessionId: string,
    observedVersion: number,
  ): Promise<WebSession> {
    const attempts = Math.max(1, Math.ceil(this.waitTimeoutMs / this.pollIntervalMs));
    for (let attempt = 0; attempt < attempts; attempt += 1) {
      const session = await this.sessions.get(sessionId);
      if (!session) throw new SessionNotFoundError();
      if (session.tokenVersion > observedVersion) return session;
      await this.sleep(this.pollIntervalMs);
    }
    throw new RefreshLockTimeoutError();
  }
}
