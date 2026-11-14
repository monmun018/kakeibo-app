package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailConnectionCommandService;
import kakeibo.contexts.imports.mail.application.port.ConnectionView;
import kakeibo.contexts.imports.mail.application.port.EmailPage;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.HeaderAuthenticationEvidence;
import kakeibo.contexts.imports.mail.application.port.VerificationCheckResult;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;
import org.junit.jupiter.api.Test;
import org.opentest4j.TestAbortedException;
import org.springframework.mock.env.MockEnvironment;

class LiveGmailScenarioRunnerFactoryTest {
    private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final String ALIAS = "kakeibo+fixture@example.test";
    private final GmailInboxAdapter inbox = mock(GmailInboxAdapter.class);
    private final FreshGmailInboxAdapterFactory freshInboxFactory =
            mock(FreshGmailInboxAdapterFactory.class);
    private final MailConnectionCommandService service = mock(MailConnectionCommandService.class);
    private final OAuthAccessTokenRefresher accessTokenRefresher =
            mock(OAuthAccessTokenRefresher.class);
    private final OAuthScopeInspector scopeInspector = mock(OAuthScopeInspector.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-08-09T00:00:00Z"), ZoneOffset.UTC);

    @Test
    void skipsWhenTheOperatorHasNotExplicitlyEnabledTheGate() {
        assertThatThrownBy(() -> create(new MockEnvironment()))
                .isInstanceOf(TestAbortedException.class);
    }

    @Test
    void rejectsBroaderOrAdditionalGmailScopes() {
        assertThatThrownBy(
                        () ->
                                LiveGmailScenarioRunnerFactory.assertReadonlyScope(
                                        "https://www.googleapis.com/auth/gmail.readonly"
                                                + " https://www.googleapis.com/auth/gmail.modify"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exactly gmail.readonly");
        LiveGmailScenarioRunnerFactory.assertReadonlyScope(
                "https://www.googleapis.com/auth/gmail.readonly");
    }

    @Test
    void verifiesTheRefreshedCredentialGrantBeforeCreatingAnyGmailScenario() {
        String transientAccessToken = "transient-access-token-not-evidence";
        stubGrant(transientAccessToken, Set.of("https://www.googleapis.com/auth/gmail.readonly"));

        create(enabledEnvironment("verification"));

        verify(accessTokenRefresher).refreshAccessToken();
        verify(scopeInspector).inspectGrantedScopes(transientAccessToken);
    }

    @Test
    void rejectsActualCredentialGrantsOutsideReadonlyWithoutLeakingTheAccessToken() {
        String transientAccessToken = "transient-access-token-not-evidence";
        stubGrant(transientAccessToken, Set.of("https://www.googleapis.com/auth/gmail.modify"));

        assertThatThrownBy(() -> create(enabledEnvironment("verification")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("actual OAuth grant")
                .hasMessageNotContaining(transientAccessToken);
        verify(scopeInspector).inspectGrantedScopes(transientAccessToken);
        verify(inbox, never()).search(any());
    }

    @Test
    void rejectsMissingOrAdditionalActualCredentialScopes() {
        for (GrantedScopes actualGrant :
                List.of(
                        new GrantedScopes("missing-token-not-evidence", Set.of()),
                        new GrantedScopes("full-token-not-evidence", Set.of("https://mail.google.com/")),
                        new GrantedScopes(
                                "extra-token-not-evidence",
                                Set.of(
                                        "https://www.googleapis.com/auth/gmail.readonly",
                                        "https://www.googleapis.com/auth/userinfo.email")))) {
            stubGrant(actualGrant.accessToken(), actualGrant.scopes());

            assertThatThrownBy(() -> create(enabledEnvironment("verification")))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("actual OAuth grant")
                    .hasMessageNotContaining(actualGrant.accessToken());
            verify(scopeInspector).inspectGrantedScopes(actualGrant.accessToken());
        }
    }

    @Test
    void releaseSelectorContainsTheExactSixScenarios() {
        stubReadonlyGrant();
        assertThat(create(enabledEnvironment("all")).configuredScenarios())
                .containsExactlyElementsOf(ConfiguredLiveGmailScenarioRunner.RELEASE_SCENARIOS);
    }

    @Test
    void distinguishesTheReleaseSelectorFromNamedDiagnosticSelectors() {
        assertThat(LiveGmailScenarioRunnerFactory.isReleaseSelector("all")).isTrue();
        assertThat(LiveGmailScenarioRunnerFactory.isReleaseSelector("verification")).isFalse();
        assertThat(LiveGmailScenarioRunnerFactory.isReleaseSelector(null)).isFalse();
    }

    @Test
    void allScenariosCallTheActualServiceAndGmailAdapterAndNeverFabricatePass() {
        stubReadonlyGrant();
        ConnectionView connection =
                new ConnectionView(UUID.randomUUID(), ALIAS, ConnectionStatus.ADDRESS_ISSUED);
        ExternalEmail email =
                new ExternalEmail(
                        "message-id",
                        OffsetDateTime.parse("2026-08-08T23:00:00Z"),
                        List.of(ALIAS),
                        new HeaderAuthenticationEvidence(
                                "notice@mercari.jp",
                                List.of("From", "Delivered-To", "Authentication-Results"),
                                "mercari.jp",
                                true,
                                true,
                                true,
                                false),
                        "fingerprint",
                        "not-a-mercari-fixture",
                        "body",
                        null);
        when(service.createOrGet(USER_ID)).thenReturn(connection);
        when(service.checkVerification(USER_ID))
                .thenReturn(new VerificationCheckResult(null, ConnectionStatus.ADDRESS_ISSUED, false));
        when(inbox.search(any())).thenReturn(new EmailPage(List.of("message-id"), null));
        when(inbox.getMetadataBatch(List.of("message-id"))).thenReturn(List.of());
        when(inbox.getRawMessageBatch(List.of("message-id"))).thenReturn(List.of(email));

        List<RedactedGmailEvidence> evidence =
                create(enabledEnvironment("all")).runAllConfiguredScenarios();

        verify(service, times(6)).createOrGet(USER_ID);
        verify(service, times(2)).checkVerification(USER_ID);
        verify(inbox, times(5)).search(any());
        verify(inbox, times(5)).getMetadataBatch(List.of("message-id"));
        verify(inbox, times(5)).getRawMessageBatch(List.of("message-id"));
        verify(freshInboxFactory).createWithExpiredAccessToken();
        assertThat(evidence).extracting(RedactedGmailEvidence::status).contains(GateStatus.FAIL);
        assertThat(evidence)
                .allSatisfy(item -> assertThat(item.messageIdHash()).matches("^[0-9a-f]{64}$"));
    }

    @Test
    void refreshAfterRestartUsesAnUnobservedExpiredCredentialClient() {
        stubReadonlyGrant();
        ConnectionView connection =
                new ConnectionView(UUID.randomUUID(), ALIAS, ConnectionStatus.ADDRESS_ISSUED);
        GmailInboxAdapter restartedInbox = mock(GmailInboxAdapter.class);
        ExternalEmail email = trustedEmail();
        when(service.createOrGet(USER_ID)).thenReturn(connection);
        when(freshInboxFactory.createWithExpiredAccessToken()).thenReturn(restartedInbox);
        when(restartedInbox.search(any())).thenReturn(new EmailPage(List.of("message-id"), null));
        when(restartedInbox.getMetadataBatch(List.of("message-id"))).thenReturn(List.of());
        when(restartedInbox.getRawMessageBatch(List.of("message-id"))).thenReturn(List.of(email));

        RedactedGmailEvidence evidence =
                create(enabledEnvironment("refresh-after-restart")).runConfiguredDiagnostic();

        assertThat(evidence.status()).isEqualTo(GateStatus.PASS);
        verify(freshInboxFactory).createWithExpiredAccessToken();
        verify(restartedInbox).search(any());
        verify(inbox, never()).search(any());
    }

    @Test
    void redirectPassesWhenVerificationSucceedsAndReachesSetupReady() {
        stubReadonlyGrant();
        ConnectionView connection =
                new ConnectionView(UUID.randomUUID(), ALIAS, ConnectionStatus.ADDRESS_ISSUED);
        when(service.createOrGet(USER_ID)).thenReturn(connection);
        when(service.checkVerification(USER_ID))
                .thenReturn(new VerificationCheckResult(null, ConnectionStatus.SETUP_READY, true));

        RedactedGmailEvidence evidence =
                create(enabledEnvironment("redirect")).runConfiguredDiagnostic();

        verify(service).checkVerification(USER_ID);
        assertThat(evidence.status()).isEqualTo(GateStatus.PASS);
    }

    @Test
    void redirectFailsWithoutVerification() {
        stubReadonlyGrant();
        ConnectionView connection =
                new ConnectionView(UUID.randomUUID(), ALIAS, ConnectionStatus.ADDRESS_ISSUED);
        when(service.createOrGet(USER_ID)).thenReturn(connection);
        when(service.checkVerification(USER_ID))
                .thenReturn(new VerificationCheckResult(null, ConnectionStatus.ADDRESS_ISSUED, false));
        when(inbox.search(any())).thenReturn(new EmailPage(List.of(), null));

        RedactedGmailEvidence evidence =
                create(enabledEnvironment("redirect")).runConfiguredDiagnostic();

        assertThat(evidence.status()).isEqualTo(GateStatus.FAIL);
    }

    @Test
    void validatesExpectedAliasHashBeforeAnyMailboxObservation() {
        stubReadonlyGrant();
        when(service.createOrGet(USER_ID))
                .thenReturn(new ConnectionView(UUID.randomUUID(), ALIAS, ConnectionStatus.ADDRESS_ISSUED));
        MockEnvironment environment =
                enabledEnvironment("verification")
                        .withProperty("MAIL_IMPORT_LIVE_EXPECTED_ALIAS_HASH", "0".repeat(64));

        RedactedGmailEvidence evidence = create(environment).runConfiguredDiagnostic();

        assertThat(evidence.status()).isEqualTo(GateStatus.FAIL);
        verify(inbox, times(0)).search(any());
    }

    private ConfiguredLiveGmailScenarioRunner create(MockEnvironment environment) {
        return LiveGmailScenarioRunnerFactory.create(
                environment,
                inbox,
                service,
                freshInboxFactory,
                accessTokenRefresher,
                scopeInspector,
                clock);
    }

    private ExternalEmail trustedEmail() {
        return new ExternalEmail(
                "message-id",
                OffsetDateTime.parse("2026-08-08T23:00:00Z"),
                List.of(ALIAS),
                new HeaderAuthenticationEvidence(
                        "notice@mercari.jp",
                        List.of("From", "Delivered-To", "Authentication-Results"),
                        "mercari.jp",
                        true,
                        true,
                        true,
                        false),
                "fingerprint",
                "not-a-mercari-fixture",
                "body",
                null);
    }

    private MockEnvironment enabledEnvironment(String selector) {
        String aliasHash =
                RedactedGmailEvidence.sha256(ConfiguredLiveGmailScenarioRunner.normalizedAlias(ALIAS));
        return new MockEnvironment()
                .withProperty("MAIL_IMPORT_LIVE_GATE", "true")
                .withProperty("MAIL_IMPORT_LIVE_MAILBOX_PROFILE", "dedicated-test-mailbox")
                .withProperty("MAIL_IMPORT_LIVE_SCENARIO", selector)
                .withProperty("MAIL_IMPORT_LIVE_USER_ID", USER_ID.toString())
                .withProperty("MAIL_IMPORT_LIVE_EXPECTED_ALIAS_HASH", aliasHash)
                .withProperty(
                        "MAIL_IMPORT_LIVE_FORWARDING_CONFIRMATION_HASH",
                        RedactedGmailEvidence.sha256(
                                ConfiguredLiveGmailScenarioRunner.normalizedAlias(ALIAS)
                                        + ":forwarding-configured"))
                .withProperty(
                        "MAIL_IMPORT_LIVE_GMAIL_SCOPES", "https://www.googleapis.com/auth/gmail.readonly");
    }

    private void stubGrant(String accessToken, Set<String> scopes) {
        when(accessTokenRefresher.refreshAccessToken()).thenReturn(accessToken);
        when(scopeInspector.inspectGrantedScopes(accessToken)).thenReturn(scopes);
    }

    private void stubReadonlyGrant() {
        stubGrant(
                "readonly-token-not-evidence", Set.of("https://www.googleapis.com/auth/gmail.readonly"));
    }

    private record GrantedScopes(String accessToken, Set<String> scopes) {}
}
