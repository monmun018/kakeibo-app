import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { generateUuid } from "../lib/uuid";

describe("generateUuid", () => {
  const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

  it("generates a valid RFC 4122 v4 UUID in standard secure context", () => {
    const uuid = generateUuid();
    expect(uuid).toMatch(UUID_REGEX);
  });

  it("falls back to crypto.getRandomValues when crypto.randomUUID is not available (e.g. non-secure HTTP)", () => {
    const originalCrypto = globalThis.crypto;
    try {
      // Mock non-secure context where randomUUID is undefined
      const mockCrypto = {
        getRandomValues: (buffer: Uint8Array) => {
          for (let i = 0; i < buffer.length; i++) {
            buffer[i] = Math.floor(Math.random() * 256);
          }
          return buffer;
        },
      } as unknown as Crypto;

      vi.stubGlobal("crypto", mockCrypto);
      const uuid = generateUuid();
      expect(uuid).toMatch(UUID_REGEX);
    } finally {
      vi.stubGlobal("crypto", originalCrypto);
    }
  });

  it("falls back to Math.random when crypto is completely undefined", () => {
    const originalCrypto = globalThis.crypto;
    try {
      vi.stubGlobal("crypto", undefined);
      const uuid = generateUuid();
      expect(uuid).toMatch(UUID_REGEX);
    } finally {
      vi.stubGlobal("crypto", originalCrypto);
    }
  });
});
