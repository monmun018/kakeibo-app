import "server-only";

import { InvalidRefreshError, RefreshUnavailableError } from "../auth/token-service";
import { RefreshInfrastructureError } from "../auth/refresh-coordinator";
import { tokenService } from "../auth/token-service";
import { sessionService } from "../auth/session-service";
import { readAuthConfig } from "../auth/config";
import type { AccessTokenRequest, AccessTokenSnapshot } from "../auth/token-service";

type TokenProvider = {
  getValidAccessToken(sessionId: string, options?: AccessTokenRequest): Promise<AccessTokenSnapshot>;
};
type Dependencies = {
  tokens: TokenProvider;
  deleteSession(sessionId: string): Promise<void> | void;
  baseUrl: string;
  timeoutMs: number;
  applyTimeout?: boolean;
  fetcher?: typeof fetch;
};
const unavailable = () => new Response(null, { status: 503, headers: { "Retry-After": "1" } });
const namedError = (error: unknown, ...names: string[]) =>
  error instanceof Error && names.includes(error.name);

export function createBackendFetch(deps: Dependencies) {
  const fetcher = deps.fetcher ?? fetch;
  const applyTimeout = deps.applyTimeout ?? true;
  return async function backendFetch(
    sessionId: string,
    path: string,
    init: RequestInit = {},
  ): Promise<Response> {
    let normalized: { headers: Headers; bytes?: ArrayBuffer };
    try {
      const requestInit = {
        ...init,
        ...(init.body instanceof ReadableStream ? { duplex: "half" } : {}),
      } as RequestInit;
      const request = new Request(new URL(path, deps.baseUrl), requestInit);
      normalized = {
        headers: new Headers(request.headers),
        bytes: init.body == null ? undefined : await request.arrayBuffer(),
      };
    } catch {
      return unavailable();
    }
    const call = async (
      options: AccessTokenRequest,
    ): Promise<{ response: Response; snapshot: AccessTokenSnapshot }> => {
      const snapshot = await deps.tokens.getValidAccessToken(sessionId, options);
      const headers = new Headers(normalized.headers);
      headers.set("Authorization", `Bearer ${snapshot.accessToken}`);
      const signal = applyTimeout
        ? init.signal
          ? AbortSignal.any([init.signal, AbortSignal.timeout(deps.timeoutMs)])
          : AbortSignal.timeout(deps.timeoutMs)
        : init.signal;
      const body = normalized.bytes === undefined ? undefined : new Uint8Array(normalized.bytes.slice(0));
      const response = await fetcher(new URL(path, deps.baseUrl), {
        ...init,
        body,
        headers,
        signal,
        ...(body && init.body instanceof ReadableStream ? { duplex: "half" } : {}),
      } as RequestInit);
      return { response, snapshot };
    };
    try {
      const firstAttempt = await call({});
      let { response } = firstAttempt;
      const { snapshot } = firstAttempt;
      if (response.status === 502 || response.status === 503) return unavailable();
      if (response.status !== 401) return response;
      ({ response } = await call({ forceRefresh: true, observedVersion: snapshot.tokenVersion }));
      if (response.status === 401) await deps.deleteSession(sessionId);
      if (response.status === 502 || response.status === 503) return unavailable();
      return response;
    } catch (error) {
      if (error instanceof InvalidRefreshError) {
        try {
          await deps.deleteSession(sessionId);
        } catch {
          return unavailable();
        }
        return new Response(null, { status: 401 });
      }
      if (
        error instanceof RefreshInfrastructureError ||
        error instanceof RefreshUnavailableError ||
        error instanceof TypeError ||
        namedError(error, "TimeoutError", "AbortError")
      )
        return unavailable();
      throw error;
    }
  };
}

let defaultClient: ReturnType<typeof createBackendFetch> | undefined;
export function backendFetch(sessionId: string, path: string, init: RequestInit = {}): Promise<Response> {
  if (!defaultClient) {
    const baseUrl = process.env.INTERNAL_API_BASE_URL;
    if (!baseUrl) throw new Error("INTERNAL_API_BASE_URL is required");
    defaultClient = createBackendFetch({
      tokens: tokenService,
      deleteSession: sessionService.delete,
      baseUrl,
      timeoutMs: readAuthConfig().backendRequestTimeoutMs,
    });
  }
  return defaultClient(sessionId, path, init);
}

/**
 * Streams a multipart/binary request body straight to the backend without buffering copies
 * in memory. Acquires a valid access token before opening the upstream request and enforces
 * the dedicated upload timeout. Note: consumed streams cannot be replayed mid-stream on 401.
 */
export function createBackendStreamFetch(deps: Dependencies) {
  const fetcher = deps.fetcher ?? fetch;
  return async function backendStreamFetch(
    sessionId: string,
    path: string,
    init: RequestInit = {},
  ): Promise<Response> {
    try {
      const snapshot = await deps.tokens.getValidAccessToken(sessionId, {});
      const headers = new Headers(init.headers);
      headers.set("Authorization", `Bearer ${snapshot.accessToken}`);
      const signal = init.signal
        ? AbortSignal.any([init.signal, AbortSignal.timeout(deps.timeoutMs)])
        : AbortSignal.timeout(deps.timeoutMs);
      const response = await fetcher(new URL(path, deps.baseUrl), {
        ...init,
        headers,
        signal,
        ...(init.body instanceof ReadableStream ? { duplex: "half" } : {}),
      } as RequestInit);
      if (response.status === 502 || response.status === 503) return unavailable();
      return response;
    } catch (error) {
      if (error instanceof InvalidRefreshError) {
        try {
          await deps.deleteSession(sessionId);
        } catch {
          return unavailable();
        }
        return new Response(null, { status: 401 });
      }
      if (
        error instanceof RefreshInfrastructureError ||
        error instanceof RefreshUnavailableError ||
        error instanceof TypeError ||
        namedError(error, "TimeoutError", "AbortError")
      )
        return unavailable();
      throw error;
    }
  };
}

let defaultStreamClient: ReturnType<typeof createBackendStreamFetch> | undefined;
export function backendStreamFetch(
  sessionId: string,
  path: string,
  init: RequestInit = {},
): Promise<Response> {
  if (!defaultStreamClient) {
    const baseUrl = process.env.INTERNAL_API_BASE_URL;
    if (!baseUrl) throw new Error("INTERNAL_API_BASE_URL is required");
    defaultStreamClient = createBackendStreamFetch({
      tokens: tokenService,
      deleteSession: sessionService.delete,
      baseUrl,
      timeoutMs: readAuthConfig().backendUploadTimeoutMs,
    });
  }
  return defaultStreamClient(sessionId, path, init);
}

let defaultSseClient: ReturnType<typeof createBackendFetch> | undefined;
/**
 * Opens an authenticated long-lived SSE stream to the backend without enforcing the short REST
 * request timeout, preserving 401 token refresh and upstream abort propagation.
 */
export function backendSseFetch(sessionId: string, path: string, init: RequestInit = {}): Promise<Response> {
  if (!defaultSseClient) {
    const baseUrl =
      process.env.INTERNAL_API_BASE_URL || process.env.NEXT_PUBLIC_API_BASE_URL || "http://localhost:8080";
    defaultSseClient = createBackendFetch({
      tokens: tokenService,
      deleteSession: sessionService.delete,
      baseUrl,
      timeoutMs: readAuthConfig().backendRequestTimeoutMs,
      applyTimeout: false,
    });
  }
  return defaultSseClient(sessionId, path, init);
}
