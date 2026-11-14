package kakeibo.contexts.imports.mail.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import kakeibo.contexts.ledger.account.application.AccountTransactionsPurging;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Preserves mail recovery state before hard deletion clears the linked transaction foreign keys.
 */
@Component
public class AccountDeletionMailPreparation {
    private final EntityManager entityManager;

    /** Uses the caller's transaction so candidate recovery and ledger deletion commit together. */
    public AccountDeletionMailPreparation(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Defers only confirmed candidates whose linked transaction will actually be purged. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void prepare(AccountTransactionsPurging event) {
        entityManager
                .createNativeQuery(
                        """
                UPDATE mail_import_candidates c
                SET last_confirmed_transaction_id = c.active_transaction_id,
                        active_transaction_id = NULL, status = 'DEFERRED',
                        defer_reason = 'SOURCE_TRANSACTION_DELETED',
                        confirmation_generation = c.confirmation_generation + 1,
                        version = c.version + 1, updated_at = :now
                WHERE c.user_id = :userId AND c.status = 'CONFIRMED'
                    AND c.active_transaction_id IN (
                        SELECT t.id FROM transactions t
                        WHERE t.user_id = :userId
                            AND (t.account_id = :accountId OR t.to_account_id = :accountId)
                            AND (t.deleted_at IS NOT NULL OR
                                (:deleteActive = TRUE AND (t.type <> 'transfer' OR :deleteTransfers = TRUE)))
                    )
                """)
                .setParameter("userId", event.userId())
                .setParameter("accountId", event.accountId())
                .setParameter("deleteActive", event.deleteActiveTransactions())
                .setParameter("deleteTransfers", event.deleteActiveTransfers())
                .setParameter("now", event.occurredAt())
                .executeUpdate();
    }
}
