import "server-only";

import { randomUUID } from "node:crypto";
import type { WebSession } from "./auth-types";
import type { RefreshLockStore, SessionStore } from "./session-store";

export class RefreshInfrastructureError extends Error {
  constructor(cause?: unknown) {
    super("REFRESH_INFRASTRUCTURE_FAILURE", { cause });
  }
}

export class RefreshSessionMissingError extends Error {
  constructor() {
    super("REFRESH_SESSION_MISSING");
  }
}

type Options = {
  lockLeaseMs?: number;
  waitTimeoutMs?: number;
  pollMs?: number;
  sleep?: (ms: number) => Promise<void>;
  now?: () => number;
};
const delay = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

export class RefreshCoordinator {
  private readonly flights = new Map<string, Promise<WebSession>>();
  private readonly lockLeaseMs;
  private readonly waitTimeoutMs;
  private readonly pollMs;
  private readonly sleep;
  private readonly now;
  constructor(
    private readonly sessions: SessionStore,
    private readonly locks: RefreshLockStore,
    options: Options = {},
  ) {
    this.lockLeaseMs = options.lockLeaseMs ?? 2_000;
    this.waitTimeoutMs = options.waitTimeoutMs ?? 10_000;
    this.pollMs = options.pollMs ?? 25;
    this.sleep = options.sleep ?? delay;
    this.now = options.now ?? Date.now;
  }

  run(
    sessionId: string,
    refresh: (latest: WebSession, signal: AbortSignal) => Promise<WebSession>,
  ): Promise<WebSession>;
  run(
    sessionId: string,
    observedVersion: number,
    refresh: (latest: WebSession, signal: AbortSignal) => Promise<WebSession>,
  ): Promise<WebSession>;
  async run(
    sessionId: string,
    versionOrRefresh: number | ((latest: WebSession, signal: AbortSignal) => Promise<WebSession>),
    maybeRefresh?: (latest: WebSession, signal: AbortSignal) => Promise<WebSession>,
  ): Promise<WebSession> {
    let observedVersion: number;
    try {
      const initial = typeof versionOrRefresh === "number" ? null : await this.sessions.get(sessionId);
      if (typeof versionOrRefresh !== "number" && !initial) throw new RefreshSessionMissingError();
      observedVersion = typeof versionOrRefresh === "number" ? versionOrRefresh : initial!.tokenVersion;
    } catch (error) {
      throw this.infrastructure(error);
    }
    const refresh = typeof versionOrRefresh === "number" ? maybeRefresh! : versionOrRefresh;
    const current = this.flights.get(sessionId);
    if (current) return current;
    const flight = this.distributed(sessionId, observedVersion, refresh).finally(() => {
      if (this.flights.get(sessionId) === flight) this.flights.delete(sessionId);
    });
    this.flights.set(sessionId, flight);
    return flight;
  }

  private async distributed(
    sessionId: string,
    observedVersion: number,
    refresh: (latest: WebSession, signal: AbortSignal) => Promise<WebSession>,
  ): Promise<WebSession> {
    const owner = randomUUID();
    let acquired: boolean;
    try {
      acquired = await this.locks.acquire(sessionId, owner, this.lockLeaseMs);
    } catch (error) {
      throw this.infrastructure(error);
    }
    if (!acquired) return await this.waitForNewer(sessionId, observedVersion, refresh);
    return await this.refreshAsOwner(sessionId, owner, observedVersion, refresh);
  }

  private async refreshAsOwner(
    sessionId: string,
    owner: string,
    observedVersion: number,
    refresh: (latest: WebSession, signal: AbortSignal) => Promise<WebSession>,
  ): Promise<WebSession> {
    let primary: unknown;
    try {
      const latest = await this.readSession(sessionId);
      if (this.isNewerUsable(latest, observedVersion)) return latest;
      return await this.refreshWhileOwned(sessionId, owner, latest, refresh);
    } catch (error) {
      primary = error;
      throw error;
    } finally {
      try {
        if (!(await this.locks.release(sessionId, owner))) throw new Error("REFRESH_LOCK_RELEASE_LOST");
      } catch (error) {
        if (!primary) throw this.infrastructure(error);
      }
    }
  }

  private async refreshWhileOwned(
    sessionId: string,
    owner: string,
    latest: WebSession,
    refresh: (latest: WebSession, signal: AbortSignal) => Promise<WebSession>,
  ): Promise<WebSession> {
    const controller = new AbortController();
    let timer: ReturnType<typeof setInterval> | undefined;
    let rejectExtension!: (error: unknown) => void;
    const extensionFailure = new Promise<never>((_, reject) => {
      rejectExtension = reject;
    });
    let extending = false;
    timer = setInterval(
      () => {
        if (extending) return;
        extending = true;
        void this.locks
          .extend(sessionId, owner, this.lockLeaseMs)
          .then((owned) => {
            if (!owned) throw new Error("REFRESH_LOCK_OWNERSHIP_LOST");
          })
          .catch((error) => {
            controller.abort(error);
            rejectExtension(this.infrastructure(error));
          })
          .finally(() => {
            extending = false;
          });
      },
      Math.max(1, Math.floor(this.lockLeaseMs / 2)),
    );
    try {
      return await Promise.race([refresh(latest, controller.signal), extensionFailure]);
    } finally {
      if (timer) clearInterval(timer);
      controller.abort();
    }
  }

  private async waitForNewer(
    sessionId: string,
    observedVersion: number,
    refresh: (latest: WebSession, signal: AbortSignal) => Promise<WebSession>,
  ): Promise<WebSession> {
    const deadline = this.now() + this.waitTimeoutMs;
    while (true) {
      const latest = await this.readSession(sessionId);
      if (this.isNewerUsable(latest, observedVersion)) return latest;
      const remaining = deadline - this.now();
      if (remaining <= 0) break;
      try {
        await this.sleep(Math.min(this.pollMs, remaining));
      } catch (error) {
        throw this.infrastructure(error);
      }
    }
    const final = await this.readSession(sessionId);
    if (this.isNewerUsable(final, observedVersion)) return final;

    const retryOwner = randomUUID();
    let acquired: boolean;
    try {
      acquired = await this.locks.acquire(sessionId, retryOwner, this.lockLeaseMs);
    } catch (error) {
      throw this.infrastructure(error);
    }
    if (acquired) return this.refreshAsOwner(sessionId, retryOwner, observedVersion, refresh);

    const afterRetry = await this.readSession(sessionId);
    if (this.isNewerUsable(afterRetry, observedVersion)) return afterRetry;
    throw this.infrastructure(new Error("REFRESH_WAIT_TIMEOUT"));
  }
  private async readSession(sessionId: string): Promise<WebSession> {
    let latest: WebSession | null;
    try {
      latest = await this.sessions.get(sessionId);
    } catch (error) {
      throw this.infrastructure(error);
    }
    if (!latest) throw new RefreshSessionMissingError();
    return latest;
  }
  private isNewerUsable(session: WebSession, observedVersion: number): boolean {
    const now = this.now();
    return (
      session.tokenVersion > observedVersion &&
      session.accessTokenExpiresAt > now &&
      session.refreshTokenExpiresAt > now
    );
  }
  private infrastructure(error: unknown) {
    return error instanceof RefreshInfrastructureError || error instanceof RefreshSessionMissingError
      ? error
      : new RefreshInfrastructureError(error);
  }
}
