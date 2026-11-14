package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import kakeibo.sharedkernel.domain.CategoryType;

/** Summarized transaction total for one category within a currency monthly summary. */
public record CategorySummaryResult(
    String categoryId, String name, CategoryType type, BigDecimal total) {}
