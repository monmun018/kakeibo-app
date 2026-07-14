import "server-only";

import {
  InvalidRefreshTokenError,
  RefreshInfrastructureError,
  TokenService,
  createTokenService,
} from "../auth/token-service";
import { RefreshLockTimeoutError, SessionNotFoundError } from "../auth/refresh-coordinator";
import { getSessionStore } from "../auth/redis-session-store";
import type { SessionStore } from "../auth/session-store";
import { getAuthConfig } from "../auth/config";

type BackendApiClientOptions = {
  baseUrl: string;
  sessions: SessionStore;
  tokenService: TokenService;
  fetchImpl?: typeof fetch;
  timeoutMs?: number;
};

function authenticationFailure(): Response {
  return Response.json({ error: { code: "UNAUTHENTICATED" } }, { status: 401 });
}

function infrastructureFailure(): Response {
  return Response.json({ error: { code: "SERVICE_UNAVAILABLE" } }, { status: 503 });
}

export class BackendApiClient {
  private readonly fetchImpl: typeof fetch;
  private readonly timeoutMs: number;

  constructor(private readonly options: BackendApiClientOptions) {
    this.fetchImpl = options.fetchImpl ?? fetch;
    this.timeoutMs = options.timeoutMs ?? 10_000;
  }

  async fetch(sessionId: string, path: string, init: RequestInit = {}): Promise<Response> {
    let token: string;
    try {
      token = await this.options.tokenService.getValidAccessToken(sessionId);
    } catch (error) {
      return this.mapTokenError(error);
    }

    const first = await this.callBackend(path, init, token);
    if (first.status !== 401) return first;

    try {
      token = await this.options.tokenService.getValidAccessToken(sessionId, {
        forceRefresh: true,
      });
    } catch (error) {
      return this.mapTokenError(error);
    }

    const second = await this.callBackend(path, init, token);
    if (second.status === 401) {
      await this.options.sessions.delete(sessionId);
      return authenticationFailure();
    }
    return second;
  }

  private async callBackend(path: string, init: RequestInit, token: string): Promise<Response> {
    const headers = new Headers(init.headers);
    headers.set("Authorization", `Bearer ${token}`);

    try {
      const response = await this.fetchImpl(`${this.options.baseUrl}${path}`, {
        ...init,
        headers,
        signal: AbortSignal.timeout(this.timeoutMs),
        cache: "no-store",
      });
      if (response.status === 502 || response.status === 503) return infrastructureFailure();
      return response;
    } catch {
      return infrastructureFailure();
    }
  }

  private mapTokenError(error: unknown): Response {
    if (error instanceof SessionNotFoundError || error instanceof InvalidRefreshTokenError) {
      return authenticationFailure();
    }
    if (
      error instanceof RefreshInfrastructureError ||
      error instanceof RefreshLockTimeoutError
    ) {
      return infrastructureFailure();
    }
    return infrastructureFailure();
  }
}

let defaultClient: Promise<BackendApiClient> | null = null;

async function getDefaultClient(): Promise<BackendApiClient> {
  if (!defaultClient) {
    defaultClient = (async () => {
      const sessions = await getSessionStore();
      const config = getAuthConfig();
      return new BackendApiClient({
        baseUrl: config.backendApiBaseUrl,
        sessions,
        tokenService: createTokenService(sessions, sessions),
        timeoutMs: config.backendRequestTimeoutMs,
      });
    })();
  }
  return defaultClient;
}

export async function backendFetch(
  sessionId: string,
  path: string,
  init: RequestInit = {},
): Promise<Response> {
  return (await getDefaultClient()).fetch(sessionId, path, init);
}
