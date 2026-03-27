package com.example.kakeibo.contexts.receipt.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReceiptRepository extends JpaRepository<ReceiptEntity, UUID> {

    Optional<ReceiptEntity> findByIdAndUser_Id(UUID id, UUID userId);

    List<ReceiptEntity> findByStatusAndUpdatedAtBefore(String status, OffsetDateTime cutoff);
}

