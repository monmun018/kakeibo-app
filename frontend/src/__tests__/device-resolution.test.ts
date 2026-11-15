import { describe, expect, it } from "vitest";
import { resolveDeviceFromHeaders } from "../lib/device";

describe("resolveDeviceFromHeaders", () => {
  it("defaults to desktop for PC user agents without mobile client hints", () => {
    expect(
      resolveDeviceFromHeaders({
        userAgent:
          "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36",
        secChUaMobile: "?0",
      }),
    ).toBe("desktop");
  });

  it("returns mobile when Sec-CH-UA-Mobile client hint is ?1", () => {
    expect(
      resolveDeviceFromHeaders({
        userAgent: "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)",
        secChUaMobile: "?1",
      }),
    ).toBe("mobile");
  });

  it("returns mobile for mobile Phone/Android user agents", () => {
    expect(
      resolveDeviceFromHeaders({
        userAgent:
          "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148",
      }),
    ).toBe("mobile");
  });

  it("respects explicit kakeibo-device override cookie when valid", () => {
    expect(
      resolveDeviceFromHeaders({
        userAgent: "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7)",
        overrideCookie: "mobile",
      }),
    ).toBe("mobile");

    expect(
      resolveDeviceFromHeaders({
        userAgent: "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) Mobile/15E148",
        secChUaMobile: "?1",
        overrideCookie: "desktop",
      }),
    ).toBe("desktop");
  });
});
