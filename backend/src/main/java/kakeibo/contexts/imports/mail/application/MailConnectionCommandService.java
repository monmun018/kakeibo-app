package kakeibo.contexts.imports.mail.application;

import jakarta.transaction.Transactional;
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
import kakeibo.contexts.imports.mail.application.port.VerificationCheckResult;
import kakeibo.contexts.imports.mail.domain.connection.ConnectionStatus;
import kakeibo.contexts.imports.mail.domain.run.ImportWindow;
import kakeibo.platform.config.MailImportProperties;
import org.springframework.stereotype.Service;

/** Owns opt-in forwarding alias issuance and one-time verification. */
@Service
public class MailConnectionCommandService {
  private static final char[] BASE32 = "ABCDEFGHJKMNPQRSTVWXYZ234567".toCharArray();
  private static final Pattern URL = Pattern.compile("https?://[^\\s<>\\\"]+");
  private final MailConnectionRepository connections;
  private final MailVerificationRepository verifications;
  private final EmailInboxPort inbox;
  private final MailImportProperties properties;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();
  private final EmailRoutingResolver routing = new EmailRoutingResolver();

  /** Creates the onboarding workflow over separate connection and verification persistence. */
  public MailConnectionCommandService(
      MailConnectionRepository connections,
      MailVerificationRepository verifications,
      EmailInboxPort inbox,
      MailImportProperties properties,
      Clock clock) {
    this.connections = connections;
    this.verifications = verifications;
    this.inbox = inbox;
    this.properties = properties;
    this.clock = clock;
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
   * When matching evidence is found, it is recorded in a short transaction and the connection
   * advances to verification-ready; otherwise the current lifecycle state is returned unchanged.
   */
  @org.springframework.transaction.annotation.Transactional(
      propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  public VerificationCheckResult checkVerification(UUID userId) {
    enabled();
    var c = current(userId);
    String address = address(c.importId());
    var page =
        inbox.search(new EmailSearchRequest(address, new ImportWindow(c.createdAt(), now()), null));
    Optional<ExternalEmail> found = findEligibleRaw(page.externalMessageIds(), c, address);
    if (found.isEmpty()) return new VerificationCheckResult(null, c.status(), false);
    var e = found.orElseThrow();
    var s =
        verifications
            .recordVerificationIfCurrent(
                c,
                e.externalMessageId(),
                e.internalDate(),
                hash(uri(e).orElseThrow().toString()),
                now().plusMinutes(10),
                now())
            .orElseThrow(MailImportConnectionNotReadyException::new);
    return new VerificationCheckResult(s.id(), ConnectionStatus.VERIFICATION_READY, true);
  }

  /**
   * Retains the legacy direct redirect flow without holding a database transaction while Gmail is
   * queried. The session is consumed before evidence revalidation, so a failed revalidation needs a
   * fresh verification check.
   */
  @org.springframework.transaction.annotation.Transactional(
      propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  public URI consumeVerificationRedirect(UUID userId, UUID sessionId) {
    enabled();
    var existing =
        verifications
            .findVerification(sessionId)
            .orElseThrow(MailImportVerificationNotFoundException::new);
    if (existing.consumedAt() != null || !existing.expiresAt().isAfter(now()))
      throw new MailImportVerificationExpiredException();
    var s =
        verifications
            .consumeVerificationRedirect(userId, sessionId, now())
            .orElseThrow(MailImportVerificationNotFoundException::new);
    var c =
        connections
            .findConnection(s.connectionId())
            .orElseThrow(MailImportVerificationNotFoundException::new);
    if (c.status() != ConnectionStatus.VERIFICATION_READY
        || s.messageId() == null
        || s.messageInternalDate() == null
        || s.linkFingerprint() == null) throw new MailImportConnectionNotReadyException();
    var e =
        findEligibleRaw(List.of(s.messageId()), c, address(c.importId()))
            .orElseThrow(MailImportVerificationNotFoundException::new);
    var link = uri(e).orElseThrow(MailImportVerificationNotFoundException::new);
    if (!trustedVerification(e, c)
        || !s.messageInternalDate().equals(e.internalDate())
        || !hash(link.toString()).equals(s.linkFingerprint())
        || !allowed(link)) throw new MailImportVerificationNotFoundException();
    verifications
        .transitionConsumedRedirect(userId, s.id(), now())
        .orElseThrow(MailImportVerificationNotFoundException::new);
    return link;
  }

  /**
   * Issues a short-lived, one-time opaque browser capability for a verified Gmail message. The raw
   * nonce is returned only to the caller; persistence receives its SHA-256 digest.
   */
  public String createRedirectNonce(UUID userId, UUID sessionId) {
    enabled();
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    String nonce = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    if (!verifications.issueRedirectNonce(
        userId, sessionId, hash(nonce), now().plusMinutes(10), now()))
      throw new MailImportVerificationNotFoundException();
    return nonce;
  }

  /**
   * Consumes a capability before any Gmail network call, then revalidates the durable message
   * evidence before deriving an allowed external redirect URI. A Gmail or evidence failure leaves
   * the capability consumed; a later verification check must create fresh durable evidence.
   */
  @org.springframework.transaction.annotation.Transactional(
      propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  public URI consumeRedirectNonce(UUID userId, String nonce) {
    enabled();
    var session =
        verifications
            .consumeRedirectNonce(userId, hash(nonce), now())
            .orElseThrow(MailImportVerificationNotFoundException::new);
    var connection =
        connections
            .findConnection(session.connectionId())
            .orElseThrow(MailImportVerificationNotFoundException::new);
    if (connection.status() != ConnectionStatus.VERIFICATION_READY
        || session.messageId() == null
        || session.messageInternalDate() == null
        || session.linkFingerprint() == null) throw new MailImportConnectionNotReadyException();
    var email =
        findEligibleRaw(List.of(session.messageId()), connection, address(connection.importId()))
            .orElseThrow(MailImportVerificationNotFoundException::new);
    var link = uri(email).orElseThrow(MailImportVerificationNotFoundException::new);
    if (!trustedVerification(email, connection)
        || !session.messageInternalDate().equals(email.internalDate())
        || !hash(link.toString()).equals(session.linkFingerprint())
        || !allowed(link)) throw new MailImportVerificationNotFoundException();
    verifications
        .transitionConsumedRedirect(userId, session.id(), now())
        .orElseThrow(MailImportVerificationNotFoundException::new);
    return link;
  }

  /**
   * Marks verification setup complete only after the owned connection reached {@link
   * ConnectionStatus#VERIFICATION_OPENED}; otherwise the lifecycle transition is rejected.
   */
  @Transactional
  public void markSetupComplete(UUID userId) {
    enabled();
    var c = current(userId);
    if (c.status() != ConnectionStatus.VERIFICATION_OPENED)
      throw new MailImportConnectionNotReadyException();
    connections.update(
        new MailConnectionRepository.Connection(
            c.id(),
            c.userId(),
            c.importId(),
            ConnectionStatus.SETUP_READY,
            c.createdAt(),
            c.rotatedAt()));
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
    return view(connections.create(userId, alias(), now()));
  }

  private MailConnectionRepository.Connection current(UUID u) {
    return connections.findCurrent(u).orElseThrow(MailImportConnectionNotReadyException::new);
  }

  private ConnectionView view(MailConnectionRepository.Connection c) {
    return new ConnectionView(c.id(), address(c.importId()), c.status());
  }

  private String alias() {
    char[] value = new char[20];
    for (int i = 0; i < 20; i++) value[i] = BASE32[random.nextInt(BASE32.length)];
    return new String(value);
  }

  private OffsetDateTime now() {
    return OffsetDateTime.now(clock);
  }

  private void enabled() {
    if (!properties.isEnabled()) throw new MailImportFeatureDisabledException();
  }

  private String address(String id) {
    String m = properties.getMailboxAddress().trim();
    int p = m.lastIndexOf('@');
    if (p <= 0 || p == m.length() - 1)
      throw new IllegalStateException("Mail Import is enabled but its mailbox address is invalid");
    return m.substring(0, p) + "+" + id + m.substring(p);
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
    return metadata.rawSizeBytes() <= 1_048_576L
        && metadata.internalDate() != null
        && metadata.internalDate().isAfter(connection.createdAt())
        && routing
            .resolve(metadata.normalizedDeliveryRecipients())
            .filter(value -> value.equalsIgnoreCase(address))
            .isPresent();
  }

  /**
   * Reapplies the delivery, chronology and trusted Gmail verification evidence before consumption.
   */
  private boolean trustedVerification(
      ExternalEmail email, MailConnectionRepository.Connection connection) {
    var evidence = email.authenticationEvidence();
    return email.internalDate() != null
        && email.internalDate().isAfter(connection.createdAt())
        && routing
            .resolve(email.normalizedDeliveryRecipients())
            .filter(value -> value.equalsIgnoreCase(address(connection.importId())))
            .isPresent()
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
