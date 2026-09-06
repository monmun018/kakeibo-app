package kakeibo.contexts.ledger.account.application;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;

/**
 * Event published after an account safe deletion transaction commits, signaling that historical
 * reporting snapshots for affected calendar months must be asynchronously rebuilt.
 *
 * @param userId the owner of the deleted account and affected transactions
 * @param accountId the identifier of the permanently deleted account
 * @param affectedMonths the set of calendar months containing purged or converted transactions
 */
public record AccountDeletedReportRebuildEvent(
    UUID userId, UUID accountId, Set<YearMonth> affectedMonths) {}
