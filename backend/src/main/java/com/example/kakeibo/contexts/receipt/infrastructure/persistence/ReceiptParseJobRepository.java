package com.example.kakeibo.contexts.receipt.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReceiptParseJobRepository extends JpaRepository<ReceiptParseJobEntity, UUID> {

    Optional<ReceiptParseJobEntity> findTopByReceipt_IdOrderByCreatedAtDesc(UUID receiptId);

    List<ReceiptParseJobEntity> findByStatusAndStartedAtBefore(String status, OffsetDateTime cutoff);

    @Modifying
    @Query("""
            update ReceiptParseJobEntity j
               set j.rawLlmOutput = null
             where j.createdAt < :cutoff
            """)
    int clearRawOutputOlderThan(@Param("cutoff") OffsetDateTime cutoff);
}

