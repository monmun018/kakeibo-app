import "server-only";

import type { TokenSet, WebSession } from "./auth-types";
import type { SessionStore, RefreshLockStore } from "./session-store";
import { RefreshCoordinator } from "./refresh-coordinator";
import { getSessionStore } from "./redis-session-store";
import { readAuthConfig } from "./config";

export class InvalidRefreshError extends Error { constructor() { super("INVALID_REFRESH"); } }
export class RefreshUnavailableError extends Error { constructor() { super("REFRESH_UNAVAILABLE"); } }
type Fetch = typeof fetch;
type Options = { backendUrl: string; bffSecret: string; refreshTimeoutMs: number; skewMs?: number; now?: () => number; fetcher?: Fetch; coordinator?: RefreshCoordinator };

export class TokenService {
  private readonly now; private readonly fetcher; private readonly skewMs; private readonly coordinator;
  constructor(private readonly sessions: SessionStore, locks: RefreshLockStore, private readonly options: Options) {
    this.now = options.now ?? Date.now; this.fetcher = options.fetcher ?? fetch; this.skewMs = options.skewMs ?? 60_000; this.coordinator = options.coordinator ?? new RefreshCoordinator(sessions, locks);
  }
  async getValidAccessToken(sessionId: string, request: { forceRefresh?: boolean } = {}): Promise<string> {
    const session = await this.sessions.get(sessionId); if (!session) throw new InvalidRefreshError();
    if (!request.forceRefresh && session.accessTokenExpiresAt > this.now() + this.skewMs) return session.accessToken;
    const updated = await this.coordinator.run(sessionId, session.tokenVersion, (latest) => this.refresh(sessionId, latest)); return updated.accessToken;
  }
  private async refresh(sessionId: string, current: WebSession): Promise<WebSession> {
    let response: Response;
    try { response = await this.fetcher(`${this.options.backendUrl}/internal/bff/auth/refresh`, { method: "POST", headers: { "Content-Type": "application/json", "X-BFF-Secret": this.options.bffSecret }, body: JSON.stringify({ refreshToken: current.refreshToken }), signal: AbortSignal.timeout(this.options.refreshTimeoutMs) }); }
    catch { throw new RefreshUnavailableError(); }
    if (response.status === 401 || response.status === 403) { await this.sessions.delete(sessionId); throw new InvalidRefreshError(); }
    if (!response.ok) throw new RefreshUnavailableError();
    const value = await response.json() as TokenSet & { userId: string };
    if (value.userId !== current.userId || value.tokenType !== "Bearer") { await this.sessions.delete(sessionId); throw new InvalidRefreshError(); }
    const tokens: TokenSet = { accessToken: value.accessToken, refreshToken: value.refreshToken, accessTokenExpiresAt: value.accessTokenExpiresAt, refreshTokenExpiresAt: value.refreshTokenExpiresAt, tokenType: value.tokenType };
    const result = await this.sessions.replaceTokens(sessionId, current.tokenVersion, tokens);
    if (result === "missing") throw new InvalidRefreshError();
    const latest = await this.sessions.get(sessionId); if (!latest) throw new InvalidRefreshError();
    return latest;
  }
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
  getValidAccessToken: async (sessionId: string, options: { forceRefresh?: boolean } = {}) => (await getDefault()).getValidAccessToken(sessionId, options),
};
