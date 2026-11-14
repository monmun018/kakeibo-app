package kakeibo.contexts.identity.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RefreshReplayCipherTest {

    private static final String KEY_VERSION = "v1";
    private static final String VALID_KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final UUID REQUEST_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID TOKEN_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID FAMILY_ID = UUID.fromString("30000000-0000-0000-0000-000000000003");

    private final RefreshReplayCipher cipher = new RefreshReplayCipher(VALID_KEY, KEY_VERSION);

    @Test
    void encryptsAndDecryptsWithBoundContext() {
        byte[] payload = "complete-token-response".getBytes(StandardCharsets.UTF_8);

        RefreshReplayCipher.EncryptedReplay replay =
                cipher.encrypt(REQUEST_ID, TOKEN_ID, FAMILY_ID, payload);

        assertThat(cipher.decrypt(REQUEST_ID, TOKEN_ID, FAMILY_ID, replay)).isEqualTo(payload);
        assertThat(replay.keyVersion()).isEqualTo(KEY_VERSION);
    }

    @Test
    void usesANewNonceForEveryEncryption() {
        byte[] payload = "same-payload".getBytes(StandardCharsets.UTF_8);

        RefreshReplayCipher.EncryptedReplay first =
                cipher.encrypt(REQUEST_ID, TOKEN_ID, FAMILY_ID, payload);
        RefreshReplayCipher.EncryptedReplay second =
                cipher.encrypt(REQUEST_ID, TOKEN_ID, FAMILY_ID, payload);

        assertThat(first.nonce()).isNotEqualTo(second.nonce());
        assertThat(first.ciphertext()).isNotEqualTo(second.ciphertext());
    }

    @Test
    void rejectsWrongAdditionalAuthenticatedData() {
        RefreshReplayCipher.EncryptedReplay replay =
                cipher.encrypt(REQUEST_ID, TOKEN_ID, FAMILY_ID, "payload".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> cipher.decrypt(UUID.randomUUID(), TOKEN_ID, FAMILY_ID, replay))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("payload");
    }

    @Test
    void rejectsModifiedCiphertext() {
        RefreshReplayCipher.EncryptedReplay replay =
                cipher.encrypt(REQUEST_ID, TOKEN_ID, FAMILY_ID, "payload".getBytes(StandardCharsets.UTF_8));
        byte[] modified = Base64.getDecoder().decode(replay.ciphertext());
        modified[0] ^= 1;
        RefreshReplayCipher.EncryptedReplay tampered =
                new RefreshReplayCipher.EncryptedReplay(
                        replay.keyVersion(), replay.nonce(), Base64.getEncoder().encodeToString(modified));

        assertThatThrownBy(() -> cipher.decrypt(REQUEST_ID, TOKEN_ID, FAMILY_ID, tampered))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsMalformedBase64Key() {
        assertThatThrownBy(() -> new RefreshReplayCipher("not-base64!", KEY_VERSION))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("not-base64!");
    }

    @Test
    void rejectsKeysThatAreNotExactlyThirtyTwoBytes() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[31]);

        assertThatThrownBy(() -> new RefreshReplayCipher(shortKey, KEY_VERSION))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsBlankKeyVersion() {
        assertThatThrownBy(() -> new RefreshReplayCipher(VALID_KEY, " "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
