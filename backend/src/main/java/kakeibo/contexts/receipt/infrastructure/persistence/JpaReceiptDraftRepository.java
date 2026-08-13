package kakeibo.contexts.receipt.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Implements draft lookup and optimistic-write capabilities with JPA. */
@Component
@RequiredArgsConstructor
public class JpaReceiptDraftRepository
    implements kakeibo.contexts.receipt.application.ReceiptDraftRepository {
  private final ReceiptDraftRepository drafts;
  private final ReceiptSessionRepository sessions;
  private final ReceiptPersistenceMapper mapper;

  @Override
  public ReceiptDraft save(ReceiptDraft draft) {
    return mapper.toModel(drafts.save(toEntity(draft)));
  }

  @Override
  public ReceiptDraft saveAndFlush(ReceiptDraft draft) {
    return mapper.toModel(drafts.saveAndFlush(toEntity(draft)));
  }

  @Override
  public List<ReceiptDraft> saveAll(List<ReceiptDraft> draftModels) {
    return draftModels.stream().map(this::save).toList();
  }

  @Override
  public Optional<ReceiptDraft> findByReceiptId(UUID receiptId) {
    return drafts.findByReceipt_Id(receiptId).map(mapper::toModel);
  }

  @Override
  public Optional<ReceiptDraft> findForUpdate(UUID draftId, UUID userId) {
    return drafts.findForUpdate(draftId, userId).map(mapper::toModel);
  }

  @Override
  public List<ReceiptDraft> findWithRawPayloadsBefore(OffsetDateTime cutoff) {
    return drafts.findWithRawPayloadsBefore(cutoff).stream().map(mapper::toModel).toList();
  }

  /** Reattaches the owning receipt while preserving an existing entity's optimistic version. */
  private ReceiptDraftEntity toEntity(ReceiptDraft draft) {
    ReceiptDraftEntity entity =
        draft.getId() == null
            ? new ReceiptDraftEntity()
            : drafts.findById(draft.getId()).orElseGet(ReceiptDraftEntity::new);
    ReceiptSessionEntity receipt = sessions.getReferenceById(draft.getReceiptId());
    return mapper.updateEntity(draft, entity, receipt);
  }
}
