import { beforeEach, describe, expect, it, vi } from "vitest";

const { backendFetch, backendStreamFetch, upstreamSession } = vi.hoisted(() => ({
  backendFetch: vi.fn(),
  backendStreamFetch: vi.fn(),
  upstreamSession: vi.fn(),
}));
vi.mock("server-only", () => ({}));
vi.mock("next/server", async (importOriginal) => {
  const actual = await importOriginal<typeof import("next/server")>();
  return { ...actual, after: vi.fn((fn: () => void) => fn()) };
});
vi.mock("../backend/api-client", () => ({
  backendFetch,
  backendStreamFetch: (...args: unknown[]) => {
    backendStreamFetch(...args);
    return backendFetch(...args);
  },
  backendFetchWithSession: vi.fn(async (...args: unknown[]) => ({
    response: await backendFetch(...args),
    session: upstreamSession(),
  })),
}));

import { JSON_BODY_LIMIT, MULTIPART_BODY_LIMIT } from "../app/api/bff/body-limits";
import { isAllowed, mutationContentType } from "../app/api/bff/proxy-policy";
import { GET, PATCH, POST } from "../app/api/bff/[...path]/route";

const sessionId = "A".repeat(43);
const context = (path: string[]) => ({ params: Promise.resolve({ path }) });
const request = (path: string, init: RequestInit = {}) =>
  new Request(`https://app.example/api/bff/${path}`, {
    ...init,
    headers: { Cookie: `kakeibo_session=${sessionId}`, ...init.headers },
  });

describe("business BFF allowlist", () => {
  it.each([
    ["GET", ["accounts"]],
    ["POST", ["accounts"]],
    ["PATCH", ["accounts", "id"]],
    ["POST", ["accounts", "id", "archive"]],
    ["POST", ["accounts", "id", "unarchive"]],
    ["POST", ["accounts", "id", "delete"]],
    ["GET", ["accounts", "id", "deletion-preview"]],
    ["GET", ["accounts", "deletion-operations", "id"]],
    ["GET", ["budgets"]],
    ["POST", ["budgets"]],
    ["GET", ["categories"]],
    ["POST", ["categories"]],
    ["PATCH", ["categories", "id"]],
    ["POST", ["categories", "id", "delete"]],
    ["GET", ["transactions"]],
    ["POST", ["transactions"]],
    ["PATCH", ["transactions", "id"]],
    ["POST", ["transactions", "id", "delete"]],
    ["POST", ["transactions", "import", "pdf", "preview"]],
    ["POST", ["transactions", "import", "pdf", "commit"]],
    ["GET", ["transactions", "import", "pdf", "history"]],
    ["GET", ["transactions", "import", "pdf", "history", "id"]],
    ["GET", ["reports", "monthly-summary"]],
    ["GET", ["reports", "calendar-month"]],
    ["GET", ["reports", "calendar-day"]],
    ["GET", ["reports", "net-worth"]],
    ["GET", ["reports", "cashflow-range"]],
    ["GET", ["users", "me"]],
    ["PATCH", ["users", "me"]],
    ["POST", ["users", "me", "password"]],
    ["GET", ["receipts"]],
    ["POST", ["receipts", "uploads", "register"]],
    ["POST", ["receipts", "id", "binary"]],
    ["GET", ["receipts", "id"]],
    ["GET", ["receipts", "id", "draft"]],
    ["GET", ["receipts", "id", "preview"]],
    ["GET", ["receipts", "id", "preview", "content"]],
    ["POST", ["receipts", "id", "retry"]],
    ["PATCH", ["drafts", "id"]],
    ["POST", ["drafts", "id", "confirm"]],
    ["GET", ["mail-import", "connection"]],
    ["POST", ["mail-import", "connection"]],
    ["PATCH", ["mail-import", "connection", "default-account"]],
    ["POST", ["mail-import", "connection", "verification", "check"]],
    ["POST", ["mail-import", "connection", "setup-complete"]],
    ["POST", ["mail-import", "connection", "rotate"]],
    ["GET", ["mail-import", "runs"]],
    ["POST", ["mail-import", "runs"]],
    ["GET", ["mail-import", "runs", "id"]],
    ["GET", ["mail-import", "candidates"]],
    ["GET", ["mail-import", "candidates", "id"]],
    ["PATCH", ["mail-import", "candidates", "id"]],
    ["POST", ["mail-import", "candidates", "id", "confirm"]],
    ["POST", ["mail-import", "candidates", "id", "defer"]],
    ["POST", ["mail-import", "candidates", "id", "discard"]],
    ["POST", ["mail-import", "candidates", "id", "reopen"]],
    ["POST", ["mail-import", "candidates", "bulk-confirm"]],
    ["POST", ["mail-import", "candidates", "bulk-defer"]],
    ["POST", ["mail-import", "candidates", "bulk-discard"]],
    ["POST", ["export", "transactions"]],
    ["POST", ["export", "backup"]],
    ["GET", ["export", "jobs"]],
    ["GET", ["export", "jobs", "id"]],
    ["GET", ["export", "jobs", "id", "download"]],
    ["GET", ["import", "csv", "presets"]],
    ["POST", ["import", "csv", "upload"]],
    ["GET", ["import", "csv", "sessions", "id"]],
    ["PATCH", ["import", "csv", "sessions", "id"]],
    ["POST", ["import", "csv", "sessions", "id", "commit"]],
    ["GET", ["import", "csv", "sessions", "id", "error-report"]],
    ["GET", ["import", "csv", "history"]],
    ["POST", ["restore", "upload"]],
    ["POST", ["restore", "sessions", "id", "commit"]],
    ["GET", ["restore", "sessions", "id"]],
    ["GET", ["restore", "history"]],
    ["GET", ["notifications"]],
    ["GET", ["notifications", "unread-count"]],
    ["PATCH", ["notifications", "id", "read"]],
    ["POST", ["notifications", "read-all"]],
    ["POST", ["notifications", "id", "dismiss"]],
    ["POST", ["notifications", "dismiss-all"]],
    ["GET", ["account-providers"]],
    ["POST", ["transactions", "id", "reset-from-source"]],
    ["GET", ["banks", "mufg", "setup"]],
    ["POST", ["banks", "mufg", "imports", "preview"]],
    ["POST", ["banks", "mufg", "imports", "commit"]],
    ["POST", ["banks", "mufg", "imports", "reset"]],
    ["GET", ["banks", "mufg", "rules"]],
    ["POST", ["banks", "mufg", "rules"]],
    ["PATCH", ["banks", "mufg", "rules", "id"]],
    ["POST", ["banks", "mufg", "rules", "id", "delete"]],
    ["GET", ["banks", "mufg", "rule-templates"]],
    ["POST", ["banks", "mufg", "rule-templates", "id", "enable"]],
  ])("allows %s /%s", (method, path) => expect(isAllowed(method, path)).toBe(true));

  it.each([
    ["POST", ["auth", "refresh"]],
    ["GET", ["internal", "bff", "auth"]],
    ["GET", ["actuator", "health"]],
    ["GET", ["health", "db"]],
    ["DELETE", ["transactions", "id"]],
    ["GET", ["unknown"]],
    ["POST", ["accounts", "id", "adjust-balance"]],
    ["GET", ["transactions", "..", "auth"]],
    ["GET", ["transactions", "%2e%2e", "auth"]],
    ["GET", ["transactions", "a%252fb"]],
    ["GET", ["transactions", "a/b"]],
    ["GET", ["transactions", "a\\b"]],
    ["PATCH", ["mail-import", "connection"]],
    ["GET", ["mail-import", "connection", "default-account"]],
    ["GET", ["mail-import", "connection", "verification", "check"]],
    ["POST", ["mail-import", "connection", "verification", "check", "extra"]],
    ["GET", ["mail-import", "runs", "id", "extra"]],
    ["POST", ["mail-import", "candidates"]],
    ["GET", ["mail-import", "candidates", "id", "confirm"]],
    ["POST", ["mail-import", "candidates", "id", "confirm", "extra"]],
    ["GET", ["mail-import", "candidates", "bulk-confirm"]],
    ["GET", ["internal", "bff", "mail-import", "verification", "redirect", "nonce"]],
    ["POST", ["notifications", "id", "unknown"]],
    ["DELETE", ["notifications", "id"]],
    ["GET", ["notifications", "id", "read"]],
    ["POST", ["notifications", "id", "read"]],
    ["DELETE", ["notifications", "id", "dismiss"]],
    ["GET", ["notifications", "read-all"]],
  ])("rejects %s /%s", (method, path) => expect(isAllowed(method, path)).toBe(false));

  it("models route-specific mutation content types", () => {
    expect(mutationContentType(["transactions"])).toBe("json");
    expect(mutationContentType(["transactions", "import", "pdf", "preview"])).toBe("multipart");
    expect(mutationContentType(["receipts", "id", "binary"])).toBe("multipart");
    expect(mutationContentType(["import", "csv", "upload"])).toBe("multipart");
    expect(mutationContentType(["restore", "upload"])).toBe("multipart");
  });
});

describe("business BFF route", () => {
  beforeEach(() => {
    backendFetch.mockReset();
    upstreamSession.mockReset();
    process.env.APP_ORIGIN = "https://app.example";
  });

  it("forwards safe request data and strips browser credentials and hop-by-hop headers", async () => {
    backendFetch.mockResolvedValue(
      new Response(JSON.stringify({ ok: true }), {
        status: 422,
        headers: {
          "Content-Type": "application/json",
          "Set-Cookie": "stolen=1",
          Connection: "close",
          "X-Correlation-Id": "corr-response",
        },
      }),
    );
    const body = JSON.stringify({ amount: 12 });
    const response = await POST(
      request("transactions?dryRun=true", {
        method: "POST",
        body,
        headers: {
          Origin: "https://app.example",
          "Content-Type": "application/json; charset=utf-8",
          Authorization: "Browser secret",
          Connection: "keep-alive",
          Host: "evil",
          "Accept-Language": "vi-VN",
          "X-Correlation-Id": "corr-request",
        },
      }),
      context(["transactions"]),
    );

    expect(backendFetch).toHaveBeenCalledOnce();
    const [forwardedSession, path, init] = backendFetch.mock.calls[0];
    expect(forwardedSession).toBe(sessionId);
    expect(path).toBe("/transactions?dryRun=true");
    expect(await new Response(init.body).text()).toBe(body);
    expect(Object.fromEntries(new Headers(init.headers))).toEqual({
      "accept-language": "vi-VN",
      "content-type": "application/json; charset=utf-8",
      "x-correlation-id": "corr-request",
    });
    expect(response.status).toBe(422);
    expect(await response.json()).toEqual({ ok: true });
    expect(response.headers.get("cache-control")).toBe("private, no-store");
    expect(response.headers.get("set-cookie")).toBeNull();
    expect(response.headers.get("connection")).toBeNull();
    expect(response.headers.get("x-correlation-id")).toBe("corr-response");
  });

  it("accepts multipart only for the PDF preview and receipt binary upload", async () => {
    backendFetch.mockResolvedValue(new Response("{}", { headers: { "Content-Type": "application/json" } }));
    const upload = request("transactions/import/pdf/preview", {
      method: "POST",
      body: new FormData(),
      headers: { Origin: "https://app.example" },
    });
    expect((await POST(upload, context(["transactions", "import", "pdf", "preview"]))).status).toBe(200);
    expect(backendFetch).toHaveBeenCalledOnce();

    const receipt = request("receipts/id/binary", {
      method: "POST",
      body: new FormData(),
      headers: { Origin: "https://app.example" },
    });
    expect((await POST(receipt, context(["receipts", "id", "binary"]))).status).toBe(200);
    expect(backendFetch).toHaveBeenCalledTimes(2);

    const invalid = request("transactions", {
      method: "POST",
      body: "plain",
      headers: { Origin: "https://app.example", "Content-Type": "text/plain" },
    });
    expect((await POST(invalid, context(["transactions"]))).status).toBe(415);
    expect(backendFetch).toHaveBeenCalledTimes(2);
  });

  it.each([[["transactions", "import", "pdf", "preview"]], [["receipts", "id", "binary"]]])(
    "rejects JSON before session lookup on multipart-only /%s",
    async (path) => {
      const response = await POST(
        new Request(`https://app.example/api/bff/${path.join("/")}`, {
          method: "POST",
          body: "{}",
          headers: { Origin: "https://app.example", "Content-Type": "application/json" },
        }),
        context(path),
      );
      expect(response.status).toBe(415);
      expect(backendFetch).not.toHaveBeenCalled();
    },
  );

  it("accepts the exact JSON limit and rejects limit plus one", async () => {
    backendFetch.mockResolvedValue(new Response("{}", { headers: { "Content-Type": "application/json" } }));
    const exact = request("transactions", {
      method: "POST",
      body: new Uint8Array(JSON_BODY_LIMIT),
      headers: {
        Origin: "https://app.example",
        "Content-Type": "application/json",
        "Content-Length": String(JSON_BODY_LIMIT),
      },
    });
    expect((await POST(exact, context(["transactions"]))).status).toBe(200);
    expect(backendFetch).toHaveBeenCalledOnce();

    const oversized = request("transactions", {
      method: "POST",
      body: new Uint8Array(JSON_BODY_LIMIT + 1),
      headers: {
        Origin: "https://app.example",
        "Content-Type": "application/json",
        "Content-Length": String(JSON_BODY_LIMIT + 1),
      },
    });
    expect((await POST(oversized, context(["transactions"]))).status).toBe(413);
    expect(backendFetch).toHaveBeenCalledOnce();
  });

  it("accepts the exact multipart limit and rejects limit plus one", async () => {
    backendFetch.mockResolvedValue(new Response("{}", { headers: { "Content-Type": "application/json" } }));
    const headers = { Origin: "https://app.example", "Content-Type": "multipart/form-data; boundary=test" };
    const exact = request("receipts/id/binary", {
      method: "POST",
      body: new Uint8Array(MULTIPART_BODY_LIMIT),
      headers: { ...headers, "Content-Length": String(MULTIPART_BODY_LIMIT) },
    });
    expect((await POST(exact, context(["receipts", "id", "binary"]))).status).toBe(200);
    expect(backendFetch).toHaveBeenCalledOnce();

    const oversized = request("receipts/id/binary", {
      method: "POST",
      body: new Uint8Array(MULTIPART_BODY_LIMIT + 1),
      headers: { ...headers, "Content-Length": String(MULTIPART_BODY_LIMIT + 1) },
    });
    expect((await POST(oversized, context(["receipts", "id", "binary"]))).status).toBe(413);
    expect(backendFetch).toHaveBeenCalledOnce();
  });

  it("stops a chunked body when streamed bytes cross the limit", async () => {
    let cancelled = false;
    const body = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(new Uint8Array(JSON_BODY_LIMIT));
        controller.enqueue(new Uint8Array(1));
      },
      cancel() {
        cancelled = true;
      },
    });
    const response = await POST(
      request("transactions", {
        method: "POST",
        body,
        duplex: "half",
        headers: { Origin: "https://app.example", "Content-Type": "application/json" },
      } as RequestInit),
      context(["transactions"]),
    );
    expect(response.status).toBe(413);
    expect(cancelled).toBe(true);
    expect(backendFetch).not.toHaveBeenCalled();
  });

  it("returns 413 even when cancellation of an oversized stream fails", async () => {
    const body = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(new Uint8Array(JSON_BODY_LIMIT + 1));
      },
      cancel() {
        throw new Error("cancel failed");
      },
    });
    const response = await POST(
      request("transactions", {
        method: "POST",
        body,
        duplex: "half",
        headers: { Origin: "https://app.example", "Content-Type": "application/json" },
      } as RequestInit),
      context(["transactions"]),
    );
    expect(response.status).toBe(413);
    expect(await response.json()).toEqual({ error: "payload_too_large" });
    expect(backendFetch).not.toHaveBeenCalled();
  });

  it.each(["-1", "invalid", "1.5", String(JSON_BODY_LIMIT + 1)])(
    "rejects invalid or oversized Content-Length %s without reading",
    async (contentLength) => {
      let read = false;
      const body = new ReadableStream<Uint8Array>({
        pull() {
          read = true;
        },
      });
      const oversized = request("transactions", {
        method: "POST",
        body,
        duplex: "half",
        headers: {
          Origin: "https://app.example",
          "Content-Type": "application/json",
          "Content-Length": contentLength,
        },
      } as RequestInit);
      await Promise.resolve();
      read = false;
      const response = await POST(oversized, context(["transactions"]));
      expect(response.status).toBe(413);
      expect(read).toBe(false);
      expect(backendFetch).not.toHaveBeenCalled();
    },
  );

  it.each([undefined, "::::", "https://evil.example"])(
    "rejects missing, malformed, or cross-origin Origin %s",
    async (origin) => {
      const headers = new Headers({ "Content-Type": "application/json" });
      if (origin !== undefined) headers.set("Origin", origin);
      const response = await POST(
        request("transactions", { method: "POST", body: "{}", headers }),
        context(["transactions"]),
      );
      expect(response.status).toBe(403);
      expect(backendFetch).not.toHaveBeenCalled();
    },
  );

  it("rejects a malformed session cookie", async () => {
    const response = await GET(
      new Request("https://app.example/api/bff/accounts", {
        headers: { Cookie: "kakeibo_session=short" },
      }),
      context(["accounts"]),
    );
    expect(response.status).toBe(401);
    expect(response.headers.get("cache-control")).toBe("private, no-store");
    expect(backendFetch).not.toHaveBeenCalled();
  });

  it("forwards idempotency only to receipt confirmation", async () => {
    backendFetch.mockResolvedValue(new Response("{}", { headers: { "Content-Type": "application/json" } }));
    const headers = {
      Origin: "https://app.example",
      "Content-Type": "application/json",
      "Idempotency-Key": "confirm-key",
    };
    await POST(
      request("drafts/id/confirm", { method: "POST", body: "{}", headers }),
      context(["drafts", "id", "confirm"]),
    );
    expect(new Headers(backendFetch.mock.calls[0][2].headers).get("idempotency-key")).toBe("confirm-key");

    await POST(request("transactions", { method: "POST", body: "{}", headers }), context(["transactions"]));
    expect(new Headers(backendFetch.mock.calls[1][2].headers).get("idempotency-key")).toBeNull();
  });

  it("preserves an upstream business 403 status and JSON body", async () => {
    backendFetch.mockResolvedValue(
      new Response(JSON.stringify({ error: "account_locked" }), {
        status: 403,
        headers: { "Content-Type": "application/json" },
      }),
    );
    const response = await GET(request("accounts"), context(["accounts"]));
    expect(response.status).toBe(403);
    expect(await response.json()).toEqual({ error: "account_locked" });
  });

  it("rejects wrong-origin mutations before reading the body or calling Spring", async () => {
    const body = new ReadableStream({
      start(controller) {
        controller.error(new Error("must not read"));
      },
    });
    const response = await PATCH(
      request("users/me", {
        method: "PATCH",
        body,
        duplex: "half",
        headers: { Origin: "https://evil.example", "Content-Type": "application/json" },
      } as RequestInit),
      context(["users", "me"]),
    );
    expect(response.status).toBe(403);
    expect(backendFetch).not.toHaveBeenCalled();
  });

  it.each(["transactions/%2e%2e/auth", "transactions/a%252fb", "transactions/a%2fb", "transactions//id"])(
    "rejects malformed raw path %s",
    async (path) => {
      const response = await GET(request(path), context(path.split("/")));
      expect(response.status).toBe(404);
      expect(backendFetch).not.toHaveBeenCalled();
    },
  );

  it("returns a small private thumbnail without changing the original preview request", async () => {
    const { default: sharp } = await import("sharp");
    const original = await sharp({
      create: { width: 1200, height: 1800, channels: 3, background: "#cccccc" },
    })
      .png()
      .toBuffer();
    const preview = "receipts/id/preview/content";
    backendFetch.mockResolvedValueOnce(
      new Response(Uint8Array.from(original), {
        headers: { "Content-Type": "image/png", "Content-Disposition": "inline" },
      }),
    );

    const thumbnail = await GET(request(`${preview}?token=scoped&thumbnail=1`), context(preview.split("/")));
    expect(thumbnail.status).toBe(200);
    expect(thumbnail.headers.get("content-type")).toBe("image/webp");
    expect(thumbnail.headers.get("cache-control")).toBe("private, no-store");
    expect(thumbnail.headers.get("content-disposition")).toBeNull();
    expect(backendFetch).toHaveBeenCalledWith(sessionId, `/${preview}?token=scoped`, expect.anything());
    const bytes = Buffer.from(await thumbnail.arrayBuffer());
    expect(bytes.length).toBeLessThan(original.length);
    expect(await sharp(bytes).metadata()).toMatchObject({ width: 128, height: 192 });
  });

  it("returns private 401 for an invalid session and 503 for infrastructure failure", async () => {
    const invalid = await GET(new Request("https://app.example/api/bff/accounts"), context(["accounts"]));
    expect(invalid.status).toBe(401);
    expect(invalid.headers.get("cache-control")).toBe("private, no-store");

    backendFetch.mockRejectedValue(new TypeError("network"));
    const unavailable = await GET(request("accounts"), context(["accounts"]));
    expect(unavailable.status).toBe(503);
    expect(unavailable.headers.get("cache-control")).toBe("private, no-store");
  });

  it("leaves the session cookie to the auth route even when a trusted session has a new deadline", async () => {
    backendFetch.mockResolvedValue(new Response(null, { status: 200 }));
    upstreamSession.mockReturnValue({ trusted: true, absoluteExpiresAt: Date.now() + 90 * 86_400_000 });

    const response = await GET(
      request("notifications/unread-count"),
      context(["notifications", "unread-count"]),
    );

    expect(response.headers.get("set-cookie")).toBeNull();
  });

  it("returns a private invalid-session response without issuing cookies from the proxy route", async () => {
    backendFetch.mockResolvedValue(new Response(null, { status: 401 }));

    const response = await GET(request("accounts"), context(["accounts"]));

    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({ error: "unauthorized" });
    expect(response.headers.get("cache-control")).toBe("private, no-store");
    expect(response.headers.get("set-cookie")).toBeNull();
  });

  it.each([502, 503, 504])("normalizes recoverable upstream %s with no-store", async (status) => {
    backendFetch.mockResolvedValue(new Response("upstream detail", { status }));
    const response = await GET(request("accounts"), context(["accounts"]));
    expect(response.status).toBe(503);
    expect(await response.json()).toEqual({ error: "service_unavailable" });
    expect(response.headers.get("cache-control")).toBe("private, no-store");
  });
});
