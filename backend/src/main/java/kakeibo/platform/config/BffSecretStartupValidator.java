package kakeibo.platform.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/** Fail-fast startup validator ensuring production BFF and mail-import secrets are not defaults. */
@Component
public class BffSecretStartupValidator {
    private static final String INSECURE_DEFAULT_SECRET = "change-me-dev-bff-secret";
    private final Environment environment;
    private final String bffSharedSecret;
    private final MailImportProperties mailImportProperties;

    /**
     * Creates the startup validator with the active environment, BFF shared secret, and mail-import
     * configuration properties.
     */
    @Autowired
    public BffSecretStartupValidator(
            Environment environment,
            @Value("${app.security.bff.shared-secret}") String bffSharedSecret,
            MailImportProperties mailImportProperties) {
        this.environment = environment;
        this.bffSharedSecret = bffSharedSecret;
        this.mailImportProperties = mailImportProperties;
    }

    BffSecretStartupValidator(Environment environment, String bffSharedSecret) {
        this(environment, bffSharedSecret, new MailImportProperties());
    }

    /**
     * Validates enabled mail-import settings and rejects blank or insecure default BFF secrets
     * when running under the {@code prod} profile.
     */
    @PostConstruct
    void validate() {
        mailImportProperties.validateEnabledConfiguration();
        if (!environment.acceptsProfiles(Profiles.of("prod"))) {
            return;
        }
        if (bffSharedSecret == null
                || bffSharedSecret.isBlank()
                || INSECURE_DEFAULT_SECRET.equals(bffSharedSecret)) {
            throw new IllegalStateException(
                    "BFF shared secret is not configured securely for prod profile. "
                            + "Set BFF_SHARED_SECRET to a strong value.");
        }
    }
}
