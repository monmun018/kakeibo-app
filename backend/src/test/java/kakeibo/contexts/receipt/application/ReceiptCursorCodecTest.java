package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReceiptCursorCodecTest {

    private final ReceiptCursorCodec codec = new ReceiptCursorCodec();

    @Test
    void roundTripsReceiptChronologyAndIdentity() {
        OffsetDateTime createdAt = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        UUID receiptId = UUID.fromString("00000000-0000-7000-8000-000000000010");

        String cursor = codec.encode(createdAt, receiptId);

        assertThat(codec.decode(cursor)).isEqualTo(new ReceiptCursorCodec.Cursor(createdAt, receiptId));
    }

    @Test
    void treatsBlankCursorAsTheFirstPage() {
        assertThat(codec.decode("  ")).isNull();
    }

    @Test
    void rejectsMalformedCursor() {
        assertThatThrownBy(() -> codec.decode("not-a-valid-cursor"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid cursor");
    }
}
