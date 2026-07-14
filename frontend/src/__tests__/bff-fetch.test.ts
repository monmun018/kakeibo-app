import {
  bffFetch,
  resetBffRedirectForTests,
  setBffRedirectForTests,
} from "../lib/bff-fetch";

describe("bffFetch", () => {
  beforeEach(() => {
    resetBffRedirectForTests();
    document.documentElement.lang = "vi";
  });

  it("uses the same-origin BFF without a bearer header", async () => {
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response("ok"));
    vi.stubGlobal("fetch", fetchMock);

    await bffFetch("/users/me", { headers: { Authorization: "" } });

    expect(fetchMock).toHaveBeenCalledWith(
      "/api/bff/users/me",
      expect.objectContaining({ credentials: "same-origin" }),
    );
    const headers = new Headers(fetchMock.mock.calls[0][1]?.headers);
    expect(headers.get("authorization")).toBeNull();
    expect(headers.get("accept-language")).toBe("vi");
  });

  it("does not refresh and redirects only once for concurrent 401 responses", async () => {
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 401 }));
    vi.stubGlobal("fetch", fetchMock);
    const assign = vi.fn();
    setBffRedirectForTests(assign);

    await Promise.all([bffFetch("/accounts"), bffFetch("/transactions")]);

    expect(fetchMock).toHaveBeenCalledTimes(2);
    expect(assign).toHaveBeenCalledTimes(1);
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes("refresh"))).toBe(false);
  });

  it("returns a recoverable 503 unchanged", async () => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>().mockResolvedValue(new Response(null, { status: 503 })));
    expect((await bffFetch("/reports/net-worth")).status).toBe(503);
  });
});
