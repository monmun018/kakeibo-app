package com.example.kakeibo.contexts.transactions.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionRepository extends JpaRepository<TransactionEntity, UUID> {
        List<TransactionEntity> findByUserId(UUID userId);

        List<TransactionEntity> findByUserIdAndTxnDateBetween(UUID userId, LocalDate from, LocalDate to);

        @Query("""
                        select t from TransactionEntity t
                        where t.user.id = :userId
                          and t.txnDate between :from and :to
                        """)
        List<TransactionEntity> findVisibleByUserIdAndTxnDateBetween(
                        @Param("userId") UUID userId,
                        @Param("from") LocalDate from,
                        @Param("to") LocalDate to);

        Optional<TransactionEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

        boolean existsByAccountId(UUID accountId);

        List<TransactionEntity> findByUserIdAndTransferGroupId(UUID userId, UUID transferGroupId);

        @Query("select sum(t.amount) from TransactionEntity t where t.account.id = :accountId")
        java.math.BigDecimal sumAmountByAccountId(@Param("accountId") UUID accountId);

        @Query("""
                        select t from TransactionEntity t
                        where t.user.id = :userId
                          and t.txnDate between :from and :to
                          and (:accountId is null or t.account.id = :accountId)
                          and (:categoryId is null or t.category.id = :categoryId)
                          and (
                                :type is null
                                or (
                                    case
                                        when t.type is not null then upper(t.type)
                                        when t.transferGroupId is not null and t.amount < 0 then 'TRANSFER_OUT'
                                        when t.transferGroupId is not null and t.amount >= 0 then 'TRANSFER_IN'
                                        when t.category is not null and t.category.type is not null then upper(t.category.type)
                                        when t.amount < 0 then 'EXPENSE'
                                        else 'INCOME'
                                    end
                                ) = :type
                              )
                        """)
        Page<TransactionEntity> searchByUserWithFilters(
                        @Param("userId") UUID userId,
                        @Param("from") LocalDate from,
                        @Param("to") LocalDate to,
                        @Param("accountId") UUID accountId,
                        @Param("categoryId") UUID categoryId,
                        @Param("type") String type,
                        Pageable pageable);

        @Query("""
                        select case when count(t) > 0 then true else false end from TransactionEntity t
                        where t.user.id = :userId
                          and t.account.id = :accountId
                          and t.txnDate = :txnDate
                          and t.amount = :amount
                          and ((:note is null and t.note is null) or t.note = :note)
                        """)
        boolean existsDuplicate(
                        @Param("userId") UUID userId,
                        @Param("accountId") UUID accountId,
                        @Param("txnDate") java.time.LocalDate txnDate,
                        @Param("amount") java.math.BigDecimal amount,
                        @Param("note") String note);
}
