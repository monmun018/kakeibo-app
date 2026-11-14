package kakeibo.contexts.identity.auth.application;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Encrypts exact rotation replay responses with request, token, and family authenticated data. */
@Component
public final class RefreshReplayCipher {

    private static final int KEY_LENGTH_BYTES = 32;
    private static final int NONCE_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;

    private final SecretKeySpec key;
    private final String keyVersion;
    private final SecureRandom secureRandom;

    /** Creates the production replay cipher from the configured Base64 AES key and key version. */
    @Autowired
    public RefreshReplayCipher(
            @Value("${app.security.refresh-token.encryption-key}") String encodedKey,
            @Value("${app.security.refresh-token.encryption-key-version}") String keyVersion) {
        this(encodedKey, keyVersion, new SecureRandom());
    }

    /** Creates a replay cipher with an explicit random source for deterministic boundary tests. */
    RefreshReplayCipher(String encodedKey, String keyVersion, SecureRandom secureRandom) {
        byte[] decodedKey;
        try {
            decodedKey =
                    Base64.getDecoder()
                            .decode(Objects.requireNonNull(encodedKey, "Encryption key is required"));
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new IllegalArgumentException("Encryption key must be valid base64", exception);
        }
        if (decodedKey.length != KEY_LENGTH_BYTES) {
            throw new IllegalArgumentException("Encryption key must decode to 32 bytes");
        }
        if (keyVersion == null || keyVersion.isBlank()) {
            throw new IllegalArgumentException("Encryption key version must not be blank");
        }
        this.key = new SecretKeySpec(decodedKey, "AES");
        this.keyVersion = keyVersion;
        this.secureRandom = Objects.requireNonNull(secureRandom, "Secure random is required");
    }

    /** Encrypts a replay response while binding it to the request, consumed token, and family IDs. */
    public EncryptedReplay encrypt(UUID requestId, UUID tokenId, UUID familyId, byte[] plaintext) {
        Objects.requireNonNull(plaintext, "Replay plaintext is required");
        byte[] nonce = new byte[NONCE_LENGTH_BYTES];
        secureRandom.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(aad(requestId, tokenId, familyId));
            byte[] ciphertext = cipher.doFinal(plaintext);
            return new EncryptedReplay(
                    keyVersion,
                    Base64.getEncoder().encodeToString(nonce),
                    Base64.getEncoder().encodeToString(ciphertext));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to encrypt refresh replay", exception);
        }
    }

    /** Decrypts a replay only when its key version and bound request, token, and family IDs match. */
    public byte[] decrypt(UUID requestId, UUID tokenId, UUID familyId, EncryptedReplay replay) {
        Objects.requireNonNull(replay, "Encrypted replay is required");
        if (!keyVersion.equals(replay.keyVersion())) {
            throw new IllegalStateException("Refresh replay key version is unavailable");
        }
        try {
            byte[] nonce = Base64.getDecoder().decode(replay.nonce());
            if (nonce.length != NONCE_LENGTH_BYTES) {
                throw new IllegalArgumentException("Invalid nonce length");
            }
            byte[] ciphertext = Base64.getDecoder().decode(replay.ciphertext());
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
            cipher.updateAAD(aad(requestId, tokenId, familyId));
            return cipher.doFinal(ciphertext);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("Unable to decrypt refresh replay", exception);
        }
    }

    /** Encodes the three replay identities as authenticated data in their stable field order. */
    private static byte[] aad(UUID requestId, UUID tokenId, UUID familyId) {
        ByteBuffer buffer = ByteBuffer.allocate(Long.BYTES * 6);
        putUuid(buffer, Objects.requireNonNull(requestId, "Request ID is required"));
        putUuid(buffer, Objects.requireNonNull(tokenId, "Token ID is required"));
        putUuid(buffer, Objects.requireNonNull(familyId, "Family ID is required"));
        return buffer.array();
    }

    /** Encodes a UUID as two big-endian 64-bit components in the stable AAD byte layout. */
    private static void putUuid(ByteBuffer buffer, UUID value) {
        buffer.putLong(value.getMostSignificantBits());
        buffer.putLong(value.getLeastSignificantBits());
    }

    /** Encoded replay ciphertext and the key version required to decrypt it. */
    public record EncryptedReplay(String keyVersion, String nonce, String ciphertext) {

        /** Rejects incomplete encrypted replay payloads at the application boundary. */
        public EncryptedReplay {
            Objects.requireNonNull(keyVersion, "Key version is required");
            Objects.requireNonNull(nonce, "Nonce is required");
            Objects.requireNonNull(ciphertext, "Ciphertext is required");
        }
    }
}
