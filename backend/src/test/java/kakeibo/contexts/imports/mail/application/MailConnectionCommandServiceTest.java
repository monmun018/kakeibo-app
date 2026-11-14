package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPort;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailMetadata;
import kakeibo.contexts.imports.mail.application.port.GoogleVerificationClient;
import kakeibo.contexts.imports.mail.application.port.HeaderAuthenticationEvidence;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.platform.config.MailImportProperties;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

class MailConnectionCommandServiceTest {

    private static final UUID USER_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");

    private final MailConnectionRepository connections = mock(MailConnectionRepository.class);
    private final MailVerificationRepository verifications = mock(MailVerificationRepository.class);
    private final EmailInboxPort inbox = mock(EmailInboxPort.class);
    private final GoogleVerificationClient googleVerificationClient =
            mock(GoogleVerificationClient.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    private MailConnectionCommandService service;

    @BeforeEach
    void setUp() {
        MailImportProperties properties = enabledProperties();
        service =
                new MailConnectionCommandService(
                        connections,
                        verifications,
                        inbox,
                        googleVerificationClient,
                        properties,
                        Clock.fixed(Instant.parse("2026-08-09T00:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void generatedAliasIsTwentyBase32CharactersAndDoesNotContainUserId() {
        when(connections.create(
                        ArgumentMatchers.eq(USER_ID), ArgumentMatchers.anyString(), ArgumentMatchers.any()))
                .thenAnswer(
                        invocation ->
                                new MailConnectionRepository.Connection(
                                        UUID.randomUUID(),
                                        USER_ID,
                                        invocation.getArgument(1),
                                        ConnectionStatus.ADDRESS_ISSUED,
                                        OffsetDateTime.parse("2026-08-09T00:00:00Z"),
                                        null));
        assertThat(service.createOrGet(USER_ID).forwardingAddress())
                .matches("^mail-import\\+[A-Z2-7]{20}@example\\.invalid$")
                .doesNotContain(USER_ID.toString());
    }

    @Test
    void checkVerificationAutomaticallyConfirmsWithGoogleAndAdvancesToSetupReady() {
        var connection = pendingConnection();
        when(connections.findCurrent(USER_ID)).thenReturn(java.util.Optional.of(connection));
        when(inbox.search(ArgumentMatchers.any()))
                .thenReturn(
                        new kakeibo.contexts.imports.mail.application.port.EmailPage(
                                List.of("gmail-id"), null));
        when(inbox.getMetadataBatch(List.of("gmail-id")))
                .thenReturn(List.of(metadata(alias(), OffsetDateTime.parse("2026-08-08T23:00:00Z"))));
        when(inbox.getRawMessageBatch(List.of("gmail-id")))
                .thenReturn(List.of(email(alias(), OffsetDateTime.parse("2026-08-08T23:00:00Z"), true)));
        when(googleVerificationClient.confirm(URI.create("https://mail.google.com/verification")))
                .thenReturn(true);
        when(verifications.recordVerificationIfCurrent(
                        ArgumentMatchers.any(),
                        ArgumentMatchers.any(),
                        ArgumentMatchers.any(),
                        ArgumentMatchers.any(),
                        ArgumentMatchers.any(),
                        ArgumentMatchers.any()))
                .thenReturn(
                        java.util.Optional.of(
                                new MailVerificationRepository.VerificationSession(
                                        UUID.randomUUID(),
                                        connection.id(),
                                        "gmail-id",
                                        OffsetDateTime.parse("2026-08-08T23:00:00Z"),
                                        "fingerprint",
                                        OffsetDateTime.now().plusMinutes(10),
                                        null)));

        var result = service.checkVerification(USER_ID);

        assertThat(result.found()).isTrue();
        assertThat(result.status()).isEqualTo(ConnectionStatus.SETUP_READY);

        verify(googleVerificationClient).confirm(URI.create("https://mail.google.com/verification"));
        verify(verifications)
                .recordVerificationIfCurrent(
                        ArgumentMatchers.eq(connection),
                        ArgumentMatchers.eq("gmail-id"),
                        ArgumentMatchers.eq(OffsetDateTime.parse("2026-08-08T23:00:00Z")),
                        ArgumentMatchers.anyString(),
                        ArgumentMatchers.any(),
                        ArgumentMatchers.any());
        verify(connections)
                .update(
                        ArgumentMatchers.argThat(
                                c -> c.id().equals(connection.id()) && c.status() == ConnectionStatus.SETUP_READY));
    }

    @Test
    void checkVerificationReturnsNotFoundWhenGoogleConfirmationFails() {
        var connection = pendingConnection();
        when(connections.findCurrent(USER_ID)).thenReturn(java.util.Optional.of(connection));
        when(inbox.search(ArgumentMatchers.any()))
                .thenReturn(
                        new kakeibo.contexts.imports.mail.application.port.EmailPage(
                                List.of("gmail-id"), null));
        when(inbox.getMetadataBatch(List.of("gmail-id")))
                .thenReturn(List.of(metadata(alias(), OffsetDateTime.parse("2026-08-08T23:00:00Z"))));
        when(inbox.getRawMessageBatch(List.of("gmail-id")))
                .thenReturn(List.of(email(alias(), OffsetDateTime.parse("2026-08-08T23:00:00Z"), true)));
        when(googleVerificationClient.confirm(URI.create("https://mail.google.com/verification")))
                .thenReturn(false);

        var result = service.checkVerification(USER_ID);

        assertThat(result.found()).isFalse();
        assertThat(result.status()).isEqualTo(ConnectionStatus.ADDRESS_ISSUED);
        verify(connections, never()).update(ArgumentMatchers.any());
    }

    @Test
    void checkVerificationReturnsNotFoundWhenNoMatchingEmailFound() {
        var connection = pendingConnection();
        when(connections.findCurrent(USER_ID)).thenReturn(java.util.Optional.of(connection));
        when(inbox.search(ArgumentMatchers.any()))
                .thenReturn(new kakeibo.contexts.imports.mail.application.port.EmailPage(List.of(), null));

        var result = service.checkVerification(USER_ID);

        assertThat(result.found()).isFalse();
        assertThat(result.status()).isEqualTo(ConnectionStatus.ADDRESS_ISSUED);
        verify(googleVerificationClient, never()).confirm(ArgumentMatchers.any());
        verify(connections, never()).update(ArgumentMatchers.any());
    }

    @Test
    void checkVerificationRejectsUntrustedSenderEvidence() {
        var connection = pendingConnection();
        when(connections.findCurrent(USER_ID)).thenReturn(java.util.Optional.of(connection));
        when(inbox.search(ArgumentMatchers.any()))
                .thenReturn(
                        new kakeibo.contexts.imports.mail.application.port.EmailPage(
                                List.of("gmail-id"), null));
        when(inbox.getMetadataBatch(List.of("gmail-id")))
                .thenReturn(List.of(metadata(alias(), OffsetDateTime.parse("2026-08-08T23:00:00Z"))));
        when(inbox.getRawMessageBatch(List.of("gmail-id")))
                .thenReturn(List.of(email(alias(), OffsetDateTime.parse("2026-08-08T23:00:00Z"), false)));

        var result = service.checkVerification(USER_ID);

        assertThat(result.found()).isFalse();
        verify(googleVerificationClient, never()).confirm(ArgumentMatchers.any());
        verify(connections, never()).update(ArgumentMatchers.any());
    }

    @Test
    void markSetupCompleteIsIdempotentWhenAlreadySetupReady() {
        var connection =
                new MailConnectionRepository.Connection(
                        UUID.randomUUID(),
                        USER_ID,
                        "ABCDEFGHJKMNPQRSTVWZ",
                        ConnectionStatus.SETUP_READY,
                        OffsetDateTime.parse("2026-08-08T22:00:00Z"),
                        null);
        when(connections.findCurrent(USER_ID)).thenReturn(java.util.Optional.of(connection));

        service.markSetupComplete(USER_ID);

        verify(connections, never()).update(ArgumentMatchers.any());
    }

    @Test
    void rotateUpdatesCurrentToRotatedAndIssuesNewAddress() {
        var initial = pendingConnection();
        when(connections.findCurrent(USER_ID)).thenReturn(java.util.Optional.of(initial));
        when(connections.create(
                        ArgumentMatchers.eq(USER_ID), ArgumentMatchers.anyString(), ArgumentMatchers.any()))
                .thenAnswer(
                        invocation ->
                                new MailConnectionRepository.Connection(
                                        UUID.randomUUID(),
                                        USER_ID,
                                        invocation.getArgument(1),
                                        ConnectionStatus.ADDRESS_ISSUED,
                                        OffsetDateTime.parse("2026-08-09T00:00:00Z"),
                                        null));

        var rotated = service.rotate(USER_ID);

        assertThat(rotated.status()).isEqualTo(ConnectionStatus.ADDRESS_ISSUED);
        verify(connections)
                .update(
                        ArgumentMatchers.argThat(
                                c -> c.id().equals(initial.id()) && c.status() == ConnectionStatus.ROTATED));
        verify(connections)
                .create(ArgumentMatchers.eq(USER_ID), ArgumentMatchers.anyString(), ArgumentMatchers.any());
    }

    @Test
    void updateDefaultAccountPersistsOwnedJpyAccount() {
        UUID accountId = UUID.fromString("70000000-0000-0000-0000-000000000007");
        var connection = pendingConnection();
        when(connections.findCurrent(USER_ID)).thenReturn(java.util.Optional.of(connection));
        when(accounts.requireOwned(USER_ID, accountId)).thenReturn(account(accountId, Currency.JPY));

        var result = serviceWithAccounts().updateDefaultAccount(USER_ID, accountId);

        assertThat(result.defaultAccountId()).isEqualTo(accountId);
        verify(connections)
                .update(ArgumentMatchers.argThat(updated -> accountId.equals(updated.defaultAccountId())));
    }

    @Test
    void updateDefaultAccountRejectsNonJpyAccount() {
        UUID accountId = UUID.fromString("70000000-0000-0000-0000-000000000007");
        when(connections.findCurrent(USER_ID)).thenReturn(java.util.Optional.of(pendingConnection()));
        when(accounts.requireOwned(USER_ID, accountId)).thenReturn(account(accountId, Currency.VND));

        assertThatThrownBy(() -> serviceWithAccounts().updateDefaultAccount(USER_ID, accountId))
                .isInstanceOf(MailImportAccountCurrencyMismatchException.class);
    }

    @Test
    void updateDefaultAccountCanClearExistingPreference() {
        var connection =
                new MailConnectionRepository.Connection(
                        UUID.randomUUID(),
                        USER_ID,
                        "ABCDEFGHJKMNPQRSTVWZ",
                        ConnectionStatus.ACTIVE,
                        OffsetDateTime.parse("2026-08-08T22:00:00Z"),
                        null,
                        UUID.fromString("70000000-0000-0000-0000-000000000007"));
        when(connections.findCurrent(USER_ID)).thenReturn(java.util.Optional.of(connection));

        var result = serviceWithAccounts().updateDefaultAccount(USER_ID, null);

        assertThat(result.defaultAccountId()).isNull();
        verify(connections)
                .update(ArgumentMatchers.argThat(updated -> updated.defaultAccountId() == null));
    }

    private MailConnectionRepository.Connection pendingConnection() {
        return new MailConnectionRepository.Connection(
                UUID.randomUUID(),
                USER_ID,
                "ABCDEFGHJKMNPQRSTVWZ",
                ConnectionStatus.ADDRESS_ISSUED,
                OffsetDateTime.parse("2026-08-08T22:00:00Z"),
                null);
    }

    private MailConnectionCommandService serviceWithAccounts() {
        MailImportProperties properties = enabledProperties();
        return new MailConnectionCommandService(
                connections,
                verifications,
                inbox,
                googleVerificationClient,
                properties,
                Clock.fixed(Instant.parse("2026-08-09T00:00:00Z"), ZoneOffset.UTC),
                accounts);
    }

    private WalletAccount account(UUID id, Currency currency) {
        return new WalletAccount(
                id,
                USER_ID,
                "Account",
                AccountType.BANK,
                currency,
                null,
                null,
                java.math.BigDecimal.ZERO,
                java.time.LocalDate.parse("2026-01-01"),
                java.math.BigDecimal.ZERO,
                OffsetDateTime.parse("2026-01-01T00:00:00Z"),
                OffsetDateTime.parse("2026-01-01T00:00:00Z"));
    }

    private ExternalEmail email(String recipient, OffsetDateTime internalDate, boolean trusted) {
        return new ExternalEmail(
                "gmail-id",
                internalDate,
                List.of(recipient),
                new HeaderAuthenticationEvidence(
                        trusted ? "forwarding-noreply@google.com" : "attacker@example.test",
                        List.of("Authentication-Results"),
                        "google.com",
                        trusted,
                        trusted,
                        trusted,
                        !trusted),
                "source",
                "subject",
                "https://mail.google.com/verification",
                null);
    }

    private ExternalEmailMetadata metadata(String recipient, OffsetDateTime internalDate) {
        return new ExternalEmailMetadata("gmail-id", internalDate, List.of(recipient), 100, null);
    }

    private String alias() {
        return "mail-import+ABCDEFGHJKMNPQRSTVWZ@example.invalid";
    }

    private MailImportProperties enabledProperties() {
        MailImportProperties properties = new MailImportProperties();
        properties.setEnabled(true);
        properties.setMailboxAddress("mail-import@example.invalid");
        properties.setOauthClientId("client-id");
        properties.setOauthClientSecret("client-secret");
        properties.setOauthRefreshToken("refresh-token");
        properties.setVerificationAllowedHosts(List.of("mail.google.com"));
        return properties;
    }
}
