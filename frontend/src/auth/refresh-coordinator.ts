import "server-only";

import { randomUUID } from "node:crypto";
import type { WebSession } from "./auth-types";
import type { RefreshLockStore, SessionStore } from "./session-store";

type Options = { lockLeaseMs?: number; waitTimeoutMs?: number; pollMs?: number; sleep?: (ms: number) => Promise<void> };
const delay = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

export class RefreshCoordinator {
  private readonly flights = new Map<string, Promise<WebSession>>();
  private readonly lockLeaseMs: number; private readonly waitTimeoutMs: number; private readonly pollMs: number; private readonly sleep: (ms: number) => Promise<void>;

  constructor(private readonly sessions: SessionStore, private readonly locks: RefreshLockStore, options: Options = {}) {
    this.lockLeaseMs = options.lockLeaseMs ?? 2_000; this.waitTimeoutMs = options.waitTimeoutMs ?? 10_000; this.pollMs = options.pollMs ?? 25; this.sleep = options.sleep ?? delay;
  }

  run(sessionId: string, refresh: (latest: WebSession) => Promise<WebSession>): Promise<WebSession>;
  run(sessionId: string, observedVersion: number, refresh: (latest: WebSession) => Promise<WebSession>): Promise<WebSession>;
  async run(sessionId: string, versionOrRefresh: number | ((latest: WebSession) => Promise<WebSession>), maybeRefresh?: (latest: WebSession) => Promise<WebSession>): Promise<WebSession> {
    const initial = typeof versionOrRefresh === "number" ? null : await this.sessions.get(sessionId);
    if (typeof versionOrRefresh !== "number" && !initial) throw new Error("SESSION_MISSING");
    const observedVersion = typeof versionOrRefresh === "number" ? versionOrRefresh : initial!.tokenVersion;
    const refresh = typeof versionOrRefresh === "number" ? maybeRefresh! : versionOrRefresh;
    const current = this.flights.get(sessionId); if (current) return current;
    const flight = this.distributed(sessionId, observedVersion, refresh).finally(() => { if (this.flights.get(sessionId) === flight) this.flights.delete(sessionId); });
    this.flights.set(sessionId, flight); return flight;
  }

  private async distributed(sessionId: string, observedVersion: number, refresh: (latest: WebSession) => Promise<WebSession>): Promise<WebSession> {
    const owner = randomUUID();
    if (!(await this.locks.acquire(sessionId, owner, this.lockLeaseMs))) return this.waitForNewer(sessionId, observedVersion);
    let timer: ReturnType<typeof setInterval> | undefined;
    try {
      const latest = await this.sessions.get(sessionId);
      if (!latest) throw new Error("SESSION_MISSING");
      if (latest.tokenVersion > observedVersion && latest.refreshTokenExpiresAt > Date.now()) return latest;
      timer = setInterval(() => { void this.locks.extend(sessionId, owner, this.lockLeaseMs); }, Math.max(1, Math.floor(this.lockLeaseMs / 2)));
      return await refresh(latest);
    } finally {
      if (timer) clearInterval(timer);
      await this.locks.release(sessionId, owner);
    }
  }

  private async waitForNewer(sessionId: string, observedVersion: number): Promise<WebSession> {
    const deadline = Date.now() + this.waitTimeoutMs;
    do {
      const latest = await this.sessions.get(sessionId);
      if (!latest) throw new Error("SESSION_MISSING");
      if (latest.tokenVersion > observedVersion) return latest;
      await this.sleep(this.pollMs);
    } while (Date.now() < deadline);
    throw new Error("REFRESH_WAIT_TIMEOUT");
  }
}
