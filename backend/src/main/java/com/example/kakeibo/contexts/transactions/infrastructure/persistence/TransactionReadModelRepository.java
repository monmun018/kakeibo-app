package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionReadModelRepository extends JpaRepository<TransactionReadModelEntity, UUID> {

    long deleteByUserIdAndAccountId(UUID userId, UUID accountId);

    @Query("""
            select trm from TransactionReadModelEntity trm
            where trm.userId = :userId
              and trm.txnDate between :fromDate and :toDate
              and (:accountId is null or trm.accountId = :accountId)
              and (:categoryId is null or trm.categoryId = :categoryId)
              and (:type is null or trm.type = :type)
            """)
    Page<TransactionReadModelEntity> search(
            @Param("userId") UUID userId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("accountId") UUID accountId,
            @Param("categoryId") UUID categoryId,
            @Param("type") String type,
            Pageable pageable);

    @Query("""
            select trm from TransactionReadModelEntity trm
            where trm.userId = :userId
              and trm.txnDate between :fromDate and :toDate
              and (:accountId is null or trm.accountId = :accountId)
              and (:categoryId is null or trm.categoryId = :categoryId)
              and (:type is null or trm.type = :type)
            order by trm.txnDate asc, trm.createdAt asc
            """)
    List<TransactionReadModelEntity> findForCalendar(
            @Param("userId") UUID userId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("accountId") UUID accountId,
            @Param("categoryId") UUID categoryId,
            @Param("type") String type);

    @Query("""
            select trm from TransactionReadModelEntity trm
            where trm.userId = :userId
              and trm.accountId = :accountId
            """)
    List<TransactionReadModelEntity> findByUserIdAndAccountId(
            @Param("userId") UUID userId,
            @Param("accountId") UUID accountId);
}
