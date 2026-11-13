package kakeibo.platform.security;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/** Verifies Google OIDC ID tokens against Google's JWK set, audience, issuer, and verified email claims. */
@Component
public class GoogleIdTokenVerifier {

    private static final OAuth2Error INVALID_GOOGLE_TOKEN = new OAuth2Error("invalid_google_token");
    private static final List<String> VALID_ISSUERS =
            List.of("https://accounts.google.com", "accounts.google.com");

    private final String clientId;
    private final JwtDecoder jwtDecoder;

    /**
     * Initializes the JWK-backed {@link JwtDecoder} and attaches Google audience, issuer, subject,
     * email, and {@code email_verified} validators.
     */
    @Autowired
    public GoogleIdTokenVerifier(
            @Value("${app.security.google.client-id:}") String clientId,
            @Value("${app.security.google.jwk-set-uri}") String jwkSetUri) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        this.clientId = clientId == null ? "" : clientId.trim();
        decoder.setJwtValidator(buildValidator(this.clientId));
        this.jwtDecoder = decoder;
    }

    GoogleIdTokenVerifier(String clientId, JwtDecoder jwtDecoder) {
        this.clientId = clientId == null ? "" : clientId.trim();
        this.jwtDecoder = jwtDecoder;
    }

    /**
     * Verifies a Google ID token and extracts the authenticated identity, throwing {@link
     * IllegalArgumentException} when Google login is unconfigured or the token is invalid.
     */
    public GoogleIdentity verify(String idToken) {
        if (clientId.isBlank()) {
            throw new IllegalArgumentException("Google login is not configured");
        }
        try {
            Jwt jwt = jwtDecoder.decode(idToken);
            return new GoogleIdentity(
                    jwt.getSubject(), jwt.getClaimAsString("email"), jwt.getClaimAsString("name"));
        } catch (JwtException ex) {
            throw new IllegalArgumentException("Invalid Google ID token", ex);
        }
    }

    static OAuth2TokenValidator<Jwt> buildValidator(String clientId) {
        return new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefault(),
                audienceValidator(clientId == null ? "" : clientId.trim()),
                issuerValidator(),
                claimValidator("sub"),
                claimValidator("email"),
                emailVerifiedValidator());
    }

    private static OAuth2TokenValidator<Jwt> audienceValidator(String clientId) {
        return jwt ->
                jwt.getAudience().contains(clientId)
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(INVALID_GOOGLE_TOKEN);
    }

    private static OAuth2TokenValidator<Jwt> issuerValidator() {
        return jwt ->
                VALID_ISSUERS.contains(jwt.getIssuer() != null ? jwt.getIssuer().toString() : null)
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(INVALID_GOOGLE_TOKEN);
    }

    private static OAuth2TokenValidator<Jwt> claimValidator(String claim) {
        return jwt -> {
            String value = jwt.getClaimAsString(claim);
            return value != null && !value.isBlank()
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(INVALID_GOOGLE_TOKEN);
        };
    }

    private static OAuth2TokenValidator<Jwt> emailVerifiedValidator() {
        return jwt ->
                Boolean.TRUE.equals(jwt.getClaim("email_verified"))
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(INVALID_GOOGLE_TOKEN);
    }

    /** Verified Google identity attributes extracted from a validated ID token. */
    public record GoogleIdentity(String subject, String email, String name) {}
}
