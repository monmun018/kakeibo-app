package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntryEntity, UUID> {

    Optional<LedgerEntryEntity> findByIdAndUserId(UUID id, UUID userId);

    Optional<LedgerEntryEntity> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    List<LedgerEntryEntity> findByUserIdAndTransferGroupIdAndDeletedAtIsNullOrderByCreatedAtAsc(UUID userId, UUID transferGroupId);

    @Query("""
            select case when count(le) > 0 then true else false end
            from LedgerEntryEntity le
            where le.userId = :userId
              and le.accountId = :accountId
              and le.deletedAt is null
            """)
    boolean existsByUserIdAndAccountId(
            @Param("userId") UUID userId,
            @Param("accountId") UUID accountId);

    @Query("""
            select case when count(le) > 0 then true else false end
            from LedgerEntryEntity le
            where le.userId = :userId
              and le.categoryId = :categoryId
              and le.deletedAt is null
            """)
    boolean existsByUserIdAndCategoryId(
            @Param("userId") UUID userId,
            @Param("categoryId") UUID categoryId);

    @Query("""
            select le from LedgerEntryEntity le
            where le.userId = :userId
              and le.accountId = :accountId
              and le.deletedAt is null
            order by le.txnDate desc, le.createdAt desc
            """)
    List<LedgerEntryEntity> findVisibleByUserIdAndAccountId(
            @Param("userId") UUID userId,
            @Param("accountId") UUID accountId);

    @Query("""
            select le from LedgerEntryEntity le
            where le.userId = :userId
              and le.txnDate between :fromDate and :toDate
              and le.deletedAt is null
            order by le.txnDate desc, le.createdAt desc
            """)
    List<LedgerEntryEntity> findVisibleByUserIdAndTxnDateBetween(
            @Param("userId") UUID userId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    @Modifying
    @Query("""
            delete from LedgerEntryEntity le
            where le.userId = :userId
              and le.accountId = :accountId
              and le.deletedAt is not null
            """)
    long deleteSoftDeletedByUserIdAndAccountId(
            @Param("userId") UUID userId,
            @Param("accountId") UUID accountId);

    @Modifying
    @Query("""
            delete from LedgerEntryEntity le
            where le.userId = :userId
              and le.categoryId = :categoryId
              and le.deletedAt is not null
            """)
    long deleteSoftDeletedByUserIdAndCategoryId(
            @Param("userId") UUID userId,
            @Param("categoryId") UUID categoryId);
}
