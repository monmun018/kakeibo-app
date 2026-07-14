import "server-only";

import { getAuthConfig } from "../../../auth/config";
import { getSessionStore } from "../../../auth/redis-session-store";
import { createAuthHandlers } from "./auth-handlers";

let handlers: Promise<ReturnType<typeof createAuthHandlers>> | null = null;

export function getDefaultAuthHandlers() {
  if (!handlers) {
    handlers = (async () => {
      const config = getAuthConfig();
      return createAuthHandlers({
        sessions: await getSessionStore(),
        fetchImpl: fetch,
        backendApiBaseUrl: config.backendApiBaseUrl,
        bffSharedSecret: config.bffSharedSecret,
        allowedOrigin: process.env.APP_ORIGIN ?? "http://localhost:3000",
        environment: process.env.NODE_ENV ?? "development",
        timeoutMs: config.backendRequestTimeoutMs,
      });
    })();
  }
  return handlers;
}
