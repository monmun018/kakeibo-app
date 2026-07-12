vi.mock("server-only", () => ({}));

import {
  createSessionId,
  isValidSessionId,
  sessionCookieOptions,
} from "../auth/cookie";
import { readAuthConfig } from "../auth/config";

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

  it("rejects invalid configuration values", () => {
    expect(() => readAuthConfig({ SESSION_STORE_DRIVER: "disk" })).toThrow(
      "SESSION_STORE_DRIVER",
    );
    expect(() =>
      readAuthConfig({ BACKEND_REQUEST_TIMEOUT_MS: "0" }),
    ).toThrow("BACKEND_REQUEST_TIMEOUT_MS");
  });
});
