package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access to provider-event-deduplicated candidate records. */
public interface MailCandidateJpaRepository extends JpaRepository<MailImportCandidateEntity, UUID> {
    /** Acquires the row lock that fences concurrent review actions for one candidate. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from MailImportCandidateEntity c where c.id = :candidateId")
    Optional<MailImportCandidateEntity> findByIdForUpdate(@Param("candidateId") UUID candidateId);

    Optional<MailImportCandidateEntity> findByIdAndUserId(UUID id, UUID userId);

    List<MailImportCandidateEntity> findByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    /** Returns the user's most frequent confirmed merchant-to-category pairs for AI hinting. */
    @Query(
            value =
                    """
                    SELECT merchant, category_id, COUNT(*) AS match_count
                    FROM mail_import_candidates
                    WHERE user_id = :userId
                      AND status = 'CONFIRMED'
                      AND category_id IS NOT NULL
                    GROUP BY merchant, category_id
                    ORDER BY match_count DESC, MAX(transaction_date) DESC
                    LIMIT :limit
                    """,
            nativeQuery = true)
    List<Object[]> findTopConfirmedMerchantCategoryPairs(
            @Param("userId") UUID userId, @Param("limit") int limit);

    Optional<MailImportCandidateEntity>
            findByUserIdAndProviderAndProviderMessageTypeAndProviderTransactionId(
                    UUID userId, String provider, String providerMessageType, String providerTransactionId);

    /** Bulk-loads candidates for a user matching any of the supplied source message fingerprints. */
    List<MailImportCandidateEntity> findByUserIdAndSourceMessageFingerprintIn(
            UUID userId, Collection<String> sourceMessageFingerprints);

    /**
     * Atomically inserts a candidate record into the database, ignoring provider-event uniqueness
     * conflicts via {@code ON CONFLICT DO NOTHING} to avoid triggering JDBC exception log noise.
     *
     * @return 1 if a new candidate was inserted, or 0 if a conflicting provider event already exists
     */
    @Modifying
    @Query(
            value =
                    """
                    INSERT INTO mail_import_candidates (
                            id, user_id, source_message_id, source_message_fingerprint,
                            provider, provider_message_type, provider_transaction_id,
                            amount, currency, occurred_at, transaction_date, merchant,
                            payment_method, funding_breakdown_json, note, posting_status,
                            status, confirmation_generation, version, created_at, updated_at
                    ) VALUES (
                            :id, :userId, :sourceMessageId, :fingerprint,
                            :provider, :providerMessageType, :providerTransactionId,
                            :amount, :currency, :occurredAt, :transactionDate, :merchant,
                            :paymentMethod, cast(:fundingBreakdownJson as jsonb), :note, :postingStatus,
                            :status, :confirmationGeneration, :version, :createdAt, :updatedAt
                    )
                    ON CONFLICT (user_id, provider, provider_message_type, provider_transaction_id)
                    DO NOTHING
                    """,
            nativeQuery = true)
    int insertOnConflictDoNothing(
            @Param("id") UUID id,
            @Param("userId") UUID userId,
            @Param("sourceMessageId") UUID sourceMessageId,
            @Param("fingerprint") String fingerprint,
            @Param("provider") String provider,
            @Param("providerMessageType") String providerMessageType,
            @Param("providerTransactionId") String providerTransactionId,
            @Param("amount") java.math.BigDecimal amount,
            @Param("currency") String currency,
            @Param("occurredAt") java.time.OffsetDateTime occurredAt,
            @Param("transactionDate") java.time.LocalDate transactionDate,
            @Param("merchant") String merchant,
            @Param("paymentMethod") String paymentMethod,
            @Param("fundingBreakdownJson") String fundingBreakdownJson,
            @Param("note") String note,
            @Param("postingStatus") String postingStatus,
            @Param("status") String status,
            @Param("confirmationGeneration") int confirmationGeneration,
            @Param("version") long version,
            @Param("createdAt") java.time.OffsetDateTime createdAt,
            @Param("updatedAt") java.time.OffsetDateTime updatedAt);

    /** Performs the matching deletion transition once; redelivery subsequently affects zero rows. */
    @Modifying
    @Query(
            """
            update MailImportCandidateEntity c
            set c.lastConfirmedTransactionId = c.activeTransactionId,
                    c.activeTransactionId = null,
                    c.deferReason = 'SOURCE_TRANSACTION_DELETED',
                    c.status = 'DEFERRED',
                    c.confirmationGeneration = c.confirmationGeneration + 1,
                    c.version = c.version + 1,
                    c.updatedAt = :updatedAt
            where c.userId = :userId
                and c.status = 'CONFIRMED'
                and c.activeTransactionId = :transactionId
            """)
    int deferForDeletedTransaction(
            @Param("userId") UUID userId,
            @Param("transactionId") UUID transactionId,
            @Param("updatedAt") java.time.OffsetDateTime updatedAt);
}
