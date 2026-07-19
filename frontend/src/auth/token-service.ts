import "server-only";

import type { TokenSet, WebSession } from "./auth-types";
import type { SessionStore, RefreshLockStore } from "./session-store";
import { RefreshCoordinator, RefreshInfrastructureError, RefreshSessionMissingError } from "./refresh-coordinator";
import { getSessionStore } from "./redis-session-store";
import { readAuthConfig, refreshLockLeaseMs } from "./config";

export class InvalidRefreshError extends Error { constructor() { super("INVALID_REFRESH"); } }
export class RefreshUnavailableError extends RefreshInfrastructureError { constructor(cause?: unknown) { super(cause); } }
type Fetch = typeof fetch;
type Options = { backendUrl: string; bffSecret: string; refreshTimeoutMs: number; skewMs?: number; now?: () => number; fetcher?: Fetch; coordinator?: RefreshCoordinator };
export type AccessTokenSnapshot = { accessToken: string; tokenVersion: number };
export type AccessTokenRequest = { forceRefresh?: boolean; observedVersion?: number };

export class TokenService {
  private readonly now; private readonly fetcher; private readonly skewMs; private readonly coordinator;
  constructor(private readonly sessions: SessionStore, locks: RefreshLockStore, private readonly options: Options) {
    this.now = options.now ?? Date.now; this.fetcher = options.fetcher ?? fetch; this.skewMs = options.skewMs ?? 60_000; this.coordinator = options.coordinator ?? new RefreshCoordinator(sessions, locks, { now: this.now, lockLeaseMs: refreshLockLeaseMs(options.refreshTimeoutMs), waitTimeoutMs: options.refreshTimeoutMs });
  }
  async getValidAccessToken(sessionId: string, request: AccessTokenRequest = {}): Promise<AccessTokenSnapshot> {
    let session: WebSession | null;
    try { session = await this.sessions.get(sessionId); } catch (error) { throw new RefreshUnavailableError(error); }
    if (!session) throw new InvalidRefreshError();
    if (!request.forceRefresh && session.accessTokenExpiresAt > this.now() + this.skewMs) return this.snapshot(session);
    const observedVersion = request.forceRefresh && request.observedVersion !== undefined ? request.observedVersion : session.tokenVersion;
    try { const updated = await this.coordinator.run(sessionId, observedVersion, (latest, signal) => this.refresh(sessionId, latest, signal)); return this.snapshot(updated); }
    catch (error) {
      if (error instanceof RefreshSessionMissingError) throw new InvalidRefreshError();
      if (error instanceof InvalidRefreshError || error instanceof RefreshInfrastructureError) throw error;
      throw new RefreshUnavailableError(error);
    }
  }
  private async refresh(sessionId: string, current: WebSession, ownershipSignal: AbortSignal): Promise<WebSession> {
    let response: Response;
    try { response = await this.fetcher(`${this.options.backendUrl}/internal/bff/auth/refresh`, { method: "POST", headers: { "Content-Type": "application/json", "X-BFF-Secret": this.options.bffSecret }, body: JSON.stringify({ refreshToken: current.refreshToken }), signal: AbortSignal.any([ownershipSignal, AbortSignal.timeout(this.options.refreshTimeoutMs)]) }); }
    catch (error) { throw new RefreshUnavailableError(error); }
    if (ownershipSignal.aborted) throw new RefreshUnavailableError(ownershipSignal.reason);
    if (response.status === 401 || response.status === 403) { try { await this.sessions.delete(sessionId); } catch (error) { throw new RefreshUnavailableError(error); } throw new InvalidRefreshError(); }
    if (!response.ok) throw new RefreshUnavailableError();
    let value: unknown; try { value = await response.json(); } catch (error) { throw new RefreshUnavailableError(error); }
    if (!this.validTokenResponse(value, current.userId)) throw new RefreshUnavailableError();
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
    };
    let result: Awaited<ReturnType<SessionStore["replaceTokens"]>>;
    try { result = await this.sessions.replaceTokens(sessionId, current.tokenVersion, tokens); } catch (error) { throw new RefreshUnavailableError(error); }
    if (result === "missing") throw new InvalidRefreshError();
    let latest: WebSession | null; try { latest = await this.sessions.get(sessionId); } catch (error) { throw new RefreshUnavailableError(error); }
    if (!latest) throw new InvalidRefreshError();
    return latest;
  }
  private validTokenResponse(value: unknown, userId: string): value is TokenSet & { userId: string } {
    if (!value || typeof value !== "object") return false;
    const candidate = value as Record<string, unknown>; const now = this.now();
    return candidate.userId === userId && typeof candidate.accessToken === "string" && candidate.accessToken.length > 0
      && typeof candidate.refreshToken === "string" && candidate.refreshToken.length > 0 && candidate.tokenType === "Bearer"
      && Number.isSafeInteger(candidate.accessTokenExpiresAt) && (candidate.accessTokenExpiresAt as number) > now
      && Number.isSafeInteger(candidate.refreshTokenExpiresAt) && (candidate.refreshTokenExpiresAt as number) > (candidate.accessTokenExpiresAt as number);
  }
  private snapshot(session: WebSession): AccessTokenSnapshot { return { accessToken: session.accessToken, tokenVersion: session.tokenVersion }; }
}

let defaultService: Promise<TokenService> | undefined;
const getDefault = () => defaultService ??= getSessionStore().then((store) => {
  const config = readAuthConfig();
  const backendUrl = process.env.INTERNAL_API_BASE_URL;
  const bffSecret = process.env.BFF_SHARED_SECRET;
  if (!backendUrl || !bffSecret) throw new Error("INTERNAL_API_BASE_URL and BFF_SHARED_SECRET are required");
  return new TokenService(store, store, { backendUrl, bffSecret, refreshTimeoutMs: config.refreshRequestTimeoutMs, skewMs: config.accessTokenRefreshSkewMs });
});
export const tokenService = {
  getValidAccessToken: async (sessionId: string, options: AccessTokenRequest = {}) => (await getDefault()).getValidAccessToken(sessionId, options),
};
