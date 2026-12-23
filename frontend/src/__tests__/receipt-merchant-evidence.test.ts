import { describe, expect, it } from "vitest";
import {
  extractDateCandidates,
  extractIsoDateFromEvidence,
  extractMerchantCandidates,
  matchesDateEvidence,
  matchesMerchantEvidence,
} from "../features/receipts/evidence";
import type { ReceiptEvidenceItem } from "../features/receipts/model";

function ev(
  id: string,
  fieldPath: string,
  extractedText: string,
  confidenceScore?: number,
): ReceiptEvidenceItem {
  return {
    id,
    fieldPath,
    pageNumber: 1,
    boundingBox: { ymin: 100, xmin: 100, ymax: 140, xmax: 800 },
    extractedText,
    confidenceScore: confidenceScore ?? null,
  };
}

describe("receipt evidence helpers", () => {
  it("does not associate a different OCR line with the merchant field", () => {
    expect(matchesMerchantEvidence("2025/12/20 PA持ち帰り", "VA")).toBe(false);
    expect(matchesMerchantEvidence(null, "VA")).toBe(false);
    expect(matchesMerchantEvidence("FamilyMart", "FamilyMart Shibuya")).toBe(false);
  });

  it("accepts the same value after Unicode and whitespace normalization", () => {
    expect(matchesMerchantEvidence(" ＦａｍｉｌｙＭａｒｔ ", "familymart")).toBe(true);
    expect(matchesMerchantEvidence("やきとり山長南多摩駅前店", "やきとり山長南多摩駅前店")).toBe(true);
    expect(matchesMerchantEvidence("サン ドラッグ町田店", "サンドラッグ町田店")).toBe(true);
  });

  it("extracts spaced Japanese dates and rejects receipt numbers and impossible dates", () => {
    expect(extractIsoDateFromEvidence("2026年 11月 25日 (水) 11:36TM")).toBe("2026-11-25");
    expect(extractIsoDateFromEvidence("2026/11/5")).toBe("2026-11-05");
    expect(extractIsoDateFromEvidence("レシートNo:0029-02-8031-00009922")).toBeNull();
    expect(extractIsoDateFromEvidence("レシ-トNo:0000-00-0000-00000001")).toBeNull();
    expect(extractIsoDateFromEvidence("登銀番号:T1-0000-0000-0000")).toBeNull();
    expect(extractIsoDateFromEvidence("TEL 042-729-3199")).toBeNull();
    expect(extractIsoDateFromEvidence("2026-02-30")).toBeNull();
  });

  it("keeps timestamp evidence separate from phone numbers", () => {
    expect(extractIsoDateFromEvidence("2026-11-25 11:36")).toBe("2026-11-25");
    expect(extractIsoDateFromEvidence("2026-11-25 9:15")).toBe("2026-11-25");
    expect(extractIsoDateFromEvidence("042 ー 729 ー 3199 2026/11/25")).toBeNull();
  });

  it("distinguishes contact labels from merchant names", () => {
    const items = [
      ev("1", "merchantName", "WHITE LILY 駅前店"),
      ev("2", "merchantName", "HOTEL SAKURA"),
      ev("3", "merchantName", "T E L：03-0123-4567"),
      ev("4", "merchantName", "FAX: 0312345678"),
    ];
    expect(extractMerchantCandidates(items).map((c) => c.value)).toEqual([
      "WHITE LILY 駅前店",
      "HOTEL SAKURA",
    ]);
  });

  it("filters part-time ads while keeping department stores", () => {
    const items = [
      ev("1", "merchantName", "パートさん大歓迎"),
      ev("2", "merchantName", "パ ｰ ト：てすと"),
      ev("3", "merchantName", "さくらデパート"),
    ];
    expect(extractMerchantCandidates(items).map((c) => c.value)).toEqual(["さくらデパート"]);
  });

  it("matches date evidence strictly against the active form date", () => {
    expect(matchesDateEvidence("2026年 11月 25日 (水) 11:36TM", "2026-11-25")).toBe(true);
    expect(matchesDateEvidence("2026年 11月 25日 (水) 11:36TM", "2026-11-26")).toBe(false);
    expect(matchesDateEvidence("レシートNo:0029-02-8031-00009922", "2026-11-25")).toBe(false);
  });

  it("deduplicates and filters noisy merchant candidates up to 5 items", () => {
    const items = [
      ev("1", "merchantName", "RR 領収書"),
      ev("1b", "merchantName", "登銀番号:T1-0000-0000-0000", 0.95),
      ev("1c", "merchantName", "採用担当:たなかたろう", 0.96),
      ev("1d", "merchantName", "採用 担 当 : てすと", 0.95),
      ev("1e", "merchantName", "レシ-トNo:0000-00-0000-00000001", 0.95),
      ev("1f", "merchantName", "合計 ¥1,280"),
      ev("2", "merchantName", "サクラドラッグ駅前店", 0.96),
      ev("3", "merchantName", "サクラドラッグ", 0.94),
      ev("4", "merchantName", "サクラドラッグ駅前店", 0.8), // dup
      ev("5", "merchantName", "さくら薬局", 0.85),
      ev("6", "merchantName", "みどりマート", 0.82),
      ev("7", "merchantName", "あおばストア", 0.81),
      ev("8", "merchantName", "ひまわりカフェ", 0.8),
    ];
    expect(extractMerchantCandidates(items, 5).map((c) => c.value)).toEqual([
      "サクラドラッグ駅前店",
      "サクラドラッグ",
      "さくら薬局",
      "みどりマート",
      "あおばストア",
    ]);
  });

  it("extracts deduplicated valid date candidates", () => {
    const items = [
      ev("1", "transactionDate", "レシートNo:0029-02-8031-00009922"),
      ev("2", "transactionDate", "2026年 11月 25日 (水) 18:42"),
      ev("3", "transactionDate", "2026/11/25"),
      ev("4", "transactionDate", "返品期限 2026/12/02 まで"),
    ];
    expect(extractDateCandidates(items, 3).map((d) => d.isoDate)).toEqual(["2026-11-25", "2026-12-02"]);
  });
});
