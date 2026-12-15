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
        if (content.length != declaredSize || declaredSize <= 0
                || declaredSize > ReceiptUploadIntentService.MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("Receipt content size does not match upload declaration");
        }
        boolean valid = switch (mimeType) {
            case "image/jpeg" -> startsWith(content, JPEG);
            case "image/png" -> startsWith(content, PNG);
            case "image/webp" -> asciiAt(content, 0, "RIFF") && asciiAt(content, 8, "WEBP");
            case "image/heic" -> asciiAt(content, 4, "ftyp") && content.length >= 12
                    && HEIC_BRANDS.contains(new String(content, 8, 4, StandardCharsets.US_ASCII));
            case "application/pdf" -> asciiAt(content, 0, "%PDF-");
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("Receipt content does not match its declared file type");
        }
    }

    private static boolean asciiAt(byte[] content, int offset, String signature) {
        byte[] expected = signature.getBytes(StandardCharsets.US_ASCII);
        return content.length >= offset + expected.length
                && Arrays.equals(content, offset, offset + expected.length, expected, 0, expected.length);
    }

    private static boolean startsWith(byte[] content, byte[] signature) {
        return content.length >= signature.length
                && Arrays.equals(content, 0, signature.length, signature, 0, signature.length);
    }
}
