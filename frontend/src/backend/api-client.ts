import "server-only";

import { InvalidRefreshError, RefreshUnavailableError } from "../auth/token-service";
import { tokenService } from "../auth/token-service";
import { sessionService } from "../auth/session-service";
import { readAuthConfig } from "../auth/config";

type TokenProvider = { getValidAccessToken(sessionId: string, options?: { forceRefresh?: boolean }): Promise<string> };
type Dependencies = { tokens: TokenProvider; deleteSession(sessionId: string): Promise<void> | void; baseUrl: string; timeoutMs: number; fetcher?: typeof fetch };
const unavailable = () => new Response(null, { status: 503, headers: { "Retry-After": "1" } });

export function createBackendFetch(deps: Dependencies) {
  const fetcher = deps.fetcher ?? fetch;
  return async function backendFetch(sessionId: string, path: string, init: RequestInit = {}): Promise<Response> {
    const call = async (forceRefresh: boolean): Promise<Response> => {
      const token = await deps.tokens.getValidAccessToken(sessionId, forceRefresh ? { forceRefresh: true } : {});
      const headers = new Headers(init.headers); headers.set("Authorization", `Bearer ${token}`);
      return fetcher(new URL(path, deps.baseUrl), { ...init, headers, signal: AbortSignal.timeout(deps.timeoutMs) });
    };
    try {
      let response = await call(false);
      if (response.status === 502 || response.status === 503) return unavailable();
      if (response.status !== 401) return response;
      response = await call(true);
      if (response.status === 401) await deps.deleteSession(sessionId);
      if (response.status === 502 || response.status === 503) return unavailable();
      return response;
    } catch (error) {
      if (error instanceof InvalidRefreshError) { await deps.deleteSession(sessionId); return new Response(null, { status: 401 }); }
      if (error instanceof RefreshUnavailableError || error instanceof TypeError || (error instanceof DOMException && error.name === "TimeoutError")) return unavailable();
      throw error;
    }
  };
}

let defaultClient: ReturnType<typeof createBackendFetch> | undefined;
export function backendFetch(sessionId: string, path: string, init: RequestInit = {}): Promise<Response> {
  if (!defaultClient) {
    const baseUrl = process.env.INTERNAL_API_BASE_URL;
    if (!baseUrl) throw new Error("INTERNAL_API_BASE_URL is required");
    defaultClient = createBackendFetch({ tokens: tokenService, deleteSession: sessionService.delete, baseUrl, timeoutMs: readAuthConfig().backendRequestTimeoutMs });
  }
  return defaultClient(sessionId, path, init);
}
