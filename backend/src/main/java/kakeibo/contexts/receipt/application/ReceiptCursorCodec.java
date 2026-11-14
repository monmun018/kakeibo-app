package kakeibo.contexts.receipt.application;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Encodes and decodes the opaque chronology cursor used by receipt history queries. */
@Component
public final class ReceiptCursorCodec {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    /** Encodes receipt chronology and identity into a URL-safe value. */
    public String encode(OffsetDateTime createdAt, UUID id) {
        String raw = TIME_FORMAT.format(createdAt) + "|" + id;
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Decodes an opaque receipt cursor, returning {@code null} for an absent cursor.
     *
     * @throws IllegalArgumentException when the supplied value is malformed
     */
    public Cursor decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = decoded.split("\\|", 2);
            return new Cursor(OffsetDateTime.parse(parts[0], TIME_FORMAT), UUID.fromString(parts[1]));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid cursor");
        }
    }

    /** Chronology and identity recovered from an opaque receipt cursor. */
    public record Cursor(OffsetDateTime createdAt, UUID id) {}
}
