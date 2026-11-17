package kakeibo.platform.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Computes domain-separated SHA-256 digests for step-up re-authentication targets. */
public final class ReauthTargetHasher {

    private static final String DOMAIN_PREFIX = "reauth-target:v1:";

    private ReauthTargetHasher() {}

    /** Returns a normalized target string, defaulting blank targets to {@code defaultTarget}. */
    public static String normalizeTarget(String target, String defaultTarget) {
        if (target == null || target.isBlank()) {
            return defaultTarget;
        }
        return target.trim();
    }

    /** Hashes {@code action} and {@code normalizedTarget} into a 64-char hex digest. */
    public static String hashTarget(ReauthAction action, String normalizedTarget) {
        String material = DOMAIN_PREFIX + action.name() + ":" + normalizedTarget;
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256").digest(material.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
