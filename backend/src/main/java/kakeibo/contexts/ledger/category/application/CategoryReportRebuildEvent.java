package kakeibo.contexts.ledger.category.application;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;

/**
 * In-transaction application event published when a category's reporting-relevant metadata (name or
 * type) changes, signaling that monthly reporting projections for active transactions in that
 * category must be synchronized before commit.
 *
 * @param userId the owner of the updated category
 * @param categoryId the identifier of the updated category
 * @param affectedMonths the calendar months with active transactions referencing the category
 */
public record CategoryReportRebuildEvent(
    UUID userId, UUID categoryId, Set<YearMonth> affectedMonths) {}
