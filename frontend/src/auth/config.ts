import "server-only";

import { requireHttpsAuthOrigin } from "./https-origin.mjs";
export { requireHttpsAuthOrigin } from "./https-origin.mjs";

export type SessionStoreDriver = "memory" | "redis";

export type AuthConfig = {
  sessionStoreDriver: SessionStoreDriver;
  redisUrl?: string;
  accessTokenRefreshSkewMs: number;
  idleRefreshSkewMs: number;
  trustedRolloverWindowMs: number;
  backendRequestTimeoutMs: number;
  backendUploadTimeoutMs: number;
  refreshRequestTimeoutMs: number;
};

type AuthEnvironment = Record<string, string | undefined>;

// The distributed owner must remain valid beyond the entire Spring refresh
// deadline. One second leaves room for scheduling, Redis, and cleanup latency.
export const REFRESH_LOCK_SAFETY_MARGIN_MS = 1_000;
export function refreshLockLeaseMs(refreshRequestTimeoutMs: number): number {
  return validateMilliseconds("refresh lock lease", refreshRequestTimeoutMs + REFRESH_LOCK_SAFETY_MARGIN_MS);
}

const validateMilliseconds = (name: string, milliseconds: number): number => {
  if (!Number.isSafeInteger(milliseconds) || milliseconds <= 0) {
    throw new Error(`${name} must resolve to positive safe integer milliseconds`);
  }
  return milliseconds;
};

const secondsToMilliseconds = (name: string, value: string | undefined, fallback: number): number => {
  const seconds = value === undefined ? fallback : Number(value);
  return validateMilliseconds(name, seconds * 1_000);
};

const nonNegativeSecondsToMilliseconds = (
  name: string,
  value: string | undefined,
  fallback: number,
): number => {
  const seconds = value === undefined ? fallback : Number(value);
  if (!Number.isFinite(seconds) || seconds < 0) {
    throw new Error(`${name} must resolve to non-negative milliseconds`);
  }
  const milliseconds = seconds * 1_000;
  if (!Number.isSafeInteger(milliseconds)) {
    throw new Error(`${name} must resolve to safe integer milliseconds`);
  }
  return milliseconds;
};

const positiveMilliseconds = (name: string, value: string | undefined, fallback: number): number => {
  const milliseconds = value === undefined ? fallback : Number(value);
  return validateMilliseconds(name, milliseconds);
};

const validRedisUrl = (value: string | undefined): string => {
  if (!value?.trim()) throw new Error("REDIS_URL is required for Redis sessions");
  try {
    const url = new URL(value);
    if ((url.protocol !== "redis:" && url.protocol !== "rediss:") || !url.hostname) {
      throw new Error();
    }
  } catch {
    throw new Error("REDIS_URL must be a valid redis:// or rediss:// URL");
  }
  return value;
};

export function readAuthConfig(environment: AuthEnvironment = process.env): AuthConfig {
  requireHttpsAuthOrigin(environment);
  const driver = environment.SESSION_STORE_DRIVER ?? "memory";
  if (driver !== "memory" && driver !== "redis") {
    throw new Error("SESSION_STORE_DRIVER must be either memory or redis");
  }
  if (environment.NODE_ENV === "production" && driver === "memory") {
    throw new Error("Memory session storage is not allowed in production");
  }

  const redisUrl = driver === "redis" ? validRedisUrl(environment.REDIS_URL) : undefined;

  return {
    sessionStoreDriver: driver,
    redisUrl,
    accessTokenRefreshSkewMs: secondsToMilliseconds(
      "ACCESS_TOKEN_REFRESH_SKEW_SECONDS",
      environment.ACCESS_TOKEN_REFRESH_SKEW_SECONDS,
      60,
    ),
    idleRefreshSkewMs: secondsToMilliseconds(
      "AUTH_IDLE_REFRESH_SKEW_SECONDS",
      environment.AUTH_IDLE_REFRESH_SKEW_SECONDS,
      300,
    ),
    trustedRolloverWindowMs: nonNegativeSecondsToMilliseconds(
      "AUTH_TRUSTED_ROLLOVER_WINDOW_SECONDS",
      environment.AUTH_TRUSTED_ROLLOVER_WINDOW_SECONDS,
      2_592_000,
    ),
    backendRequestTimeoutMs: positiveMilliseconds(
      "BACKEND_REQUEST_TIMEOUT_MS",
      environment.BACKEND_REQUEST_TIMEOUT_MS,
      10_000,
    ),
    backendUploadTimeoutMs: positiveMilliseconds(
      "BACKEND_UPLOAD_TIMEOUT_MS",
      environment.BACKEND_UPLOAD_TIMEOUT_MS,
      60_000,
    ),
    refreshRequestTimeoutMs: positiveMilliseconds(
      "REFRESH_REQUEST_TIMEOUT_MS",
      environment.REFRESH_REQUEST_TIMEOUT_MS,
      10_000,
    ),
  };
}
