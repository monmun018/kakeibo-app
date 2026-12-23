import { describe, it, expect, vi } from "vitest";

vi.mock("server-only", () => ({}));

import { createBoundedByteStream, PayloadTooLargeError } from "../app/api/bff/body-limits";
import { isAllowed } from "../app/api/bff/proxy-policy";
import { GET as handleSse } from "../app/api/bff/receipt-events/route";
import { readAuthConfig } from "../auth/config";
import { createBackendStreamFetch } from "../backend/api-client";
import { InvalidRefreshError } from "../auth/token-service";

describe("BFF Receipt Routes & Policy", () => {
  it("allows receipt list, detail, draft PATCH, confirm POST and upload mutations in proxy policy", () => {
    expect(isAllowed("GET", ["receipts"])).toBe(true);
    expect(isAllowed("GET", ["receipts", "rcpt-1"])).toBe(true);
    expect(isAllowed("GET", ["receipts", "rcpt-1", "draft"])).toBe(true);
    expect(isAllowed("PATCH", ["receipts", "rcpt-1", "draft"])).toBe(true);
    expect(isAllowed("POST", ["receipts", "rcpt-1", "confirm"])).toBe(true);
    expect(isAllowed("POST", ["receipts", "rcpt-1", "retry"])).toBe(true);
    expect(isAllowed("POST", ["receipts", "rcpt-1", "cancel"])).toBe(true);
    expect(isAllowed("POST", ["receipts", "upload-manifest"])).toBe(true);
    expect(isAllowed("POST", ["receipts", "rcpt-1", "assets", "asset-1", "complete"])).toBe(true);
  });

  it("rejects disallowed methods under receipt paths", () => {
    expect(isAllowed("DELETE", ["receipts", "rcpt-1"])).toBe(false);
    expect(isAllowed("PUT", ["receipts", "rcpt-1", "draft"])).toBe(false);
  });

  it("returns 401 on SSE route when user session cookie is absent", async () => {
    const req = new Request("http://localhost:3000/api/bff/receipt-events");
    const res = await handleSse(req as any);
    expect(res.status).toBe(401);
  });

  it("counts streamed bytes and fails mid-stream with PayloadTooLargeError beyond limit", async () => {
    const okSource = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(new Uint8Array([1, 2, 3]));
        controller.enqueue(new Uint8Array([4, 5]));
        controller.close();
      },
    });
    const okBounded = createBoundedByteStream(okSource, 5);
    const reader = okBounded.stream.getReader();
    while (!(await reader.read()).done) {
      // consume stream
    }
    expect(okBounded.getBytesRead()).toBe(5);
    expect(okBounded.didExceedLimit()).toBe(false);

    const tooLargeSource = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(new Uint8Array(4));
        controller.enqueue(new Uint8Array(4));
        controller.close();
      },
    });
    const largeBounded = createBoundedByteStream(tooLargeSource, 6);
    const largeReader = largeBounded.stream.getReader();
    await expect(
      (async () => {
        while (!(await largeReader.read()).done) {
          // consume stream
        }
      })(),
    ).rejects.toBeInstanceOf(PayloadTooLargeError);
    expect(largeBounded.didExceedLimit()).toBe(true);
  });

  it("streams ReadableStream upstream with duplex half and maps refresh/upstream errors", async () => {
    let seenInit: RequestInit | undefined;
    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(new Uint8Array([1, 2, 3]));
        controller.close();
      },
    });
    const fetcher = vi.fn().mockImplementation(async (_url, init: RequestInit) => {
      seenInit = init;
      return new Response(JSON.stringify({ status: "UPLOADED" }), { status: 200 });
    });
    const client = createBackendStreamFetch({
      tokens: {
        getValidAccessToken: vi.fn().mockResolvedValue({ accessToken: "tok", tokenVersion: 1 }),
      },
      deleteSession: vi.fn(),
      baseUrl: "http://backend.local",
      timeoutMs: 60_000,
      fetcher,
    });

    const ok = await client("sess-1", "/receipts/r1/assets/i1/binary", { method: "POST", body: stream });
    expect(ok.status).toBe(200);
    expect(seenInit?.body).toBe(stream);
    expect((seenInit as RequestInit & { duplex?: string })?.duplex).toBe("half");
    expect(new Headers(seenInit?.headers).get("Authorization")).toBe("Bearer tok");

    const deleteSession = vi.fn();
    const expiredClient = createBackendStreamFetch({
      tokens: {
        getValidAccessToken: vi.fn().mockRejectedValue(new InvalidRefreshError()),
      },
      deleteSession,
      baseUrl: "http://backend.local",
      timeoutMs: 60_000,
      fetcher,
    });
    const unauth = await expiredClient("sess-1", "/receipts/r1/assets/i1/binary", { method: "POST" });
    expect(unauth.status).toBe(401);
    expect(deleteSession).toHaveBeenCalledWith("sess-1");
  });

  it("exposes dedicated BACKEND_UPLOAD_TIMEOUT_MS with 60s default", () => {
    const defaults = readAuthConfig({ APP_ORIGIN: "https://app.example.test", NODE_ENV: "test" });
    expect(defaults.backendUploadTimeoutMs).toBe(60_000);
    const custom = readAuthConfig({
      APP_ORIGIN: "https://app.example.test",
      NODE_ENV: "test",
      BACKEND_UPLOAD_TIMEOUT_MS: "90000",
    });
    expect(custom.backendUploadTimeoutMs).toBe(90_000);
  });
});
