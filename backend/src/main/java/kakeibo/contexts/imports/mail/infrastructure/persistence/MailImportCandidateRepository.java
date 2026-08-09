package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data access to provider-event-deduplicated candidate records. */
public interface MailImportCandidateRepository
    extends JpaRepository<MailImportCandidateEntity, UUID> {
  /** Acquires the row lock that fences concurrent review actions for one candidate. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from MailImportCandidateEntity c where c.id = :candidateId")
  Optional<MailImportCandidateEntity> findByIdForUpdate(@Param("candidateId") UUID candidateId);

  Optional<MailImportCandidateEntity> findByIdAndUserId(UUID id, UUID userId);

  Optional<MailImportCandidateEntity>
      findByUserIdAndProviderAndProviderMessageTypeAndProviderTransactionId(
          UUID userId, String provider, String providerMessageType, String providerTransactionId);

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
