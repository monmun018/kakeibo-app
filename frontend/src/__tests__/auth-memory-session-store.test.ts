vi.mock("server-only", () => ({}));

import { MemorySessionStore } from "../auth/memory-session-store";
import type { TokenSet, WebSession } from "../auth/auth-types";

function tokens(overrides: Partial<TokenSet> = {}): TokenSet {
  return {
    accessToken: "access-next",
    refreshToken: "refresh-next",
    accessTokenExpiresAt: 1_800,
    refreshTokenExpiresAt: 3_000,
    tokenType: "Bearer",
    ...overrides,
  };
}

function session(overrides: Partial<WebSession> = {}): WebSession {
  return {
    userId: "user-1",
    accessToken: "access",
    refreshToken: "refresh",
    accessTokenExpiresAt: 1_500,
    refreshTokenExpiresAt: 2_000,
    tokenType: "Bearer",
    tokenVersion: 0,
    createdAt: 1_000,
    lastSeenAt: 1_000,
    ...overrides,
  };
}

describe("MemorySessionStore", () => {
  it("expires sessions and rejects stale token versions", async () => {
    let now = 1_000;
    const store = new MemorySessionStore({ now: () => now });
    await store.create("sid", session());

    expect(await store.replaceTokens("sid", 1, tokens())).toBe("version-conflict");

    now = 2_001;
    expect(await store.get("sid")).toBeNull();
    expect(await store.replaceTokens("sid", 0, tokens())).toBe("missing");
  });

  it("atomically replaces a complete token set and increments the version", async () => {
    const store = new MemorySessionStore({ now: () => 1_100 });
    await store.create("sid", session());

    expect(await store.replaceTokens("sid", 0, tokens())).toBe("updated");
    expect(await store.get("sid")).toEqual(
      expect.objectContaining({
        ...tokens(),
        tokenVersion: 1,
        userId: "user-1",
      }),
    );
  });

  it("clones sessions on write and read", async () => {
    const store = new MemorySessionStore({ now: () => 1_100 });
    const original = session();
    await store.create("sid", original);
    original.accessToken = "mutated-outside";

    const firstRead = await store.get("sid");
    expect(firstRead?.accessToken).toBe("access");
    if (firstRead) firstRead.accessToken = "mutated-read";
    expect((await store.get("sid"))?.accessToken).toBe("access");
  });

  it("touches active sessions and deletes them", async () => {
    let now = 1_100;
    const store = new MemorySessionStore({ now: () => now });
    await store.create("sid", session());

    now = 1_200;
    await store.touch("sid");
    expect((await store.get("sid"))?.lastSeenAt).toBe(1_200);

    await store.delete("sid");
    expect(await store.get("sid")).toBeNull();
  });

  it("uses owner-safe refresh locks with expiring leases", async () => {
    let now = 1_000;
    const store = new MemorySessionStore({ now: () => now });

    expect(await store.acquire("sid", "owner-a", 100)).toBe(true);
    expect(await store.acquire("sid", "owner-b", 100)).toBe(false);
    expect(await store.extend("sid", "owner-b", 100)).toBe(false);
    expect(await store.release("sid", "owner-b")).toBe(false);
    expect(await store.extend("sid", "owner-a", 200)).toBe(true);

    now = 1_201;
    expect(await store.acquire("sid", "owner-b", 100)).toBe(true);
    expect(await store.release("sid", "owner-a")).toBe(false);
    expect(await store.release("sid", "owner-b")).toBe(true);
  });
});
