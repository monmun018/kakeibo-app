package kakeibo.contexts.receipt.application;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.EvidenceResult;

/**
 * Shared receipt field matching, noise filtering, and evidence consistency checks for merchant
 * names and purchase dates across OCR and heuristic parsing paths.
 */
public final class ReceiptFieldMatcher {

    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;
    private static final int MAX_MERCHANT_LENGTH = 160;
    private static final int MERCHANT_HEADER_LINE_LIMIT = 12;

    private static final Pattern DASH_VARIANTS = Pattern.compile("[‐‑‒–—−ーｰ]");

    // Keep word and digit boundaries so a purchase date cannot join the following time.
    private static final Pattern CONTACT_NOISE =
            Pattern.compile(
                    "(?<![a-z])(?:t\\s*e\\s*l|f\\s*a\\s*x)(?![a-z])|"
                            + "\\b\\d{3,}\\s*-\\s*\\d{2,4}\\s*-\\s*\\d{3,}\\b",
                    Pattern.CASE_INSENSITIVE);

    private static final Pattern DATE_NOISE =
            Pattern.compile(
                    "(レシート\\s*no|レシ-ト\\s*no|伝票\\s*no|\\bno\\s*[:：.]?\\s*\\d|登録番号|番号|"
                            + "t\\d{1,2}-?\\d{4}-?\\d{4}-?\\d{4}|\\bt\\d{13}\\b|"
                            + "電話|会員|カード番号|端末|承認番号|口座|郵便)",
                    Pattern.CASE_INSENSITIVE);

    private static final Pattern NON_PURCHASE_DATE =
            Pattern.compile("(期限|有効|返品|交換|キャンペーン|応募|発行|印字|賞味|消費)");

    private static final Pattern DATE_PATTERN =
            Pattern.compile(
                    "(?<!\\d)(20\\d{2})\\s*[-/.年]\\s*(\\d{1,2})\\s*[-/.月]\\s*(\\d{1,2})\\s*日?(?!\\d)");

    private static final Pattern MERCHANT_TITLE_NOISE =
            Pattern.compile(
                    "^(?:[A-Za-z0-9]{1,3}\\s+)?(領収書|領収証|レシート|お買い上げ|御買上|明細書|お客様控え|店舗控え|売上票|クレジット控え|控)$");

    private static final Pattern MERCHANT_META_NOISE =
            Pattern.compile(
                    "^(?:合計|小計|total|amount|tổng):?[¥$₫]?\\d|"
                            + "(登録番号|番号|t\\d{1,2}-?\\d{4}-?\\d{4}-?\\d{4}|\\bt\\d{13}\\b|"
                            + "レシ-ト|レシート\\s*no|伝票\\s*no|\\bno\\s*[:：.]?\\s*[\\d-]|"
                            + "採用|担当|擔当|担當|擔當|スタッフ|アルバイト|"
                            + "^パ-ト$|パ-ト(?:さん|タイム|急募|歓迎|従業員|:)|募集|時給|シフト|"
                            + "電話|〒|https?://|www\\.|"
                            + "レジ|営業時間|定休日|ご利用ありがとう|毎度ありがとう|"
                            + "ありがとうございます|お問い合わせ|お電話|ポイント|会員|口座|承認番号|取扱)",
                    Pattern.CASE_INSENSITIVE);

    private static final Pattern TIME_RANGE =
            Pattern.compile("\\d{1,2}:\\d{2}\\s*[~〜～\\-]\\s*\\d{1,2}:\\d{2}");

    private static final Pattern PURE_SYMBOL_OR_NUMBER =
            Pattern.compile("^[\\d\\s,.\\-+*/¥￥$₫():：#%・=]+$");

    private static final Pattern STORE_SUFFIX =
            Pattern.compile(
                    "(店|薬局|ドラッグ|マート|ストア|スーパー|カフェ|珈琲|食堂|百貨店|市場|コンビニ|"
                            + "クリニック|病院|ベーカリー|パン|キッチン|酒場|書店|電気|電機|ホーム|"
                            + "mart|store|cafe|coffee|bakery|pharmacy|super)",
                    Pattern.CASE_INSENSITIVE);

    private static final Pattern BRANCH_SUFFIX = Pattern.compile("(?:支店|本店|駅前店|店)$");

    private ReceiptFieldMatcher() {}

    /** Returns {@code true} when a line represents a receipt number, phone, or registration ID. */
    public static boolean isDateNoiseLine(String text) {
        String normalized = normalize(text);
        if (normalized.isEmpty()) {
            return true;
        }
        String dashNorm = normalizeDashes(normalized);
        String dashCompact = dashNorm.replaceAll("[\\s　]+", "");
        return CONTACT_NOISE.matcher(dashNorm).find()
                || DATE_NOISE.matcher(dashNorm).find()
                || DATE_NOISE.matcher(dashCompact).find();
    }

    /** Returns {@code true} when a line describes a return/expiry/campaign date instead of purchase. */
    public static boolean isNonPurchaseDateLine(String text) {
        return NON_PURCHASE_DATE.matcher(normalize(text)).find();
    }

    /** Extracts a valid calendar {@link LocalDate} from text while rejecting noisy IDs and phones. */
    public static Optional<LocalDate> extractValidDate(String text) {
        String normalized = normalize(text);
        if (normalized.isEmpty() || isDateNoiseLine(normalized)) {
            return Optional.empty();
        }
        Matcher matcher = DATE_PATTERN.matcher(normalized);
        while (matcher.find()) {
            int year = Integer.parseInt(matcher.group(1));
            int month = Integer.parseInt(matcher.group(2));
            int day = Integer.parseInt(matcher.group(3));
            if (year < MIN_YEAR || year > MAX_YEAR) {
                continue;
            }
            try {
                return Optional.of(LocalDate.of(year, month, day));
            } catch (DateTimeException ignored) {
                // Continue searching in case another valid date appears later on the same line.
            }
        }
        return Optional.empty();
    }

    /** Scans receipt text line-by-line, prioritizing purchase dates over return/expiry deadlines. */
    public static LocalDate detectPurchaseDate(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return null;
        }
        LocalDate fallback = null;
        for (String line : rawText.split("\\r?\\n")) {
            Optional<LocalDate> parsed = extractValidDate(line);
            if (parsed.isEmpty()) {
                continue;
            }
            if (!isNonPurchaseDateLine(line)) {
                return parsed.get();
            }
            if (fallback == null) {
                fallback = parsed.get();
            }
        }
        return fallback;
    }

    /** Returns {@code true} when a header line should not be picked as a merchant name. */
    public static boolean isMerchantNoiseLine(String text) {
        String normalized = normalize(text);
        String compact = normalized.replaceAll("[\\s　]+", "");
        if (compact.length() < 2) {
            return true;
        }
        if (PURE_SYMBOL_OR_NUMBER.matcher(normalized).matches()) {
            return true;
        }
        if (MERCHANT_TITLE_NOISE.matcher(normalized).matches()
                || MERCHANT_TITLE_NOISE.matcher(compact).matches()) {
            return true;
        }
        String dashNorm = normalizeDashes(normalized);
        String dashCompact = dashNorm.replaceAll("[\\s　]+", "");
        if (CONTACT_NOISE.matcher(dashNorm).find()
                || MERCHANT_META_NOISE.matcher(dashNorm).find()
                || MERCHANT_META_NOISE.matcher(dashCompact).find()) {
            return true;
        }
        if (TIME_RANGE.matcher(dashNorm).find()) {
            return true;
        }
        return extractValidDate(normalized).isPresent();
    }

    /** Scores a non-noise merchant candidate line; higher values are preferred. */
    public static int scoreMerchantLine(String line, int lineIndex, int boxHeight) {
        String normalized = normalize(line);
        String compact = normalized.replaceAll("[\\s　]+", "");
        int score = 0;
        if (STORE_SUFFIX.matcher(normalized).find()) {
            score += 50;
        }
        if (BRANCH_SUFFIX.matcher(compact).find()) {
            score += 35;
        }
        if (boxHeight >= 35) {
            score += 20;
        }
        if (lineIndex <= 4) {
            score += 12;
        } else if (lineIndex <= 8) {
            score += 5;
        }
        if (compact.length() >= 3 && compact.length() <= 28) {
            score += 10;
        } else if (compact.length() > 40) {
            score -= 15;
        }
        return score;
    }

    /** Selects the best merchant line from the header, skipping title and contact noise. */
    public static String detectMerchant(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return null;
        }
        String[] lines = rawText.split("\\r?\\n");
        String best = null;
        int bestScore = Integer.MIN_VALUE;
        String firstNonEmpty = null;
        int nonEmptyIndex = 0;
        for (String rawLine : lines) {
            String trimmed = rawLine.trim();
            if (trimmed.length() < 2) {
                continue;
            }
            if (firstNonEmpty == null) {
                firstNonEmpty = trimmed;
            }
            if (nonEmptyIndex < MERCHANT_HEADER_LINE_LIMIT && !isMerchantNoiseLine(trimmed)) {
                int score = scoreMerchantLine(trimmed, nonEmptyIndex, 0);
                if (score > bestScore) {
                    bestScore = score;
                    best = trimmed;
                }
            }
            nonEmptyIndex++;
        }
        String chosen = best != null ? best : firstNonEmpty;
        if (chosen == null) {
            return null;
        }
        return chosen.length() > MAX_MERCHANT_LENGTH ? chosen.substring(0, MAX_MERCHANT_LENGTH) : chosen;
    }

    /**
     * Checks whether an evidence item has valid normalized coordinates and, for {@code
     * transactionDate}, carries a parseable non-noise calendar date.
     */
    public static boolean isUsableEvidence(EvidenceResult evidence) {
        if (evidence == null
                || evidence.fieldPath() == null
                || evidence.fieldPath().isBlank()
                || evidence.ymin() == null
                || evidence.xmin() == null
                || evidence.ymax() == null
                || evidence.xmax() == null
                || evidence.ymin() < 0
                || evidence.xmin() < 0
                || evidence.ymax() > 1000
                || evidence.xmax() > 1000
                || evidence.ymax() <= evidence.ymin()
                || evidence.xmax() <= evidence.xmin()) {
            return false;
        }
        if ("transactionDate".equals(evidence.fieldPath())) {
            return extractValidDate(evidence.extractedText()).isPresent();
        }
        if ("merchantName".equals(evidence.fieldPath())) {
            return !isMerchantNoiseLine(evidence.extractedText());
        }
        return true;
    }

    /** Filters out unusable or inconsistent evidence items without modifying the input list. */
    public static List<EvidenceResult> filterUsableEvidence(List<EvidenceResult> evidence) {
        if (evidence == null || evidence.isEmpty()) {
            return List.of();
        }
        List<EvidenceResult> filtered = new ArrayList<>();
        for (EvidenceResult item : evidence) {
            if (isUsableEvidence(item)) {
                filtered.add(item);
            }
        }
        return filtered;
    }

    /** Normalizes text via NFKC and trims outer whitespace. */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return Normalizer.normalize(text, Normalizer.Form.NFKC).trim();
    }

    private static String normalizeDashes(String text) {
        return DASH_VARIANTS.matcher(text).replaceAll("-");
    }

    /** Returns a whitespace-stripped, lowercased key for candidate deduplication. */
    public static String dedupeKey(String text) {
        return normalize(text).replaceAll("[\\s　]+", "").toLowerCase(java.util.Locale.ROOT);
    }
}
