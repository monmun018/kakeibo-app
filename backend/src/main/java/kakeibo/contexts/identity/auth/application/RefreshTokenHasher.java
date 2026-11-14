package kakeibo.contexts.identity.auth.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Domain-separated SHA-256 hasher for persisted refresh-token lookup keys. */
@org.springframework.stereotype.Component
public final class RefreshTokenHasher {

    private static final byte[] DOMAIN_PREFIX = "refresh-token:v1:".getBytes(StandardCharsets.UTF_8);

    /** Produces the stable, domain-separated lookup hash for a non-blank raw refresh token. */
    public String hash(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("Refresh token must not be blank");
        }

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(DOMAIN_PREFIX);
            return HexFormat.of().formatHex(digest.digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
