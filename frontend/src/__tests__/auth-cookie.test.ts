import {
  createSessionId,
  isValidSessionId,
  sessionCookieOptions,
} from "../auth/cookie";

describe("opaque session cookie", () => {
  it("creates a 256-bit base64url session id", () => {
    const first = createSessionId();
    const second = createSessionId();

    expect(first).not.toBe(second);
    expect(isValidSessionId(first)).toBe(true);
    expect(first).toMatch(/^[A-Za-z0-9_-]{43}$/);
  });

  it.each(["", "short", "a".repeat(42), "a".repeat(44), `${"a".repeat(42)}+`])(
    "rejects an invalid session id: %s",
    (value) => {
      expect(isValidSessionId(value)).toBe(false);
    },
  );

  it("creates a host-only production cookie", () => {
    const options = sessionCookieOptions("production");

    expect(options).toEqual(
      expect.objectContaining({
        httpOnly: true,
        secure: true,
        sameSite: "lax",
        path: "/",
      }),
    );
    expect(options).not.toHaveProperty("domain");
  });

  it("allows the cookie over HTTP only outside production", () => {
    expect(sessionCookieOptions("development").secure).toBe(false);
    expect(sessionCookieOptions("test").secure).toBe(false);
  });
});
