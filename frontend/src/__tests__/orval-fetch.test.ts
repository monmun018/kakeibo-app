import { beforeEach, describe, expect, it, vi } from "vitest";

const { bffRequest } = vi.hoisted(() => ({ bffRequest: vi.fn() }));

vi.mock("../lib/bff-request", () => ({
  bffRequest,
}));

import { orvalFetch } from "../lib/orval-fetch";

describe("orvalFetch", () => {
  beforeEach(() => {
    bffRequest.mockReset();
    bffRequest.mockResolvedValue({ ok: true });
  });

  it("delegates relative JSON requests to bffRequest without bypassing the BFF", async () => {
    await orvalFetch("/transactions", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ amount: 100 }),
    });

    expect(bffRequest).toHaveBeenCalledWith("/transactions", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ amount: 100 }),
    });
  });

  it("preserves empty-response request options", async () => {
    await orvalFetch("/transactions", { method: "GET" });

    expect(bffRequest).toHaveBeenCalledWith("/transactions", { method: "GET" });
  });

  it("preserves BFF errors for callers to handle", async () => {
    const error = new Error("UNAUTHORIZED");
    bffRequest.mockRejectedValueOnce(error);

    await expect(orvalFetch("/transactions", { method: "GET" })).rejects.toBe(error);
  });
});
