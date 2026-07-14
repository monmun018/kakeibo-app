import "server-only";

import type { TokenSet } from "./auth-types";
import { getAuthConfig } from "./config";
import { RefreshCoordinator, SessionNotFoundError } from "./refresh-coordinator";
import type { RefreshLockStore, SessionStore } from "./session-store";

export class InvalidRefreshTokenError extends Error {
  constructor() {
    super("Refresh token is invalid or expired");
    this.name = "InvalidRefreshTokenError";
  }
}

export class RefreshInfrastructureError extends Error {
  constructor(message = "Token refresh service is unavailable", options?: ErrorOptions) {
    super(message, options);
    this.name = "RefreshInfrastructureError";
  }
}

type Clock = { now(): number };

type TokenServiceOptions = {
  refreshTokens: (refreshToken: string) => Promise<TokenSet>;
  refreshSkewMs?: number;
  clock?: Clock;
};

export class TokenService {
  private readonly refreshSkewMs: number;
  private readonly clock: Clock;

  constructor(
    private readonly sessions: SessionStore,
    private readonly coordinator: RefreshCoordinator,
    private readonly options: TokenServiceOptions,
  ) {
    this.refreshSkewMs = options.refreshSkewMs ?? 60_000;
    this.clock = options.clock ?? { now: () => Date.now() };
  }

  async getValidAccessToken(
    sessionId: string,
    options: { forceRefresh?: boolean } = {},
  ): Promise<string> {
    const session = await this.sessions.get(sessionId);
    if (!session) throw new SessionNotFoundError();

    const needsRefresh =
      options.forceRefresh ||
      session.accessTokenExpiresAt <= this.clock.now() + this.refreshSkewMs;
    if (!needsRefresh) return session.accessToken;

    try {
      const updated = await this.coordinator.run(sessionId, (latest) =>
        this.options.refreshTokens(latest.refreshToken),
      );
      return updated.accessToken;
    } catch (error) {
      if (error instanceof InvalidRefreshTokenError) await this.sessions.delete(sessionId);
      throw error;
    }
  }
}

type PrivateRefreshResponse = TokenSet & { userId: string };

export function createTokenService(
  sessions: SessionStore,
  locks: RefreshLockStore,
): TokenService {
  const config = getAuthConfig();
  const coordinator = new RefreshCoordinator(sessions, locks);
  return new TokenService(sessions, coordinator, {
    refreshSkewMs: config.accessTokenRefreshSkewMs,
    refreshTokens: async (refreshToken) => {
      let response: Response;
      try {
        response = await fetch(`${config.backendApiBaseUrl}/internal/bff/auth/refresh`, {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "X-BFF-Secret": config.bffSharedSecret,
          },
          body: JSON.stringify({ refreshToken }),
          signal: AbortSignal.timeout(config.refreshRequestTimeoutMs),
          cache: "no-store",
        });
      } catch (error) {
        throw new RefreshInfrastructureError(undefined, { cause: error });
      }

      if (response.status === 401 || response.status === 403) {
        throw new InvalidRefreshTokenError();
      }
      if (!response.ok) throw new RefreshInfrastructureError();

      const payload = (await response.json()) as PrivateRefreshResponse;
      return {
        accessToken: payload.accessToken,
        refreshToken: payload.refreshToken,
        accessTokenExpiresAt: payload.accessTokenExpiresAt,
        refreshTokenExpiresAt: payload.refreshTokenExpiresAt,
        tokenType: payload.tokenType,
      };
    },
  });
}
