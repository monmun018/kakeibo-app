package kakeibo.contexts.ledger.transaction.application;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;

/**
 * In-transaction application event published when a transaction mutation alters ledger data for one
 * or more calendar months, signaling that monthly reporting projections must be synchronized before
 * the transaction commits.
 *
 * @param userId the owner of the mutated transaction
 * @param affectedMonths the calendar months whose reporting snapshots must be rebuilt
 */
public record TransactionReportRebuildEvent(UUID userId, Set<YearMonth> affectedMonths) {}
