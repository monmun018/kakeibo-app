import { describe, expect, it } from "vitest";
import { matchesMerchantEvidence } from "../features/receipts/evidence";

describe("receipt merchant evidence", () => {
  it("does not associate a different OCR line with the merchant field", () => {
    expect(matchesMerchantEvidence("2025/12/20 PA持ち帰り", "VA")).toBe(false);
    expect(matchesMerchantEvidence(null, "VA")).toBe(false);
    expect(matchesMerchantEvidence("FamilyMart", "FamilyMart Shibuya")).toBe(false);
  });

  it("accepts the same value after Unicode and whitespace normalization", () => {
    expect(matchesMerchantEvidence(" ＦａｍｉｌｙＭａｒｔ ", "familymart")).toBe(true);
    expect(matchesMerchantEvidence("やきとり山長南多摩駅前店", "やきとり山長南多摩駅前店")).toBe(true);
  });
});
