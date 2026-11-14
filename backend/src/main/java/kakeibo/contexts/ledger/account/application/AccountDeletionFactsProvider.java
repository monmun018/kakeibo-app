package kakeibo.contexts.ledger.account.application;

import java.util.UUID;

/** Provides transaction, rule, and session facts for account deletion calculation. */
public interface AccountDeletionFactsProvider {
    /**
     * Retrieves aggregated transaction facts, rule counts, and counterpart transfers.
     *
     * @param userId user identifier owning the account
     * @param accountId account identifier targeted for deletion
     * @return computed deletion facts
     */
    AccountDeletionFacts getFacts(UUID userId, UUID accountId);
}
