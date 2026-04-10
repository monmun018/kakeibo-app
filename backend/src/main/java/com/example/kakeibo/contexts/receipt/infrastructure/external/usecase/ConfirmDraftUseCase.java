package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.CONFIRM_STARTED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.CONFIRM_SUCCEEDED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.DRAFT_CONFIRMED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_DRAFT_VERSION_CONFLICT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_CONFLICT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_CONFIRMED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import com.example.kakeibo.api.error.ConflictException;
import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.accounts.infrastructure.persistence.AccountEntity;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ConfirmDraftCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptConfirmResult;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptConfirmRequestEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import com.example.kakeibo.contexts.transactions.application.CanonicalTransactionApplicationService;
import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import com.example.kakeibo.sharedkernel.domain.Currency;
import com.fasterxml.jackson.core.type.TypeReference;
import io.micrometer.core.instrument.Timer;
import io.micrometer.observation.Observation;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class ConfirmDraftUseCase {

    private final ReceiptOcrUseCaseSupport support;

    @Transactional
    public ReceiptConfirmResult handle(ConfirmDraftCommand command) {
        Timer.Sample confirmSample = support.metrics().startSample();
        Observation observation = support.metrics().startConfirmObservation(null, command.draftId());
        observation.start();
        try (Observation.Scope ignored = observation.openScope()) {
            String idempotencyKey = support.normalizeIdempotencyKey(command.idempotencyKey());
            String requestHash = support.buildRequestHash(command);

            Optional<ReceiptConfirmRequestEntity> existing =
                    support.receiptConfirmRequestRepository().findForUpdate(command.userId(), idempotencyKey);
            if (existing.isPresent()) {
                ReceiptConfirmRequestEntity request = existing.get();
                if (!requestHash.equals(request.getRequestHash())) {
                    throw new ConflictException(ERROR_IDEMPOTENCY_KEY_CONFLICT);
                }
                if (CONFIRM_SUCCEEDED.equals(request.getStatus()) && request.getResponseJson() != null) {
                    return support.readJson(request.getResponseJson(), new TypeReference<ReceiptConfirmResult>() {}, null);
                }
            }

            ReceiptDraftEntity draft = support.receiptDraftRepository().findForUpdate(command.draftId(), command.userId())
                    .orElseThrow(() -> new NotFoundException("Draft not found"));
            ReceiptSessionEntity session = draft.getReceipt();
            observation.highCardinalityKeyValue("receipt_id", session.getId().toString());
            if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())) {
                throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
            }
            if (!support.versionOf(draft).equals(command.expectedDraftVersion())) {
                throw new ConflictException(ERROR_DRAFT_VERSION_CONFLICT);
            }

            ReceiptConfirmRequestEntity confirmRequest = existing.orElseGet(() -> {
                ReceiptConfirmRequestEntity created = new ReceiptConfirmRequestEntity();
                created.setDraft(draft);
                created.setReceipt(session);
                created.setUser(session.getUser());
                created.setIdempotencyKey(idempotencyKey);
                created.setRequestHash(requestHash);
                created.setStatus(CONFIRM_STARTED);
                OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
                created.setCreatedAt(now);
                created.setUpdatedAt(now);
                try {
                    return support.receiptConfirmRequestRepository().save(created);
                } catch (DataIntegrityViolationException ex) {
                    return support.receiptConfirmRequestRepository().findForUpdate(command.userId(), idempotencyKey)
                            .orElseThrow(() -> ex);
                }
            });

            if (!requestHash.equals(confirmRequest.getRequestHash())) {
                throw new ConflictException(ERROR_IDEMPOTENCY_KEY_CONFLICT);
            }
            if (CONFIRM_SUCCEEDED.equals(confirmRequest.getStatus()) && confirmRequest.getResponseJson() != null) {
                return support.readJson(confirmRequest.getResponseJson(), new TypeReference<ReceiptConfirmResult>() {}, null);
            }
            if (session.getConfirmedTransactionId() != null) {
                throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
            }

            AccountEntity account = support.accountRepository().findById(command.accountId())
                    .orElseThrow(() -> new NotFoundException("Account not found"));
            if (!account.getUser().getId().equals(command.userId())) {
                throw new NotFoundException("Account not found");
            }
            CategoryEntity category = support.resolveCategory(command.userId(), command.categoryId(), draft.getCategory());
            if (draft.getTotal() == null || draft.getTotal().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Draft total must be greater than zero before confirm");
            }

            BigDecimal finalAmount = draft.getTotal().abs();
            ReadTransactionType transactionType = ReadTransactionType.INCOME;
            if (category == null || !"INCOME".equalsIgnoreCase(category.getType())) {
                transactionType = ReadTransactionType.EXPENSE;
            }

            LocalDate txnDate = command.txnDateOverride() != null
                    ? command.txnDateOverride()
                    : draft.getPurchasedAt() != null ? draft.getPurchasedAt() : LocalDate.now(ZoneOffset.UTC);
            String note = support.renderNote(command.noteTemplate(), draft);
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

            UUID transactionId = support.canonicalTransactionApplicationService().create(
                    new CanonicalTransactionApplicationService.TransactionCreateCommand(
                            command.userId(),
                            account.getId(),
                            null,
                            category != null ? category.getId() : null,
                            transactionType,
                            finalAmount,
                            Currency.of(account.getCurrency()),
                            txnDate,
                            draft.getMerchantName(),
                            note,
                            "posted",
                            false,
                            null,
                            now,
                            new CanonicalTransactionApplicationService.SourceMetadataCommand(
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
                                    now)));
            session.setReceiptStatus(STATUS_CONFIRMED);
            session.setConfirmedAt(now);
            session.setConfirmedTransactionId(transactionId);
            session.setUpdatedAt(now);
            support.receiptSessionRepository().save(session);

            draft.setDraftStatus(DRAFT_CONFIRMED);
            draft.setUpdatedAt(now);
            support.receiptDraftRepository().save(draft);
            support.receiptDraftCorrectionRepository().updateStatusForDraft(draft.getId(), "RECORDED", "CONFIRMED", now);

            support.monthlyReportSnapshotService().rebuildMonth(command.userId(), txnDate);

            ReceiptConfirmResult response = new ReceiptConfirmResult(draft.getId(), transactionId, session.getId(), STATUS_CONFIRMED);
            confirmRequest.setStatus(CONFIRM_SUCCEEDED);
            confirmRequest.setTransactionId(transactionId);
            confirmRequest.setResponseJson(support.writeJson(response));
            confirmRequest.setUpdatedAt(now);
            support.receiptConfirmRequestRepository().save(confirmRequest);
            return response;
        } finally {
            support.metrics().recordConfirmDuration(confirmSample);
            observation.stop();
        }
    }
}
