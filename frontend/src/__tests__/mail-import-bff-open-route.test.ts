import { beforeEach, describe, expect, it, vi } from "vitest";

const { backendFetch, sessionRead } = vi.hoisted(() => ({
  backendFetch: vi.fn(),
  sessionRead: vi.fn(),
}));

vi.mock("server-only", () => ({}));
vi.mock("../backend/api-client", () => ({ backendFetch }));
vi.mock("../auth/session-service", () => ({ sessionService: { read: sessionRead } }));

import { POST } from "../app/api/bff/mail-import/verification/[sessionId]/open/route";
import {
  GET,
  isAllowedGoogleVerificationLocation,
} from "../app/api/mail-import/verification/[nonce]/redirect/route";
import { isAllowed } from "../app/api/bff/proxy-policy";

const sessionId = "A".repeat(43);
const verificationSessionId = "10000000-0000-4000-8000-000000000001";
const nonce = "n".repeat(43);
const cookie = { Cookie: `__Host-kakeibo_session=${sessionId}` };
const openContext = { params: Promise.resolve({ sessionId: verificationSessionId }) };
const redirectContext = { params: Promise.resolve({ nonce }) };

const openRequest = (headers: HeadersInit = {}) =>
  new Request(`https://app.example/api/bff/mail-import/verification/${verificationSessionId}/open`, {
    method: "POST",
    headers: { ...cookie, Origin: "https://app.example", "Content-Type": "application/json", ...headers },
    body: "{}",
  });

describe("Mail Import verification BFF routes", () => {
  beforeEach(() => {
    backendFetch.mockReset();
    sessionRead.mockReset().mockResolvedValue({ userId: "user" });
    process.env.APP_ORIGIN = "https://app.example";
    process.env.BFF_SHARED_SECRET = "bff-secret";
    process.env.MAIL_IMPORT_VERIFICATION_ALLOWED_HOSTS = "mail.google.com,accounts.google.com";
  });

  it("rejects a cross-origin POST before reading the session or contacting the backend", async () => {
    const response = await POST(openRequest({ Origin: "https://evil.example" }), openContext);

    expect(response.status).toBe(403);
    expect(sessionRead).not.toHaveBeenCalled();
    expect(backendFetch).not.toHaveBeenCalled();
    expect(response.headers.get("cache-control")).toBe("private, no-store");
  });

  it("requires a valid local session before opening verification", async () => {
    sessionRead.mockResolvedValue(null);

    const response = await POST(openRequest(), openContext);

    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({ error: "unauthorized" });
    expect(backendFetch).not.toHaveBeenCalled();
  });

  it("rejects an empty redirect host allowlist before reading the session or consuming a nonce", async () => {
    process.env.MAIL_IMPORT_VERIFICATION_ALLOWED_HOSTS = "   ";

    const response = await GET(
      new Request(`https://app.example/api/mail-import/verification/${nonce}/redirect`, { headers: cookie }),
      redirectContext,
    );

    expect(response.status).toBe(503);
    expect(await response.json()).toEqual({ error: "service_unavailable" });
    expect(sessionRead).not.toHaveBeenCalled();
    expect(backendFetch).not.toHaveBeenCalled();
  });

  it("uses the server BFF secret and exposes only the canonical same-origin nonce path", async () => {
    backendFetch.mockResolvedValue(
      Response.json({ redirectPath: `/api/mail-import/verification/${nonce}/redirect` }),
    );

    const response = await POST(openRequest(), openContext);

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({
      redirectPath: `/api/mail-import/verification/${nonce}/redirect`,
    });
    expect(backendFetch).toHaveBeenCalledWith(
      sessionId,
      `/internal/bff/mail-import/verification/${verificationSessionId}/open`,
      {
        method: "POST",
        headers: { "X-BFF-Secret": "bff-secret" },
      },
    );
    expect(response.headers.get("cache-control")).toBe("private, no-store");
  });

  it.each([
    "https://evil.example/redirect",
    `/api/mail-import/verification/${nonce}/redirect?next=https://evil.example`,
    "/api/mail-import/verification/short/redirect",
    `/api/mail-import/verification/${nonce}/redirect/extra`,
  ])("does not serialize a non-canonical upstream redirect path: %s", async (redirectPath) => {
    backendFetch.mockResolvedValue(Response.json({ redirectPath }));

    const response = await POST(openRequest(), openContext);

    expect(response.status).toBe(503);
    const body = await response.text();
    expect(JSON.parse(body)).toEqual({ error: "service_unavailable" });
    expect(body).not.toContain("evil.example");
  });

  it("maps an internal backend authorization failure without exposing upstream details", async () => {
    backendFetch.mockResolvedValue(new Response("secret failure", { status: 401 }));

    const response = await POST(openRequest(), openContext);

    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({ error: "unauthorized" });
    expect(response.headers.get("cache-control")).toBe("private, no-store");
  });

  it("forwards a configured Gmail verification URL with its real path, query, and fragment only as a private 302 response", async () => {
    const location = "https://mail.google.com/mail/u/0/?hl=en&foo=bar#settings/fwdandpop";
    backendFetch.mockResolvedValue(new Response(null, { status: 302, headers: { Location: location } }));
    const consoleSpy = vi.spyOn(console, "error");

    const response = await GET(
      new Request(`https://app.example/api/mail-import/verification/${nonce}/redirect`, { headers: cookie }),
      redirectContext,
    );

    expect(response.status).toBe(302);
    expect(response.headers.get("location")).toBe(location);
    expect(response.headers.get("cache-control")).toBe("private, no-store");
    expect(await response.text()).toBe("");
    expect(consoleSpy).not.toHaveBeenCalled();
  });

  it.each([
    "http://mail.google.com/verification",
    "https://evil.example/verification",
    "https://user@mail.google.com/verification",
    "https://mail.google.com:443/verification",
    "https://mail.google.com/Logout?continue=https://evil.example",
    "https://accounts.google.com/Logout?continue=https://evil.example",
    "https://mail.google.com/verification?continue=https://evil.example",
    "https://mail.google.com/verification?redirect=https://evil.example",
    "https://mail.google.com/%76erification",
    "https://mail.google.com/verification%2f..%2fLogout?continue=https://evil.example",
  ])("does not forward an unsafe external Location: %s", async (location) => {
    backendFetch.mockResolvedValue(new Response(null, { status: 302, headers: { Location: location } }));

    const response = await GET(
      new Request(`https://app.example/api/mail-import/verification/${nonce}/redirect`, { headers: cookie }),
      redirectContext,
    );

    expect(response.status).toBe(503);
    expect(await response.json()).toEqual({ error: "service_unavailable" });
    expect(response.headers.get("location")).toBeNull();
  });

  it.each([
    ["https://mail.google.com/mail/u/0/?hl=en&foo=bar#settings/fwdandpop", true],
    ["https://accounts.google.com/verification?service=mail", true],
    ["http://mail.google.com/verification", false],
    ["https://user@mail.google.com/verification", false],
    ["https://mail.google.com:443/verification", false],
    ["https://%6dail.google.com/verification", false],
    ["https://mail%2egoogle.com/verification", false],
    ["https://mail.google.com/%76erification", false],
    ["https://mail.google.com/verification?%63ontinue=https://evil.example", false],
    ["https://mail.google.com/verification?next=https://evil.example", false],
  ])("applies the configured redirect policy consistently: %s", (location, allowed) => {
    expect(isAllowedGoogleVerificationLocation(location)).toBe(allowed);
  });

  it("returns a stable private 404 after a consumed nonce", async () => {
    backendFetch.mockResolvedValue(new Response(null, { status: 404 }));

    const response = await GET(
      new Request(`https://app.example/api/mail-import/verification/${nonce}/redirect`, { headers: cookie }),
      redirectContext,
    );

    expect(response.status).toBe(404);
    expect(await response.json()).toEqual({ error: "not_found" });
    expect(response.headers.get("cache-control")).toBe("private, no-store");
  });

  it("does not send malformed public nonces to the backend", async () => {
    const response = await GET(
      new Request("https://app.example/api/mail-import/verification/short/redirect", { headers: cookie }),
      {
        params: Promise.resolve({ nonce: "short" }),
      },
    );

    expect(response.status).toBe(404);
    expect(backendFetch).not.toHaveBeenCalled();
  });

  it("keeps the two internal BFF verification routes out of the generic proxy", () => {
    expect(
      isAllowed("POST", ["internal", "bff", "mail-import", "verification", verificationSessionId, "open"]),
    ).toBe(false);
    expect(isAllowed("GET", ["internal", "bff", "mail-import", "verification", "redirect", nonce])).toBe(
      false,
    );
  });
});
