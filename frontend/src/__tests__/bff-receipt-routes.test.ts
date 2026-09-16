import { describe, it, expect, vi } from "vitest";

vi.mock("server-only", () => ({}));

import { isAllowed } from "../app/api/bff/proxy-policy";
import { GET as handleSse } from "../app/api/bff/receipt-events/route";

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
});
