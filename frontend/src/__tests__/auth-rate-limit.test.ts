import { describe, expect, it } from "vitest";
import { AuthRateLimiter, authClientKey } from "../app/api/auth/rate-limit";

describe("public auth rate limiting", () => {
  it("normalizes email and returns a bounded recovery wait", () => {
    const limiter = new AuthRateLimiter();
    for (let attempt = 0; attempt < 5; attempt += 1) {
      expect(limiter.check("login", " User@Example.com ", "client-a", 1_000).allowed).toBe(true);
    }

    const blocked = limiter.check("login", "user@example.com", "client-a", 1_000);

    expect(blocked.allowed).toBe(false);
    expect(blocked.retryAfterSeconds).toBe(600);
  });

  it("limits registration by both email and client without retaining raw identifiers", () => {
    const limiter = new AuthRateLimiter();
    for (let attempt = 0; attempt < 20; attempt += 1) {
      expect(limiter.check("register", `person-${attempt}@example.com`, "203.0.113.8", 2_000).allowed).toBe(true);
    }

    expect(limiter.check("register", "next@example.com", "203.0.113.8", 2_000).allowed).toBe(false);
    expect(limiter.keysForTesting().join(" ")).not.toContain("example.com");
    expect(limiter.keysForTesting().join(" ")).not.toContain("203.0.113.8");
  });

  it("resets login attempts after successful authentication", () => {
    const limiter = new AuthRateLimiter();
    for (let attempt = 0; attempt < 5; attempt += 1) limiter.check("login", "user@example.com", "client-a", 3_000);

    limiter.resetLogin("user@example.com");

    expect(limiter.check("login", "user@example.com", "client-a", 3_000).allowed).toBe(true);
  });

  it("derives a stable privacy-safe key from trusted proxy headers", () => {
    const headers = new Headers({ "x-real-ip": "203.0.113.9", "x-forwarded-for": "spoofed, 198.51.100.4" });
    const first = authClientKey(headers);
    const second = authClientKey(headers);

    expect(first).toBe(second);
    expect(first).not.toContain("203.0.113.9");
  });
});
