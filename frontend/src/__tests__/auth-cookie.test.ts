vi.mock("server-only", () => ({}));

import {
  createSessionId,
  isIpOrInsecureOrigin,
  isValidSessionId,
  sessionCookieOptions,
} from "../auth/cookie";
import { refreshLockLeaseMs, readAuthConfig } from "../auth/config";

describe("session cookie", () => {
  it("creates a host-only production cookie", () => {
    expect(sessionCookieOptions("production")).toEqual(
      expect.objectContaining({
        httpOnly: true,
        secure: true,
        sameSite: "lax",
        path: "/",
      }),
    );
    expect(sessionCookieOptions("production")).not.toHaveProperty("domain");
  });

  it("uses an insecure host-only cookie outside production", () => {
    expect(sessionCookieOptions("development")).toEqual({
      httpOnly: true,
      secure: false,
      sameSite: "lax",
      path: "/",
    });
  });

  it("creates and validates only 256-bit base64url session IDs", () => {
    const sessionId = createSessionId();
    expect(sessionId).toHaveLength(43);
    expect(isValidSessionId(sessionId)).toBe(true);
    expect(isValidSessionId("a".repeat(42))).toBe(false);
    expect(isValidSessionId("a".repeat(44))).toBe(false);
    expect(isValidSessionId(`${"a".repeat(42)}+`)).toBe(false);
    expect(isValidSessionId(null)).toBe(false);
  });

  it("detects IP origins and insecure origins", () => {
    expect(isIpOrInsecureOrigin("http://example.com")).toBe(true);
    expect(isIpOrInsecureOrigin("http://138.2.70.245")).toBe(true);
    expect(isIpOrInsecureOrigin("https://138.2.70.245")).toBe(true);
    expect(isIpOrInsecureOrigin("https://138.2.70.245:3000")).toBe(true);
    expect(isIpOrInsecureOrigin("http://localhost:3000")).toBe(true);
    expect(isIpOrInsecureOrigin("https://localhost")).toBe(true);
    expect(isIpOrInsecureOrigin("https://app.kakeibo.com")).toBe(false);
    expect(isIpOrInsecureOrigin(undefined)).toBe(false);
  });
});

describe("auth configuration", () => {
  it("provides typed defaults and converts refresh skew to milliseconds", () => {
    expect(readAuthConfig({ ACCESS_TOKEN_REFRESH_SKEW_SECONDS: "15" })).toEqual({
      sessionStoreDriver: "memory",
      redisUrl: undefined,
      accessTokenRefreshSkewMs: 15_000,
      backendRequestTimeoutMs: 10_000,
      refreshRequestTimeoutMs: 10_000,
    });
  });

  it("derives a refresh lock lease beyond the full refresh request timeout", () => {
    expect(refreshLockLeaseMs(10_000)).toBeGreaterThan(10_000);
    expect(refreshLockLeaseMs(125)).toBeGreaterThan(125);
  });

  it("rejects invalid configuration values", () => {
    expect(() => readAuthConfig({ SESSION_STORE_DRIVER: "disk" })).toThrow(
      "SESSION_STORE_DRIVER",
    );
    expect(() =>
      readAuthConfig({ BACKEND_REQUEST_TIMEOUT_MS: "0" }),
    ).toThrow("BACKEND_REQUEST_TIMEOUT_MS");
  });

  it.each([
    { NODE_ENV: "production" },
    { NODE_ENV: "production", SESSION_STORE_DRIVER: "memory" },
  ])("rejects memory sessions in production", (environment) => {
    expect(() => readAuthConfig(environment)).toThrow("production");
  });

  it.each([undefined, "", "   ", "not-a-url", "https://redis.example.com"])(
    "rejects invalid Redis URL %s",
    (redisUrl) => {
      expect(() =>
        readAuthConfig({ SESSION_STORE_DRIVER: "redis", REDIS_URL: redisUrl }),
      ).toThrow("REDIS_URL");
    },
  );

  it("accepts valid Redis configuration", () => {
    expect(
      readAuthConfig({
        NODE_ENV: "production",
        SESSION_STORE_DRIVER: "redis",
        REDIS_URL: "rediss://redis.example.com:6380/0",
      }),
    ).toEqual(
      expect.objectContaining({
        sessionStoreDriver: "redis",
        redisUrl: "rediss://redis.example.com:6380/0",
      }),
    );
  });

  it.each([
    ["ACCESS_TOKEN_REFRESH_SKEW_SECONDS", "0"],
    ["ACCESS_TOKEN_REFRESH_SKEW_SECONDS", "-1"],
    ["ACCESS_TOKEN_REFRESH_SKEW_SECONDS", "0.0015"],
    ["ACCESS_TOKEN_REFRESH_SKEW_SECONDS", "Infinity"],
    ["ACCESS_TOKEN_REFRESH_SKEW_SECONDS", String(Number.MAX_SAFE_INTEGER)],
    ["BACKEND_REQUEST_TIMEOUT_MS", "0"],
    ["BACKEND_REQUEST_TIMEOUT_MS", "-1"],
    ["BACKEND_REQUEST_TIMEOUT_MS", "1.5"],
    ["BACKEND_REQUEST_TIMEOUT_MS", "Infinity"],
    ["BACKEND_REQUEST_TIMEOUT_MS", String(Number.MAX_SAFE_INTEGER + 1)],
    ["REFRESH_REQUEST_TIMEOUT_MS", "0"],
    ["REFRESH_REQUEST_TIMEOUT_MS", "-1"],
    ["REFRESH_REQUEST_TIMEOUT_MS", "1.5"],
    ["REFRESH_REQUEST_TIMEOUT_MS", "NaN"],
    ["REFRESH_REQUEST_TIMEOUT_MS", String(Number.MAX_SAFE_INTEGER + 1)],
  ])("rejects invalid duration %s=%s", (name, value) => {
    expect(() => readAuthConfig({ [name]: value })).toThrow(name);
  });
});
