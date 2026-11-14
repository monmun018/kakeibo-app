package kakeibo.contexts.ledger.account.domain;

import java.util.List;
import java.util.UUID;

/** Persists account aggregates and enforces ownership when loading or deleting them. */
public interface AccountRepository {
    /** Persists a new account aggregate. */
    WalletAccount create(WalletAccount account);

    /** Loads an account only when it belongs to the supplied user. */
    WalletAccount requireOwned(UUID userId, UUID accountId);

    /** Loads an account only when it belongs to the supplied user, returning empty if missing. */
    java.util.Optional<WalletAccount> findOwned(UUID userId, UUID accountId);

    /** Loads an account by identity for trusted internal balance reconciliation. */
    WalletAccount requireById(UUID accountId);

    /** Returns all account aggregates owned by a user. */
    List<WalletAccount> findByUserId(UUID userId);

    /** Returns account aggregates owned by a user filtered by status (active, archived, all). */
    List<WalletAccount> findByUserIdAndStatus(UUID userId, String status);

    /** Persists the current state of an existing account aggregate. */
    WalletAccount save(WalletAccount account);

    /**
     * Locks account rows for update in deterministic sorted order, refreshing managed snapshots so
     * concurrent balance mutations cannot be overwritten by stale state.
     */
    void lockAccountsForUpdate(UUID userId, List<UUID> accountIds);

    /** Deletes an account only when it belongs to the supplied user. */
    void deleteOwned(UUID userId, UUID accountId);
}
