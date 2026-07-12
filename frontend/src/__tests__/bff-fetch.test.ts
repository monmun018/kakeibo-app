import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { __resetBffFetchForTests, __setBffRedirectForTests, bffFetch } from "../lib/bff-fetch";

describe("bffFetch", () => {
  beforeEach(() => {
    __resetBffFetchForTests();
    vi.restoreAllMocks();
  });

  afterEach(() => __resetBffFetchForTests());

  it("uses same-origin credentials while preserving caller headers and body", async () => {
    const response = new Response("{}", { status: 200 });
    const fetchMock = vi.fn().mockResolvedValue(response);
    vi.stubGlobal("fetch", fetchMock);
    const body = JSON.stringify({ value: 1 });

    await expect(bffFetch("/api/bff/items", {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-Correlation-Id": "corr-1" },
      body,
    })).resolves.toBe(response);

    expect(fetchMock).toHaveBeenCalledWith("/api/bff/items", expect.objectContaining({
      method: "POST",
      credentials: "same-origin",
      body,
      headers: expect.any(Headers),
    }));
    const headers = fetchMock.mock.calls[0][1].headers as Headers;
    expect(headers.get("Content-Type")).toBe("application/json");
    expect(headers.get("X-Correlation-Id")).toBe("corr-1");
    expect(headers.has("Authorization")).toBe(false);
  });

  it("rejects cross-origin URLs", async () => {
    await expect(bffFetch("https://evil.example/api/bff/users/me")).rejects.toThrow(/same-origin/i);
  });

  it("redirects once when concurrent requests receive 401", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);
    const assign = vi.fn();
    __setBffRedirectForTests(assign);

    await Promise.all([bffFetch("/api/bff/a"), bffFetch("/api/bff/b")]);

    expect(assign).toHaveBeenCalledTimes(1);
  });

  it("returns 503 unchanged without redirecting", async () => {
    const response = new Response(null, { status: 503 });
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(response));
    const assign = vi.fn();
    __setBffRedirectForTests(assign);

    await expect(bffFetch("/api/bff/users/me")).resolves.toBe(response);
    expect(assign).not.toHaveBeenCalled();
  });
});
