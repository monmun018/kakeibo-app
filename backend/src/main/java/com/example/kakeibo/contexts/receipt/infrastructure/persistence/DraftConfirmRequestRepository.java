package com.example.kakeibo.contexts.receipt.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DraftConfirmRequestRepository extends JpaRepository<DraftConfirmRequestEntity, UUID> {

    Optional<DraftConfirmRequestEntity> findByUser_IdAndDraft_IdAndIdempotencyKey(
            UUID userId, UUID draftId, String idempotencyKey);
}

