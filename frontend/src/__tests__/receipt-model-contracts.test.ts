import { describe, expect, it, vi, afterEach } from "vitest";
import { isValidDraftUpdate, parseReceiptStreamEvent } from "../features/receipts/model";
import { confirmReceipt, patchReceiptDraft } from "../features/receipts/api";

afterEach(() => vi.unstubAllGlobals());

describe("receipt contracts", () => {
  it("accepts opaque event cursors and preserves decimal strings", () => {
    expect(
      parseReceiptStreamEvent(
        JSON.stringify({
          eventId: "opaque:cursor",
          receiptId: "r1",
          aggregateVersion: 2,
          type: "receipt.review-ready",
          occurredAt: "2026-09-07T12:00:00Z",
          payload: { totalAmount: "9007199254740993" },
        }),
      ).payload.totalAmount,
    ).toBe("9007199254740993");
  });

  it.each([
    { eventId: "a", type: "receipt.review-ready" },
    {
      eventId: "a",
      receiptId: "r",
      aggregateVersion: -1,
      type: "receipt.review-ready",
      occurredAt: "2026-09-07T12:00:00Z",
      payload: {},
    },
    {
      eventId: "a",
      receiptId: "r",
      aggregateVersion: 1,
      type: "invented",
      occurredAt: "2026-09-07T12:00:00Z",
      payload: {},
    },
  ])("rejects invalid stream envelopes before cache mutations", (event) => {
    expect(() => parseReceiptStreamEvent(JSON.stringify(event))).toThrow();
  });

  it("permits incomplete drafts and explicit clearing but rejects malformed money", () => {
    expect(isValidDraftUpdate({ merchantName: "Lawson", currency: null, totalAmount: null })).toBe(true);
    expect(isValidDraftUpdate({ totalAmount: "123.45" })).toBe(true);
    expect(isValidDraftUpdate({ totalAmount: "12." })).toBe(false);
    expect(isValidDraftUpdate({ totalAmount: 123 })).toBe(false);
    expect(isValidDraftUpdate({ version: 99 })).toBe(false);
    expect(isValidDraftUpdate([])).toBe(false);
  });

  it("sends partial clear semantics and concurrency headers through the BFF", async () => {
    const requests: Array<{ url: string; init: RequestInit }> = [];
    vi.stubGlobal("fetch", async (url: string, init: RequestInit) => {
      requests.push({ url, init });
      return new Response(JSON.stringify({ version: 3 }), { status: 200 });
    });
    await patchReceiptDraft("r-1", 2, { merchantName: null }, "save-key");
    expect(requests[0].url).toBe("/api/bff/receipts/r-1/draft");
    expect(JSON.parse(requests[0].init.body as string)).toEqual({ merchantName: null });
    expect(new Headers(requests[0].init.headers).get("X-Expected-Version")).toBe("2");
    expect(new Headers(requests[0].init.headers).get("X-Idempotency-Key")).toBe("save-key");
  });

  it("confirms the final full snapshot with expected version and stable replay key", async () => {
    let request: RequestInit = {};
    vi.stubGlobal("fetch", async (_url: string, init: RequestInit) => {
      request = init;
      return new Response(JSON.stringify({ transactionId: "tx" }), { status: 200 });
    });
    const snapshot = {
      merchantName: null,
      transactionDate: "2026-09-07",
      currency: "JPY",
      totalAmount: "1200",
      accountId: "account",
      categoryId: null,
      note: null,
      items: [],
    };
    expect(await confirmReceipt("receipt", 4, snapshot, "confirm-key")).toEqual({ transactionId: "tx" });
    expect(JSON.parse(request.body as string)).toEqual(snapshot);
    expect(new Headers(request.headers).get("X-Expected-Version")).toBe("4");
    expect(new Headers(request.headers).get("X-Idempotency-Key")).toBe("confirm-key");
  });
});
