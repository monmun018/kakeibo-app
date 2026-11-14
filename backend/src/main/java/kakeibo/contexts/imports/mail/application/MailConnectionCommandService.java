package kakeibo.contexts.imports.mail.application;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import kakeibo.contexts.imports.mail.application.port.ConnectionView;
import kakeibo.contexts.imports.mail.application.port.EmailInboxPort;
import kakeibo.contexts.imports.mail.application.port.EmailSearchRequest;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.ExternalEmailMetadata;
import kakeibo.contexts.imports.mail.application.port.GoogleVerificationClient;
import kakeibo.contexts.imports.mail.application.port.VerificationCheckResult;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;
import kakeibo.contexts.imports.mail.domain.run.ImportWindow;
import kakeibo.contexts.ledger.account.application.AccountQueryService;
import kakeibo.contexts.ledger.account.application.AccountQueryService.AccountResult;
import kakeibo.platform.config.MailImportProperties;
import kakeibo.sharedkernel.domain.Currency;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Owns opt-in forwarding alias issuance and automated one-time verification. */
@Service
public class MailConnectionCommandService {
    private static final Logger log = LoggerFactory.getLogger(MailConnectionCommandService.class);
    private static final char[] BASE32 = "ABCDEFGHJKMNPQRSTVWXYZ234567".toCharArray();
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\\\"]+");
    private static final long MAX_VERIFICATION_MESSAGE_BYTES = 1_048_576L;
    private static final long VERIFICATION_TTL_MINUTES = 10L;
    private static final int ALIAS_LENGTH = 20;

    private final MailConnectionRepository connections;
    private final MailVerificationRepository verifications;
    private final EmailInboxPort inbox;
    private final GoogleVerificationClient googleVerificationClient;
    private final MailImportProperties properties;
    private final Clock clock;
    private final AccountQueryService accountQueries;
    private final SecureRandom random = new SecureRandom();
    private final EmailRoutingResolver routing = new EmailRoutingResolver();

    /** Creates the onboarding workflow over separate connection and verification persistence. */
    @Autowired
    public MailConnectionCommandService(
            MailConnectionRepository connections,
            MailVerificationRepository verifications,
            EmailInboxPort inbox,
            GoogleVerificationClient googleVerificationClient,
            MailImportProperties properties,
            Clock clock,
            AccountQueryService accountQueries) {
        this.connections = connections;
        this.verifications = verifications;
        this.inbox = inbox;
        this.googleVerificationClient = googleVerificationClient;
        this.properties = properties;
        this.clock = clock;
        this.accountQueries = accountQueries;
    }

    /** Creates a test-compatible workflow without account preference validation collaborators. */
    public MailConnectionCommandService(
            MailConnectionRepository connections,
            MailVerificationRepository verifications,
            EmailInboxPort inbox,
            GoogleVerificationClient googleVerificationClient,
            MailImportProperties properties,
            Clock clock) {
        this(connections, verifications, inbox, googleVerificationClient, properties, clock, null);
    }

    /**
     * Returns the user's current forwarding connection or atomically issues a new address when none
     * exists. Feature availability and mailbox configuration are validated before persistence.
     */
    @Transactional
    public ConnectionView createOrGet(UUID userId) {
        enabled();
        return connections
                .findCurrent(userId)
                .map(this::view)
                .orElseGet(() -> view(connections.create(userId, alias(), now())));
    }

    /**
     * Searches Gmail outside a database transaction for trusted forwarding-verification evidence.
     * When matching evidence is found, it automatically executes Google's confirmation request via
     * HTTP client and advances the connection directly to {@link ConnectionStatus#SETUP_READY}.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public VerificationCheckResult checkVerification(UUID userId) {
        enabled();
        var connection = current(userId);
        String address = address(connection.importId());
        var page =
                inbox.search(
                        new EmailSearchRequest(address, new ImportWindow(connection.createdAt(), now()), null));
        Optional<ExternalEmail> found = findEligibleRaw(page.externalMessageIds(), connection, address);
        if (found.isEmpty()) {
            return new VerificationCheckResult(null, connection.status(), false);
        }

        var verificationEmail = found.orElseThrow();
        var linkOpt = uri(verificationEmail);
        if (linkOpt.isEmpty()) {
            return new VerificationCheckResult(null, connection.status(), false);
        }

        URI link = linkOpt.get();
        if (!trustedVerification(verificationEmail, connection)) {
            var evidence = verificationEmail.authenticationEvidence();
            log.warn(
                    "Verification email {} found for user {} but failed trust checks (sender={}, dkimPass={}, dmarcPass={}, dmarcAligned={}, ambiguous={})",
                    verificationEmail.externalMessageId(),
                    userId,
                    evidence != null ? evidence.normalizedFrom() : null,
                    evidence != null && evidence.outerDkimPass(),
                    evidence != null && evidence.dmarcPass(),
                    evidence != null && evidence.dmarcAligned(),
                    evidence == null || evidence.identityAmbiguous());
            return new VerificationCheckResult(null, connection.status(), false);
        }

        if (!allowed(link)) {
            log.warn(
                    "Verification link host '{}' for user {} is not allowed by redirect policy",
                    link.getHost(),
                    userId);
            return new VerificationCheckResult(null, connection.status(), false);
        }

        boolean confirmed = googleVerificationClient.confirm(link);
        if (!confirmed) {
            log.warn("Google confirmation HTTP request failed for verification link: {}", link.getHost());
            return new VerificationCheckResult(null, connection.status(), false);
        }

        // Persist verification session record for auditability
        verifications.recordVerificationIfCurrent(
                connection,
                verificationEmail.externalMessageId(),
                verificationEmail.internalDate(),
                hash(link.toString()),
                now().plusMinutes(VERIFICATION_TTL_MINUTES),
                now());

        // Advance connection lifecycle directly to SETUP_READY
        connections.update(
                new MailConnectionRepository.Connection(
                        connection.id(),
                        connection.userId(),
                        connection.importId(),
                        ConnectionStatus.SETUP_READY,
                        connection.createdAt(),
                        connection.rotatedAt(),
                        connection.defaultAccountId()));

        return new VerificationCheckResult(null, ConnectionStatus.SETUP_READY, true);
    }

    /**
     * Marks verification setup complete. Idempotent if connection is already {@link
     * ConnectionStatus#SETUP_READY} or {@link ConnectionStatus#ACTIVE}.
     */
    @Transactional
    public void markSetupComplete(UUID userId) {
        enabled();
        var c = current(userId);
        if (c.status() == ConnectionStatus.SETUP_READY || c.status() == ConnectionStatus.ACTIVE) {
            return;
        }
        if (c.status() == ConnectionStatus.VERIFICATION_OPENED
                || c.status() == ConnectionStatus.VERIFICATION_READY) {
            connections.update(
                    new MailConnectionRepository.Connection(
                            c.id(),
                            c.userId(),
                            c.importId(),
                            ConnectionStatus.SETUP_READY,
                            c.createdAt(),
                            c.rotatedAt(),
                            c.defaultAccountId()));
            return;
        }
        throw new MailImportConnectionNotReadyException();
    }

    /**
     * Retires the user's current forwarding identity and atomically returns a newly issued address.
     * The previous import identifier remains persisted as rotated and cannot be reused as current.
     */
    @Transactional
    public ConnectionView rotate(UUID userId) {
        enabled();
        var c = current(userId);
        connections.update(
                new MailConnectionRepository.Connection(
                        c.id(), c.userId(), c.importId(), ConnectionStatus.ROTATED, c.createdAt(), now()));
        MailConnectionRepository.Connection next = connections.create(userId, alias(), now());
        if (c.defaultAccountId() != null) {
            next =
                    new MailConnectionRepository.Connection(
                            next.id(),
                            next.userId(),
                            next.importId(),
                            next.status(),
                            next.createdAt(),
                            next.rotatedAt(),
                            c.defaultAccountId());
            connections.update(next);
        }
        return view(next);
    }

    /** Sets or clears the user's persisted default account for imported JPY expenses. */
    @Transactional
    public ConnectionView updateDefaultAccount(UUID userId, UUID accountId) {
        enabled();
        MailConnectionRepository.Connection current = current(userId);
        if (accountId != null) {
            if (accountQueries == null) {
                throw new IllegalStateException(
                        "Account query service is required for default account updates");
            }
            AccountResult account = accountQueries.getOwned(userId, accountId);
            if (!Currency.JPY.equals(account.currency())) {
                throw new MailImportAccountCurrencyMismatchException(
                        new IllegalArgumentException("Wallet currency must match transaction currency"));
            }
        }
        MailConnectionRepository.Connection updated =
                new MailConnectionRepository.Connection(
                        current.id(),
                        current.userId(),
                        current.importId(),
                        current.status(),
                        current.createdAt(),
                        current.rotatedAt(),
                        accountId);
        connections.update(updated);
        return view(updated);
    }

    private MailConnectionRepository.Connection current(UUID u) {
        return connections.findCurrent(u).orElseThrow(MailImportConnectionNotReadyException::new);
    }

    private ConnectionView view(MailConnectionRepository.Connection c) {
        return new ConnectionView(c.id(), address(c.importId()), c.status(), c.defaultAccountId());
    }

    private String alias() {
        char[] value = new char[ALIAS_LENGTH];
        for (int i = 0; i < value.length; i++) {
            value[i] = BASE32[random.nextInt(BASE32.length)];
        }
        return new String(value);
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }

    private void enabled() {
        if (!properties.isEnabled()) throw new MailImportFeatureDisabledException();
    }

    private String address(String importId) {
        String mailboxAddress = properties.getMailboxAddress().trim();
        int atIndex = mailboxAddress.lastIndexOf('@');
        if (atIndex <= 0 || atIndex == mailboxAddress.length() - 1) {
            throw new IllegalStateException("Mail Import is enabled but its mailbox address is invalid");
        }
        return mailboxAddress.substring(0, atIndex)
                + "+"
                + importId
                + mailboxAddress.substring(atIndex);
    }

    private Optional<URI> uri(ExternalEmail e) {
        String body = e.plainText() != null ? e.plainText() : e.sanitizedHtmlText();
        if (body == null) return Optional.empty();
        var m = URL.matcher(body);
        if (!m.find()) return Optional.empty();
        try {
            return Optional.of(URI.create(m.group()));
        } catch (IllegalArgumentException x) {
            return Optional.empty();
        }
    }

    /** Applies metadata eligibility before raw content is requested from the Gmail adapter. */
    private Optional<ExternalEmail> findEligibleRaw(
            List<String> messageIds, MailConnectionRepository.Connection connection, String address) {
        List<String> eligibleIds =
                inbox.getMetadataBatch(messageIds).stream()
                        .filter(metadata -> eligibleMetadata(metadata, connection, address))
                        .map(ExternalEmailMetadata::externalMessageId)
                        .toList();
        if (eligibleIds.isEmpty()) return Optional.empty();
        return inbox.getRawMessageBatch(eligibleIds).stream()
                .filter(ExternalEmail.class::isInstance)
                .map(ExternalEmail.class::cast)
                .filter(email -> uri(email).isPresent())
                .findFirst();
    }

    private boolean eligibleMetadata(
            ExternalEmailMetadata metadata,
            MailConnectionRepository.Connection connection,
            String address) {
        return metadata.rawSizeBytes() <= MAX_VERIFICATION_MESSAGE_BYTES
                && metadata.internalDate() != null
                && metadata.internalDate().isAfter(connection.createdAt())
                && routing.matches(metadata.normalizedDeliveryRecipients(), address);
    }

    /**
     * Reapplies the delivery, chronology and trusted Gmail verification evidence before consumption.
     */
    private boolean trustedVerification(
            ExternalEmail email, MailConnectionRepository.Connection connection) {
        var evidence = email.authenticationEvidence();
        return email.internalDate() != null
                && email.internalDate().isAfter(connection.createdAt())
                && routing.matches(email.normalizedDeliveryRecipients(), address(connection.importId()))
                && evidence != null
                && "forwarding-noreply@google.com".equals(evidence.normalizedFrom())
                && evidence.outerDkimPass()
                && evidence.dmarcPass()
                && evidence.dmarcAligned()
                && !evidence.identityAmbiguous();
    }

    private boolean allowed(URI u) {
        return new MailImportVerificationRedirectPolicy(properties.getVerificationAllowedHosts())
                .allows(u);
    }

    private String hash(String x) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256").digest(x.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
