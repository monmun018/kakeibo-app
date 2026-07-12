import "server-only";

export type SessionStoreDriver = "memory" | "redis";

export type AuthConfig = {
  sessionStoreDriver: SessionStoreDriver;
  redisUrl?: string;
  accessTokenRefreshSkewMs: number;
  backendRequestTimeoutMs: number;
  refreshRequestTimeoutMs: number;
};

type AuthEnvironment = Record<string, string | undefined>;

const secondsToMilliseconds = (value: string | undefined, fallback: number): number => {
  const seconds = value === undefined ? fallback : Number(value);
  if (!Number.isFinite(seconds) || seconds < 0) {
    throw new Error("ACCESS_TOKEN_REFRESH_SKEW_SECONDS must be a non-negative number");
  }
  return seconds * 1_000;
};

const positiveMilliseconds = (
  name: string,
  value: string | undefined,
  fallback: number,
): number => {
  const milliseconds = value === undefined ? fallback : Number(value);
  if (!Number.isFinite(milliseconds) || milliseconds <= 0) {
    throw new Error(`${name} must be a positive number`);
  }
  return milliseconds;
};

export function readAuthConfig(
  environment: AuthEnvironment = process.env,
): AuthConfig {
  const driver = environment.SESSION_STORE_DRIVER ?? "memory";
  if (driver !== "memory" && driver !== "redis") {
    throw new Error("SESSION_STORE_DRIVER must be either memory or redis");
  }

  return {
    sessionStoreDriver: driver,
    redisUrl: environment.REDIS_URL,
    accessTokenRefreshSkewMs: secondsToMilliseconds(
      environment.ACCESS_TOKEN_REFRESH_SKEW_SECONDS,
      60,
    ),
    backendRequestTimeoutMs: positiveMilliseconds(
      "BACKEND_REQUEST_TIMEOUT_MS",
      environment.BACKEND_REQUEST_TIMEOUT_MS,
      10_000,
    ),
    refreshRequestTimeoutMs: positiveMilliseconds(
      "REFRESH_REQUEST_TIMEOUT_MS",
      environment.REFRESH_REQUEST_TIMEOUT_MS,
      10_000,
    ),
  };
}
