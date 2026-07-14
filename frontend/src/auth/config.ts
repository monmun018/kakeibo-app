import "server-only";

export type SessionStoreDriver = "memory" | "redis";

export type AuthConfig = {
  sessionStoreDriver: SessionStoreDriver;
  redisUrl?: string;
  backendApiBaseUrl: string;
  bffSharedSecret: string;
  accessTokenRefreshSkewMs: number;
  backendRequestTimeoutMs: number;
  refreshRequestTimeoutMs: number;
};

function positiveInteger(name: string, fallback: number): number {
  const raw = process.env[name]?.trim();
  if (!raw) return fallback;

  const value = Number(raw);
  if (!Number.isSafeInteger(value) || value <= 0) {
    throw new Error(`${name} must be a positive integer`);
  }
  return value;
}

function sessionStoreDriver(): SessionStoreDriver {
  const configured = process.env.SESSION_STORE_DRIVER?.trim().toLowerCase();
  if (!configured) return process.env.NODE_ENV === "production" ? "redis" : "memory";
  if (configured === "memory" || configured === "redis") return configured;
  throw new Error("SESSION_STORE_DRIVER must be either memory or redis");
}

export function getAuthConfig(): AuthConfig {
  const driver = sessionStoreDriver();
  const redisUrl = process.env.REDIS_URL?.trim() || undefined;
  if (process.env.NODE_ENV === "production" && driver === "memory") {
    throw new Error("SESSION_STORE_DRIVER=memory is not allowed in production");
  }
  if (driver === "redis" && !redisUrl) {
    throw new Error("REDIS_URL is required when SESSION_STORE_DRIVER=redis");
  }

  const bffSharedSecret = process.env.BFF_SHARED_SECRET?.trim() ?? "";
  if (
    process.env.NODE_ENV === "production" &&
    (!bffSharedSecret || bffSharedSecret === "change-me-dev-bff-secret")
  ) {
    throw new Error("BFF_SHARED_SECRET must be configured securely in production");
  }

  return {
    sessionStoreDriver: driver,
    redisUrl,
    backendApiBaseUrl: (
      process.env.INTERNAL_API_BASE_URL ??
      process.env.BACKEND_API_BASE_URL ??
      "http://backend:8080"
    ).replace(/\/+$/, ""),
    bffSharedSecret,
    accessTokenRefreshSkewMs:
      positiveInteger("ACCESS_TOKEN_REFRESH_SKEW_SECONDS", 60) * 1_000,
    backendRequestTimeoutMs: positiveInteger("BACKEND_REQUEST_TIMEOUT_MS", 10_000),
    refreshRequestTimeoutMs: positiveInteger("REFRESH_REQUEST_TIMEOUT_MS", 10_000),
  };
}
