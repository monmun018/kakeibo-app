package kakeibo.contexts.receipt.application;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

/** Checks declared size and file signatures before storing or promoting receipt data. */
public final class ReceiptUploadContent {

    private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
    private static final Set<String> HEIC_BRANDS = Set.of("heic", "heix", "hevc", "hevx", "mif1", "msf1");

    private ReceiptUploadContent() {}

    public static void validate(byte[] content, String mimeType, long declaredSize) {
        validateHeaderAndSize(content, content.length, mimeType, content.length, declaredSize);
    }

    /**
     * Validates exact byte size and magic-byte header without requiring the entire payload in heap.
     */
    public static void validateHeaderAndSize(
            byte[] header, int headerLength, String mimeType, long actualSize, long declaredSize) {
        if (actualSize != declaredSize || declaredSize <= 0
                || declaredSize > ReceiptUploadIntentService.MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("Receipt content size does not match upload declaration");
        }
        int len = Math.min(headerLength, header.length);
        boolean valid = switch (mimeType) {
            case "image/jpeg" -> startsWith(header, len, JPEG);
            case "image/png" -> startsWith(header, len, PNG);
            case "image/webp" -> asciiAt(header, len, 0, "RIFF") && asciiAt(header, len, 8, "WEBP");
            case "image/heic" -> asciiAt(header, len, 4, "ftyp") && len >= 12
                    && HEIC_BRANDS.contains(new String(header, 8, 4, StandardCharsets.US_ASCII));
            case "application/pdf" -> asciiAt(header, len, 0, "%PDF-");
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("Receipt content does not match its declared file type");
        }
    }

    private static boolean asciiAt(byte[] content, int len, int offset, String signature) {
        byte[] expected = signature.getBytes(StandardCharsets.US_ASCII);
        return len >= offset + expected.length
                && Arrays.equals(content, offset, offset + expected.length, expected, 0, expected.length);
    }

    private static boolean startsWith(byte[] content, int len, byte[] signature) {
        return len >= signature.length
                && Arrays.equals(content, 0, signature.length, signature, 0, signature.length);
    }
}
