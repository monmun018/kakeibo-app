package kakeibo.contexts.reporting.application;

import java.math.BigDecimal;
import java.util.UUID;

public record TopCategoryResult(
    UUID categoryId, String categoryName, String color, int transactionCount, BigDecimal amount) {}
