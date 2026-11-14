package kakeibo.contexts.imports.mail.infrastructure.gmail;

import java.net.URI;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.contexts.imports.mail.application.port.ConnectionView;
import kakeibo.contexts.imports.mail.application.port.EmailPage;
import kakeibo.contexts.imports.mail.application.port.EmailSearchRequest;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;
import kakeibo.contexts.imports.mail.domain.run.ImportWindow;
import kakeibo.contexts.imports.mail.infrastructure.provider.mercari.MercariProviderAdapter;

/** Executes redacted, operator-authorized Gmail checks through the real application boundaries. */
final class ConfiguredLiveGmailScenarioRunner implements LiveGmailScenarioRunner {
    static final List<String> RELEASE_SCENARIOS =
            List.of(
                    "verification",
                    "redirect",
                    "id-authentication",
                    "epoch-query",
                    "refresh-after-restart",
                    "automatic-forwarding");
    private static final Set<String> DIAGNOSTIC_SCENARIOS = Set.copyOf(RELEASE_SCENARIOS);
    private static final List<String> FORWARDING_TYPES =
            List.of(
                    "ID_PAYMENT",
                    "MASTERCARD_PAYMENT",
                    "CODE_PAYMENT",
                    "ONLINE_PAYMENT",
                    "MERCARD_AUTHORIZATION",
                    "APPLE_PAY_PAYMENT");

    private final String mailboxProfile;
    private final String selector;
    private final String expectedAliasHash;
    private final String operatorForwardingConfirmationHash;
    private final UUID userId;
    private final GmailInboxAdapter inbox;
    private final MailConnectionCommandService service;
    private final FreshGmailInboxAdapterFactory freshInboxFactory;
    private final MercariProviderAdapter mercari;
    private final Clock clock;

    ConfiguredLiveGmailScenarioRunner(
            String mailboxProfile,
            String selector,
            String expectedAliasHash,
            String operatorForwardingConfirmationHash,
            UUID userId,
            GmailInboxAdapter inbox,
            MailConnectionCommandService service,
            FreshGmailInboxAdapterFactory freshInboxFactory,
            MercariProviderAdapter mercari,
            Clock clock) {
        this.mailboxProfile = mailboxProfile;
        this.selector = selector;
        this.expectedAliasHash = expectedAliasHash;
        this.operatorForwardingConfirmationHash = operatorForwardingConfirmationHash;
        this.userId = userId;
        this.inbox = inbox;
        this.service = service;
        this.freshInboxFactory = freshInboxFactory;
        this.mercari = mercari;
        this.clock = clock;
    }

    List<String> configuredScenarios() {
        if ("all".equals(selector)) return RELEASE_SCENARIOS;
        if (DIAGNOSTIC_SCENARIOS.contains(selector)) return List.of(selector);
        throw new IllegalArgumentException("Unknown MAIL_IMPORT_LIVE_SCENARIO selector");
    }

    /** Runs the complete release set, with each status derived from the operation it invokes. */
    @Override
    public List<RedactedGmailEvidence> runAllConfiguredScenarios() {
        if (!"all".equals(selector))
            throw new IllegalStateException("Release evidence requires MAIL_IMPORT_LIVE_SCENARIO=all");
        return RELEASE_SCENARIOS.stream().map(this::run).toList();
    }

    /** Runs one diagnostic scenario and cannot produce a complete release evidence set. */
    RedactedGmailEvidence runConfiguredDiagnostic() {
        if ("all".equals(selector))
            throw new IllegalStateException("Diagnostic evidence requires one named scenario");
        return run(configuredScenarios().getFirst());
    }

    private RedactedGmailEvidence run(String scenario) {
        try {
            return switch (scenario) {
                case "verification" -> verification();
                case "redirect" -> redirect();
                case "id-authentication" -> idAuthentication();
                case "epoch-query" -> epochQuery();
                case "refresh-after-restart" -> refreshAfterRestart();
                case "automatic-forwarding" -> automaticForwarding();
                default -> throw new IllegalArgumentException("Unknown live Gmail scenario");
            };
        } catch (RuntimeException failure) {
            return failureEvidence(scenario);
        }
    }

    private RedactedGmailEvidence verification() {
        ConnectionView connection = connection();
        var result = service.checkVerification(userId);
        return evidence(
                "verification",
                result.found() ? GateStatus.PASS : GateStatus.FAIL,
                observe(connection),
                null,
                List.of());
    }

    private RedactedGmailEvidence redirect() {
        ConnectionView connection = connection();
        var verification = service.checkVerification(userId);
        if (!verification.found() || verification.status() != ConnectionStatus.SETUP_READY)
            return evidence("redirect", GateStatus.FAIL, observe(connection), null, List.of());
        return evidence(
                "redirect",
                GateStatus.PASS,
                Observation.empty(connection.forwardingAddress()),
                null,
                List.of());
    }

    private RedactedGmailEvidence idAuthentication() {
        Observation observation = observe(connection());
        boolean trusted =
                observation.email() != null
                        && observation.email().authenticationEvidence() != null
                        && observation.email().authenticationEvidence().outerDkimPass()
                        && observation.email().authenticationEvidence().dmarcPass()
                        && observation.email().authenticationEvidence().dmarcAligned()
                        && !observation.email().authenticationEvidence().identityAmbiguous();
        return evidence(
                "id-authentication",
                trusted ? GateStatus.PASS : GateStatus.FAIL,
                observation,
                null,
                List.of());
    }

    private RedactedGmailEvidence epochQuery() {
        ConnectionView connection = connection();
        OffsetDateTime end = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        // GmailInboxAdapter constructs the actual after:/before: epoch query from this window.
        EmailPage page =
                inbox.search(
                        new EmailSearchRequest(
                                connection.forwardingAddress(), new ImportWindow(end.minusHours(4), end), null));
        Observation observation = observe(connection, page);
        return evidence(
                "epoch-query",
                observation.email() == null ? GateStatus.FAIL : GateStatus.PASS,
                observation,
                null,
                List.of());
    }

    private RedactedGmailEvidence refreshAfterRestart() {
        ConnectionView connection = connection();
        // This adapter has a new credential instance with an expired access token and the configured
        // durable refresh token. Its first Gmail search is the restart/refresh evidence.
        Observation observation = observe(connection, freshInboxFactory.createWithExpiredAccessToken());
        return evidence(
                "refresh-after-restart",
                observation.email() == null ? GateStatus.FAIL : GateStatus.PASS,
                observation,
                null,
                List.of());
    }

    private RedactedGmailEvidence automaticForwarding() {
        ConnectionView connection = connection();
        Observation observation = observe(connection);
        Map<String, GateStatus> statuses = new LinkedHashMap<>();
        for (String type : FORWARDING_TYPES) statuses.put(type, GateStatus.FAIL);
        for (ExternalEmail email : observation.emails()) {
            if (mercari.process(email) instanceof Parsed parsed
                    && statuses.containsKey(parsed.providerMessageType()))
                statuses.put(parsed.providerMessageType(), GateStatus.PASS);
        }
        boolean operatorConfirmed =
                RedactedGmailEvidence.sha256(
                                normalizedAlias(connection.forwardingAddress()) + ":forwarding-configured")
                        .equals(operatorForwardingConfirmationHash);
        List<RedactedGateSubresult> subresults =
                FORWARDING_TYPES.stream()
                        .map(
                                type ->
                                        new RedactedGateSubresult(
                                                type,
                                                operatorConfirmed ? statuses.get(type) : GateStatus.FAIL,
                                                fixtureName(type)))
                        .toList();
        GateStatus status =
                operatorConfirmed && subresults.stream().allMatch(item -> item.status() == GateStatus.PASS)
                        ? GateStatus.PASS
                        : GateStatus.FAIL;
        return evidence("automatic-forwarding", status, observation, null, subresults);
    }

    private ConnectionView connection() {
        ConnectionView connection = service.createOrGet(userId);
        if (!RedactedGmailEvidence.sha256(normalizedAlias(connection.forwardingAddress()))
                .equals(expectedAliasHash))
            throw new IllegalStateException(
                    "MAIL_IMPORT_LIVE_EXPECTED_ALIAS_HASH does not match issued alias");
        return connection;
    }

    private Observation observe(ConnectionView connection) {
        return observe(connection, inbox);
    }

    /**
     * Observes through one supplied adapter so restart evidence cannot reuse earlier client state.
     */
    private Observation observe(ConnectionView connection, GmailInboxAdapter observedInbox) {
        OffsetDateTime end = OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC);
        EmailPage page =
                observedInbox.search(
                        new EmailSearchRequest(
                                connection.forwardingAddress(), new ImportWindow(end.minusHours(4), end), null));
        return observe(connection, page, observedInbox);
    }

    private Observation observe(ConnectionView connection, EmailPage page) {
        return observe(connection, page, inbox);
    }

    /**
     * Fetches metadata and raw message batches from {@code observedInbox} for the given {@code page},
     * returning an empty observation when no IDs are present or mapping matched {@link ExternalEmail}
     * payloads into an {@link Observation}.
     */
    private Observation observe(
            ConnectionView connection, EmailPage page, GmailInboxAdapter observedInbox) {
        List<String> ids = page.externalMessageIds();
        if (ids.isEmpty()) return Observation.empty(connection.forwardingAddress());
        observedInbox.getMetadataBatch(ids);
        List<ExternalEmail> emails =
                observedInbox.getRawMessageBatch(ids).stream()
                        .filter(ExternalEmail.class::isInstance)
                        .map(ExternalEmail.class::cast)
                        .toList();
        return new Observation(
                connection.forwardingAddress(), emails.isEmpty() ? null : emails.getFirst(), emails);
    }

    private RedactedGmailEvidence evidence(
            String scenario,
            GateStatus status,
            Observation observation,
            URI redirect,
            List<RedactedGateSubresult> subresults) {
        ExternalEmail email = observation.email();
        return RedactedGmailEvidence.record(
                scenario,
                status,
                email == null ? "no-message:" + mailboxProfile : email.externalMessageId(),
                email == null || email.authenticationEvidence() == null
                        ? List.of()
                        : email.authenticationEvidence().headerNames(),
                email == null || email.authenticationEvidence() == null
                        ? null
                        : email.authenticationEvidence().outerDkimDomain(),
                email != null
                        && email.authenticationEvidence() != null
                        && email.authenticationEvidence().outerDkimPass(),
                email != null
                        && email.authenticationEvidence() != null
                        && email.authenticationEvidence().dmarcPass(),
                redirect == null ? null : redirect.toString(),
                subresults);
    }

    private RedactedGmailEvidence failureEvidence(String scenario) {
        return RedactedGmailEvidence.record(
                scenario,
                GateStatus.FAIL,
                "failure:" + mailboxProfile,
                List.of(),
                null,
                false,
                false,
                null,
                "automatic-forwarding".equals(scenario)
                        ? FORWARDING_TYPES.stream()
                                .map(type -> new RedactedGateSubresult(type, GateStatus.FAIL, fixtureName(type)))
                                .toList()
                        : List.of());
    }

    static String normalizedAlias(String alias) {
        return alias.trim().toLowerCase(Locale.ROOT);
    }

    static String fixtureName(String type) {
        return type.toLowerCase(Locale.ROOT).replace('_', '-') + ".eml";
    }

    private record Observation(String alias, ExternalEmail email, List<ExternalEmail> emails) {
        static Observation empty(String alias) {
            return new Observation(alias, null, List.of());
        }
    }
}
