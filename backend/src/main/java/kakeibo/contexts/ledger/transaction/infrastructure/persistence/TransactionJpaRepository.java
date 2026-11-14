package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Provides Spring Data access to the transaction persistence model and read projections. */
public interface TransactionJpaRepository extends JpaRepository<TransactionEntity, UUID> {
    List<TransactionEntity> findByUserId(UUID userId);

    List<TransactionEntity> findByUserIdAndTxnDateBetween(UUID userId, LocalDate from, LocalDate to);

    @Query(
            """
                        select t from TransactionEntity t
                        where t.userId = :userId
                          and t.txnDate between :from and :to
                                                """)
    List<TransactionEntity> findVisibleByUserIdAndTxnDateBetween(
            @Param("userId") UUID userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    Optional<TransactionEntity> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    Optional<TransactionEntity> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    @Query(
            """
                        select case when count(t) > 0 then true else false end
                        from TransactionEntity t
                        where t.userId = :userId
                          and t.deletedAt is null
                          and (t.account.id = :accountId or t.toAccount.id = :accountId)
                                                """)
    boolean existsActiveByUserIdAndAccountId(
            @Param("userId") UUID userId, @Param("accountId") UUID accountId);

    /** Reports whether an active transaction still references a category owned by a user. */
    @Query(
            """
                        select case when count(t) > 0 then true else false end
                        from TransactionEntity t
                        where t.userId = :userId
                          and t.category.id = :categoryId
                          and t.deletedAt is null
                                                """)
    boolean existsActiveByUserIdAndCategoryId(
            @Param("userId") UUID userId, @Param("categoryId") UUID categoryId);

    /**
     * Returns distinct transaction dates for active, reporting-visible transactions referencing a
     * category.
     */
    @Query(
            """
      select distinct t.txnDate
      from TransactionEntity t
      where t.userId = :userId
        and t.category.id = :categoryId
        and t.deletedAt is null
        and (t.originKind is null or lower(t.originKind) <> 'account_deletion_transfer')
        and lower(t.type) <> 'transfer'
            """)
    List<LocalDate> findActiveReportingTxnDatesByUserIdAndCategoryId(
            @Param("userId") UUID userId, @Param("categoryId") UUID categoryId);

    @Query(
            """
                        select coalesce(sum(
                            case
                                when t.type = 'income' and t.account.id = :accountId then t.amount
                                when t.type = 'expense' and t.account.id = :accountId then -t.amount
                                when t.type = 'transfer' and t.account.id = :accountId then -t.amount
                                when t.type = 'transfer' and t.toAccount.id = :accountId then t.amount
                                else 0
                            end
                        ), 0)
                        from TransactionEntity t
                        where t.deletedAt is null
                          and (t.account.id = :accountId or t.toAccount.id = :accountId)
                                                """)
    java.math.BigDecimal sumNetEffectByAccountId(@Param("accountId") UUID accountId);

    @Query(
            """
                        select t from TransactionEntity t
                        where t.userId = :userId
                          and t.deletedAt is null
                          and t.txnDate between :from and :to
                          and (:accountId is null or t.account.id = :accountId or t.toAccount.id = :accountId)
                          and (:categoryId is null or t.category.id = :categoryId)
                          and (:type is null or lower(t.type) = :type)
                          and (
                            :query is null
                            or :query = ''
                            or lower(coalesce(t.note, '')) like lower(concat('%', :query, '%'))
                            or lower(coalesce(t.counterpartyName, '')) like lower(concat('%', :query, '%'))
                          )
                                                """)
    Page<TransactionEntity> searchByUserWithFilters(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("accountId") UUID accountId,
            @Param("categoryId") UUID categoryId,
            @Param("type") String type,
            @Param("query") String query,
            Pageable pageable);

    @Query(
            """
                        select case when count(t) > 0 then true else false end from TransactionEntity t
                        where t.userId = :userId
                          and t.deletedAt is null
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

    @Query(
            """
                        select t from TransactionEntity t
                        where t.userId = :userId
                          and t.deletedAt is null
                          and t.txnDate between :from and :to
                          and (:accountId is null or t.account.id = :accountId or t.toAccount.id = :accountId)
                          and (:categoryId is null or t.category.id = :categoryId)
                          and (:type is null or lower(t.type) = :type)
                        order by t.txnDate desc, t.createdAt desc
                                                """)
    List<TransactionEntity> findVisibleByFilters(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("accountId") UUID accountId,
            @Param("categoryId") UUID categoryId,
            @Param("type") String type);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
      delete from TransactionEntity t
      where t.userId = :userId
        and t.deletedAt is not null
        and (t.account.id = :accountId or t.toAccount.id = :accountId)
            """)
    long deleteSoftDeletedByUserIdAndAccountId(
            @Param("userId") UUID userId, @Param("accountId") UUID accountId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
      delete from TransactionEntity t
      where t.userId = :userId
        and t.deletedAt is not null
        and t.category.id = :categoryId
            """)
    long deleteSoftDeletedByUserIdAndCategoryId(
            @Param("userId") UUID userId, @Param("categoryId") UUID categoryId);

    @Query(
            """
      select t from TransactionEntity t
      where t.userId = :userId
        and t.deletedAt is null
        and t.type = 'transfer'
        and (t.account.id = :accountId or t.toAccount.id = :accountId)
            """)
    List<TransactionEntity> findActiveTransfersByAccountId(
            @Param("userId") UUID userId, @Param("accountId") UUID accountId);

    @Query(
            """
      select t from TransactionEntity t
      where t.userId = :userId
        and (t.account.id = :accountId or t.toAccount.id = :accountId)
            """)
    List<TransactionEntity> findByUserIdAndAccountId(
            @Param("userId") UUID userId, @Param("accountId") UUID accountId);

    @Query(
            """
      select distinct t.originAccountId from TransactionEntity t
      where t.userId = :userId
        and (t.account.id = :accountId or t.toAccount.id = :accountId)
        and t.originAccountId is not null
            """)
    Set<UUID> findOriginAccountIds(@Param("userId") UUID userId, @Param("accountId") UUID accountId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            """
      delete from TransactionEntity t
      where t.userId = :userId
        and (t.account.id = :accountId or t.toAccount.id = :accountId)
            """)
    long deleteAllByUserIdAndAccountId(
            @Param("userId") UUID userId, @Param("accountId") UUID accountId);

    /** Removes all transactions belonging to a user via bulk SQL delete. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from TransactionEntity t where t.userId = :userId")
    long deleteByUserId(@Param("userId") UUID userId);
}
