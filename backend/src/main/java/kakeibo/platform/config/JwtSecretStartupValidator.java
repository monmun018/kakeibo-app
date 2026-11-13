package kakeibo.platform.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/** Fail-fast startup validator ensuring production JWT signing secrets are configured and non-default. */
@Component
public class JwtSecretStartupValidator {

    private static final String INSECURE_DEFAULT_SECRET = "change-me-dev-secret";

    private final Environment environment;
    private final String jwtSecret;

    /** Creates a validator for the active environment and configured JWT signing secret. */
    public JwtSecretStartupValidator(
            Environment environment, @Value("${app.security.jwt.secret}") String jwtSecret) {
        this.environment = environment;
        this.jwtSecret = jwtSecret;
    }

    /**
     * Rejects blank or insecure default JWT secrets when running under the {@code prod} profile,
     * failing application startup.
     */
    @PostConstruct
    void validate() {
        if (!environment.acceptsProfiles(Profiles.of("prod"))) {
            return;
        }

        if (jwtSecret == null || jwtSecret.isBlank() || INSECURE_DEFAULT_SECRET.equals(jwtSecret)) {
            throw new IllegalStateException(
                    "JWT secret is not configured securely for prod profile. "
                            + "Set JWT_SECRET to a strong value.");
        }
    }
}
