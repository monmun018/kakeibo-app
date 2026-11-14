package kakeibo.contexts.imports.mail.infrastructure.gmail;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.contexts.imports.mail.infrastructure.provider.mercari.MercariProviderAdapter;
import org.junit.jupiter.api.Assumptions;
import org.springframework.core.env.Environment;

/**
 * Creates a live runner only after all non-secret operator preconditions are explicitly supplied.
 */
final class LiveGmailScenarioRunnerFactory {
    private static final String READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly";

    private LiveGmailScenarioRunnerFactory() {}

    static ConfiguredLiveGmailScenarioRunner create(
            Environment environment,
            GmailInboxAdapter inbox,
            MailConnectionCommandService service,
            FreshGmailInboxAdapterFactory freshInboxFactory,
            OAuthAccessTokenRefresher accessTokenRefresher,
            OAuthScopeInspector scopeInspector,
            Clock clock) {
        Assumptions.assumeTrue(
                "true".equals(environment.getProperty("MAIL_IMPORT_LIVE_GATE")),
                "MAIL_IMPORT_LIVE_GATE=true is required for a live Gmail gate");
        String profile = required(environment, "MAIL_IMPORT_LIVE_MAILBOX_PROFILE");
        String selector = required(environment, "MAIL_IMPORT_LIVE_SCENARIO");
        String aliasHash = required(environment, "MAIL_IMPORT_LIVE_EXPECTED_ALIAS_HASH");
        String forwardingConfirmation =
                required(environment, "MAIL_IMPORT_LIVE_FORWARDING_CONFIRMATION_HASH");
        assertReadonlyScope(required(environment, "MAIL_IMPORT_LIVE_GMAIL_SCOPES"));
        if (inbox == null
                || service == null
                || freshInboxFactory == null
                || accessTokenRefresher == null
                || scopeInspector == null)
            throw new IllegalStateException(
                    "Live Gmail gate requires Spring-wired GmailInboxAdapter and service");
        assertActualReadonlyGrant(
                scopeInspector.inspectGrantedScopes(accessTokenRefresher.refreshAccessToken()));
        UUID userId;
        try {
            userId = UUID.fromString(required(environment, "MAIL_IMPORT_LIVE_USER_ID"));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("MAIL_IMPORT_LIVE_USER_ID must be a UUID", invalid);
        }
        return new ConfiguredLiveGmailScenarioRunner(
                profile,
                selector,
                aliasHash,
                forwardingConfirmation,
                userId,
                inbox,
                service,
                freshInboxFactory,
                new MercariProviderAdapter(),
                clock);
    }

    static void assertReadonlyScope(String configuredScopes) {
        List<String> scopes =
                List.of(configuredScopes.trim().split("\\s+|,")).stream()
                        .filter(value -> !value.isBlank())
                        .toList();
        if (!scopes.equals(List.of(READONLY_SCOPE)))
            throw new IllegalStateException("Live Gmail gate permits exactly gmail.readonly scope");
    }

    /** Returns whether a selector requests the complete release evidence set. */
    static boolean isReleaseSelector(String selector) {
        return "all".equals(selector);
    }

    /** Rejects any credential grant broader than the one Gmail readonly permission. */
    static void assertActualReadonlyGrant(Set<String> actualScopes) {
        if (!Set.of(READONLY_SCOPE).equals(actualScopes))
            throw new IllegalStateException(
                    "Live Gmail gate actual OAuth grant must be exactly gmail.readonly");
    }

    private static String required(Environment environment, String property) {
        String value = environment.getProperty(property);
        Assumptions.assumeTrue(
                value != null && !value.isBlank(), property + " is required for a live Gmail gate");
        return value;
    }
}
