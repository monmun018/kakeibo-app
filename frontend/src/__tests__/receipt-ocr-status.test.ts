import { describe, expect, it } from "vitest";

import { canRetryReceipt, formatProcessingStage, formatReceiptStatus } from "../app/tools/receipt-ocr/status";

describe("receipt OCR status helpers", () => {
  it("formats processing stage labels", () => {
    expect(formatProcessingStage("AI_PARSING")).toBe("Parsing receipt");
  });

  it("formats receipt status labels", () => {
    expect(formatReceiptStatus("READY_FOR_REVIEW")).toBe("Ready for review");
  });

  it("returns whether retry CTA should be shown", () => {
    expect(canRetryReceipt("FAILED", true)).toBe(true);
    expect(canRetryReceipt("FAILED", false)).toBe(false);
    expect(canRetryReceipt("PROCESSING", true)).toBe(false);
  });

  it("returns unknown values as-is", () => {
    expect(formatProcessingStage("CUSTOM_STAGE")).toBe("CUSTOM_STAGE");
  });
});
