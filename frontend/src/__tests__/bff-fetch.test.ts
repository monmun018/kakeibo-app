import { beforeEach, describe, expect, it, vi } from "vitest";

const navigateToSessionExpired = vi.hoisted(() => vi.fn());

vi.mock("../lib/bff-navigation", () => ({ navigateToSessionExpired }));

async function loadBffFetch() {
  return (await import("../lib/bff-fetch")).bffFetch;
}

describe("bffFetch", () => {
  beforeEach(() => {
    vi.useRealTimers();
    vi.resetModules();
    vi.restoreAllMocks();
    navigateToSessionExpired.mockReset();
  });

  it("uses same-origin credentials while preserving caller headers and body", async () => {
    const response = new Response("{}", { status: 200 });
    const fetchMock = vi.fn().mockResolvedValue(response);
    vi.stubGlobal("fetch", fetchMock);
    const body = JSON.stringify({ value: 1 });
    const bffFetch = await loadBffFetch();

    await expect(
      bffFetch("/api/bff/items", {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-Correlation-Id": "corr-1" },
        body,
      }),
    ).resolves.toBe(response);

    expect(fetchMock).toHaveBeenCalledWith(
      "/api/bff/items",
      expect.objectContaining({
        method: "POST",
        credentials: "same-origin",
        body,
        headers: expect.any(Headers),
      }),
    );
    const headers = fetchMock.mock.calls[0][1].headers as Headers;
    expect(headers.get("Content-Type")).toBe("application/json");
    expect(headers.get("X-Correlation-Id")).toBe("corr-1");
    expect(headers.has("Authorization")).toBe(false);
  });

  it("normalizes a safe same-origin absolute URL", async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response("{}"));
    vi.stubGlobal("fetch", fetchMock);
    const bffFetch = await loadBffFetch();

    await bffFetch(`${window.location.origin}/api/bff/items?q=one`);

    expect(fetchMock).toHaveBeenCalledWith("/api/bff/items?q=one", expect.any(Object));
  });

  it.each([
    "https://evil.example/api/bff/users/me",
    "//evil.example/api/bff/users/me",
    "/\\evil.example/api/bff/users/me",
    "/api/bff/items\nnext",
    "/api/bff/%0aitems",
    "/api/bff/%5citems",
    "/api/bff/%7Fitems",
    "/not-api/items",
  ])("rejects unsafe URL %s", async (input) => {
    const bffFetch = await loadBffFetch();
    await expect(bffFetch(input)).rejects.toThrow(/same-origin \/api/i);
  });

  it.each([
    ["username", "user", ""],
    ["password", "user", "secret"],
  ])("rejects URL %s even on the current origin", async (_label, username, password) => {
    const url = new URL("/api/bff/items", window.location.origin);
    url.username = username;
    url.password = password;
    const bffFetch = await loadBffFetch();
    await expect(bffFetch(url.href)).rejects.toThrow(/same-origin \/api/i);
  });

  it("navigates once through session-expired when concurrent requests receive 401", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 401 })));
    const bffFetch = await loadBffFetch();

    await Promise.all([bffFetch("/api/bff/a"), bffFetch("/api/bff/b")]);

    expect(navigateToSessionExpired).toHaveBeenCalledTimes(1);
  });

  it("releases the guard immediately when navigation throws", async () => {
    navigateToSessionExpired.mockImplementationOnce(() => {
      throw new Error("navigation blocked");
    });
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 401 })));
    const bffFetch = await loadBffFetch();

    await expect(bffFetch("/api/bff/a")).resolves.toHaveProperty("status", 401);
    await bffFetch("/api/bff/b");

    expect(navigateToSessionExpired).toHaveBeenCalledTimes(2);
  });

  it("releases the guard after canceled navigation timeout", async () => {
    vi.useFakeTimers();
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(null, { status: 401 })));
    const bffFetch = await loadBffFetch();

    await bffFetch("/api/bff/a");
    await bffFetch("/api/bff/b");
    expect(navigateToSessionExpired).toHaveBeenCalledTimes(1);

    await vi.advanceTimersByTimeAsync(2_000);
    await bffFetch("/api/bff/c");
    expect(navigateToSessionExpired).toHaveBeenCalledTimes(2);
  });

  it("returns 503 unchanged without redirecting", async () => {
    const response = new Response(null, { status: 503 });
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(response));
    const bffFetch = await loadBffFetch();

    await expect(bffFetch("/api/bff/users/me")).resolves.toBe(response);
    expect(navigateToSessionExpired).not.toHaveBeenCalled();
  });
});
