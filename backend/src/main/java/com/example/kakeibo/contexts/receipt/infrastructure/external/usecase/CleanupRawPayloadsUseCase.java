package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftEntity;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class CleanupRawPayloadsUseCase {

    private final ReceiptOcrUseCaseSupport support;

    @Transactional
    public int handle(OffsetDateTime cutoff) {
        List<ReceiptDraftEntity> drafts = support.receiptDraftRepository().findWithRawPayloadsBefore(cutoff);
        for (ReceiptDraftEntity draft : drafts) {
            support.objectStorage().delete(draft.getRawOcrTextRef());
            support.objectStorage().delete(draft.getRawAiOutputRef());
            draft.setRawOcrTextRef(null);
            draft.setRawAiOutputRef(null);
            draft.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
        support.receiptDraftRepository().saveAll(drafts);
        return drafts.size();
    }
}
