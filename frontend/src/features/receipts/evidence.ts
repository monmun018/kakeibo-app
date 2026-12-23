import type { ReceiptEvidenceItem } from "./model";

const DASH_VARIANTS = /[‐‑‒–—−ーｰ]/g;

// Preserve boundaries between merchant words and between a date and its time.
const CONTACT_NOISE_PATTERN =
  /(?<![a-z])(?:t\s*e\s*l|f\s*a\s*x)(?![a-z])|\b\d{3,}\s*-\s*\d{2,4}\s*-\s*\d{3,}\b/i;

const DATE_NOISE_PATTERN =
  /(レシート\s*no|レシ-ト\s*no|伝票\s*no|\bno\s*[:：.]?\s*\d|登録番号|番号|t\d{1,2}-?\d{4}-?\d{4}-?\d{4}|\bt\d{13}\b|電話|会員|カード番号|端末|承認番号|口座|郵便)/i;

const DATE_PATTERN = /(?<!\d)(20\d{2})\s*[-/.年]\s*(\d{1,2})\s*[-/.月]\s*(\d{1,2})\s*日?(?!\d)/g;

const MERCHANT_TITLE_NOISE =
  /^(?:[A-Za-z0-9]{1,3}\s+)?(領収書|領収証|レシート|お買い上げ|御買上|明細書|お客様控え|店舗控え|売上票|クレジット控え|控)$/;

const MERCHANT_META_NOISE =
  /^(?:合計|小計|total|amount|tổng):?[¥$₫]?\d|(登録番号|番号|t\d{1,2}-?\d{4}-?\d{4}-?\d{4}|\bt\d{13}\b|レシ-ト|レシート\s*no|伝票\s*no|\bno\s*[:：.]?\s*[\d-]|採用|担当|擔当|担當|擔當|スタッフ|アルバイト|^パ-ト$|パ-ト(?:さん|タイム|急募|歓迎|従業員|:)|募集|時給|シフト|電話|〒|https?:\/\/|www\.|レジ|営業時間|定休日|ご利用ありがとう|毎度ありがとう|ありがとうございます|お問い合わせ|お電話|ポイント|会員|口座|承認番号|取扱)/i;

const TIME_RANGE_PATTERN = /\d{1,2}:\d{2}\s*[~〜～-]\s*\d{1,2}:\d{2}/;

const PURE_SYMBOL_OR_NUMBER = /^[\d\s,.\-+*/¥￥$₫():：#%・=]+$/;

function normalizeText(text: string | null | undefined): string {
  return (text ?? "").normalize("NFKC").trim();
}

function normalizeDashes(text: string): string {
  return text.replace(DASH_VARIANTS, "-");
}

function compactText(text: string): string {
  return text.replace(/[\s　]+/g, "");
}

function dedupeKey(text: string | null | undefined): string {
  return compactText(normalizeText(text)).toLocaleLowerCase();
}

function isDateNoiseText(text: string | null | undefined): boolean {
  const norm = normalizeText(text);
  if (!norm) return true;
  const dashNorm = normalizeDashes(norm);
  const dashCompact = compactText(dashNorm);
  return (
    CONTACT_NOISE_PATTERN.test(dashNorm) ||
    DATE_NOISE_PATTERN.test(dashNorm) ||
    DATE_NOISE_PATTERN.test(dashCompact)
  );
}

/** Returns whether OCR text should be ignored as a merchant candidate. */
export function isMerchantNoiseText(text: string | null | undefined): boolean {
  const norm = normalizeText(text);
  const compact = compactText(norm);
  if (compact.length < 2) return true;
  if (PURE_SYMBOL_OR_NUMBER.test(norm)) return true;
  if (MERCHANT_TITLE_NOISE.test(norm) || MERCHANT_TITLE_NOISE.test(compact)) return true;
  const dashNorm = normalizeDashes(norm);
  const dashCompact = compactText(dashNorm);
  if (
    CONTACT_NOISE_PATTERN.test(dashNorm) ||
    MERCHANT_META_NOISE.test(dashNorm) ||
    MERCHANT_META_NOISE.test(dashCompact)
  )
    return true;
  if (TIME_RANGE_PATTERN.test(dashNorm)) return true;
  if (extractIsoDateFromEvidence(norm) !== null) return true;
  return false;
}

/** Returns whether OCR text supports the merchant value currently shown to the user. */
export function matchesMerchantEvidence(
  extractedText: string | null | undefined,
  value: string | null | undefined,
): boolean {
  const source = dedupeKey(extractedText);
  return source.length > 0 && source === dedupeKey(value);
}

/**
 * Extracts a validated YYYY-MM-DD calendar date from OCR evidence text, rejecting receipt IDs,
 * phone numbers, and impossible calendar dates.
 */
export function extractIsoDateFromEvidence(extractedText: string | null | undefined): string | null {
  const norm = normalizeText(extractedText);
  if (!norm || isDateNoiseText(norm)) {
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
    if (!key || key.length < 2 || isMerchantNoiseText(text)) {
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
