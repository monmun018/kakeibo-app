package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_DRAFT_VERSION_CONFLICT;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import com.example.kakeibo.api.error.ConflictException;
import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.categories.infrastructure.persistence.CategoryEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptDraftResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.UpdateDraftCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class UpdateDraftUseCase {

    private final ReceiptOcrUseCaseSupport support;

    @Transactional
    public ReceiptDraftResult handle(UpdateDraftCommand command) {
        ReceiptDraftEntity draft = support.receiptDraftRepository().findForUpdate(command.draftId(), command.userId())
                .orElseThrow(() -> new NotFoundException("Draft not found"));
        ReceiptSessionEntity session = draft.getReceipt();
        if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())) {
            throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
        }
        long sourceVersion = support.versionOf(draft);
        if (sourceVersion != command.expectedVersion()) {
            throw new ConflictException(ERROR_DRAFT_VERSION_CONFLICT);
        }
        ReceiptOcrUseCaseSupport.DraftSnapshot before = support.snapshotDraft(draft);

        if (command.merchantName() != null) {
            draft.setMerchantName(support.trimToNull(command.merchantName(), 160));
        }
        if (command.purchasedAt() != null) {
            draft.setPurchasedAt(command.purchasedAt());
        }
        if (command.currency() != null && !command.currency().isBlank()) {
            draft.setCurrency(command.currency().trim().toUpperCase(Locale.ROOT));
        }
        if (command.subtotal() != null) {
            draft.setSubtotal(support.nonNegative("subtotal", command.subtotal()));
        }
        if (command.tax() != null) {
            draft.setTax(support.nonNegative("tax", command.tax()));
        }
        if (command.total() != null) {
            draft.setTotal(support.nonNegative("total", command.total()));
        }
        if (command.categoryId() != null) {
            CategoryEntity category = support.categoryRepository().findById(command.categoryId())
                    .orElseThrow(() -> new NotFoundException("Category not found"));
            if (!category.getUser().getId().equals(command.userId())) {
                throw new NotFoundException("Category not found");
            }
            draft.setCategory(category);
        }
        if (command.items() != null) {
            draft.setItemsJson(support.writeJson(command.items()));
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        draft.setUpdatedAt(now);
        draft = support.receiptDraftRepository().saveAndFlush(draft);
        support.recordDraftCorrections(draft, before, sourceVersion, now);
        session.setMerchantPreview(draft.getMerchantName());
        session.setTotalPreview(draft.getTotal());
        session.setCurrencyPreview(draft.getCurrency());
        session.setUpdatedAt(now);
        support.receiptSessionRepository().save(session);
        return support.toDraftResult(draft);
    }
}
