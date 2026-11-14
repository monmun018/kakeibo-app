package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.CONFIRM_STARTED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.CONFIRM_SUCCEEDED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.DRAFT_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_DRAFT_VERSION_CONFLICT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_CONFLICT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_REQUIRED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionTargetResolver.ImportedTransactionTarget;
import kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.RecordCategorizedImportedTransactionCommand.SourceDetails;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ObservationHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ScopeHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.TimerHandle;
import kakeibo.contexts.receipt.domain.ReceiptCommand;
import kakeibo.contexts.receipt.domain.ReceiptCommandStatus;
import kakeibo.contexts.receipt.domain.ReceiptConfirmCommand;
import kakeibo.contexts.receipt.domain.ReceiptConfirmRequest;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrectionRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import kakeibo.contexts.receipt.domain.ReceiptPostingRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository.LockedReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

/**
 * Owns atomic receipt draft confirmation and ledger transaction posting across both the redesigned
 * Receipt aggregate and the legacy ReceiptSession workflow.
 */
@Service
@RequiredArgsConstructor
public class ReceiptPostingCommandService {

    private static final int IDEMPOTENCY_KEY_MAX = 120;
    private static final int MAX_SUPPORTED_CURRENCY_SCALE = 2;

    private final ReceiptRepository receiptRepo;
    private final ReceiptDraftRepository receiptDrafts;
    private final ReceiptPostingRepository postingRepo;
    private final ReceiptCommandRepository commandRepo;
    private final ReceiptUserEventCursorService cursorService;
    private final ReceiptEventRepository receiptEventRepo;
    private final ImportedTransactionTargetResolver targetResolver;
    private final TransactionCommands transactionCommands;
    private final ReceiptJsonCodec jsonCodec;
    private final ReceiptConfirmationRepository receiptConfirmations;
    private final ReceiptSessionRepository receiptSessions;
    private final ReceiptDraftCorrectionRepository receiptDraftCorrections;
    private final ReceiptMetricsPort metrics;

    /** Confirms a locked draft idempotently and records the resulting Ledger transaction. */
    @Transactional
    public ReceiptConfirmResult confirmDraft(ConfirmDraftCommand command) {
        TimerHandle confirmSample = metrics.startTimer();
        ObservationHandle observation = metrics.openConfirmObservation(null, command.draftId());
        observation.start();
        try (ScopeHandle ignored = observation.openScope()) {
            // Step 1: Validate idempotency key and check for completed replay
            String idempotencyKey = normalizeIdempotencyKey(command.idempotencyKey());
            String requestHash = buildRequestHash(command);
            Optional<ReceiptConfirmRequest> existing =
                    receiptConfirmations.findForUpdate(command.userId(), idempotencyKey);
            ReceiptConfirmResult replay = replay(existing, requestHash);
            if (replay != null) {
                return replay;
            }

            // Step 2: Lock owned draft and verify reviewability and expected version
            ReceiptDraft draft =
                    receiptDrafts
                            .findForUpdate(command.draftId(), command.userId())
                            .orElseThrow(() -> new NotFoundException("Draft not found"));
            ReceiptSession session = draft.getReceipt();
            observation.addHighCardinality("receipt_id", session.getId().toString());
            if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())) {
                throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
            }
            if (command.expectedDraftVersion() == null
                    || versionOf(draft) != command.expectedDraftVersion()) {
                throw new ConflictException(ERROR_DRAFT_VERSION_CONFLICT);
            }
            ReceiptConfirmRequest request =
                    existing.orElseGet(() -> createConfirmation(command, draft, idempotencyKey, requestHash));
            replay = replay(Optional.of(request), requestHash);
            if (replay != null) {
                return replay;
            }
            if (session.getConfirmedTransactionId() != null) {
                throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
            }
            if (draft.getTotal() == null || draft.getTotal().signum() <= 0) {
                throw new IllegalArgumentException("Draft total must be greater than zero before confirm");
            }

            // Step 3: Record categorized imported transaction in Ledger and update session/draft
            UUID categoryId = command.categoryId() != null ? command.categoryId() : draft.getCategoryId();
            LocalDate transactionDate =
                    command.txnDateOverride() != null
                            ? command.txnDateOverride()
                            : draft.getPurchasedAt() != null
                                    ? draft.getPurchasedAt()
                                    : LocalDate.now(ZoneOffset.UTC);
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            UUID transactionId =
                    transactionCommands.recordCategorizedImportedTransaction(
                            new RecordCategorizedImportedTransactionCommand(
                                    command.userId(),
                                    command.accountId(),
                                    categoryId,
                                    draft.getTotal().abs(),
                                    transactionDate,
                                    draft.getMerchantName(),
                                    renderNote(command.noteTemplate(), draft),
                                    false,
                                    null,
                                    now,
                                    receiptSource(session, draft, now)));
            session.setReceiptStatus(STATUS_CONFIRMED);
            session.setConfirmedAt(now);
            session.setConfirmedTransactionId(transactionId);
            session.setUpdatedAt(now);
            receiptSessions.save(session);
            draft.setDraftStatus(DRAFT_CONFIRMED);
            draft.setUpdatedAt(now);
            receiptDrafts.save(draft);
            receiptDraftCorrections.updateCorrectionStatus(draft.getId(), "RECORDED", "CONFIRMED", now);
            ReceiptConfirmResult response =
                    new ReceiptConfirmResult(draft.getId(), transactionId, session.getId(), STATUS_CONFIRMED);
            request.setStatus(CONFIRM_SUCCEEDED);
            request.setTransactionId(transactionId);
            request.setResponseJson(jsonCodec.write(response));
            request.setUpdatedAt(now);
            receiptConfirmations.save(request);
            return response;
        } finally {
            metrics.recordConfirmDuration(confirmSample);
            observation.stop();
        }
    }

    /**
     * String ownerId overload for confirming a receipt draft into a canonical ledger transaction.
     *
     * @param receiptId unique receipt identifier
     * @param ownerId string representation of the owner's UUID
     * @param command confirmation command parameters
     * @param idempotencyKey client idempotency key
     * @return ledger transaction UUID
     */
    @Transactional
    public UUID confirmReceipt(
            UUID receiptId, String ownerId, ReceiptConfirmCommand command, String idempotencyKey) {
        UUID ownerUuid = UUID.fromString(ownerId);
        return confirmReceipt(receiptId, ownerUuid, null, command, idempotencyKey);
    }

    /**
     * Overload confirming receipt without specifying expected version.
     *
     * @param receiptId unique receipt identifier
     * @param ownerId owner UUID
     * @param command confirmation command parameters
     * @param idempotencyKey client idempotency key
     * @return ledger transaction UUID
     */
    @Transactional
    public UUID confirmReceipt(
            UUID receiptId, UUID ownerId, ReceiptConfirmCommand command, String idempotencyKey) {
        return confirmReceipt(receiptId, ownerId, null, command, idempotencyKey);
    }

    /**
     * Atomically confirms a reviewed receipt draft into a Canonical Ledger transaction with
     * double-checked idempotency locking, version verification, and monotonic event outbox emission.
     *
     * @param receiptId unique receipt identifier
     * @param ownerId owner UUID
     * @param expectedVersion optional expected version of the draft from client
     * @param command confirmation command parameters
     * @param idempotencyKey client idempotency key
     * @return ledger transaction UUID
     */
    @Transactional
    public UUID confirmReceipt(
            UUID receiptId,
            UUID ownerId,
            Long expectedVersion,
            ReceiptConfirmCommand command,
            String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency key is required");
        }

        String requestHash = computeRequestHash(receiptId, command);

        // Step 1: Fast-path idempotency check before acquiring locks
        Optional<ReceiptCommand> existingCmdOpt =
                commandRepo.findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey);
        if (existingCmdOpt.isPresent()) {
            return resolveExistingConfirmCommand(
                    existingCmdOpt.get(), receiptId, idempotencyKey, requestHash);
        }

        // Step 2: Acquire pessimistic row locks in uniform order (receipts -> receipt_drafts)
        LockedReceiptDraft locked =
                receiptRepo
                        .lockReceiptWithDraft(receiptId)
                        .orElseThrow(
                                () -> new NotFoundException("Receipt or review draft not found: " + receiptId));
        if (!ownerId.equals(locked.ownerId())) {
            throw new NotFoundException("Receipt or review draft not found: " + receiptId);
        }
        long draftVersion = locked.draftVersion();
        if (expectedVersion != null && expectedVersion != draftVersion) {
            throw new ReceiptConflictException(
                    String.format(
                            "Draft version conflict for receipt %s: expected %d but found %d",
                            receiptId, expectedVersion, draftVersion));
        }
        String currentState = locked.state();
        long currentVersion = locked.version();
        UUID draftId = locked.draftId();

        // Step 3: Double-checked idempotency check under row lock
        Optional<ReceiptCommand> lockedCmdOpt =
                commandRepo.findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey);
        if (lockedCmdOpt.isPresent()) {
            return resolveExistingConfirmCommand(
                    lockedCmdOpt.get(), receiptId, idempotencyKey, requestHash);
        }
        boolean inserted =
                commandRepo.tryInsertStarted(ownerId, idempotencyKey, "CONFIRM_RECEIPT", requestHash);
        if (!inserted) {
            Optional<ReceiptCommand> raceCmdOpt =
                    commandRepo.findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey);
            if (raceCmdOpt.isPresent()) {
                return resolveExistingConfirmCommand(
                        raceCmdOpt.get(), receiptId, idempotencyKey, requestHash);
            }
            throw new ReceiptConflictException(
                    "Concurrent confirmation request in progress with the same idempotency key for receipt "
                            + receiptId);
        }

        // Step 4: Validate receipt is in REVIEW_READY state
        if (!"REVIEW_READY".equals(currentState)) {
            throw new ReceiptConflictException(
                    "Receipt " + receiptId + " is in state " + currentState + ", expected REVIEW_READY");
        }

        // Step 5: Validate business constraints
        if (command.totalAmount() == null || command.totalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Total amount must be greater than zero");
        }
        if (command.totalAmount().scale() > MAX_SUPPORTED_CURRENCY_SCALE) {
            throw new IllegalArgumentException(
                    "Total amount exceeds supported scale of 2 decimal places");
        }
        if (command.receiptDate() == null) {
            throw new IllegalArgumentException("Receipt date is required");
        }
        if (command.accountId() == null) {
            throw new IllegalArgumentException("Account ID is required");
        }
        if (command.categoryId() == null) {
            throw new IllegalArgumentException("Category ID is required");
        }
        if (command.currency() == null || command.currency().isBlank()) {
            throw new IllegalArgumentException("Currency is required");
        }

        String snapshotCurrency = command.currency().trim().toUpperCase(Locale.ROOT);
        if ("JPY".equalsIgnoreCase(snapshotCurrency)
                && command.totalAmount().stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException(
                    "Currency JPY does not support fractional decimal amounts");
        }

        // Step 5b: Validate account and category ownership and currency compatibility via Ledger
        ImportedTransactionTarget target =
                targetResolver.resolve(ownerId, command.accountId(), command.categoryId());
        String accountCurrency = target.accountCurrency().name();
        if (!accountCurrency.equalsIgnoreCase(snapshotCurrency)) {
            throw new IllegalArgumentException(
                    String.format(
                            "Currency mismatch between receipt snapshot (%s) and account (%s)",
                            snapshotCurrency, accountCurrency));
        }

        // Step 6: Post transaction to Canonical Ledger
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        SourceDetails sourceDetails =
                new SourceDetails(
                        "receipt",
                        "receipt_ocr",
                        null,
                        receiptId.toString(),
                        null,
                        null,
                        null,
                        draftId.toString(),
                        receiptId + ":" + draftId,
                        null,
                        now,
                        now);

        RecordCategorizedImportedTransactionCommand ledgerCmd =
                new RecordCategorizedImportedTransactionCommand(
                        ownerId,
                        command.accountId(),
                        command.categoryId(),
                        command.totalAmount(),
                        command.receiptDate(),
                        command.merchant(),
                        command.note(),
                        true,
                        "receipt-confirm-" + receiptId,
                        now,
                        sourceDetails);

        UUID transactionId = transactionCommands.recordCategorizedImportedTransaction(ledgerCmd);
        receiptRepo.flush();

        // Step 7: Record receipt_postings
        Map<String, Object> snapshotMap = new LinkedHashMap<>();
        snapshotMap.put("merchant", command.merchant() != null ? command.merchant() : "");
        snapshotMap.put("totalAmount", command.totalAmount().toPlainString());
        snapshotMap.put("currency", snapshotCurrency);
        snapshotMap.put("receiptDate", command.receiptDate().toString());
        snapshotMap.put("accountId", command.accountId().toString());
        snapshotMap.put("categoryId", command.categoryId().toString());
        snapshotMap.put("note", command.note() != null ? command.note() : "");
        String snapshotJson = jsonCodec.write(snapshotMap);

        try {
            postingRepo.insertPosting(receiptId, transactionId, draftVersion, snapshotJson);
        } catch (DataIntegrityViolationException ex) {
            throw new ReceiptConflictException(
                    "Receipt posting already exists for receipt " + receiptId, ex);
        }

        // Step 8: Update receipts and receipt_drafts state
        receiptRepo.markPosted(receiptId);
        receiptDrafts.markConfirmedByReceiptId(
                receiptId,
                command.merchant(),
                command.receiptDate(),
                snapshotCurrency,
                command.totalAmount(),
                command.accountId(),
                command.categoryId(),
                command.note());

        // Step 9: Update receipt_commands with SUCCEEDED status
        Map<String, Object> responseMap = new LinkedHashMap<>();
        responseMap.put("receiptId", receiptId.toString());
        responseMap.put("transactionId", transactionId.toString());
        String responseJson = jsonCodec.write(responseMap);
        commandRepo.markSucceeded(ownerId, idempotencyKey, responseJson);

        // Step 10: Append monotonic outbox event
        long sequence = cursorService.allocateNextSequence(ownerId);
        Map<String, Object> eventMap = new LinkedHashMap<>();
        eventMap.put("receiptId", receiptId.toString());
        eventMap.put("state", "POSTED");
        eventMap.put("transactionId", transactionId.toString());
        eventMap.put("sequence", sequence);
        String eventPayload = jsonCodec.write(eventMap);
        ReceiptEvent event =
                new ReceiptEvent(
                        UuidGenerator.nextUuid(),
                        ownerId,
                        sequence,
                        receiptId,
                        currentVersion + 1,
                        "receipt.posted",
                        eventPayload);
        receiptEventRepo.save(event);

        return transactionId;
    }

    /**
     * Claims an idempotency key for confirmation, recovering the concurrently created request when
     * the unique constraint wins the race.
     */
    private ReceiptConfirmRequest createConfirmation(
            ConfirmDraftCommand command, ReceiptDraft draft, String idempotencyKey, String requestHash) {
        ReceiptConfirmRequest created = new ReceiptConfirmRequest();
        created.setDraft(draft);
        created.setReceipt(draft.getReceipt());
        created.setUserId(draft.getReceipt().getUserId());
        created.setIdempotencyKey(idempotencyKey);
        created.setRequestHash(requestHash);
        created.setStatus(CONFIRM_STARTED);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        created.setCreatedAt(now);
        created.setUpdatedAt(now);
        try {
            return receiptConfirmations.save(created);
        } catch (DataIntegrityViolationException ex) {
            return receiptConfirmations
                    .findForUpdate(command.userId(), idempotencyKey)
                    .orElseThrow(() -> ex);
        }
    }

    /**
     * Replays a completed confirmation, rejects reuse with different input, and returns {@code null}
     * while an equivalent request is not yet complete.
     */
    private ReceiptConfirmResult replay(Optional<ReceiptConfirmRequest> request, String requestHash) {
        if (request.isEmpty()) {
            return null;
        }
        ReceiptConfirmRequest existing = request.get();
        if (!requestHash.equals(existing.getRequestHash())) {
            throw new ConflictException(ERROR_IDEMPOTENCY_KEY_CONFLICT);
        }
        if (!CONFIRM_SUCCEEDED.equals(existing.getStatus()) || existing.getResponseJson() == null) {
            return null;
        }
        return jsonCodec.read(
                existing.getResponseJson(), new TypeReference<ReceiptConfirmResult>() {}, null);
    }

    /** Maps Receipt-owned provenance into the Ledger command's technology-neutral source facts. */
    private SourceDetails receiptSource(
            ReceiptSession session, ReceiptDraft draft, OffsetDateTime now) {
        return new SourceDetails(
                "receipt",
                "receipt_ocr",
                null,
                session.getId().toString(),
                null,
                null,
                null,
                draft.getId().toString(),
                session.getId() + ":" + draft.getId(),
                null,
                now,
                now);
    }

    /** Produces a stable hash of every confirmation input governed by the idempotency key. */
    private String buildRequestHash(ConfirmDraftCommand command) {
        try {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("accountId", command.accountId());
            values.put("categoryId", command.categoryId());
            values.put("noteTemplate", command.noteTemplate());
            values.put("txnDateOverride", command.txnDateOverride());
            values.put("expectedDraftVersion", command.expectedDraftVersion());
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(jsonCodec.write(values).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot hash request");
        }
    }

    /** Enforces the externally supported idempotency-key presence and length contract. */
    private String normalizeIdempotencyKey(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(ERROR_IDEMPOTENCY_KEY_REQUIRED);
        }
        String normalized = raw.trim();
        if (normalized.length() > IDEMPOTENCY_KEY_MAX) {
            throw new IllegalArgumentException(ERROR_IDEMPOTENCY_KEY_REQUIRED);
        }
        return normalized;
    }

    /** Renders the receipt note without exposing Receipt draft structure to Ledger. */
    private String renderNote(String template, ReceiptDraft draft) {
        String base = template == null || template.isBlank() ? "{merchant} / receipt OCR" : template;
        return base.replace(
                "{merchant}", draft.getMerchantName() == null ? "receipt" : draft.getMerchantName());
    }

    private long versionOf(ReceiptDraft draft) {
        return draft.getVersion() == null ? 0L : draft.getVersion();
    }

    private UUID resolveExistingConfirmCommand(
            ReceiptCommand cmd, UUID receiptId, String idempotencyKey, String requestHash) {
        if (!requestHash.equals(cmd.getRequestHash())) {
            throw new IdempotencyConflictException(
                    "Idempotency key reused with different request payload: " + idempotencyKey);
        }
        if (cmd.getStatus() == ReceiptCommandStatus.SUCCEEDED) {
            return extractTransactionId(receiptId, cmd.getStoredResponse());
        }
        throw new ReceiptConflictException(
                "Confirmation request is already in progress or failed for receipt " + receiptId);
    }

    private String computeRequestHash(UUID receiptId, ReceiptConfirmCommand command) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String input =
                    String.format(
                            "CONFIRM_RECEIPT|%s|%s|%s|%s|%s|%s|%s|%s",
                            receiptId,
                            command.merchant() != null ? command.merchant() : "",
                            command.receiptDate(),
                            command.currency() != null
                                    ? command.currency().trim().toUpperCase(Locale.ROOT)
                                    : "",
                            command.totalAmount() != null ? command.totalAmount().toPlainString() : "",
                            command.accountId(),
                            command.categoryId(),
                            command.note() != null ? command.note() : "");
            byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hashBytes);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to calculate request hash", e);
        }
    }

    private UUID extractTransactionId(UUID receiptId, Object storedResponse) {
        if (storedResponse == null) {
            return null;
        }
        String json = storedResponse.toString();
        Map<String, Object> map =
                jsonCodec.read(json, new TypeReference<Map<String, Object>>() {}, null);
        if (map != null && map.get("transactionId") != null) {
            Object storedReceiptId = map.get("receiptId");
            if (storedReceiptId != null && !receiptId.toString().equals(storedReceiptId.toString())) {
                throw new IdempotencyConflictException(
                        "Idempotency key was used for a different receipt: " + storedReceiptId);
            }
            return UUID.fromString(map.get("transactionId").toString());
        }
        throw new IllegalStateException(
                "Unable to parse transactionId from stored_response: " + storedResponse);
    }

    /** Requests idempotent conversion of a reviewed draft into a Ledger transaction. */
    public record ConfirmDraftCommand(
            UUID userId,
            UUID draftId,
            String idempotencyKey,
            Long expectedDraftVersion,
            UUID accountId,
            UUID categoryId,
            String noteTemplate,
            LocalDate txnDateOverride) {}

    /** Identifies the Ledger transaction and final Receipt state produced by confirmation. */
    public record ReceiptConfirmResult(
            UUID draftId, UUID transactionId, UUID receiptId, String receiptStatus) {}
}
