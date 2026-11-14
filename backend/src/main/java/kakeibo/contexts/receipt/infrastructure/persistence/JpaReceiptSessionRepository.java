package kakeibo.contexts.receipt.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Implements owned receipt lookup, locking and cursor paging with Spring Data JPA. */
@Component
@RequiredArgsConstructor
public class JpaReceiptSessionRepository
        implements ReceiptSessionRepository {
    private final ReceiptSessionJpaRepository repository;
    private final ReceiptPersistenceMapper mapper;

    @Override
    public ReceiptSession save(ReceiptSession session) {
        ReceiptSessionEntity entity =
                session.getId() == null
                        ? new ReceiptSessionEntity()
                        : repository.findById(session.getId()).orElseGet(ReceiptSessionEntity::new);
        return mapper.toModel(repository.save(mapper.updateEntity(session, entity)));
    }

    @Override
    public List<ReceiptSession> saveAll(List<ReceiptSession> sessions) {
        return sessions.stream().map(this::save).toList();
    }

    @Override
    public Optional<ReceiptSession> findById(UUID receiptId) {
        return repository.findById(receiptId).map(mapper::toModel);
    }

    @Override
    public Optional<ReceiptSession> findOwned(UUID receiptId, UUID userId) {
        return repository.findByIdAndUserId(receiptId, userId).map(mapper::toModel);
    }

    @Override
    public Optional<ReceiptSession> findOwnedForUpdate(UUID receiptId, UUID userId) {
        return repository.findForUpdate(receiptId, userId).map(mapper::toModel);
    }

    @Override
    public List<ReceiptSession> findPage(
            UUID userId, String status, OffsetDateTime cursorCreatedAt, UUID cursorId, int limit) {
        return repository.findListPage(userId, status, cursorCreatedAt, cursorId, limit).stream()
                .map(mapper::toModel)
                .toList();
    }

    @Override
    public List<ReceiptSession> findExpiredAwaitingUpload(OffsetDateTime now) {
        return repository.findExpiredAwaitingUpload(now).stream().map(mapper::toModel).toList();
    }
}
