package kakeibo.contexts.identity.auth.application;

/** Technology boundary for one-way password hashing and verification. */
public interface PasswordHasher {

    /** Produces a one-way encoded password suitable for persistence. */
    String hash(String rawPassword);

    /** Verifies a raw password against its previously encoded form. */
    boolean matches(String rawPassword, String encodedPassword);
}
