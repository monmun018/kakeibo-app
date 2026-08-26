package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Carries base-currency aggregated expense amount, visual metadata, and spending share for a
 * category.
 *
 * @param categoryId unique identifier of the category
 * @param categoryName display name of the category
 * @param color visual hex color representation of the category
 * @param totalInBase aggregated expense amount converted to user's base currency
 * @param share fraction of total base-currency expenses attributed to this category
 */
public record BaseCategorySummaryResult(
    UUID categoryId, String categoryName, String color, BigDecimal totalInBase, BigDecimal share) {}
