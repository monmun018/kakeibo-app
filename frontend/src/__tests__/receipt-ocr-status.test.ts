import { describe, expect, it } from "vitest";

import {
  canRetryReceipt,
  formatProcessingStage,
  formatReceiptStatus,
} from "../app/(protected)/tools/receipt-ocr/status";

const t = (key: string) =>
  (
    {
      "receiptOcr.status.processingStage.AI_PARSING": "Parsing receipt",
      "receiptOcr.status.receiptStatus.READY_FOR_REVIEW": "Ready for review",
    } as Record<string, string>
  )[key] ?? key;

describe("receipt OCR status helpers", () => {
  it("formats processing stage labels", () => {
    expect(formatProcessingStage("AI_PARSING", t)).toBe("Parsing receipt");
  });

  it("formats receipt status labels", () => {
    expect(formatReceiptStatus("READY_FOR_REVIEW", t)).toBe("Ready for review");
  });

  it("returns whether retry CTA should be shown", () => {
    expect(canRetryReceipt("FAILED", true)).toBe(true);
    expect(canRetryReceipt("FAILED", false)).toBe(false);
    expect(canRetryReceipt("PROCESSING", true)).toBe(false);
  });

  it("returns unknown values as-is", () => {
    expect(formatProcessingStage("CUSTOM_STAGE", t)).toBe("CUSTOM_STAGE");
  });
});
