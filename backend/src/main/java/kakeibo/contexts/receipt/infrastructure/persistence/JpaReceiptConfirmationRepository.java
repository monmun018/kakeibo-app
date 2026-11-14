package kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptConfirmationRepository;
import kakeibo.contexts.receipt.domain.ReceiptConfirmRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Implements confirmation idempotency and locking capabilities with Spring Data JPA. */
@Component
@RequiredArgsConstructor
public class JpaReceiptConfirmationRepository implements ReceiptConfirmationRepository {
    private final ReceiptConfirmRequestJpaRepository confirmations;
    private final ReceiptDraftJpaRepository drafts;
    private final ReceiptSessionJpaRepository sessions;
    private final ReceiptPersistenceMapper mapper;

    @Override
    public Optional<ReceiptConfirmRequest> findOwnedByIdempotencyKey(
            UUID userId, String idempotencyKey) {
        return confirmations.findByUserIdAndIdempotencyKey(userId, idempotencyKey).map(mapper::toModel);
    }

    @Override
    public Optional<ReceiptConfirmRequest> findForUpdate(UUID userId, String idempotencyKey) {
        return confirmations.findForUpdate(userId, idempotencyKey).map(mapper::toModel);
    }

    @Override
    public ReceiptConfirmRequest save(ReceiptConfirmRequest request) {
        ReceiptConfirmRequestEntity entity =
                request.getId() == null
                        ? new ReceiptConfirmRequestEntity()
                        : confirmations.findById(request.getId()).orElseGet(ReceiptConfirmRequestEntity::new);
        ReceiptDraftEntity draft = drafts.getReferenceById(request.getDraftId());
        ReceiptSessionEntity receipt = sessions.getReferenceById(request.getReceiptId());
        return mapper.toModel(confirmations.save(mapper.updateEntity(request, entity, draft, receipt)));
    }
}
