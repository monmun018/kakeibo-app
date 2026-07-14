import { describe, expect, it, vi } from "vitest";

import {
  getOrCreateIdempotencyKey,
  requestJson,
  toApiUrl,
} from "../app/(protected)/tools/receipt-ocr/api";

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
  const t = (key: string) => key;

  it("maps protected URLs to the BFF", () => {
    expect(toApiUrl("/receipts/r1")).toBe("/api/bff/receipts/r1");
  });

  it("preserves multipart uploads without browser authorization", async () => {
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(Response.json({ receiptId: "r1" }));
    vi.stubGlobal("fetch", fetchMock);
    const form = new FormData();
    form.append("file", new Blob(["image"]), "receipt.jpg");

    await requestJson("/receipts/r1/binary", t, { method: "POST", body: form });

    expect(fetchMock.mock.calls[0][0]).toBe("/api/bff/receipts/r1/binary");
    const init = fetchMock.mock.calls[0][1]!;
    expect(init.body).toBe(form);
    const headers = new Headers(init.headers);
    expect(headers.has("Authorization")).toBe(false);
    expect(headers.has("Content-Type")).toBe(false);
  });
});
