import { beforeEach, describe, expect, it, vi } from "vitest";

const bffFetch = vi.hoisted(() => vi.fn());
vi.mock("../lib/bff-fetch", () => ({ bffFetch }));

import { BffRequestError, bffRequest } from "../lib/bff-request";

describe("bffRequest", () => {
  beforeEach(() => {
    bffFetch.mockReset();
  });

  it("prefixes a relative feature path and returns canonical JSON", async () => {
    bffFetch.mockResolvedValue(
      new Response(JSON.stringify({ items: [1, 2, 3] }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      }),
    );

    const result = await bffRequest<{ items: number[] }>("/transactions?page=0");
    expect(result).toEqual({ items: [1, 2, 3] });
    expect(bffFetch).toHaveBeenCalledWith(
      "/api/bff/transactions?page=0",
      expect.objectContaining({
        headers: expect.any(Headers),
      }),
    );
  });

  it("normalizes an API error without localizing it and sets Error.message to stable code", async () => {
    bffFetch.mockResolvedValue(
      new Response(
        JSON.stringify({
          error: {
            code: "VALIDATION_ERROR",
            message: "mutable server wording",
            details: { fields: { amount: { messageKey: "apiErrors.validation.positive" } } },
          },
        }),
        { status: 422 },
      ),
    );

    const promise = bffRequest("/transactions");
    await expect(promise).rejects.toThrow("VALIDATION_ERROR");
    await expect(promise).rejects.toMatchObject({
      name: "BffRequestError",
      status: 422,
      code: "VALIDATION_ERROR",
      serverMessage: "mutable server wording",
      fields: { amount: { messageKey: "apiErrors.validation.positive" } },
    });
  });

  it("uses stable codes for network error and invalid successful JSON", async () => {
    bffFetch.mockRejectedValueOnce(new TypeError("Failed to fetch"));
    await expect(bffRequest("/accounts")).rejects.toMatchObject({
      name: "BffRequestError",
      code: "NETWORK_ERROR",
    });

    bffFetch.mockResolvedValueOnce(new Response("not-valid-json", { status: 200 }));
    await expect(bffRequest("/accounts")).rejects.toMatchObject({
      name: "BffRequestError",
      code: "INVALID_RESPONSE",
      status: 200,
    });
  });

  it("serializes json body and sets Content-Type application/json only if absent while preserving caller headers", async () => {
    bffFetch.mockResolvedValue(new Response(JSON.stringify({ success: true }), { status: 200 }));

    await bffRequest("/accounts", {
      method: "POST",
      json: { name: "Checking" },
      headers: { "X-Custom-Header": "custom-val" },
    });

    expect(bffFetch).toHaveBeenCalledTimes(1);
    const callArgs = bffFetch.mock.calls[0];
    expect(callArgs[0]).toBe("/api/bff/accounts");
    expect(callArgs[1].method).toBe("POST");
    expect(callArgs[1].body).toBe(JSON.stringify({ name: "Checking" }));

    const headers = callArgs[1].headers as Headers;
    expect(headers.get("Content-Type")).toBe("application/json");
    expect(headers.get("X-Custom-Header")).toBe("custom-val");
  });

  it("preserves caller Content-Type header when json option is present", async () => {
    bffFetch.mockResolvedValue(new Response(JSON.stringify({ success: true }), { status: 200 }));

    await bffRequest("/accounts", {
      method: "POST",
      json: { name: "Checking" },
      headers: { "Content-Type": "application/vnd.api+json" },
    });

    const headers = bffFetch.mock.calls[0][1].headers as Headers;
    expect(headers.get("Content-Type")).toBe("application/vnd.api+json");
  });

  it.each(["POST", "PATCH", "PUT", "DELETE"])(
    "sets JSON Content-Type for a bodyless %s mutation",
    async (method) => {
      bffFetch.mockResolvedValue(new Response(null, { status: 204 }));

      await bffRequest("/items/1", { method });

      const callArgs = bffFetch.mock.calls[0];
      expect(callArgs[1].body).toBeUndefined();
      expect((callArgs[1].headers as Headers).get("Content-Type")).toBe("application/json");
    },
  );

  it("passes FormData body unchanged without setting Content-Type", async () => {
    bffFetch.mockResolvedValue(new Response(JSON.stringify({ id: "receipt-1" }), { status: 200 }));

    const formData = new FormData();
    formData.append("file", new Blob(["test"]), "receipt.png");

    await bffRequest("/receipts/ocr", {
      method: "POST",
      body: formData,
      headers: { "X-Request-Id": "req-123" },
    });

    const callArgs = bffFetch.mock.calls[0];
    expect(callArgs[1].body).toBe(formData);
    const headers = callArgs[1].headers as Headers;
    expect(headers.has("Content-Type")).toBe(false);
    expect(headers.get("X-Request-Id")).toBe("req-123");
  });

  it("returns undefined for successful 204 and 205 responses", async () => {
    bffFetch.mockResolvedValueOnce(new Response(null, { status: 204 }));
    await expect(bffRequest("/items/1", { method: "DELETE" })).resolves.toBeUndefined();

    bffFetch.mockResolvedValueOnce(new Response(null, { status: 205 }));
    await expect(bffRequest("/items/1", { method: "RESET" })).resolves.toBeUndefined();
  });

  it("returns undefined for empty successful 200 response", async () => {
    bffFetch.mockResolvedValueOnce(new Response("", { status: 200 }));
    await expect(bffRequest("/ping")).resolves.toBeUndefined();

    bffFetch.mockResolvedValueOnce(new Response("   ", { status: 200 }));
    await expect(bffRequest("/ping")).resolves.toBeUndefined();
  });

  it("supports responseType text", async () => {
    bffFetch.mockResolvedValue(new Response("hello world", { status: 200 }));

    const text = await bffRequest<string>("/export/csv", { responseType: "text" });
    expect(text).toBe("hello world");
  });

  it("returns undefined for empty text responseType", async () => {
    bffFetch.mockResolvedValue(new Response("", { status: 200 }));

    const text = await bffRequest<string>("/empty-text", { responseType: "text" });
    expect(text).toBeUndefined();
  });

  it("supports responseType blob", async () => {
    const blobContent = new Blob(["pdf data"], { type: "application/pdf" });
    bffFetch.mockResolvedValue(new Response(blobContent, { status: 200 }));

    const result = await bffRequest<Blob>("/export/pdf", { responseType: "blob" });
    expect(result).toBeTruthy();
    expect((result as Blob).size).toBeGreaterThan(0);
  });

  it("rethrows AbortError unchanged", async () => {
    const abortError = new Error("The operation was aborted");
    abortError.name = "AbortError";
    bffFetch.mockRejectedValue(abortError);

    await expect(bffRequest("/long-polling")).rejects.toBe(abortError);
  });

  it("rejects invalid path forms before fetch with TypeError", async () => {
    await expect(bffRequest("transactions")).rejects.toThrow(TypeError);
    await expect(bffRequest("transactions")).rejects.toThrow(
      "bffRequest requires a relative path beginning with /",
    );

    await expect(bffRequest("//evil.example/transactions")).rejects.toThrow(TypeError);
    await expect(bffRequest("//evil.example/transactions")).rejects.toThrow(
      "bffRequest requires a relative path beginning with /",
    );

    expect(bffFetch).not.toHaveBeenCalled();
  });

  it("rethrows bffFetch same-origin URL TypeError unchanged", async () => {
    const urlTypeError = new TypeError("bffFetch only accepts same-origin /api/ URLs");
    bffFetch.mockRejectedValue(urlTypeError);

    await expect(bffRequest("/test%2fpath")).rejects.toBe(urlTypeError);
  });

  it("maps non-JSON error body to BffRequestError with code UNKNOWN and status", async () => {
    bffFetch.mockResolvedValue(new Response("500 Internal Server Error HTML", { status: 500 }));

    await expect(bffRequest("/crash")).rejects.toMatchObject({
      name: "BffRequestError",
      code: "UNKNOWN",
      status: 500,
      details: {},
      fields: {},
    });
  });
});
