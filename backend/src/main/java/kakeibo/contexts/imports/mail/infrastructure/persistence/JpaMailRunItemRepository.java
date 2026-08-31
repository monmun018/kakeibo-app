package kakeibo.contexts.imports.mail.infrastructure.persistence;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;
import kakeibo.contexts.imports.mail.application.MailRunItemRepository;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.MailCandidateEvents;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReadyV1;
import kakeibo.contexts.imports.mail.application.port.MessageOutcome;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.RecordOutcomeResult;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import kakeibo.platform.id.UuidGenerator;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Creates at most one outcome per fenced run message and provider event. */
@Component
public class JpaMailRunItemRepository implements MailRunItemRepository {
  private static final Logger log = LoggerFactory.getLogger(JpaMailRunItemRepository.class);
  private static final String PROVIDER_EVENT_UNIQUE_CONSTRAINT =
      "uq_mail_import_candidate_provider_event";
  private final MailRunJpaRepository runs;
  private final MailRunItemJpaRepository items;
  private final MailMessageJpaRepository messages;
  private final MailCandidateJpaRepository candidates;
  private final PlatformTransactionManager transactionManager;
  private final ObjectMapper objectMapper;
  private final MailCandidateEvents mailCandidateEvents;
  private final UuidGenerator uuidGenerator;
  private final Clock clock;
  private TransactionTemplate requiresNew;

  /**
   * Creates the run item repository with direct event port and default system UTC clock for tests.
   */
  public JpaMailRunItemRepository(
      MailRunJpaRepository runs,
      MailRunItemJpaRepository items,
      MailMessageJpaRepository messages,
      MailCandidateJpaRepository candidates,
      PlatformTransactionManager transactionManager,
      ObjectMapper objectMapper,
      MailCandidateEvents mailCandidateEvents,
      UuidGenerator uuidGenerator) {
    this(
        runs,
        items,
        messages,
        candidates,
        transactionManager,
        objectMapper,
        mailCandidateEvents,
        uuidGenerator,
        Clock.systemUTC());
  }

  /**
   * Creates the run item repository with direct event port and configurable clock for deterministic
   * test control.
   */
  @Autowired
  public JpaMailRunItemRepository(
      MailRunJpaRepository runs,
      MailRunItemJpaRepository items,
      MailMessageJpaRepository messages,
      MailCandidateJpaRepository candidates,
      PlatformTransactionManager transactionManager,
      ObjectMapper objectMapper,
      MailCandidateEvents mailCandidateEvents,
      UuidGenerator uuidGenerator,
      Clock clock) {
    this.runs = Objects.requireNonNull(runs, "runs must not be null");
    this.items = Objects.requireNonNull(items, "items must not be null");
    this.messages = Objects.requireNonNull(messages, "messages must not be null");
    this.candidates = Objects.requireNonNull(candidates, "candidates must not be null");
    this.transactionManager =
        Objects.requireNonNull(transactionManager, "transactionManager must not be null");
    this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    this.mailCandidateEvents =
        Objects.requireNonNull(mailCandidateEvents, "mailCandidateEvents must not be null");
    this.uuidGenerator = Objects.requireNonNull(uuidGenerator, "uuidGenerator must not be null");
    this.clock = clock != null ? clock : Clock.systemUTC();
  }

  @PostConstruct
  void initializeTransactionTemplate() {
    requiresNew = new TransactionTemplate(transactionManager);
    requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  @Override
  public RecordOutcomeResult recordOutcomeInNewTransaction(
      ClaimedRunSlice slice,
      String externalMessageId,
      String fingerprint,
      MessageOutcome outcome,
      String failureCode,
      Parsed parsedCandidate) {
    try {
      return requiresNew.execute(
          ignored ->
              recordFencedOutcome(
                  slice, externalMessageId, fingerprint, outcome, failureCode, parsedCandidate));
    } catch (DataIntegrityViolationException violation) {
      if (parsedCandidate == null || !isProviderEventUniqueViolation(violation)) throw violation;
      MessageOutcome duplicateOutcome =
          duplicateOutcome(slice.userId(), parsedCandidate, violation);
      RecordOutcomeResult recovery =
          requiresNew.execute(
              ignored ->
                  recordFencedOutcome(
                      slice, externalMessageId, fingerprint, duplicateOutcome, failureCode, null));
      return recovery == RecordOutcomeResult.CREATED
          ? RecordOutcomeResult.RECORDED_DUPLICATE_EVENT
          : recovery;
    }
  }

  /** Writes every successful per-message effect under one row lock and lease fence. */
  private RecordOutcomeResult recordFencedOutcome(
      ClaimedRunSlice slice,
      String externalMessageId,
      String fingerprint,
      MessageOutcome outcome,
      String failureCode,
      Parsed parsedCandidate) {
    // Step 1: Validate active lease fence ownership and expiration
    Optional<MailImportRunEntity> run = runs.findForFence(slice.runId());
    if (run.isEmpty()
        || !slice.leaseOwner().equals(run.get().getLeaseOwner())
        || slice.leaseGeneration() != run.get().getLeaseGeneration()
        || run.get().getLeaseUntil() == null
        || !run.get().getLeaseUntil().isAfter(OffsetDateTime.now(clock))) {
      return RecordOutcomeResult.STALE_FENCE;
    }

    // Step 2: Check run-level message fingerprint duplicate
    if (items.existsByRunIdAndMessageFingerprint(slice.runId(), fingerprint)) {
      return RecordOutcomeResult.DUPLICATE;
    }

    // Step 3: Check provider event uniqueness pre-check to eliminate duplicate constraint log noise
    Optional<MailImportCandidateEntity> existingCandidate =
        parsedCandidate != null
            ? candidates.findByUserIdAndProviderAndProviderMessageTypeAndProviderTransactionId(
                slice.userId(),
                parsedCandidate.provider(),
                parsedCandidate.providerMessageType(),
                parsedCandidate.providerTransactionId())
            : Optional.empty();

    MessageOutcome effectiveOutcome =
        existingCandidate.map(this::mapDuplicateOutcome).orElse(outcome);

    OffsetDateTime now = OffsetDateTime.now(clock);

    // Step 4: Record run item
    MailImportRunItemEntity item = new MailImportRunItemEntity();
    item.setId(UuidCreator.getTimeOrderedEpoch());
    item.setRunId(slice.runId());
    item.setMessageFingerprint(fingerprint);
    item.setOutcome(effectiveOutcome.name());
    item.setCreatedAt(now);
    try {
      items.saveAndFlush(item);
    } catch (DataIntegrityViolationException duplicate) {
      return RecordOutcomeResult.DUPLICATE;
    }

    // Step 5: Record message audit
    final int auditRetentionDays = 90;
    MailImportMessageEntity message = new MailImportMessageEntity();
    message.setId(UuidCreator.getTimeOrderedEpoch());
    message.setUserId(slice.userId());
    message.setExternalMessageId(externalMessageId);
    message.setMessageFingerprint(fingerprint);
    message.setInternalDate(now);
    message.setNormalizedRecipientsJson("[]");
    message.setAuthenticationEvidenceJson("{}");
    message.setOutcome(effectiveOutcome.name());
    message.setFailureCode(failureCode);
    message.setAuditExpiresAt(now.plusDays(auditRetentionDays));
    message.setCreatedAt(now);
    MailImportMessageEntity persistedMessage =
        messages
            .findByUserIdAndMessageFingerprint(slice.userId(), fingerprint)
            .orElseGet(() -> messages.save(message));

    // Step 6: If candidate already exists, record duplicate outcome without saving duplicate
    // candidate
    if (existingCandidate.isPresent()) {
      log.debug(
          "Suppressed duplicate candidate insert for userId={} provider={} providerMessageType={} providerTransactionId={} mappedOutcome={}",
          slice.userId(),
          parsedCandidate.provider(),
          parsedCandidate.providerMessageType(),
          parsedCandidate.providerTransactionId(),
          effectiveOutcome);
      return RecordOutcomeResult.RECORDED_DUPLICATE_EVENT;
    }

    // Step 7: Otherwise save new candidate and append domain event
    if (parsedCandidate != null) {
      saveCandidate(slice, persistedMessage, fingerprint, parsedCandidate, now);
    }
    return RecordOutcomeResult.CREATED;
  }

  /** Maps only a verified provider-event conflict; unrelated integrity failures remain visible. */
  private MessageOutcome duplicateOutcome(
      java.util.UUID userId, Parsed parsedCandidate, DataIntegrityViolationException violation) {
    return candidates
        .findByUserIdAndProviderAndProviderMessageTypeAndProviderTransactionId(
            userId,
            parsedCandidate.provider(),
            parsedCandidate.providerMessageType(),
            parsedCandidate.providerTransactionId())
        .map(this::mapDuplicateOutcome)
        .orElseThrow(() -> violation);
  }

  /**
   * Maps an existing candidate aggregate review state to its corresponding auditable duplicate
   * outcome.
   */
  private MessageOutcome mapDuplicateOutcome(MailImportCandidateEntity candidate) {
    return switch (CandidateStatus.valueOf(candidate.getStatus())) {
      case PENDING_REVIEW -> MessageOutcome.EXISTING_PENDING;
      case DEFERRED -> MessageOutcome.EXISTING_DEFERRED;
      case CONFIRMED -> MessageOutcome.DUPLICATE_CONFIRMED;
      case DISCARDED -> MessageOutcome.DISCARDED_RECENTLY;
    };
  }

  /** Accepts recovery only when PostgreSQL identifies the dedicated provider-event constraint. */
  private static boolean isProviderEventUniqueViolation(DataIntegrityViolationException violation) {
    Throwable cause = violation;
    while (cause != null) {
      if (cause instanceof ConstraintViolationException constraintViolation)
        return PROVIDER_EVENT_UNIQUE_CONSTRAINT.equals(constraintViolation.getConstraintName());
      cause = cause.getCause();
    }
    return false;
  }

  /** Maps parsed provider data, saves the candidate, and appends a ready-for-review domain fact. */
  private void saveCandidate(
      ClaimedRunSlice slice,
      MailImportMessageEntity message,
      String fingerprint,
      Parsed parsed,
      OffsetDateTime now) {
    // Step 1: Instantiate candidate aggregate with default PENDING_REVIEW state
    MailImportCandidateEntity candidate = new MailImportCandidateEntity();
    candidate.setId(UuidCreator.getTimeOrderedEpoch());
    candidate.setUserId(slice.userId());
    candidate.setSourceMessageId(message.getId());
    candidate.setSourceMessageFingerprint(fingerprint);
    candidate.setProvider(parsed.provider());
    candidate.setProviderMessageType(parsed.providerMessageType());
    candidate.setProviderTransactionId(parsed.providerTransactionId());
    candidate.setAmount(parsed.amount());
    candidate.setCurrency(parsed.currency().getCurrencyCode());
    candidate.setOccurredAt(parsed.occurredAt());
    candidate.setTransactionDate(parsed.transactionDate());
    candidate.setMerchant(parsed.merchant());
    candidate.setPaymentMethod(parsed.paymentMethod());
    candidate.setFundingBreakdownJson(writeFundingBreakdown(parsed));
    candidate.setNote(parsed.note());
    candidate.setPostingStatus(parsed.postingStatus());
    candidate.setStatus(CandidateStatus.PENDING_REVIEW.name());
    candidate.setConfirmationGeneration(1);
    candidate.setCreatedAt(now);
    candidate.setUpdatedAt(now);

    // Step 2: Flush candidate to enforce provider event uniqueness inside the transaction
    MailImportCandidateEntity saved = candidates.saveAndFlush(candidate);

    // Step 3: Append candidate ready domain fact atomically in the same transaction
    mailCandidateEvents.append(
        new MailImportCandidateReadyV1(
            uuidGenerator.generate(), slice.userId(), saved.getId(), now));
  }

  private String writeFundingBreakdown(Parsed parsed) {
    try {
      return objectMapper.writeValueAsString(parsed.fundingBreakdown());
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Funding breakdown is not serializable", exception);
    }
  }
}
