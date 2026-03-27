package com.example.kakeibo.contexts.receipt.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionDraftRepository extends JpaRepository<TransactionDraftEntity, UUID> {

    Optional<TransactionDraftEntity> findByIdAndUser_Id(UUID id, UUID userId);

    Optional<TransactionDraftEntity> findByReceipt_IdAndUser_Id(UUID receiptId, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select d from TransactionDraftEntity d
             where d.id = :id
               and d.user.id = :userId
            """)
    Optional<TransactionDraftEntity> findForUpdate(@Param("id") UUID id, @Param("userId") UUID userId);
}

