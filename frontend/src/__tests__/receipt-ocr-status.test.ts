import { describe, expect, it } from "vitest";

import { formatJobProgress } from "../app/tools/receipt-ocr/status";

describe("formatJobProgress", () => {
  it("prefers stage over status", () => {
    expect(formatJobProgress("LLM_REQUESTING", "RUNNING")).toBe("Calling Gemini");
  });

  it("falls back to status when stage is missing", () => {
    expect(formatJobProgress(undefined, "SUCCEEDED")).toBe("Completed");
  });

  it("returns unknown values as-is", () => {
    expect(formatJobProgress("CUSTOM_STAGE", undefined)).toBe("CUSTOM_STAGE");
  });
});
