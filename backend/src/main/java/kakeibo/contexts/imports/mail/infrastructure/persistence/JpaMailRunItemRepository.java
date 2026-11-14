package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.annotation.PostConstruct;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailRunItemRepository;
import kakeibo.contexts.imports.mail.application.port.ClaimedRunSlice;
import kakeibo.contexts.imports.mail.application.port.MailCandidateEvents;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReadyV1;
import kakeibo.contexts.imports.mail.application.port.MessageOutcome;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.RecordOutcomeResult;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import kakeibo.platform.id.UuidGenerator;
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
        return requiresNew.execute(
                ignored ->
                        recordFencedOutcome(
                                slice, externalMessageId, fingerprint, outcome, failureCode, parsedCandidate));
    }

    /** {@inheritDoc} */
    @Override
    public Set<String> findProcessedExternalMessageIds(UUID runId, UUID userId) {
        return Set.copyOf(items.findProcessedExternalMessageIdsByRunIdAndUserId(runId, userId));
    }

    /** {@inheritDoc} */
    @Override
    public Map<String, KnownExternalMessage> findReusableExternalMessages(
            UUID userId, Collection<String> externalMessageIds, OffsetDateTime now) {
        // Step 1: Short-circuit empty search inputs
        if (externalMessageIds == null || externalMessageIds.isEmpty()) {
            return Map.of();
        }

        // Step 2: Bulk-load unexpired prior message audit rows and exclude PARSE_FAILED so updated
        // parsers can re-evaluate them
        List<MailImportMessageEntity> eligibleMessages =
                messages.findActiveByUserIdAndExternalMessageIdIn(userId, externalMessageIds, now).stream()
                        .filter(message -> !MessageOutcome.PARSE_FAILED.name().equals(message.getOutcome()))
                        .toList();
        if (eligibleMessages.isEmpty()) {
            return Map.of();
        }

        // Step 3: Bulk-load current candidate statuses for any message fingerprints that produced a
        // candidate
        Set<String> fingerprints =
                eligibleMessages.stream()
                        .map(MailImportMessageEntity::getMessageFingerprint)
                        .collect(java.util.stream.Collectors.toSet());
        Map<String, CandidateStatus> candidateStatusByFingerprint = new LinkedHashMap<>();
        for (MailImportCandidateEntity candidate :
                candidates.findByUserIdAndSourceMessageFingerprintIn(userId, fingerprints)) {
            candidateStatusByFingerprint.put(
                    candidate.getSourceMessageFingerprint(), CandidateStatus.valueOf(candidate.getStatus()));
        }

        // Step 4: Map each reusable message to its current run-item outcome
        Map<String, KnownExternalMessage> reusable = new LinkedHashMap<>();
        for (MailImportMessageEntity message : eligibleMessages) {
            CandidateStatus candidateStatus =
                    candidateStatusByFingerprint.get(message.getMessageFingerprint());
            MessageOutcome storedOutcome = MessageOutcome.valueOf(message.getOutcome());
            MessageOutcome resolvedOutcome;
            String failureCode;
            if (candidateStatus != null) {
                resolvedOutcome = mapCandidateStatusToOutcome(candidateStatus);
                failureCode = null;
            } else if (isImmutableNonCandidateOutcome(storedOutcome)) {
                resolvedOutcome = storedOutcome;
                failureCode = message.getFailureCode();
            } else {
                continue;
            }
            reusable.put(
                    message.getExternalMessageId(),
                    new KnownExternalMessage(
                            message.getExternalMessageId(),
                            message.getMessageFingerprint(),
                            resolvedOutcome,
                            failureCode));
        }
        return Map.copyOf(reusable);
    }

    /**
     * Returns whether a stored message outcome represents a deterministic non-candidate rejection
     * whose result cannot change across runs.
     */
    private static boolean isImmutableNonCandidateOutcome(MessageOutcome storedOutcome) {
        return switch (storedOutcome) {
            case AUTHENTICITY_FAILED,
                    UNSUPPORTED_PROVIDER,
                    UNSUPPORTED_MESSAGE_TYPE,
                    ROUTING_FAILED,
                    MESSAGE_TOO_LARGE -> true;
            default -> false;
        };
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

        // Step 3: Record run item under current run fence
        OffsetDateTime now = OffsetDateTime.now(clock);
        MailImportRunItemEntity item = new MailImportRunItemEntity();
        item.setId(UuidGenerator.nextUuid());
        item.setRunId(slice.runId());
        item.setMessageFingerprint(fingerprint);
        item.setOutcome(outcome.name());
        item.setCreatedAt(now);
        try {
            items.saveAndFlush(item);
        } catch (DataIntegrityViolationException duplicate) {
            return RecordOutcomeResult.DUPLICATE;
        }

        // Step 4: Persist or find existing message audit entity
        final int auditRetentionDays = 90; // 90-day retention window for message audit records
        Optional<MailImportMessageEntity> existingMessage =
                messages.findByUserIdAndMessageFingerprint(slice.userId(), fingerprint);
        boolean isNewMessage = existingMessage.isEmpty();

        MailImportMessageEntity messageEntity;
        if (isNewMessage) {
            MailImportMessageEntity newMessage = new MailImportMessageEntity();
            newMessage.setId(UuidGenerator.nextUuid());
            newMessage.setUserId(slice.userId());
            newMessage.setExternalMessageId(externalMessageId);
            newMessage.setMessageFingerprint(fingerprint);
            newMessage.setInternalDate(now);
            newMessage.setNormalizedRecipientsJson("[]");
            newMessage.setAuthenticationEvidenceJson("{}");
            newMessage.setOutcome(outcome.name());
            newMessage.setFailureCode(failureCode);
            newMessage.setAuditExpiresAt(now.plusDays(auditRetentionDays));
            newMessage.setCreatedAt(now);
            messageEntity = messages.save(newMessage);
        } else {
            messageEntity = existingMessage.get();
            if (MessageOutcome.PARSE_FAILED.name().equals(messageEntity.getOutcome())
                    && outcome != MessageOutcome.PARSE_FAILED) {
                messageEntity.setOutcome(outcome.name());
                messageEntity.setFailureCode(failureCode);
                messageEntity = messages.save(messageEntity);
            }
        }

        // Step 5: Save candidate with atomic conflict resolution or return created result
        if (parsedCandidate != null) {
            return saveCandidateOrRecordDuplicate(
                    slice, item, messageEntity, isNewMessage, fingerprint, parsedCandidate, now);
        }
        return RecordOutcomeResult.CREATED;
    }

    /**
     * Attempts to insert a candidate atomically with conflict handling.
     *
     * @return {@link RecordOutcomeResult#CREATED} if newly inserted, or {@link
     *     RecordOutcomeResult#RECORDED_DUPLICATE_EVENT} if duplicate
     */
    private RecordOutcomeResult saveCandidateOrRecordDuplicate(
            ClaimedRunSlice slice,
            MailImportRunItemEntity item,
            MailImportMessageEntity message,
            boolean isNewMessage,
            String fingerprint,
            Parsed parsed,
            OffsetDateTime now) {
        // Step 1: Generate candidate ID and serialize funding breakdown
        UUID candidateId = UuidGenerator.nextUuid();
        String fundingBreakdownJson = writeFundingBreakdown(parsed);

        // Step 2: Atomic insert with conflict target (user_id, provider, provider_message_type,
        // provider_transaction_id)
        final int initialConfirmationGeneration =
                1; // Default confirmation generation for new candidates
        final long initialVersion = 0L; // Default version for new candidate aggregate
        int insertedCount =
                candidates.insertOnConflictDoNothing(
                        candidateId,
                        slice.userId(),
                        message.getId(),
                        fingerprint,
                        parsed.provider(),
                        parsed.providerMessageType(),
                        parsed.providerTransactionId(),
                        parsed.amount(),
                        parsed.currency().getCurrencyCode(),
                        parsed.occurredAt(),
                        parsed.transactionDate(),
                        parsed.merchant(),
                        parsed.paymentMethod(),
                        fundingBreakdownJson,
                        parsed.note(),
                        parsed.postingStatus(),
                        CandidateStatus.PENDING_REVIEW.name(),
                        initialConfirmationGeneration,
                        initialVersion,
                        now,
                        now);

        if (insertedCount > 0) {
            // Step 3: Candidate newly inserted - emit domain event atomically
            mailCandidateEvents.append(
                    new MailImportCandidateReadyV1(
                            uuidGenerator.generate(), slice.userId(), candidateId, now));
            return RecordOutcomeResult.CREATED;
        }

        // Step 4: Duplicate provider event detected without Hibernate error noise - query existing
        // candidate to determine duplicate audit outcome
        MailImportCandidateEntity existingCandidate =
                candidates
                        .findByUserIdAndProviderAndProviderMessageTypeAndProviderTransactionId(
                                slice.userId(),
                                parsed.provider(),
                                parsed.providerMessageType(),
                                parsed.providerTransactionId())
                        .orElseThrow(
                                () ->
                                        new IllegalStateException(
                                                "Candidate conflict detected but existing candidate record could not be loaded"));

        MessageOutcome duplicateOutcome =
                mapCandidateStatusToOutcome(CandidateStatus.valueOf(existingCandidate.getStatus()));

        // Step 5: Update run-item and (if newly created) message audit outcomes to the duplicate status
        item.setOutcome(duplicateOutcome.name());
        items.save(item);
        if (isNewMessage) {
            message.setOutcome(duplicateOutcome.name());
            messages.save(message);
        }

        return RecordOutcomeResult.RECORDED_DUPLICATE_EVENT;
    }

    /** Maps the existing candidate's domain status to the corresponding message duplicate outcome. */
    private static MessageOutcome mapCandidateStatusToOutcome(CandidateStatus status) {
        return switch (status) {
            case PENDING_REVIEW -> MessageOutcome.EXISTING_PENDING;
            case DEFERRED -> MessageOutcome.EXISTING_DEFERRED;
            case CONFIRMED -> MessageOutcome.DUPLICATE_CONFIRMED;
            case DISCARDED -> MessageOutcome.DISCARDED_RECENTLY;
        };
    }

    private String writeFundingBreakdown(Parsed parsed) {
        try {
            return objectMapper.writeValueAsString(parsed.fundingBreakdown());
        } catch (JacksonException exception) {
            throw new IllegalArgumentException("Funding breakdown is not serializable", exception);
        }
    }
}
