package kakeibo.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class GoogleIdTokenVerifierTest {

    @Test
    void validatorAcceptsValidGoogleTokenClaims() {
        Jwt jwt = buildJwt("client-id", Instant.now().plusSeconds(300), "user@example.com", true);

        assertThat(GoogleIdTokenVerifier.buildValidator("client-id").validate(jwt).hasErrors())
                .isFalse();
    }

    @Test
    void validatorRejectsWrongAudience() {
        Jwt jwt = buildJwt("other-client-id", Instant.now().plusSeconds(300), "user@example.com", true);

        assertThat(GoogleIdTokenVerifier.buildValidator("client-id").validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void validatorRejectsExpiredToken() {
        Jwt jwt = buildJwt("client-id", Instant.now().minusSeconds(60), "user@example.com", true);

        assertThat(GoogleIdTokenVerifier.buildValidator("client-id").validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void validatorRejectsMissingEmail() {
        Jwt jwt = buildJwt("client-id", Instant.now().plusSeconds(300), null, true);

        assertThat(GoogleIdTokenVerifier.buildValidator("client-id").validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void validatorRejectsUnverifiedEmail() {
        Jwt jwt = buildJwt("client-id", Instant.now().plusSeconds(300), "user@example.com", false);

        assertThat(GoogleIdTokenVerifier.buildValidator("client-id").validate(jwt).hasErrors())
                .isTrue();
    }

    private Jwt buildJwt(String audience, Instant expiresAt, String email, boolean emailVerified) {
        Instant issuedAt =
                expiresAt.isAfter(Instant.now())
                        ? Instant.now().minusSeconds(60)
                        : expiresAt.minusSeconds(300);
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
