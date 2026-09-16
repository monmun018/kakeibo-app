import { readFileSync, readdirSync } from "node:fs";
import { resolve } from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { getOrCreateIdempotencyKey, requestJson, toBffUrl } from "../features/receipts/api";

const t = (key: string) => key;

beforeEach(() => {
  vi.restoreAllMocks();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("getOrCreateIdempotencyKey", () => {
  it("reuses the current key when it already exists", () => {
    expect(getOrCreateIdempotencyKey("existing-key", () => "new-key")).toBe("existing-key");
  });

  it("creates a key when the current one is empty", () => {
    const generator = vi.fn(() => "generated-key");
    expect(getOrCreateIdempotencyKey("", generator)).toBe("generated-key");
    expect(generator).toHaveBeenCalledTimes(1);
  });
});

describe("receipt OCR BFF requests", () => {
  it("maps backend receipt paths and query strings to the BFF", () => {
    expect(toBffUrl("/receipts?limit=20&cursor=next")).toBe("/api/bff/receipts?limit=20&cursor=next");
    expect(toBffUrl("/receipts/id/preview/content")).toBe("/api/bff/receipts/id/preview/content");
  });

  it("uploads the identical FormData without setting Content-Type or Authorization", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(JSON.stringify({ receiptId: "r1" })));
    vi.stubGlobal("fetch", fetchMock);
    const body = new FormData();
    body.append("file", new File(["receipt"], "receipt.png", { type: "image/png" }));

    await requestJson("/receipts/r1/binary", t, { method: "POST", body });

    expect(fetchMock).toHaveBeenCalledWith("/api/bff/receipts/r1/binary", expect.objectContaining({ body }));
    const headers = fetchMock.mock.calls[0][1].headers as Headers;
    expect(headers.has("Content-Type")).toBe(false);
    expect(headers.has("Authorization")).toBe(false);
  });

  it("preserves idempotency headers across a 503 and subsequent recovery", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ error: { code: "SERVICE_UNAVAILABLE" } }), { status: 503 }),
      )
      .mockResolvedValueOnce(new Response(JSON.stringify({ transactionId: "txn-1" })));
    vi.stubGlobal("fetch", fetchMock);

    await expect(
      requestJson("/drafts/d1/confirm", t, {
        method: "POST",
        headers: { "Idempotency-Key": "idem-1" },
        body: "{}",
      }),
    ).rejects.toThrow();

    await expect(
      requestJson<{ transactionId: string }>("/drafts/d1/confirm", t, {
        method: "POST",
        headers: { "Idempotency-Key": "idem-1" },
        body: "{}",
      }),
    ).resolves.toEqual({ transactionId: "txn-1" });

    const headers = fetchMock.mock.calls[0][1].headers as Headers;
    expect(headers.get("Idempotency-Key")).toBe("idem-1");
    expect((fetchMock.mock.calls[1][1].headers as Headers).get("Idempotency-Key")).toBe("idem-1");
  });

  it("localizes polling network errors", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("offline")));
    await expect(requestJson("/receipts/r1", t)).rejects.toMatchObject({ code: "NETWORK_ERROR" });
  });
});

describe("product tools source audit", () => {
  const root = resolve(process.cwd(), "src/app/(protected)");
  const walk = (directory: string): string[] =>
    readdirSync(resolve(root, directory), { withFileTypes: true }).flatMap((entry) => {
      const relative = `${directory}/${entry.name}`;
      return entry.isDirectory() ? walk(relative) : /\.[jt]sx?$/.test(entry.name) ? [relative] : [];
    });
  const files = [...walk("tools"), ...walk("import")].sort();

  it.each(files)("uses no browser token management in %s", (file) => {
    const source = readFileSync(resolve(root, file), "utf8");
    expect(source).not.toMatch(
      /auth-client|getAccessToken|refreshAuth|authHeaders|Authorization|Bearer\s|NEXT_PUBLIC_API_BASE_URL/,
    );
  });
});
