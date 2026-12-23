import type { ReceiptEvidenceItem } from "./model";

const DATE_NOISE_PATTERN =
  /(レシート\s*no|伝票\s*no|登録番号|tel|電話|fax|会員|カード番号|端末|承認番号|口座|郵便|\b\d{4}-\d{2,4}-\d{4}\b)/i;

const DATE_PATTERN = /(?<!\d)(20\d{2})\s*[-/.年]\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})\s*日?(?!\d)/g;

const MERCHANT_TITLE_NOISE =
  /^(?:[A-Za-z0-9]{1,3}\s+)?(領収書|領収証|レシート|お買い上げ|御買上|明細書|お客様控え|店舗控え|売上票|クレジット控え|控)$/;

function normalizeText(text: string | null | undefined): string {
  return (text ?? "").normalize("NFKC").trim();
}

function dedupeKey(text: string | null | undefined): string {
  return normalizeText(text)
    .replace(/[\s　]+/g, "")
    .toLocaleLowerCase();
}

/** Returns whether OCR text supports the merchant value currently shown to the user. */
export function matchesMerchantEvidence(
  extractedText: string | null | undefined,
  value: string | null | undefined,
): boolean {
  const source = normalizeText(extractedText).toLocaleLowerCase();
  return source.length > 0 && source === normalizeText(value).toLocaleLowerCase();
}

/**
 * Extracts a validated YYYY-MM-DD calendar date from OCR evidence text, rejecting receipt IDs,
 * phone numbers, and impossible calendar dates.
 */
export function extractIsoDateFromEvidence(extractedText: string | null | undefined): string | null {
  const norm = normalizeText(extractedText);
  if (!norm || DATE_NOISE_PATTERN.test(norm)) {
    return null;
  }
  DATE_PATTERN.lastIndex = 0;
  let match: RegExpExecArray | null;
  while ((match = DATE_PATTERN.exec(norm)) !== null) {
    const year = Number(match[1]);
    const month = Number(match[2]);
    const day = Number(match[3]);
    if (year < 2000 || year > 2100 || month < 1 || month > 12 || day < 1 || day > 31) {
      continue;
    }
    const candidate = new Date(Date.UTC(year, month - 1, day));
    if (
      candidate.getUTCFullYear() === year &&
      candidate.getUTCMonth() === month - 1 &&
      candidate.getUTCDate() === day
    ) {
      return `${String(year).padStart(4, "0")}-${String(month).padStart(2, "0")}-${String(day).padStart(2, "0")}`;
    }
  }
  return null;
}

/** Returns whether OCR date evidence matches the YYYY-MM-DD value currently shown in the form. */
export function matchesDateEvidence(
  extractedText: string | null | undefined,
  value: string | null | undefined,
): boolean {
  const target = normalizeText(value);
  if (!target) return false;
  return extractIsoDateFromEvidence(extractedText) === target;
}

export interface MerchantCandidate {
  value: string;
  evidence: ReceiptEvidenceItem;
  confidenceScore: number | null;
}

/** Extracts up to `limit` deduplicated merchant candidates from receipt evidence items. */
export function extractMerchantCandidates(
  evidence: ReceiptEvidenceItem[] | undefined,
  limit = 5,
): MerchantCandidate[] {
  if (!evidence?.length) return [];
  const seen = new Set<string>();
  const result: MerchantCandidate[] = [];
  for (const item of evidence) {
    if (item.fieldPath !== "merchantName") continue;
    const text = normalizeText(item.extractedText);
    const key = dedupeKey(text);
    if (!key || key.length < 2 || MERCHANT_TITLE_NOISE.test(text) || MERCHANT_TITLE_NOISE.test(key)) {
      continue;
    }
    if (seen.has(key)) continue;
    seen.add(key);
    result.push({
      value: text,
      evidence: item,
      confidenceScore: typeof item.confidenceScore === "number" ? item.confidenceScore : null,
    });
    if (result.length >= limit) break;
  }
  return result;
}

export interface DateCandidate {
  isoDate: string;
  displayText: string;
  evidence: ReceiptEvidenceItem;
}

/** Extracts up to `limit` deduplicated valid calendar date candidates from receipt evidence. */
export function extractDateCandidates(
  evidence: ReceiptEvidenceItem[] | undefined,
  limit = 3,
): DateCandidate[] {
  if (!evidence?.length) return [];
  const seen = new Set<string>();
  const result: DateCandidate[] = [];
  for (const item of evidence) {
    if (item.fieldPath !== "transactionDate") continue;
    const isoDate = extractIsoDateFromEvidence(item.extractedText);
    if (!isoDate || seen.has(isoDate)) continue;
    seen.add(isoDate);
    result.push({
      isoDate,
      displayText: normalizeText(item.extractedText),
      evidence: item,
    });
    if (result.length >= limit) break;
  }
  return result;
}

/** Checks whether an evidence item has valid normalized 0..1000 bounding-box coordinates. */
export function hasValidEvidenceBox(item: ReceiptEvidenceItem): boolean {
  const box = item.boundingBox;
  return (
    box != null &&
    typeof box.ymin === "number" &&
    typeof box.xmin === "number" &&
    typeof box.ymax === "number" &&
    typeof box.xmax === "number" &&
    box.ymin >= 0 &&
    box.xmin >= 0 &&
    box.ymax <= 1000 &&
    box.xmax <= 1000 &&
    box.ymax > box.ymin &&
    box.xmax > box.xmin
  );
}
