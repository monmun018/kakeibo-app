package kakeibo.contexts.imports.mufg.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Canonicalizes MUFG source rows, normalizes strings, and computes SHA-256 identities. */
public class MufgSourceNormalizer {

    private static final int HASH_VERSION = 1;

    /** Normalizes a string for display and rule matching (NFKC, trim, collapse whitespace). */
    public String normalizeForDisplay(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC);
        String collapsed = nfkc.replaceAll("\\s+", " ").trim();
        return collapsed.isEmpty() ? null : collapsed;
    }

    /**
     * Normalizes a string for canonical hash input (NFKC, trim, collapse whitespace, uppercase
     * Latin).
     */
    public String normalizeForHash(String raw) {
        String display = normalizeForDisplay(raw);
        return display != null ? display.toUpperCase(Locale.ROOT) : null;
    }

    /** Serializes a row into canonical deterministic JSON for hashing. */
    public String toCanonicalJson(MufgCsvRow row) {
        String dateStr = row.txnDate().toString();
        String paymentStr = row.paymentAmount() != null ? row.paymentAmount().toPlainString() : null;
        String depositStr = row.depositAmount() != null ? row.depositAmount().toPlainString() : null;
        String balanceStr = row.runningBalance() != null ? row.runningBalance().toPlainString() : null;
        String summaryStr = normalizeForHash(row.summary());
        String detailsStr = normalizeForHash(row.details());
        String fundsStr = normalizeForHash(row.fundsStatus());
        String directionStr = normalizeForHash(row.direction());

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"hashVersion\":").append(HASH_VERSION).append(",");
        sb.append("\"date\":").append(toJsonString(dateStr)).append(",");
        sb.append("\"paymentAmount\":").append(toJsonString(paymentStr)).append(",");
        sb.append("\"depositAmount\":").append(toJsonString(depositStr)).append(",");
        sb.append("\"runningBalance\":").append(toJsonString(balanceStr)).append(",");
        sb.append("\"summary\":").append(toJsonString(summaryStr)).append(",");
        sb.append("\"details\":").append(toJsonString(detailsStr)).append(",");
        sb.append("\"fundsStatus\":").append(toJsonString(fundsStr)).append(",");
        sb.append("\"direction\":").append(toJsonString(directionStr));
        sb.append("}");
        return sb.toString();
    }

    /** Computes the 64-char hex SHA-256 hash of the canonical row representation. */
    public String computeRowHash(MufgCsvRow row) {
        String canonicalJson = toCanonicalJson(row);
        return sha256Hex(canonicalJson.getBytes(StandardCharsets.UTF_8));
    }

    /** Computes the namespaced source document ID in the MongoDB registry. */
    public String computeDocumentId(
            UUID userId, UUID accountId, Short providerCode, String sourceRowHash) {
        String input = userId + "|" + accountId + "|" + providerCode + "|" + sourceRowHash;
        return sha256Hex(input.getBytes(StandardCharsets.UTF_8));
    }

    /** Builds the immutable raw payload map stored in MongoDB. */
    public Map<String, Object> toRawPayload(MufgCsvRow row) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("date", row.txnDate().toString());
        map.put("summary", row.summary());
        map.put("details", row.details());
        map.put(
                "paymentAmount", row.paymentAmount() != null ? row.paymentAmount().toPlainString() : null);
        map.put(
                "depositAmount", row.depositAmount() != null ? row.depositAmount().toPlainString() : null);
        map.put(
                "runningBalance",
                row.runningBalance() != null ? row.runningBalance().toPlainString() : null);
        map.put("fundsStatus", row.fundsStatus());
        map.put("direction", row.direction());
        return map;
    }

    private static String toJsonString(String val) {
        if (val == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < val.length(); i++) {
            char c = val.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < ' ') {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append("\"");
        return sb.toString();
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
