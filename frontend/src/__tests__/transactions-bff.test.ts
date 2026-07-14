import { bffFetch, resetBffRedirectForTests } from "../lib/bff-fetch";

describe("transaction BFF requests", () => {
  beforeEach(() => resetBffRedirectForTests());

  it("routes transaction reads through the same-origin BFF", async () => {
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(Response.json({ items: [] }));
    vi.stubGlobal("fetch", fetchMock);

    await bffFetch("/transactions?page=0&size=20");

    expect(fetchMock.mock.calls[0][0]).toBe("/api/bff/transactions?page=0&size=20");
    expect(new Headers(fetchMock.mock.calls[0][1]?.headers).has("Authorization")).toBe(false);
  });

  it("preserves multipart import bodies without setting a content type", async () => {
    const fetchMock = vi.fn<typeof fetch>().mockResolvedValue(Response.json({ previewId: "p1" }));
    vi.stubGlobal("fetch", fetchMock);
    const form = new FormData();
    form.append("file", new Blob(["pdf"]), "statement.pdf");

    await bffFetch("/transactions/import/pdf/preview", { method: "POST", body: form });

    const init = fetchMock.mock.calls[0][1]!;
    expect(init.body).toBe(form);
    expect(new Headers(init.headers).has("Content-Type")).toBe(false);
  });
});
