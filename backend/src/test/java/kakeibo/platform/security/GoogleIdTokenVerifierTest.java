package kakeibo.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class GoogleIdTokenVerifierTest {

    private static final long VALID_TOKEN_LIFETIME_SECONDS = 300L;
    private static final long EXPIRED_TOKEN_OFFSET_SECONDS = 60L;

    @Test
    void validatorAcceptsValidGoogleTokenClaims() {
        Jwt jwt =
                buildJwt(
                        "client-id",
                        Instant.now().plusSeconds(VALID_TOKEN_LIFETIME_SECONDS),
                        "user@example.com",
                        true);

        assertThat(GoogleIdTokenVerifier.buildValidator("client-id").validate(jwt).hasErrors())
                .isFalse();
    }

    @Test
    void validatorRejectsWrongAudience() {
        Jwt jwt =
                buildJwt(
                        "other-client-id",
                        Instant.now().plusSeconds(VALID_TOKEN_LIFETIME_SECONDS),
                        "user@example.com",
                        true);

        assertThat(GoogleIdTokenVerifier.buildValidator("client-id").validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void validatorRejectsExpiredToken() {
        Jwt jwt =
                buildJwt(
                        "client-id",
                        Instant.now().minusSeconds(EXPIRED_TOKEN_OFFSET_SECONDS),
                        "user@example.com",
                        true);

        assertThat(GoogleIdTokenVerifier.buildValidator("client-id").validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void validatorRejectsMissingEmail() {
        Jwt jwt =
                buildJwt(
                        "client-id",
                        Instant.now().plusSeconds(VALID_TOKEN_LIFETIME_SECONDS),
                        null,
                        true);

        assertThat(GoogleIdTokenVerifier.buildValidator("client-id").validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void validatorRejectsUnverifiedEmail() {
        Jwt jwt =
                buildJwt(
                        "client-id",
                        Instant.now().plusSeconds(VALID_TOKEN_LIFETIME_SECONDS),
                        "user@example.com",
                        false);

        assertThat(GoogleIdTokenVerifier.buildValidator("client-id").validate(jwt).hasErrors())
                .isTrue();
    }

    /**
     * Builds a synthetic Google JWT with standard issuer/subject claims, setting {@code issuedAt}
     * in the past for unexpired tokens or before {@code expiresAt} for expired tokens.
     */
    private Jwt buildJwt(String audience, Instant expiresAt, String email, boolean emailVerified) {
        Instant issuedAt =
                expiresAt.isAfter(Instant.now())
                        ? Instant.now().minusSeconds(EXPIRED_TOKEN_OFFSET_SECONDS)
                        : expiresAt.minusSeconds(VALID_TOKEN_LIFETIME_SECONDS);
        Jwt.Builder builder =
                Jwt.withTokenValue("token")
                        .header("alg", "RS256")
                        .issuer("https://accounts.google.com")
                        .subject("google-subject")
                        .audience(List.of(audience))
                        .issuedAt(issuedAt)
                        .expiresAt(expiresAt)
                        .claim("email_verified", emailVerified);
        if (email != null) {
            builder.claim("email", email);
        }
        return builder.build();
    }
}
