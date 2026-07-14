import { describe, expect, it, vi } from "vitest";

import { getOrCreateIdempotencyKey } from "../app/(protected)/tools/receipt-ocr/api";

describe("getOrCreateIdempotencyKey", () => {
  it("reuses the current key when it already exists", () => {
    expect(getOrCreateIdempotencyKey("existing-key", () => "new-key")).toBe("existing-key");
  });

  it("creates a key when the current one is empty", () => {
    const generator = vi.fn(() => "generated-key");
    expect(getOrCreateIdempotencyKey("", generator)).toBe("generated-key");
    expect(generator).toHaveBeenCalledTimes(1);
  });
});
