import "server-only";

import { randomUUID } from "node:crypto";
import type { TokenSet, WebSession } from "./auth-types";
import type { SessionStore, RefreshLockStore } from "./session-store";
import {
  RefreshCoordinator,
  RefreshInfrastructureError,
  RefreshSessionMissingError,
} from "./refresh-coordinator";
import { getSessionStore } from "./redis-session-store";
import { readAuthConfig, refreshLockLeaseMs } from "./config";

export class InvalidRefreshError extends Error {
  constructor() {
    super("INVALID_REFRESH");
  }
}
export class RefreshUnavailableError extends RefreshInfrastructureError {
  constructor(cause?: unknown) {
    super(cause);
  }
}
type Fetch = typeof fetch;
export type RefreshPurpose = "foreground" | "background";

const FOREGROUND_REFRESH_INTERVAL_MS = 15 * 60_000;
type Options = {
  backendUrl: string;
  bffSecret: string;
  refreshTimeoutMs: number;
  skewMs?: number;
  idleSkewMs?: number;
  rolloverWindowMs?: number;
  now?: () => number;
  fetcher?: Fetch;
  coordinator?: RefreshCoordinator;
};
export type AccessTokenSnapshot = {
  accessToken: string;
  tokenVersion: number;
};
export type AccessTokenSessionSnapshot = {
  snapshot: AccessTokenSnapshot;
  deviceId: string | null;
  trusted: boolean;
  familyId: string | null;
  idleExpiresAt: number;
  absoluteExpiresAt: number;
};
export type AccessTokenRequest = {
  forceRefresh?: boolean;
  observedVersion?: number;
  purpose?: RefreshPurpose;
};

const TERMINAL_GRANT_CODES = new Set([
  "invalid_grant",
  "family_revoked",
  "token_reuse_detected",
  "session_idle_expired",
  "session_absolute_expired",
  "idempotency_replay_expired",
  "rotation_conflict",
]);
const MAX_ERROR_BODY_BYTES = 4_096;

export class TokenService {
  private readonly now;
  private readonly fetcher;
  private readonly skewMs;
  private readonly idleSkewMs;
  private readonly rolloverWindowMs;
  private readonly coordinator;
  constructor(
    private readonly sessions: SessionStore,
    locks: RefreshLockStore,
    private readonly options: Options,
  ) {
    this.now = options.now ?? Date.now;
    this.fetcher = options.fetcher ?? fetch;
    this.skewMs = options.skewMs ?? 60_000;
    this.idleSkewMs = options.idleSkewMs ?? this.skewMs;
    this.rolloverWindowMs = options.rolloverWindowMs ?? 2_592_000_000;
    this.coordinator =
      options.coordinator ??
      new RefreshCoordinator(sessions, locks, {
        now: this.now,
        lockLeaseMs: refreshLockLeaseMs(options.refreshTimeoutMs),
        waitTimeoutMs: options.refreshTimeoutMs,
      });
  }
  async getValidAccessToken(
    sessionId: string,
    request: AccessTokenRequest = {},
  ): Promise<AccessTokenSnapshot> {
    const resolved = await this.getValidAccessTokenWithSession(sessionId, request);
    return resolved.snapshot;
  }
  async getValidAccessTokenWithSession(
    sessionId: string,
    request: AccessTokenRequest = {},
  ): Promise<AccessTokenSessionSnapshot> {
    let session: WebSession | null;
    try {
      session = await this.sessions.get(sessionId);
    } catch (error) {
      throw new RefreshUnavailableError(error);
    }
    if (!session) throw new InvalidRefreshError();
    const purpose: RefreshPurpose = request.purpose ?? "background";
    const now = this.now();
    const needsAccessRefresh = session.accessTokenExpiresAt <= now + this.skewMs;
    const needsWindowRefresh = purpose === "foreground" && this.needsForegroundWindowRefresh(session, now);
    if (!request.forceRefresh && !needsAccessRefresh && !needsWindowRefresh) {
      return this.sessionSnapshot(session);
    }
    const observedVersion =
      request.forceRefresh && request.observedVersion !== undefined
        ? request.observedVersion
        : session.tokenVersion;
    try {
      let updated = await this.coordinator.run(sessionId, observedVersion, (latest, signal) =>
        this.refresh(sessionId, latest, signal, purpose),
      );
      // A background rotation may win the lock or have a replay pending after a timeout.
      if (
        purpose === "foreground" &&
        updated.idleExpiresAt <= session.idleExpiresAt &&
        this.needsForegroundWindowRefresh(updated, this.now())
      ) {
        updated = await this.coordinator.run(sessionId, updated.tokenVersion, (latest, signal) =>
          this.refresh(sessionId, latest, signal, purpose),
        );
      }
      return this.sessionSnapshot(updated);
    } catch (error) {
      if (error instanceof RefreshSessionMissingError) throw new InvalidRefreshError();
      if (error instanceof InvalidRefreshError || error instanceof RefreshInfrastructureError) throw error;
      throw new RefreshUnavailableError(error);
    }
  }
  private needsForegroundWindowRefresh(session: WebSession, now: number): boolean {
    const canExtendIdle = session.idleExpiresAt < session.absoluteExpiresAt;
    const idleRefreshDue = canExtendIdle && (
      session.idleExpiresAt <= now + this.idleSkewMs ||
      now - session.lastSeenAt >= FOREGROUND_REFRESH_INTERVAL_MS
    );
    const inRolloverWindow = Boolean(session.trusted) && session.absoluteExpiresAt - now <= this.rolloverWindowMs;
    return idleRefreshDue || inRolloverWindow;
  }
  private async refresh(
    sessionId: string,
    current: WebSession,
    ownershipSignal: AbortSignal,
    purpose: RefreshPurpose,
  ): Promise<WebSession> {
    let prepared: Awaited<ReturnType<SessionStore["prepareRotation"]>>;
    try {
      prepared = await this.sessions.prepareRotation(sessionId, current.tokenVersion, randomUUID());
    } catch (error) {
      throw new RefreshUnavailableError(error);
    }
    if (prepared.status === "missing") throw new InvalidRefreshError();
    if (prepared.status === "version-conflict") {
      return this.readNewerSession(sessionId, current.tokenVersion);
    }
    const rotationRequestId = prepared.rotationRequestId;
    let response: Response;
    try {
      response = await this.fetcher(`${this.options.backendUrl}/internal/bff/auth/refresh`, {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-BFF-Secret": this.options.bffSecret },
        body: JSON.stringify({
          refreshToken: current.refreshToken,
          rotationRequestId,
          purpose: purpose === "background" ? "BACKGROUND" : "FOREGROUND",
        }),
        signal: AbortSignal.any([ownershipSignal, AbortSignal.timeout(this.options.refreshTimeoutMs)]),
      });
    } catch (error) {
      throw new RefreshUnavailableError(error);
    }
    if (ownershipSignal.aborted) throw new RefreshUnavailableError(ownershipSignal.reason);
    if (await this.isTerminalGrantFailure(response)) {
      try {
        await this.sessions.delete(sessionId);
      } catch (error) {
        throw new RefreshUnavailableError(error);
      }
      throw new InvalidRefreshError();
    }
    if (!response.ok) throw new RefreshUnavailableError();
    let value: unknown;
    try {
      value = await response.json();
    } catch (error) {
      throw new RefreshUnavailableError(error);
    }
    if (!this.validTokenResponse(value, current)) throw new RefreshUnavailableError();
    const tokens: TokenSet = {
      accessToken: value.accessToken,
      refreshToken: value.refreshToken,
      accessTokenExpiresAt: value.accessTokenExpiresAt,
      refreshTokenExpiresAt: value.refreshTokenExpiresAt,
      familyId: value.familyId,
      refreshTokenGeneration: value.refreshTokenGeneration,
      idleExpiresAt: value.idleExpiresAt,
      absoluteExpiresAt: value.absoluteExpiresAt,
      tokenType: value.tokenType,
      deviceId: value.deviceId ?? current.deviceId ?? null,
      trusted: value.trusted ?? current.trusted ?? false,
      rolledOver: value.rolledOver === true,
    };
    let result: Awaited<ReturnType<SessionStore["completeRotation"]>>;
    try {
      result = await this.sessions.completeRotation(
        sessionId,
        {
          expectedFamilyId: current.familyId,
          expectedVersion: current.tokenVersion,
          pendingRotationId: rotationRequestId,
        },
        tokens,
      );
    } catch (error) {
      throw new RefreshUnavailableError(error);
    }
    if (result === "missing") throw new InvalidRefreshError();
    return this.readNewerSession(sessionId, current.tokenVersion);
  }
  private validTokenResponse(
    value: unknown,
    current: WebSession,
  ): value is TokenSet & { userId: string } {
    if (!value || typeof value !== "object") return false;
    const candidate = value as Record<string, unknown>;
    const now = this.now();
    const rolledOver = candidate.rolledOver === true;
    const validRollover = rolledOver
      ? current.trusted === true &&
        typeof candidate.absoluteExpiresAt === "number" &&
        candidate.absoluteExpiresAt > current.absoluteExpiresAt &&
        typeof candidate.familyId === "string" &&
        candidate.familyId !== current.familyId &&
        candidate.refreshTokenGeneration === 0
      : (current.familyId === null || candidate.familyId === current.familyId) &&
        candidate.refreshTokenGeneration === current.refreshTokenGeneration + 1;
    const validDeviceId =
      candidate.deviceId === undefined ||
      candidate.deviceId === null ||
      typeof candidate.deviceId === "string";
    const validTrusted = candidate.trusted === undefined || typeof candidate.trusted === "boolean";
    return (
      candidate.userId === current.userId &&
      typeof candidate.accessToken === "string" &&
      candidate.accessToken.length > 0 &&
      typeof candidate.refreshToken === "string" &&
      candidate.refreshToken.length > 0 &&
      candidate.tokenType === "Bearer" &&
      Number.isSafeInteger(candidate.accessTokenExpiresAt) &&
      (candidate.accessTokenExpiresAt as number) > now &&
      Number.isSafeInteger(candidate.refreshTokenExpiresAt) &&
      (candidate.refreshTokenExpiresAt as number) >= (candidate.accessTokenExpiresAt as number) &&
      typeof candidate.familyId === "string" &&
      candidate.familyId.length > 0 &&
      validRollover &&
      validDeviceId &&
      validTrusted &&
      Number.isSafeInteger(candidate.idleExpiresAt) &&
      candidate.idleExpiresAt === candidate.refreshTokenExpiresAt &&
      Number.isSafeInteger(candidate.absoluteExpiresAt) &&
      (candidate.absoluteExpiresAt as number) >= (candidate.idleExpiresAt as number)
    );
  }
  private async readNewerSession(sessionId: string, previousVersion: number): Promise<WebSession> {
    let latest: WebSession | null;
    try {
      latest = await this.sessions.get(sessionId);
    } catch (error) {
      throw new RefreshUnavailableError(error);
    }
    if (!latest) throw new InvalidRefreshError();
    if (latest.tokenVersion <= previousVersion) throw new RefreshUnavailableError();
    return latest;
  }
  private async isTerminalGrantFailure(response: Response): Promise<boolean> {
    if (response.status !== 400) return false;
    const declaredLength = Number(response.headers.get("content-length") ?? "0");
    if (Number.isFinite(declaredLength) && declaredLength > MAX_ERROR_BODY_BYTES) return false;
    try {
      const body = await response.text();
      if (new TextEncoder().encode(body).byteLength > MAX_ERROR_BODY_BYTES) return false;
      const value = JSON.parse(body) as { error?: { code?: unknown } };
      return typeof value.error?.code === "string" && TERMINAL_GRANT_CODES.has(value.error.code);
    } catch {
      return false;
    }
  }
  private sessionSnapshot(session: WebSession): AccessTokenSessionSnapshot {
    return {
      snapshot: {
        accessToken: session.accessToken,
        tokenVersion: session.tokenVersion,
      },
      deviceId: session.deviceId ?? null,
      trusted: session.trusted ?? false,
      familyId: session.familyId,
      idleExpiresAt: session.idleExpiresAt,
      absoluteExpiresAt: session.absoluteExpiresAt,
    };
  }
}

let defaultService: Promise<TokenService> | undefined;
const getDefault = () =>
  (defaultService ??= getSessionStore().then((store) => {
    const config = readAuthConfig();
    const backendUrl = process.env.INTERNAL_API_BASE_URL;
    const bffSecret = process.env.BFF_SHARED_SECRET;
    if (!backendUrl || !bffSecret)
      throw new Error("INTERNAL_API_BASE_URL and BFF_SHARED_SECRET are required");
    return new TokenService(store, store, {
      backendUrl,
      bffSecret,
      refreshTimeoutMs: config.refreshRequestTimeoutMs,
      skewMs: config.accessTokenRefreshSkewMs,
      idleSkewMs: config.idleRefreshSkewMs,
      rolloverWindowMs: config.trustedRolloverWindowMs,
    });
  }));
export const tokenService = {
  getValidAccessToken: async (sessionId: string, options: AccessTokenRequest = {}) =>
    (await getDefault()).getValidAccessToken(sessionId, options),
  getValidAccessTokenWithSession: async (sessionId: string, options: AccessTokenRequest = {}) =>
    (await getDefault()).getValidAccessTokenWithSession(sessionId, options),
};
