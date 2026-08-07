package kakeibo.contexts.receipt.application.workflow;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class CleanupRawPayloadsUseCase {

  private final ReceiptOcrUseCaseSupport support;

  @Transactional
  public int handle(OffsetDateTime cutoff) {
    List<ReceiptDraft> drafts = support.receiptDrafts().findWithRawPayloadsBefore(cutoff);
    for (ReceiptDraft draft : drafts) {
      support.objectStorage().delete(draft.getRawOcrTextRef());
      support.objectStorage().delete(draft.getRawAiOutputRef());
      draft.setRawOcrTextRef(null);
      draft.setRawAiOutputRef(null);
      draft.setUpdatedAt(OffsetDateTime.now(ZoneOffset.UTC));
    }
    support.receiptDrafts().saveAll(drafts);
    return drafts.size();
  }
}
