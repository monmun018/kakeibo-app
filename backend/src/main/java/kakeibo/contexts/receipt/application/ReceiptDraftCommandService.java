package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_DRAFT_VERSION_CONFLICT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.ValidateTransactionCategoryCommand;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.Change;
import kakeibo.contexts.receipt.application.ReceiptAuditTrail.Snapshot;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDraftResult;
import kakeibo.contexts.receipt.domain.ReceiptCommand;
import kakeibo.contexts.receipt.domain.ReceiptCommandStatus;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrection;
import kakeibo.contexts.receipt.domain.ReceiptDraftCorrectionRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftItem;
import kakeibo.contexts.receipt.domain.ReceiptDraftItemRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRevision;
import kakeibo.contexts.receipt.domain.ReceiptDraftRevisionRepository;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository.LockedReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

/**
 * Owns receipt draft editing and debounced autosave mutations, optimistic version enforcement,
 * line-item and revision history persistence, and legacy draft correction workflows.
 */
@Service
@RequiredArgsConstructor
public class ReceiptDraftCommandService {

    private static final int MAX_MERCHANT_NAME_LENGTH = 160;
    private static final int DEFAULT_ITEM_ORDINAL = 1;

    private final ReceiptRepository receiptRepo;
    private final ReceiptDraftRepository receiptDrafts;
    private final ReceiptDraftItemRepository draftItemRepo;
    private final ReceiptDraftRevisionRepository draftRevisionRepo;
    private final ReceiptCommandRepository commandRepo;
    private final ReceiptUserEventCursorService cursorService;
    private final ReceiptEventRepository receiptEventRepo;
    private final ReceiptJsonCodec jsonCodec;
    private final ReceiptDraftCorrectionRepository receiptDraftCorrections;
    private final ReceiptSessionRepository receiptSessions;
    private final TransactionCommands transactionCommands;
    private final ReceiptAuditTrail auditTrail;
    private final ReceiptResultMapper resultMapper;

    /** Applies user corrections only when the expected optimistic version still matches. */
    @Transactional
    public ReceiptDraftResult updateDraft(UpdateDraftCommand command) {
        // Step 1: Lock owned draft and verify reviewability and expected version
        ReceiptDraft draft =
                receiptDrafts
                        .findForUpdate(command.draftId(), command.userId())
                        .orElseThrow(() -> new NotFoundException("Draft not found"));
        ReceiptSession session = draft.getReceipt();
        if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())) {
            throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
        }
        long sourceVersion = versionOf(draft);
        if (command.expectedVersion() == null || sourceVersion != command.expectedVersion()) {
            throw new ConflictException(ERROR_DRAFT_VERSION_CONFLICT);
        }

        // Step 2: Apply draft field updates, record correction audit, and sync session preview
        Snapshot before = auditTrail.snapshot(draft);
        applyDraftChanges(draft, command);
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        draft.setUpdatedAt(now);
        draft = receiptDrafts.saveAndFlush(draft);
        recordCorrections(draft, before, sourceVersion, now);
        session.setMerchantPreview(draft.getMerchantName());
        session.setTotalPreview(draft.getTotal());
        session.setCurrencyPreview(draft.getCurrency());
        session.setUpdatedAt(now);
        receiptSessions.save(session);
        return resultMapper.toDraftResult(draft);
    }

    /**
     * Applies debounced autosave patch to a receipt draft with optimistic concurrency verification.
     *
     * @param receiptId unique receipt identifier
     * @param ownerId owner UUID
     * @param expectedVersion optimistic concurrency version expected by client
     * @param patch field patch data
     * @param idempotencyKey client idempotency key
     * @return updated draft entity
     */
    @Transactional
    public ReceiptDraft patchDraft(
            UUID receiptId,
            UUID ownerId,
            long expectedVersion,
            UpdateDraftPatchCommand patch,
            String idempotencyKey) {
        boolean hasIdempotency = idempotencyKey != null && !idempotencyKey.isBlank();
        String requestHash =
                hasIdempotency ? computeRequestHash(receiptId, expectedVersion, patch) : null;

        // Step 1: Fast-path idempotency check before acquiring locks
        if (hasIdempotency) {
            Optional<ReceiptDraft> replayed =
                    findReplayedPatchDraft(receiptId, ownerId, idempotencyKey, requestHash);
            if (replayed.isPresent()) {
                return replayed.get();
            }
        }

        // Step 2: Acquire pessimistic row locks in uniform order (receipts -> receipt_drafts)
        LockedReceiptDraft locked = acquireAndValidatePatchLock(receiptId, ownerId);

        // Step 3: Double-checked idempotency claim under row lock
        if (hasIdempotency) {
            Optional<ReceiptDraft> replayed =
                    claimPatchIdempotencyUnderLock(receiptId, ownerId, idempotencyKey, requestHash);
            if (replayed.isPresent()) {
                return replayed.get();
            }
        }

        // Step 4: Verify optimistic concurrency draft version and load draft
        long draftVersion = locked.draftVersion();
        if (draftVersion != expectedVersion) {
            throw new ReceiptConflictException(
                    String.format(
                            "Draft version conflict for receipt %s: expected %d but found %d",
                            receiptId, expectedVersion, draftVersion));
        }
        UUID draftId = locked.draftId();
        ReceiptDraft draft =
                receiptDrafts
                        .findById(draftId)
                        .orElseThrow(() -> new NotFoundException("Draft not found for receipt: " + receiptId));

        // Step 5: Apply patched fields, line items, and save revision + receipt summary
        long nextVersion = expectedVersion + 1;
        applyDraftPatch(draft, patch, nextVersion);
        ReceiptDraft saved =
                persistDraftRevisionAndSummary(draft, ownerId, receiptId, patch, nextVersion);

        // Step 6: Append durable draft.updated event
        appendDraftUpdatedEvent(receiptId, draft.getId(), ownerId, nextVersion);

        // Step 7: Record idempotency success in receipt_commands
        if (hasIdempotency) {
            recordPatchIdempotencySuccess(receiptId, ownerId, idempotencyKey, nextVersion, saved);
        }

        return saved;
    }

    /**
     * Applies caller-supplied corrections while preserving omitted values and validating the category
     * through Ledger's command-side contract before it can influence confirmation.
     */
    private void applyDraftChanges(ReceiptDraft draft, UpdateDraftCommand command) {
        if (command.merchantName() != null) {
            draft.setMerchantName(trimToNull(command.merchantName(), MAX_MERCHANT_NAME_LENGTH));
        }
        if (command.purchasedAt() != null) {
            draft.setPurchasedAt(command.purchasedAt());
        }
        if (command.currency() != null && !command.currency().isBlank()) {
            draft.setCurrency(command.currency().trim().toUpperCase(Locale.ROOT));
        }
        if (command.subtotal() != null) {
            draft.setSubtotal(nonNegative("subtotal", command.subtotal()));
        }
        if (command.tax() != null) {
            draft.setTax(nonNegative("tax", command.tax()));
        }
        if (command.total() != null) {
            draft.setTotal(nonNegative("total", command.total()));
        }
        if (command.categoryId() != null) {
            transactionCommands.validateCategory(
                    new ValidateTransactionCategoryCommand(command.userId(), command.categoryId()));
            draft.setCategoryId(command.categoryId());
        }
        if (command.items() != null) {
            draft.setItemsJson(jsonCodec.write(command.items()));
        }
    }

    /** Persists a version-linked audit record only when the draft actually changed. */
    private void recordCorrections(
            ReceiptDraft draft, Snapshot before, long sourceVersion, OffsetDateTime createdAt) {
        List<Change> changes = auditTrail.diff(before, draft);
        if (changes.isEmpty()) {
            return;
        }
        ReceiptDraftCorrection correction = new ReceiptDraftCorrection();
        correction.setDraft(draft);
        correction.setReceipt(draft.getReceipt());
        correction.setUserId(draft.getReceipt().getUserId());
        correction.setSourceVersion(sourceVersion);
        correction.setTargetVersion(versionOf(draft));
        correction.setStatus("RECORDED");
        correction.setCorrectionsJson(jsonCodec.write(changes));
        correction.setCreatedAt(createdAt);
        receiptDraftCorrections.save(correction);
    }

    private Optional<ReceiptDraft> findReplayedPatchDraft(
            UUID receiptId, UUID ownerId, String idempotencyKey, String requestHash) {
        return commandRepo
                .findByOwnerIdAndIdempotencyKey(ownerId, idempotencyKey)
                .map(
                        existing ->
                                resolveExistingPatchCommand(
                                        existing, receiptId, idempotencyKey, requestHash));
    }

    private LockedReceiptDraft acquireAndValidatePatchLock(UUID receiptId, UUID ownerId) {
        LockedReceiptDraft locked =
                receiptRepo
                        .lockReceiptWithDraft(receiptId)
                        .orElseThrow(
                                () -> new NotFoundException("Receipt or review draft not found: " + receiptId));
        if (!ownerId.equals(locked.ownerId())) {
            throw new NotFoundException("Receipt or review draft not found: " + receiptId);
        }
        String stateStr = locked.state();
        if ("POSTED".equals(stateStr) || "CANCELLED".equals(stateStr)) {
            throw new ReceiptConflictException("Cannot patch draft for receipt in state: " + stateStr);
        }
        return locked;
    }

    private Optional<ReceiptDraft> claimPatchIdempotencyUnderLock(
            UUID receiptId, UUID ownerId, String idempotencyKey, String requestHash) {
        Optional<ReceiptDraft> existing =
                findReplayedPatchDraft(receiptId, ownerId, idempotencyKey, requestHash);
        if (existing.isPresent()) {
            return existing;
        }
        boolean inserted =
                commandRepo.tryInsertStarted(ownerId, idempotencyKey, "PATCH_DRAFT", requestHash);
        if (!inserted) {
            Optional<ReceiptDraft> raced =
                    findReplayedPatchDraft(receiptId, ownerId, idempotencyKey, requestHash);
            if (raced.isPresent()) {
                return raced;
            }
            throw new ReceiptConflictException(
                    "Concurrent draft patch in progress with the same idempotency key for receipt "
                            + receiptId);
        }
        return Optional.empty();
    }

    private ReceiptDraft resolveExistingPatchCommand(
            ReceiptCommand cmd, UUID receiptId, String idempotencyKey, String requestHash) {
        String existingHash = cmd.getRequestHash();
        if (requestHash != null && !requestHash.equals(existingHash)) {
            throw new IdempotencyConflictException(
                    "Idempotency key reused with different request payload: " + idempotencyKey);
        }
        if (cmd.getStatus() == ReceiptCommandStatus.SUCCEEDED) {
            String storedResponse = cmd.getStoredResponse();
            if (storedResponse != null) {
                Map<String, Object> map =
                        jsonCodec.read(
                                storedResponse, new TypeReference<Map<String, Object>>() {}, null);
                if (map != null
                        && map.get("receiptId") != null
                        && !receiptId.toString().equals(map.get("receiptId").toString())) {
                    throw new IdempotencyConflictException(
                            "Idempotency key was used for a different receipt: " + map.get("receiptId"));
                }
                if (map != null && map.containsKey("version")) {
                    return reconstructDraftFromSnapshot(map);
                }
            }
            return receiptDrafts
                    .findByReceiptId(receiptId)
                    .orElseThrow(
                            () -> new NotFoundException("Draft not found for receipt: " + receiptId));
        }
        throw new ReceiptConflictException(
                "Draft patch request is already in progress or failed for receipt " + receiptId);
    }

    private void applyDraftPatch(
            ReceiptDraft draft, UpdateDraftPatchCommand patch, long nextVersion) {
        if (patch.providedFields() != null) {
            if (patch.providedFields().contains("merchantName")) {
                draft.setMerchantName(patch.merchantName());
            }
            if (patch.providedFields().contains("transactionDate")) {
                draft.setTransactionDate(patch.transactionDate());
            }
            if (patch.providedFields().contains("currency")) {
                draft.setCurrency(patch.currency());
            }
            if (patch.providedFields().contains("totalAmount")) {
                draft.setTotalAmount(patch.totalAmount());
            }
            if (patch.providedFields().contains("accountId")) {
                draft.setAccountId(patch.accountId());
            }
            if (patch.providedFields().contains("categoryId")) {
                draft.setCategoryId(patch.categoryId());
            }
            if (patch.providedFields().contains("note")) {
                draft.setNote(patch.note());
            }
        } else {
            if (patch.merchantName() != null) {
                draft.setMerchantName(patch.merchantName());
            }
            if (patch.transactionDate() != null) {
                draft.setTransactionDate(patch.transactionDate());
            }
            if (patch.currency() != null) {
                draft.setCurrency(patch.currency());
            }
            if (patch.totalAmount() != null) {
                draft.setTotalAmount(patch.totalAmount());
            }
            if (patch.accountId() != null) {
                draft.setAccountId(patch.accountId());
            }
            if (patch.categoryId() != null) {
                draft.setCategoryId(patch.categoryId());
            }
            if (patch.note() != null) {
                draft.setNote(patch.note());
            }
        }

        draft.setVersion(nextVersion);
        draft.setUpdatedAt(OffsetDateTime.now());
    }

    private ReceiptDraft persistDraftRevisionAndSummary(
            ReceiptDraft draft,
            UUID ownerId,
            UUID receiptId,
            UpdateDraftPatchCommand patch,
            long nextVersion) {
        if (patch.items() != null) {
            draftItemRepo.deleteByDraftId(draft.getId());
            for (DraftItemPatch itemPatch : patch.items()) {
                ReceiptDraftItem item = new ReceiptDraftItem();
                item.setId(UuidGenerator.nextUuid());
                item.setDraftId(draft.getId());
                item.setOrdinal(itemPatch.ordinal() != null ? itemPatch.ordinal() : DEFAULT_ITEM_ORDINAL);
                item.setLabel(itemPatch.label() != null ? itemPatch.label() : "");
                item.setQuantity(itemPatch.quantity() != null ? itemPatch.quantity() : BigDecimal.ONE);
                item.setUnitPrice(itemPatch.unitPrice());
                item.setAmount(itemPatch.amount() != null ? itemPatch.amount() : BigDecimal.ZERO);
                item.setCreatedAt(OffsetDateTime.now());
                draftItemRepo.save(item);
            }
        }

        ReceiptDraftRevision revision = new ReceiptDraftRevision();
        revision.setId(UuidGenerator.nextUuid());
        revision.setDraftId(draft.getId());
        revision.setVersion(nextVersion);
        revision.setActorId(ownerId);
        revision.setPatchData(jsonCodec.write(patch));
        revision.setReason("AUTOSAVE");
        revision.setCreatedAt(OffsetDateTime.now());
        draftRevisionRepo.save(revision);

        ReceiptDraft saved = receiptDrafts.save(draft);

        receiptRepo
                .findById(receiptId)
                .ifPresent(
                        r -> {
                            r.setMerchantSummary(saved.getMerchantName());
                            r.setTotalSummary(saved.getTotalAmount());
                            r.setCurrencySummary(saved.getCurrency());
                            r.setTransactionDateSummary(saved.getTransactionDate());
                            r.setUpdatedAt(OffsetDateTime.now());
                            receiptRepo.save(r);
                        });
        return saved;
    }

    private void appendDraftUpdatedEvent(
            UUID receiptId, UUID draftId, UUID ownerId, long nextVersion) {
        long sequence = cursorService.allocateNextSequence(ownerId);
        Map<String, Object> payloadMap = new LinkedHashMap<>();
        payloadMap.put("receiptId", receiptId.toString());
        payloadMap.put("draftId", draftId.toString());
        payloadMap.put("version", nextVersion);
        payloadMap.put("sequence", sequence);
        String payload = jsonCodec.write(payloadMap);
        ReceiptEvent event =
                new ReceiptEvent(
                        UuidGenerator.nextUuid(),
                        ownerId,
                        sequence,
                        receiptId,
                        nextVersion,
                        "draft.updated",
                        payload);
        receiptEventRepo.save(event);
    }

    private void recordPatchIdempotencySuccess(
            UUID receiptId,
            UUID ownerId,
            String idempotencyKey,
            long nextVersion,
            ReceiptDraft saved) {
        Map<String, Object> responseMap = new LinkedHashMap<>();
        responseMap.put("receiptId", receiptId.toString());
        responseMap.put("draftId", saved.getId().toString());
        responseMap.put("version", nextVersion);
        responseMap.put("merchantName", saved.getMerchantName());
        responseMap.put(
                "transactionDate",
                saved.getTransactionDate() != null ? saved.getTransactionDate().toString() : null);
        responseMap.put("currency", saved.getCurrency());
        responseMap.put(
                "totalAmount", saved.getTotalAmount() != null ? saved.getTotalAmount().toString() : null);
        responseMap.put(
                "accountId", saved.getAccountId() != null ? saved.getAccountId().toString() : null);
        responseMap.put(
                "categoryId", saved.getCategoryId() != null ? saved.getCategoryId().toString() : null);
        responseMap.put("note", saved.getNote());
        responseMap.put("validationWarnings", saved.getValidationWarnings());
        responseMap.put("status", saved.getStatus());
        responseMap.put(
                "createdAt", saved.getCreatedAt() != null ? saved.getCreatedAt().toString() : null);
        responseMap.put(
                "updatedAt", saved.getUpdatedAt() != null ? saved.getUpdatedAt().toString() : null);
        String responseJson = jsonCodec.write(responseMap);
        commandRepo.markSucceeded(ownerId, idempotencyKey, responseJson);
    }

    private String computeRequestHash(
            UUID receiptId, long expectedVersion, UpdateDraftPatchCommand patch) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String input =
                    String.format("PATCH_DRAFT|%s|%d|%s", receiptId, expectedVersion, jsonCodec.write(patch));
            byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hashBytes);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to calculate request hash for patch draft", e);
        }
    }

    /**
     * Reconstructs a {@link ReceiptDraft} from an idempotently stored snapshot map.
     *
     * @param map JSON-deserialized snapshot map
     * @return restored draft instance reflecting exact state at command execution
     */
    private ReceiptDraft reconstructDraftFromSnapshot(Map<String, Object> map) {
        ReceiptDraft draft = new ReceiptDraft();
        if (map.get("draftId") != null) {
            draft.setId(UUID.fromString(map.get("draftId").toString()));
        } else if (map.get("id") != null) {
            draft.setId(UUID.fromString(map.get("id").toString()));
        }
        if (map.get("receiptId") != null) {
            draft.setReceiptId(UUID.fromString(map.get("receiptId").toString()));
        }
        if (map.get("version") != null) {
            draft.setVersion(((Number) map.get("version")).longValue());
        }
        draft.setMerchantName((String) map.get("merchantName"));
        if (map.get("transactionDate") != null) {
            draft.setTransactionDate(LocalDate.parse(map.get("transactionDate").toString()));
        }
        draft.setCurrency((String) map.get("currency"));
        if (map.get("totalAmount") != null) {
            draft.setTotalAmount(new BigDecimal(map.get("totalAmount").toString()));
        }
        if (map.get("accountId") != null) {
            draft.setAccountId(UUID.fromString(map.get("accountId").toString()));
        }
        if (map.get("categoryId") != null) {
            draft.setCategoryId(UUID.fromString(map.get("categoryId").toString()));
        }
        draft.setNote((String) map.get("note"));
        if (map.get("validationWarnings") != null) {
            draft.setValidationWarnings(map.get("validationWarnings").toString());
        }
        if (map.get("status") != null) {
            draft.setStatus(map.get("status").toString());
        }
        if (map.get("createdAt") != null) {
            draft.setCreatedAt(OffsetDateTime.parse(map.get("createdAt").toString()));
        }
        if (map.get("updatedAt") != null) {
            draft.setUpdatedAt(OffsetDateTime.parse(map.get("updatedAt").toString()));
        }
        return draft;
    }

    /** Enforces the non-negative monetary invariant for corrected receipt amounts. */
    private BigDecimal nonNegative(String field, BigDecimal value) {
        if (value.signum() < 0) {
            throw new IllegalArgumentException(field + " must be non-negative");
        }
        return value;
    }

    private long versionOf(ReceiptDraft draft) {
        return draft.getVersion() == null ? 0L : draft.getVersion();
    }

    private String trimToNull(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    /** Replaces supplied editable fields when the expected draft version is current. */
    public record UpdateDraftCommand(
            UUID userId,
            UUID draftId,
            Long expectedVersion,
            String merchantName,
            LocalDate purchasedAt,
            String currency,
            BigDecimal subtotal,
            BigDecimal tax,
            BigDecimal total,
            UUID categoryId,
            List<DraftItemCommand> items) {}

    /** One normalized line-item replacement supplied by a draft mutation. */
    public record DraftItemCommand(
            String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}

    /** Patch payload for debounced draft autosave updates. */
    public record UpdateDraftPatchCommand(
            Set<String> providedFields,
            String merchantName,
            LocalDate transactionDate,
            String currency,
            BigDecimal totalAmount,
            UUID accountId,
            UUID categoryId,
            String note,
            List<DraftItemPatch> items) {

        /** Convenience constructor when provided field set is omitted. */
        public UpdateDraftPatchCommand(
                String merchantName,
                LocalDate transactionDate,
                String currency,
                BigDecimal totalAmount,
                UUID accountId,
                UUID categoryId,
                String note,
                List<DraftItemPatch> items) {
            this(
                    null,
                    merchantName,
                    transactionDate,
                    currency,
                    totalAmount,
                    accountId,
                    categoryId,
                    note,
                    items);
        }
    }

    /** Individual line item in an autosave patch. */
    public record DraftItemPatch(
            Integer ordinal,
            String label,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal amount) {}
}
