package kakeibo.contexts.receipt.infrastructure.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReceiptObjectStorageStreamingTest {

    @TempDir Path tempDir;

    private ReceiptObjectStorage storage() {
        ReceiptOcrProperties props = new ReceiptOcrProperties();
        props.setStorageRoot(tempDir.toString());
        return new ReceiptObjectStorage(props);
    }

    private static byte[] jpeg(int size, byte marker) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xff;
        bytes[1] = (byte) 0xd8;
        bytes[2] = (byte) 0xff;
        bytes[size - 1] = marker;
        return bytes;
    }

    @Test
    void writeStreamStoresAtomicallyAndVerifyPromotesWithMatchingSha256() throws Exception {
        ReceiptObjectStorage storage = storage();
        byte[] payload = jpeg(200_000, (byte) 0x5a);
        String expectedHash =
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload));

        String stagingKey = "staging/owner/" + UUID.randomUUID();
        String targetKey = "receipts/owner/r1/" + UUID.randomUUID();

        storage.writeStream(stagingKey, new ByteArrayInputStream(payload), "image/jpeg", payload.length);
        assertThat(storage.exists(stagingKey)).isTrue();

        String actualHash =
                storage.verifyAndPromoteStagingObject(
                        stagingKey, targetKey, "image/jpeg", payload.length);

        assertThat(actualHash).isEqualTo(expectedHash);
        assertThat(storage.exists(stagingKey)).isFalse();
        assertThat(storage.read(targetKey)).isEqualTo(payload);

        // Idempotent replay without staging file
        assertThat(
                        storage.verifyAndPromoteStagingObject(
                                stagingKey, targetKey, "image/jpeg", payload.length))
                .isEqualTo(expectedHash);
    }

    @Test
    void writeStreamRejectsWrongMagicBytesAndLeavesNoTargetOrTempFile() throws Exception {
        ReceiptObjectStorage storage = storage();
        byte[] bad = new byte[1024];
        String stagingKey = "staging/owner/" + UUID.randomUUID();

        assertThatThrownBy(
                        () ->
                                storage.writeStream(
                                        stagingKey,
                                        new ByteArrayInputStream(bad),
                                        "image/jpeg",
                                        bad.length))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("declared file type");

        assertThat(storage.exists(stagingKey)).isFalse();
        Path parent = tempDir.resolve("staging/owner");
        if (Files.exists(parent)) {
            try (var files = Files.list(parent)) {
                assertThat(files.toList()).isEmpty();
            }
        }
    }

    @Test
    void writeStreamRejectsSizeMismatchAndLeavesNoTargetOrTempFile() throws Exception {
        ReceiptObjectStorage storage = storage();
        byte[] payload = jpeg(2048, (byte) 0x11);
        String stagingKey = "staging/owner/" + UUID.randomUUID();

        assertThatThrownBy(
                        () ->
                                storage.writeStream(
                                        stagingKey,
                                        new ByteArrayInputStream(payload),
                                        "image/jpeg",
                                        1024))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("size does not match");

        assertThat(storage.exists(stagingKey)).isFalse();
        Path parent = tempDir.resolve("staging/owner");
        if (Files.exists(parent)) {
            try (var files = Files.list(parent)) {
                assertThat(files.toList()).isEmpty();
            }
        }
    }
}
